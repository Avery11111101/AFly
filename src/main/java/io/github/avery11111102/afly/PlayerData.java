package io.github.avery11111102.afly;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 每位玩家獨立、可持久化的偏好設定（plugins/AFly/playerdata.yml）。
 *   <uuid>.summary       : 飛行結束是否顯示明細（預設 true）
 *   <uuid>.owner-notify  : 身為地主是否接收「有人在你領地飛行」通知（預設 true）
 *   <uuid>.admin-notify  : 管理員是否接收玩家切換飛行模式通知（預設 false）
 */
public class PlayerData {

    private record Prefs(boolean showSummary, boolean ownerNotify, boolean adminNotify) {}

    private final AFly plugin;
    private final Path filePath;
    private final File file;
    private final ConcurrentHashMap<UUID, Prefs> cache = new ConcurrentHashMap<>();
    private final Object saveLock = new Object();
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicBoolean saveScheduled = new AtomicBoolean(false);

    public PlayerData(AFly plugin) {
        this.plugin = plugin;
        this.filePath = plugin.getDataFolder().toPath().resolve("playerdata.yml");
        this.file = filePath.toFile();
    }

    public void load() {
        if (Files.notExists(filePath)) {
            try {
                if (filePath.getParent() != null) {
                    Files.createDirectories(filePath.getParent());
                }
                Files.createFile(filePath);
            } catch (IOException e) {
                plugin.getComponentLogger().warn("無法建立 playerdata.yml: {}", e.getMessage());
            }
        }
        cache.clear();
        FileConfiguration data = YamlConfiguration.loadConfiguration(file);
        for (String key : data.getKeys(false)) {
            try {
                UUID id = UUID.fromString(key);
                ConfigurationSection sec = data.getConfigurationSection(key);
                if (sec == null) continue;
                boolean summary = sec.getBoolean("summary", true);
                boolean owner = sec.getBoolean("owner-notify", true);
                boolean admin = sec.getBoolean("admin-notify", false);
                cache.put(id, new Prefs(summary, owner, admin));
            } catch (IllegalArgumentException ignored) {
                // 忽略非 UUID 鍵
            }
        }
        dirty.set(false);
    }

    public void save() {
        synchronized (saveLock) {
            dirty.set(false);
            YamlConfiguration snapshot = new YamlConfiguration();
            for (Map.Entry<UUID, Prefs> entry : cache.entrySet()) {
                String base = entry.getKey().toString();
                Prefs prefs = entry.getValue();
                snapshot.set(base + ".summary", prefs.showSummary());
                snapshot.set(base + ".owner-notify", prefs.ownerNotify());
                snapshot.set(base + ".admin-notify", prefs.adminNotify());
            }
            try {
                snapshot.save(file);
            } catch (IOException e) {
                plugin.getComponentLogger().warn("無法儲存 playerdata.yml: {}", e.getMessage());
            }
        }
    }

    private void scheduleSave() {
        dirty.set(true);
        if (!plugin.isEnabled()) {
            save();
            return;
        }
        if (saveScheduled.compareAndSet(false, true)) {
            plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
                try {
                    while (dirty.get()) {
                        save();
                    }
                } finally {
                    saveScheduled.set(false);
                    if (dirty.get() && plugin.isEnabled()) {
                        scheduleSave();
                    }
                }
            });
        }
    }

    private Prefs prefsOf(UUID id) {
        return cache.getOrDefault(id, new Prefs(true, true, false));
    }

    public boolean showSummary(UUID id) {
        return prefsOf(id).showSummary();
    }

    public void setShowSummary(UUID id, boolean value) {
        cache.compute(id, (k, prev) -> {
            Prefs base = prev != null ? prev : new Prefs(true, true, false);
            return new Prefs(value, base.ownerNotify(), base.adminNotify());
        });
        scheduleSave();
    }

    public boolean ownerNotify(UUID id) {
        return prefsOf(id).ownerNotify();
    }

    public void setOwnerNotify(UUID id, boolean value) {
        cache.compute(id, (k, prev) -> {
            Prefs base = prev != null ? prev : new Prefs(true, true, false);
            return new Prefs(base.showSummary(), value, base.adminNotify());
        });
        scheduleSave();
    }

    public boolean adminNotify(UUID id) {
        return prefsOf(id).adminNotify();
    }

    public void setAdminNotify(UUID id, boolean value) {
        cache.compute(id, (k, prev) -> {
            Prefs base = prev != null ? prev : new Prefs(true, true, false);
            return new Prefs(base.showSummary(), base.ownerNotify(), value);
        });
        scheduleSave();
    }
}
