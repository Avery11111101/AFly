package io.github.avery11111102.afly;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

import java.util.UUID;

/**
 * 維持「跨越領地邊界仍持續飛行」的體驗。
 *
 * 背景：Residence（或其他外掛）常在玩家進出領地時，依其 fly 旗標把玩家的飛行能力關掉，
 *       導致跨界瞬間掉到地上。本監聽器以 HIGHEST 優先權在同一個 move 事件中「搶回」飛行，
 *       讓玩家在可飛行區域之間穿越時不會掉落（僅由 ChargeTask 跳出費率變更提示）。
 *
 *  - keep-flying-across-regions = true：可飛區域間穿越維持飛行。
 *  - 進入「禁飛區」：立即安全放下並提示，回到可飛區時自動恢復。
 *  - 玩家真的墜落時，摔落傷害照常由原版計算（本插件不做保護）。
 */
public class FlightListener implements Listener {

    private final FlightContext plugin;

    public FlightListener(AFly plugin) {
        this((FlightContext) plugin);
    }

    FlightListener(FlightContext plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        // 只在「跨越方塊」時處理，降低開銷（26.x 起 getTo() 已 @NotNull）
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }

        Player p = event.getPlayer();
        UUID id = p.getUniqueId();

        if (!plugin.flyEnabled().contains(id)) return;
        if (!plugin.chargedModes().contains(p.getGameMode())) return;

        boolean allowed = plugin.flightAllowedAt(p);

        if (!allowed) {
            // 禁飛區：安全放下、收回飛行能力，並提示一次（系統造成的墜落 → 免傷）
            plugin.clearIntentionalFall(id);
            plugin.clearActiveFlying(id);
            plugin.clearNonFlightFall(id);
            if (p.isFlying()) {
                p.setFlying(false);
                plugin.protectNextFall(id);
            }
            p.setAllowFlight(false);
            if (plugin.blockedFlight().add(id)) {
                p.sendMessage(plugin.lang().component("no-fly-here"));
            }
            return;
        }

        // 可飛行區域
        if (plugin.blockedFlight().remove(id)) {
            // 剛從禁飛區回到可飛區 → 自動恢復飛行能力
            p.setAllowFlight(true);
            p.sendMessage(plugin.lang().component("flight-resumed"));
            return;
        }

        if (plugin.isFallEnded(p)) {
            plugin.clearIntentionalFall(id);
            plugin.clearNonFlightFall(id);
        }
        if (!p.getAllowFlight() && !plugin.shouldSuspendAllowFlight(id)) {
            p.setAllowFlight(true);
        }
        if (p.isFlying()) {
            plugin.markActiveFlying(id);
            plugin.clearNonFlightFall(id);
        } else if (plugin.isPlayerOnGround(p)) {
            plugin.clearActiveFlying(id);
            plugin.clearNonFlightFall(id);
        }

        // 維持跨界飛行（在 Residence 等外掛關閉飛行後搶回）；僅限原本就在飛的玩家，避免單次跳躍誤觸起飛
        if (plugin.keepFlyingAcrossRegions()
                && !p.isFlying()
                && plugin.isActiveFlying(id)
                && !plugin.isPlayerOnGround(p)
                && !plugin.isIntentionalFall(id)) {
            p.setFlying(true);
        }

