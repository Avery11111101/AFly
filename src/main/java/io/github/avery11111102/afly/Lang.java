package io.github.avery11111102.afly;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 載入並提供語言檔（lang/<language>.yml）的訊息。
 * 支援 Adventure MiniMessage 原生標籤（MC 26.x 現代語法）及傳統 '&' 色碼相容。
 */
public class Lang {

    private static final Pattern SAFE_LANG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");

    private final AFly plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacyAmpersand();
    private FileConfiguration messages;

    public Lang(AFly plugin) {
        this.plugin = plugin;
    }

    public static boolean isValidLanguageCode(String language) {
        return language != null && SAFE_LANG_PATTERN.matcher(language).matches();
    }

    /** 載入指定語言；找不到時退回 en，並以 jar 內 en.yml 作為缺漏鍵的後備。 */
    public void load(String language) {
        saveDefault("lang/en.yml");
        saveDefault("lang/zh_TW.yml");

        Path langDir = plugin.getDataFolder().toPath().resolve("lang").toAbsolutePath().normalize();
        String safeLang = isValidLanguageCode(language) ? language : "en";
        if (!safeLang.equals(language)) {
            plugin.getComponentLogger().warn("語言代碼格式無效，已安全退回 en。");
        }

        Path resolvedPath = langDir.resolve(safeLang + ".yml").normalize();
        if (!resolvedPath.startsWith(langDir) || !resolvedPath.getParent().equals(langDir)) {
            plugin.getComponentLogger().warn("語言檔路徑超出 lang 目錄範圍，已退回 en。");
            resolvedPath = langDir.resolve("en.yml");
        }

        File file = resolvedPath.toFile();
        String loadedLang = safeLang;
        if (!file.exists()) {
            plugin.getComponentLogger().warn("找不到語言檔 lang/{}.yml，改用 en。", safeLang);
            file = langDir.resolve("en.yml").toFile();
            loadedLang = "en";
        }
        messages = YamlConfiguration.loadConfiguration(file);

        // 自動補齊新版缺漏的語言鍵：優先使用同語言內建模板，再以 en.yml 作為後備
        YamlConfiguration bundledSame = loadBundledLang(loadedLang);
        YamlConfiguration bundledEn = loadedLang.equals("en") ? bundledSame : loadBundledLang("en");
        YamlConfiguration primaryDefaults = bundledSame != null ? bundledSame : bundledEn;
        if (primaryDefaults != null) {
            boolean updated = false;
            for (String key : primaryDefaults.getKeys(true)) {
                if (!primaryDefaults.isConfigurationSection(key) && !messages.contains(key, true)) {
                    messages.set(key, primaryDefaults.get(key));
                    updated = true;
                }
            }
            if (updated) {
                try {
                    messages.save(file);
                } catch (IOException e) {
                    plugin.getComponentLogger().warn("自動更新語言檔 lang/{}.yml 失敗: {}", loadedLang, e.getMessage());
                }
            }
            if (bundledSame != null && bundledEn != null && bundledSame != bundledEn) {
                bundledSame.setDefaults(bundledEn);
            }
            messages.setDefaults(primaryDefaults);
        }
    }

    private YamlConfiguration loadBundledLang(String langCode) {
        try (InputStream in = plugin.getResource("lang/" + langCode + ".yml")) {
            if (in == null) return null;
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException e) {
            plugin.getComponentLogger().warn("讀取預設語言檔 lang/{}.yml 失敗: {}", langCode, e.getMessage());
            return null;
        }
    }

    private void saveDefault(String path) {
        if (!new File(plugin.getDataFolder(), path).exists()) {
            plugin.saveResource(path, false);
        }
    }

    private String apply(String s, Map<String, String> placeholders, boolean escapeMiniMessage) {
        if (s == null) return "";
        if (placeholders != null) {
            for (Map.Entry<String, String> e : placeholders.entrySet()) {
                String value = e.getValue() != null ? e.getValue() : "";
                if (escapeMiniMessage) {
                    value = miniMessage.escapeTags(value);
                }
                s = s.replace("{" + e.getKey() + "}", value);
            }
        }
        return s;
    }

    private Component renderTemplate(String template, Map<String, String> placeholders) {
        if (template == null || template.isEmpty()) return Component.empty();
        // 僅依據原始模板判斷是否使用 MiniMessage，避免玩家輸入觸發標籤注入
        boolean useMiniMessage = template.contains("<") && template.contains(">");
        String rendered = apply(template, placeholders, useMiniMessage);
        if (useMiniMessage) {
            try {
                return miniMessage.deserialize(rendered);
            } catch (Exception ignored) {
                // 若解析有未閉合標籤等異常，降級回傳統解析器
            }
        }
        return legacy.deserialize(rendered);
    }

    public Component component(String key, Map<String, String> placeholders) {
        String s = messages.getString(key, key);
        return renderTemplate(s, placeholders);
    }

    public Component component(String key) {
        return component(key, null);
    }

    /** 取得原始字串（給需要拼接的場合，例如時間單位）。 */
    public String raw(String key) {
        return messages.getString(key, key);
    }

    public List<Component> componentList(String key, Map<String, String> placeholders) {
        List<Component> out = new ArrayList<>();
        for (String line : messages.getStringList(key)) {
            out.add(renderTemplate(line, placeholders));
        }
        return out;
    }
}
