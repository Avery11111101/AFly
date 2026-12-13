package io.github.avery11111102.afly;

import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlightFallProtectionTest {

    @Test
    @DisplayName("系統強制停飛後落地：onMove 不應提前清除摔落保護，緊接的 onFallDamage 應成功免傷並單次消耗")
    void systemForcedStopPreservesFallProtectionAcrossOnMoveUntilFallDamage() {
        UUID id = UUID.randomUUID();
        AtomicLong now = new AtomicLong(1_000_000L);
        StubContext ctx = new StubContext(now);
        ctx.flyEnabled.add(id);
        ctx.onGround = true;

        Player player = fakePlayer(id, GameMode.SURVIVAL);
        World world = fakeWorld();
        FlightListener listener = new FlightListener(ctx);

        // 模擬玩家高空被系統強制停飛（例如餘額不足或禁飛區拉下）
        ctx.protectNextFall(id);
        assertTrue(ctx.isFallProtected(id));

        // 實機中 PlayerMoveEvent 在落地瞬間早於 EntityDamageEvent(FALL) 觸發
        PlayerMoveEvent moveEvent = new PlayerMoveEvent(
                player,
                new Location(world, 0.5, 65.2, 0.5),
                new Location(world, 0.5, 64.0, 0.5)
        );
        listener.onMove(moveEvent);

        // onMove 落地判定後，免傷保護必須仍存在，等待隨後的 FALL 傷害事件消耗
        assertTrue(ctx.isFallProtected(id), "onMove 落地時不應提前清除系統摔落保護");

        // 緊接著觸發摔落傷害事件
        EntityDamageEvent fallEvent = newFallDamageEvent(player, 12.0);
        listener.onFallDamage(fallEvent);

        assertTrue(fallEvent.isCancelled(), "系統強制停飛後的落地摔傷應被取消");
        assertFalse(ctx.isFallProtected(id), "免傷保護應於 onFallDamage 單次消耗後清除");

        // 確認為單次保護：後續再次摔傷不應再被取消
        EntityDamageEvent secondFall = newFallDamageEvent(player, 8.0);
        listener.onFallDamage(secondFall);
        assertFalse(secondFall.isCancelled(), "免傷保護消耗後不應重複生效");
    }

    @Test
    @DisplayName("摔落保護應維持 6 秒 TTL，逾時自動失效")
    void fallProtectionExpiresAfterSixSeconds() {
        UUID id = UUID.randomUUID();
        AtomicLong now = new AtomicLong(5_000_000L);
        FallProtectionState state = new FallProtectionState(now::get);

        state.protectNextFall(id);
        assertTrue(state.isFallProtected(id));

        now.addAndGet(FallProtectionState.FALL_PROTECT_MS);
        assertTrue(state.isFallProtected(id), "剛好滿 6 秒仍應有效");

        now.addAndGet(1L);
        assertFalse(state.isFallProtected(id), "超過 6 秒後應自動失效");
        assertFalse(state.consumeFallProtection(id), "逾時後不應再可消耗");
    }

    @Test
    @SuppressWarnings({"deprecation", "removal"})
    @DisplayName("離線、死亡與切換至非收費模式時仍應清除摔落保護")
    void quitDeathAndNonChargedGameModeClearFallProtection() {
        UUID id = UUID.randomUUID();
        AtomicLong now = new AtomicLong(1_000_000L);
        StubContext ctx = new StubContext(now);
        ctx.flyEnabled.add(id);
        Player player = fakePlayer(id, GameMode.SURVIVAL);
        FlightListener listener = new FlightListener(ctx);

        // 1. 離線清理
        ctx.protectNextFall(id);
        listener.onQuit(new PlayerQuitEvent(player, Component.empty(), PlayerQuitEvent.QuitReason.DISCONNECTED));
        assertFalse(ctx.isFallProtected(id), "onQuit 應清除摔落保護");

        // 2. 死亡清理
        ctx.flyEnabled.add(id);
        ctx.protectNextFall(id);
        listener.onDeath(new PlayerDeathEvent(player, null, List.of(), 0, ""));
        assertFalse(ctx.isFallProtected(id), "onDeath 應清除摔落保護");

        // 3. 切換至非收費模式（chargedModes 僅含 SURVIVAL，切至 ADVENTURE 應清理）
        ctx.protectNextFall(id);
        listener.onGameModeChange(new PlayerGameModeChangeEvent(
                player, GameMode.ADVENTURE, PlayerGameModeChangeEvent.Cause.PLUGIN, Component.empty()));
        assertFalse(ctx.isFallProtected(id), "onGameModeChange 切至非收費模式應清除摔落保護");
    }

    @SuppressWarnings({"deprecation", "removal"})
    private static EntityDamageEvent newFallDamageEvent(Player player, double damage) {
        DamageSource source = (DamageSource) Proxy.newProxyInstance(
                DamageSource.class.getClassLoader(),
                new Class<?>[]{DamageSource.class},
                (proxy, method, args) -> defaultReturn(method.getReturnType())
        );
        return new EntityDamageEvent(player, EntityDamageEvent.DamageCause.FALL, source, damage);
    }

    private static Player fakePlayer(UUID id, GameMode mode) {
        AtomicBoolean flying = new AtomicBoolean(false);
        AtomicBoolean allowFlight = new AtomicBoolean(true);
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getUniqueId".equals(name)) return id;
                    if ("getGameMode".equals(name)) return mode;
                    if ("isFlying".equals(name)) return flying.get();
                    if ("setFlying".equals(name)) {
                        flying.set((boolean) args[0]);
                        return null;
                    }
                    if ("getAllowFlight".equals(name)) return allowFlight.get();
                    if ("setAllowFlight".equals(name)) {
                        allowFlight.set((boolean) args[0]);
                        return null;
                    }
                    if ("equals".equals(name)) return proxy == args[0];
                    if ("hashCode".equals(name)) return id.hashCode();
                    if ("toString".equals(name)) return "FakePlayer(" + id + ")";
                    return defaultReturn(method.getReturnType());
                }
        );
    }

    private static World fakeWorld() {
        return (World) Proxy.newProxyInstance(
                World.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getName".equals(name)) return "world";
                    if ("equals".equals(name)) return proxy == args[0];
                    if ("hashCode".equals(name)) return 1;
                    return defaultReturn(method.getReturnType());
                }
        );
    }

    private static Object defaultReturn(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0d;
        if (type == float.class) return 0.0f;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }

    private static final class StubContext implements FlightContext {
        final Set<UUID> flyEnabled = ConcurrentHashMap.newKeySet();
        final Set<UUID> blockedFlight = ConcurrentHashMap.newKeySet();
        final Set<UUID> intentionalFall = ConcurrentHashMap.newKeySet();
        final Set<UUID> activeFlying = ConcurrentHashMap.newKeySet();
        final Set<UUID> unprotectedFall = ConcurrentHashMap.newKeySet();
        final FallProtectionState fallProtection;
        boolean onGround;

        StubContext(AtomicLong clock) {
            this.fallProtection = new FallProtectionState(clock::get);
        }

        @Override public Set<UUID> flyEnabled() { return flyEnabled; }
        @Override public Set<GameMode> chargedModes() { return EnumSet.of(GameMode.SURVIVAL); }
        @Override public boolean flightAllowedAt(Player p) { return true; }
        @Override public void clearIntentionalFall(UUID id) { intentionalFall.remove(id); }
        @Override public void clearActiveFlying(UUID id) { activeFlying.remove(id); }
        @Override public void clearNonFlightFall(UUID id) { unprotectedFall.remove(id); }
        @Override public void protectNextFall(UUID id) { fallProtection.protectNextFall(id); }
        @Override public Set<UUID> blockedFlight() { return blockedFlight; }
        @Override public Lang lang() { return null; }
        @Override public boolean isFallEnded(Player p) { return onGround; }
        @Override public void clearFallProtection(UUID id) { fallProtection.clearFallProtection(id); }
        @Override public boolean shouldSuspendAllowFlight(UUID id) { return false; }
        @Override public void markActiveFlying(UUID id) { activeFlying.add(id); }
        @Override public boolean isPlayerOnGround(Player p) { return onGround; }
        @Override public boolean keepFlyingAcrossRegions() { return true; }
        @Override public boolean isActiveFlying(UUID id) { return activeFlying.contains(id); }
        @Override public boolean isIntentionalFall(UUID id) { return intentionalFall.contains(id); }
        @Override public void markIntentionalFall(UUID id) { intentionalFall.add(id); }
        @Override public boolean isFallProtected(UUID id) { return fallProtection.isFallProtected(id); }
        @Override public void trackNonFlightFall(Player p, double fromY, double toY) {}
        @Override public void clearSession(UUID id) {}
        @Override public void endFlight(Player p) {}
        @Override public boolean hasSufficientBalance(Player p) { return true; }
        @Override public DoubleTapFallMode doubleTapFallMode() { return DoubleTapFallMode.KEEP_FLYING; }
        @Override public boolean consumeFallProtection(UUID id) { return fallProtection.consumeFallProtection(id); }
        @Override public boolean consumeUnprotectedFall(UUID id) { return unprotectedFall.remove(id); }
    }
}