        // 未起飛卻在半空中持續下墜 → 追蹤墜落高度以恢復原版摔落傷害
        if (!p.isFlying() && !plugin.isFallEnded(p) && !plugin.isIntentionalFall(id) && !plugin.isFallProtected(id)) {
            plugin.trackNonFlightFall(p, event.getFrom().getY(), event.getTo().getY());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        boolean wasEnabled = plugin.flyEnabled().remove(id);
        // 離線時收回生存/冒險模式的 allowFlight，避免寫入玩家存檔導致重登永久免費飛行
        if ((wasEnabled || plugin.blockedFlight().contains(id)) && plugin.chargedModes().contains(p.getGameMode())) {
            p.setFlying(false);
            p.setAllowFlight(false);
        }
        plugin.blockedFlight().remove(id);
        plugin.clearIntentionalFall(id);
        plugin.clearFallProtection(id);
        plugin.clearSession(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        UUID id = p.getUniqueId();
        plugin.clearIntentionalFall(id);
        plugin.clearFallProtection(id);
        plugin.clearSession(id);
        plugin.blockedFlight().remove(id);
        if (plugin.flyEnabled().contains(id) && plugin.chargedModes().contains(p.getGameMode())) {
            p.setFlying(false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        if (!plugin.flyEnabled().contains(id) || !plugin.chargedModes().contains(p.getGameMode())) return;

        if (!plugin.flightAllowedAt(p)) {
            plugin.clearIntentionalFall(id);
            plugin.clearActiveFlying(id);
            plugin.clearNonFlightFall(id);
            if (p.isFlying()) {
                p.setFlying(false);
                plugin.protectNextFall(id);
                plugin.endFlight(p);
            }
            p.setAllowFlight(false);
            if (plugin.blockedFlight().add(id)) {
                p.sendMessage(plugin.lang().component("no-fly-here"));
            }
        } else if (plugin.blockedFlight().remove(id)) {
            p.setAllowFlight(true);
            p.sendMessage(plugin.lang().component("flight-resumed"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        if (!plugin.flyEnabled().contains(id)) return;

        GameMode nextMode = event.getNewGameMode();
        if (!plugin.chargedModes().contains(nextMode)
                && nextMode != GameMode.CREATIVE
                && nextMode != GameMode.SPECTATOR) {
            plugin.endFlight(p);
            plugin.clearIntentionalFall(id);
            plugin.clearFallProtection(id);
            p.setFlying(false);
            p.setAllowFlight(false);
        }
    }

    /** 依 double-tap-fall-mode 設定處理玩家雙擊切換飛行的行為。 */
    @EventHandler(ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        Player p = event.getPlayer();
        UUID id = p.getUniqueId();
        if (!plugin.flyEnabled().contains(id)) return;
        if (!plugin.chargedModes().contains(p.getGameMode())) return;

        // 玩家重新雙擊起飛 → 解除自願墜落狀態並標記為實際飛行中（先確認餘額足夠）
        if (event.isFlying()) {
            if (!plugin.hasSufficientBalance(p)) {
                event.setCancelled(true);
                p.setFlying(false);
                p.setAllowFlight(false);
                plugin.flyEnabled().remove(id);
                plugin.blockedFlight().remove(id);
                plugin.clearIntentionalFall(id);
                plugin.clearNonFlightFall(id);
                p.sendMessage(plugin.lang().component("insufficient"));
                return;
            }
            plugin.clearIntentionalFall(id);
            plugin.clearNonFlightFall(id);
            plugin.markActiveFlying(id);
            return;
        }

        // 玩家雙擊關閉飛行
        if (p.isFlying()) {
            if (plugin.isPlayerOnGround(p)) {
                plugin.clearIntentionalFall(id);
                plugin.clearActiveFlying(id);
                return;
            }
            switch (plugin.doubleTapFallMode()) {
                case KEEP_FLYING -> event.setCancelled(true);
                case ALLOW_FALL_DAMAGE -> {
                    plugin.markIntentionalFall(id);
                    plugin.clearActiveFlying(id);
                    // 原版在 allowFlight=true 時會完全免除摔落傷害，須暫時收回直到落地或受傷
                    p.setAllowFlight(false);
                }
                case ALLOW_NO_DAMAGE -> {
                    plugin.markIntentionalFall(id);
                    plugin.clearActiveFlying(id);
                }
            }
        }
    }

    /** 系統造成的墜落或 ALLOW_NO_DAMAGE 模式的自願墜落給予免傷；其餘自願墜落照常受傷。 */
    @EventHandler(ignoreCancelled = true)
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (!(event.getEntity() instanceof Player p)) return;
        UUID id = p.getUniqueId();

        if (plugin.consumeFallProtection(id)) {
            plugin.clearIntentionalFall(id);
            plugin.clearNonFlightFall(id);
            event.setCancelled(true);
            return;
        }
        if (plugin.consumeUnprotectedFall(id)) {
            if (plugin.flyEnabled().contains(id)
                    && plugin.chargedModes().contains(p.getGameMode())
                    && plugin.flightAllowedAt(p)) {
                p.setAllowFlight(true);
            }
            return;
        }
        if (plugin.isIntentionalFall(id)) {
            plugin.clearIntentionalFall(id);
            if (plugin.doubleTapFallMode() == DoubleTapFallMode.ALLOW_NO_DAMAGE) {
                event.setCancelled(true);
            } else if (plugin.flyEnabled().contains(id)
                    && plugin.chargedModes().contains(p.getGameMode())
                    && plugin.flightAllowedAt(p)) {
                p.setAllowFlight(true);
            }
        }
    }
}
