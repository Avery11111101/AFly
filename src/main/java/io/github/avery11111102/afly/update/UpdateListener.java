package io.github.avery11111102.afly.update;

import io.github.avery11111102.afly.AFly;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * 管理員進服更新提示監聽器。
 */
public final class UpdateListener implements Listener {

    private final AFly plugin;
    private final UpdateService updateService;

    public UpdateListener(AFly plugin, UpdateService updateService) {
        this.plugin = plugin;
        this.updateService = updateService;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        if (!player.hasPermission(AFly.ADMIN_PERM)) {
            return;
        }

        if (!plugin.getConfig().getBoolean("updater.notify-admin-on-join", true)) {
            return;
        }

        if (updateService.hasUpdate()) {
            var release = updateService.getCachedLatestRelease();
            if (release != null) {
                // 延遲 40 ticks (約 2 秒) 發送，避免被進服歡迎訊息沖刷
                player.getScheduler().runDelayed(plugin, task -> {
                    if (player.isOnline() && player.hasPermission(AFly.ADMIN_PERM)) {
                        String typeTag = release.isPrerelease() ? "§b[搶先測試版 🧪]" : "§a[正式穩定版 🌟]";
                        String safeTag = UpdateService.sanitizeText(release.tagName());
                        player.sendMessage("§6[AFly] 發現外掛有新版本可用 " + typeTag + ": §f" + safeTag + " §7(目前: v" + plugin.getPluginMeta().getVersion() + ")");
                        player.sendMessage("§e請執行指令 §b/afly update §e查看詳細資訊或選擇下載更新。");
                    }
                }, null, 40L);
            }
        }
    }
}
