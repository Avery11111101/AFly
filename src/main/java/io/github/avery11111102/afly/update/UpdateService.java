package io.github.avery11111102.afly.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.avery11111102.afly.AFly;
import org.bukkit.command.CommandSender;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * GitHub Releases 自動更新與版本檢查服務 (方案 C 雙軌更新制)。
 * 支援非同步從 GitHub Releases 檢索、雙軌判別正式穩定版與搶先測試版、
 * 動態解析 Release Notes 說明與排版、以及安全替換 Jar 實體檔案機制。
 */
public final class UpdateService {

    public record ReleaseInfo(
            String tagName,
            String name,
            String body,
            String htmlUrl,
            String downloadUrl,
            String assetName,
            long assetSize,
            boolean isPrerelease,
            String publishedAt
    ) {}

    public record UpdateCatalog(
            ReleaseInfo latestOfficial,
            ReleaseInfo latestBeta,
            ReleaseInfo currentVersionInfo,
            List<ReleaseInfo> allReleases
    ) {}

    private static final long CACHE_TTL_MS = 3 * 60 * 1000L; // 3 分鐘快取防止 GitHub API 速率限制
    private static final int MAX_REDIRECTS = 5;
    private static final long MAX_JSON_BYTES = 2L * 1024L * 1024L;
    private static final long MAX_JAR_BYTES = 50L * 1024L * 1024L;
    private static final Pattern REPO_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$");

    private final AFly plugin;
    private final AtomicBoolean isDownloading = new AtomicBoolean(false);
    private final AtomicBoolean isChecking = new AtomicBoolean(false);

    private volatile UpdateCatalog cachedCatalog = null;
    private volatile long lastFetchTime = 0L;

    public UpdateService(AFly plugin) {
        this.plugin = plugin;
    }

    /**
     * 是否有可用更新（不論正式或測試版）
     */
    public boolean hasUpdate() {
        if (cachedCatalog == null) return false;
        String current = plugin.getPluginMeta().getVersion();
        boolean hasOfficial = cachedCatalog.latestOfficial() != null
                && isNewerVersion(current, cachedCatalog.latestOfficial().tagName());
        boolean hasBeta = cachedCatalog.latestBeta() != null
                && isNewerVersion(current, cachedCatalog.latestBeta().tagName());
        return hasOfficial || hasBeta;
    }

    public UpdateCatalog getCachedCatalog() {
        return cachedCatalog;
    }

    public ReleaseInfo getCachedLatestRelease() {
        if (cachedCatalog == null) return null;
        String channel = plugin.getConfig().getString("updater.channel", "RELEASE").trim().toUpperCase();
        String current = plugin.getPluginMeta().getVersion();

        if ("BETA".equals(channel) && cachedCatalog.latestBeta() != null) {
            if (isNewerVersion(current, cachedCatalog.latestBeta().tagName())) {
                return cachedCatalog.latestBeta();
            }
        }
        if (cachedCatalog.latestOfficial() != null && isNewerVersion(current, cachedCatalog.latestOfficial().tagName())) {
            return cachedCatalog.latestOfficial();
        }
        return cachedCatalog.latestBeta() != null ? cachedCatalog.latestBeta() : cachedCatalog.latestOfficial();
    }

    /**
     * 伺服器啟動時的初始化檢查
     */
    public void handleStartupCheck() {
        boolean checkOnStartup = plugin.getConfig().getBoolean("updater.check-on-startup", false);
        boolean autoDownload = plugin.getConfig().getBoolean("updater.auto-download", false);

        if (!checkOnStartup && !autoDownload) {
            return;
        }

        plugin.getComponentLogger().info("正在檢查 GitHub Releases 最新發布版本 (方案 C 雙軌檢查)...");
        fetchReleases(false, catalog -> {
            if (catalog == null) return;

            String current = plugin.getPluginMeta().getVersion();
            boolean hasOfficial = catalog.latestOfficial() != null && isNewerVersion(current, catalog.latestOfficial().tagName());
            boolean hasBeta = catalog.latestBeta() != null && isNewerVersion(current, catalog.latestBeta().tagName());

            if (hasOfficial) {
                plugin.getComponentLogger().info("🌟 發現新正式穩定版: {} ({})",
                        sanitizeText(catalog.latestOfficial().tagName()), sanitizeText(catalog.latestOfficial().name()));
                plugin.getComponentLogger().info("   頁面: {}", sanitizeUrlForDisplay(catalog.latestOfficial().htmlUrl()));
            }
            if (hasBeta) {
                plugin.getComponentLogger().info("🧪 發現新搶先測試版: {} ({})",
                        sanitizeText(catalog.latestBeta().tagName()), sanitizeText(catalog.latestBeta().name()));
                plugin.getComponentLogger().info("   頁面: {}", sanitizeUrlForDisplay(catalog.latestBeta().htmlUrl()));
            }

            if (autoDownload && (hasOfficial || hasBeta)) {
                plugin.getComponentLogger().info("已啟用 updater.auto-download，正在背景下載更新檔案...");
                downloadUpdate(null, null, null);
            } else if (!hasOfficial && !hasBeta) {
                plugin.getComponentLogger().info("目前已是最新版本 (v{})", current);
            }
        });
    }

    /**
     * 非同步獲取 Releases 列表並建立快取目錄
     */
    public void fetchReleases(boolean forceRefresh, Consumer<UpdateCatalog> onComplete) {
        long now = System.currentTimeMillis();
        if (!forceRefresh && cachedCatalog != null && (now - lastFetchTime < CACHE_TTL_MS)) {
            if (onComplete != null) onComplete.accept(cachedCatalog);
            return;
        }

        plugin.getServer().getAsyncScheduler().runNow(plugin, scheduledTask -> {
            HttpURLConnection conn = null;
            try {
                String repo = plugin.getConfig().getString("updater.repo", "Avery11111101/AFly").trim();
                if (!REPO_PATTERN.matcher(repo).matches()) {
                    plugin.getComponentLogger().warn("updater.repo 格式無效，已中止檢查更新: {}", sanitizeText(repo));
                    if (onComplete != null) onComplete.accept(cachedCatalog);
                    return;
                }
                String apiUrl = "https://api.github.com/repos/" + repo + "/releases?per_page=15";

                conn = openSafeGitHubConnection(apiUrl, "application/vnd.github.v3+json", 6000, 10000);
                int responseCode = conn.getResponseCode();
                if (responseCode != 200) {
                    plugin.getComponentLogger().warn("獲取 GitHub Releases 失敗: HTTP {}", responseCode);
                    if (onComplete != null) onComplete.accept(cachedCatalog);
                    return;
                }

                JsonArray array;
                try (var reader = new InputStreamReader(
                        new BoundedInputStream(conn.getInputStream(), MAX_JSON_BYTES), StandardCharsets.UTF_8)) {
                    array = JsonParser.parseReader(reader).getAsJsonArray();
                }

                List<ReleaseInfo> list = new ArrayList<>();
                ReleaseInfo firstOfficial = null;
                ReleaseInfo firstBeta = null;
                ReleaseInfo currentMatch = null;

                String currentVer = plugin.getPluginMeta().getVersion().trim().toLowerCase();
                String cleanCurrent = currentVer.startsWith("v") ? currentVer.substring(1) : currentVer;

                for (JsonElement elem : array) {
                    if (!elem.isJsonObject()) continue;
                    JsonObject obj = elem.getAsJsonObject();

                    boolean draft = getBooleanField(obj, "draft");
                    if (draft) continue;

                    boolean prerelease = getBooleanField(obj, "prerelease");
                    String tagName = sanitizeText(getStringField(obj, "tag_name", ""));
                    String name = sanitizeText(getStringField(obj, "name", tagName));
                    String body = getStringField(obj, "body", "");
                    String htmlUrl = sanitizeUrlForDisplay(getStringField(obj, "html_url", ""));
                    String publishedAt = sanitizeText(getStringField(obj, "published_at", ""));

                    String downloadUrl = null;
                    String assetName = null;
                    long assetSize = 0;

                    if (obj.has("assets") && obj.get("assets").isJsonArray()) {
                        for (JsonElement a : obj.getAsJsonArray("assets")) {
                            if (a.isJsonObject()) {
                                var assetObj = a.getAsJsonObject();
                                String aname = getStringField(assetObj, "name", "");
                                if (aname.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                                    String candidateUrl = getStringField(assetObj, "browser_download_url", "");
                                    if (isAllowedGitHubUrl(candidateUrl)) {
                                        downloadUrl = candidateUrl;
                                        assetName = aname;
                                        assetSize = getLongField(assetObj, "size", 0L);
                                        break;
                                    }
                                }
                            }
                        }
                    }

                    var release = new ReleaseInfo(tagName, name, body, htmlUrl, downloadUrl, assetName, assetSize, prerelease, publishedAt);
                    list.add(release);

                    if (!prerelease && firstOfficial == null) {
                        firstOfficial = release;
                    }
                    if (prerelease && firstBeta == null) {
                        firstBeta = release;
                    }

                    String cleanTag = tagName.trim().toLowerCase();
                    if (cleanTag.startsWith("v")) cleanTag = cleanTag.substring(1);
                    if (cleanTag.equalsIgnoreCase(cleanCurrent) && currentMatch == null) {
                        currentMatch = release;
                    }
                }

                UpdateCatalog catalog = new UpdateCatalog(firstOfficial, firstBeta, currentMatch, Collections.unmodifiableList(list));
                this.cachedCatalog = catalog;
                this.lastFetchTime = System.currentTimeMillis();

                if (onComplete != null) {
                    onComplete.accept(catalog);
                }

            } catch (Exception e) {
                plugin.getComponentLogger().warn("連線 GitHub 檢查更新發生錯誤: {}", sanitizeText(e.getMessage()));
                if (onComplete != null) onComplete.accept(cachedCatalog);
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    /**
     * 檢查更新（方案 C 雙重推播輸出）
     */
    public void checkForUpdates(boolean notifyIfLatest, CommandSender feedbackSender, Consumer<UpdateCatalog> onComplete) {
        if (isChecking.getAndSet(true)) {
            if (feedbackSender != null) {
                feedbackSender.sendMessage("§e[AFly] 正在連線 GitHub 檢查更新中，請稍候...");
            }
            return;
        }

        fetchReleases(true, catalog -> {
            isChecking.set(false);
            if (catalog == null) {
                if (feedbackSender != null) {
                    feedbackSender.sendMessage("§c[AFly] 無法連線至 GitHub 取得更新資訊，請稍後再試。");
                }
                if (onComplete != null) onComplete.accept(null);
                return;
            }

            String current = plugin.getPluginMeta().getVersion();
            boolean officialNewer = catalog.latestOfficial() != null && isNewerVersion(current, catalog.latestOfficial().tagName());
            boolean betaNewer = catalog.latestBeta() != null && isNewerVersion(current, catalog.latestBeta().tagName());

            if (feedbackSender != null) {
                feedbackSender.sendMessage("§6§l=================[ AFly 雙軌更新檢測 ]=================");
                feedbackSender.sendMessage("§7目前外掛版本: §f" + current);
                feedbackSender.sendMessage("");

                // 1. 最新正式發布版
                if (catalog.latestOfficial() != null) {
                    var off = catalog.latestOfficial();
                    if (officialNewer) {
                        feedbackSender.sendMessage("§a§l🌟 [最新正式穩定版] §a" + off.tagName() + " §7- §f" + off.name());
                        feedbackSender.sendMessage("  §7連結: §b" + off.htmlUrl());
                        showMarkdownSummary(feedbackSender, off.body(), 3);
                        feedbackSender.sendMessage("  §e👉 下載正式版: §f/afly update download release");
                    } else {
                        feedbackSender.sendMessage("§7🌟 [最新正式穩定版] " + off.tagName() + " §a(目前已是最新正式版)");
                    }
                } else {
                    feedbackSender.sendMessage("§7🌟 [最新正式穩定版] 尚未發布正式版本");
                }
                feedbackSender.sendMessage("");

                // 2. 最新搶先測試版
                if (catalog.latestBeta() != null) {
                    var beta = catalog.latestBeta();
                    if (betaNewer) {
                        feedbackSender.sendMessage("§b§l🧪 [最新搶先測試版] §b" + beta.tagName() + " §7- §f" + beta.name());
                        feedbackSender.sendMessage("  §7連結: §b" + beta.htmlUrl());
                        showMarkdownSummary(feedbackSender, beta.body(), 3);
                        feedbackSender.sendMessage("  §e👉 下載測試版: §f/afly update download beta");
                    } else {
                        feedbackSender.sendMessage("§7🧪 [最新搶先測試版] " + beta.tagName() + " §8(目前版本已高於或等於此測試版)");
                    }
                } else {
                    feedbackSender.sendMessage("§7🧪 [最新搶先測試版] 目前無測試版發布");
                }

                feedbackSender.sendMessage("");
                if (!officialNewer && !betaNewer) {
                    if (notifyIfLatest) {
                        feedbackSender.sendMessage("§a✔ 目前外掛已是最新版本，運作狀態良好！");
                    }
                } else {
                    feedbackSender.sendMessage("§7提示: 可依伺服器營運需求選擇穩定版 (release) 或搶先測試版 (beta) 更新。");
                }
                feedbackSender.sendMessage("§6§l====================================================");
            }

            if (onComplete != null) onComplete.accept(catalog);
        });
    }

    /**
     * 查看當前版本詳細說明 (供 /afly version 或 /afly ver 使用)
     */
    public void fetchVersionInfo(CommandSender feedbackSender) {
        String current = plugin.getPluginMeta().getVersion();
        feedbackSender.sendMessage("§e[AFly] 正在自 GitHub 取得外掛版本詳細日誌...");

        fetchReleases(false, catalog -> {
            feedbackSender.sendMessage("§6§l=================[ AFly 版本與更新日誌 ]=================");
            feedbackSender.sendMessage("§e外掛名稱: §fAFly §7| §e目前安裝版本: §av" + current);

            if (catalog != null && catalog.currentVersionInfo() != null) {
                var info = catalog.currentVersionInfo();
                feedbackSender.sendMessage("§7發布標題: §f" + info.name());
                if (!info.publishedAt().isBlank()) {
                    feedbackSender.sendMessage("§7發布時間: §f" + info.publishedAt().replace("T", " ").replace("Z", " UTC"));
                }
                feedbackSender.sendMessage("§7版本類型: " + (info.isPrerelease() ? "§b[搶先測試版 🧪]" : "§a[正式穩定版 🌟]"));
                feedbackSender.sendMessage("§7發布連結: §b" + info.htmlUrl());
                feedbackSender.sendMessage("");
                feedbackSender.sendMessage("§e§l📋 該版本詳細更新日誌 (GitHub Release Notes):");
                printFormattedMarkdown(feedbackSender, info.body(), 15);
            } else {
                feedbackSender.sendMessage("§7(此版本為本地建置版或尚未於 GitHub Releases 登錄)");
                if (catalog != null) {
                    if (catalog.latestOfficial() != null) {
                        feedbackSender.sendMessage("§7線上最新正式版: §a" + catalog.latestOfficial().tagName());
                    }
                    if (catalog.latestBeta() != null) {
                        feedbackSender.sendMessage("§7線上最新測試版: §b" + catalog.latestBeta().tagName());
                    }
                }
            }

            // 若有更新版本，給出升級提示
            if (catalog != null) {
                boolean offNew = catalog.latestOfficial() != null && isNewerVersion(current, catalog.latestOfficial().tagName());
                boolean betaNew = catalog.latestBeta() != null && isNewerVersion(current, catalog.latestBeta().tagName());
                if (offNew || betaNew) {
                    feedbackSender.sendMessage("");
                    feedbackSender.sendMessage("§6💡 發現更新版本可用！請輸入 §f/afly update §6查看或下載更新。");
                }
            }

            feedbackSender.sendMessage("§6§l====================================================");
        });
    }

    /**
     * 下載指定版本並安全取代外掛檔案
     *
     * @param channelChoice "release", "beta" 或 null (依 config 預設)
     */
    public void downloadUpdate(String channelChoice, CommandSender feedbackSender, Consumer<Boolean> onComplete) {
        fetchReleases(false, catalog -> {
            if (catalog == null) {
                if (feedbackSender != null) {
                    feedbackSender.sendMessage("§c[AFly] 無法取得 Releases 清單，請確認網路連線與 GitHub 設定。");
                }
                if (onComplete != null) onComplete.accept(false);
                return;
            }

            ReleaseInfo target = selectTargetRelease(catalog, channelChoice);
            if (target == null || target.downloadUrl() == null) {
                if (feedbackSender != null) {
                    feedbackSender.sendMessage("§c[AFly] 找不到符合指定條件且包含 .jar 資產的發布版本。");
                }
                if (onComplete != null) onComplete.accept(false);
                return;
            }

            if (isDownloading.getAndSet(true)) {
                if (feedbackSender != null) {
                    feedbackSender.sendMessage("§c[AFly] 檔案正在下載中，請稍候...");
                }
                if (onComplete != null) onComplete.accept(false);
                return;
            }

            plugin.getServer().getAsyncScheduler().runNow(plugin, scheduledTask -> {
                try {
                    String channelName = target.isPrerelease() ? "搶先測試版 🧪" : "正式穩定版 🌟";
                    if (feedbackSender != null) {
                        feedbackSender.sendMessage("§e[AFly] 開始下載 " + channelName + " (" + target.tagName() + ")...");
                    } else {
                        plugin.getComponentLogger().info("開始下載 {} ({})...", channelName, target.tagName());
                    }

                    File pluginsFolder = plugin.getDataFolder().getParentFile();
                    File currentJar = plugin.getPluginFile();
                    String currentJarName = currentJar.getName();
                    String rawTargetName = target.assetName() != null ? target.assetName() : currentJarName;
                    String targetJarName = sanitizeJarFileName(rawTargetName);
                    if (targetJarName == null) {
                        throw new SecurityException("遠端更新檔名包含不合法的路徑或字元");
                    }

                    File tempFile = new File(pluginsFolder, ".afly_download.part");
                    if (tempFile.exists()) {
                        tempFile.delete();
                    }

                    // 1. 串流下載至臨時檔案
                    HttpURLConnection conn = null;
                    try {
                        conn = openSafeGitHubConnection(target.downloadUrl(), null, 10000, 30000);
                        int status = conn.getResponseCode();
                        if (status != HttpURLConnection.HTTP_OK) {
                            throw new IOException("下載失敗，伺服器回傳 HTTP " + status);
                        }

                        try (var in = new BufferedInputStream(new BoundedInputStream(conn.getInputStream(), MAX_JAR_BYTES));
                             var out = new FileOutputStream(tempFile)) {
                            byte[] buffer = new byte[8192];
                            int read;
                            while ((read = in.read(buffer)) != -1) {
                                out.write(buffer, 0, read);
                            }
                            out.flush();
                        }
                    } finally {
                        if (conn != null) conn.disconnect();
                    }

                    if (!tempFile.exists() || tempFile.length() == 0) {
                        throw new IllegalStateException("下載檔案為空或寫入失敗！");
                    }
                    if (target.assetSize() > 0 && tempFile.length() != target.assetSize()) {
                        tempFile.delete();
                        throw new IOException("下載檔案大小與預期不符 (" + tempFile.length() + " != " + target.assetSize() + ")");
                    }

                    // 2. 執行外掛檔案取代邏輯
                    boolean directReplaced = false;
                    boolean queuedForRestart = false;

                    if (targetJarName.equalsIgnoreCase(currentJarName)) {
                        // 情況 A：新舊檔名相同（例如同為 AFly.jar）
                        try {
                            // 嘗試原子覆蓋（在 Linux/macOS 上立即生效）
                            Files.move(tempFile.toPath(), currentJar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            directReplaced = true;
                        } catch (Exception e) {
                            // Windows JVM 鎖定保護：改放入 Bukkit 原生 plugins/update/ 目錄
                            File updateFolder = new File(pluginsFolder, "update");
                            if (!updateFolder.exists()) {
                                updateFolder.mkdirs();
                            }
                            File updateTarget = new File(updateFolder, currentJarName);
                            Files.move(tempFile.toPath(), updateTarget.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            queuedForRestart = true;
                        }
                    } else {
                        // 情況 B：新舊檔名不同（例如舊版 AFly-1.6.0-beta1.jar，新版 AFly-1.6.0.jar）
                        Path pluginsRoot = pluginsFolder.toPath().toAbsolutePath().normalize();
                        Path targetPath = pluginsRoot.resolve(targetJarName).normalize();
                        if (!targetPath.startsWith(pluginsRoot) || !targetPath.getParent().equals(pluginsRoot)) {
                            tempFile.delete();
                            throw new SecurityException("目標更新檔案路徑超出 plugins 目錄範圍");
                        }
                        // 新檔未被 JVM 開啟，在 Windows 下可直接成功寫入！
                        Files.move(tempFile.toPath(), targetPath, StandardCopyOption.REPLACE_EXISTING);
                        directReplaced = true;

                        // 清除舊外掛檔案：能刪除則立即刪除，若 Windows 鎖定則標記於關機/重啟時刪除
                        boolean oldDeleted = currentJar.delete();
                        if (!oldDeleted) {
                            currentJar.deleteOnExit();
                            queuedForRestart = true;
                        }
                    }

                    // 3. 發送成果通知
                    if (directReplaced && !queuedForRestart) {
                        String msg = "§a[AFly] ✔ 成功下載並取代外掛檔案！\n"
                                + "§a[AFly] 已就緒檔案: §fplugins/" + targetJarName + "\n"
                                + "§6[AFly] 請於離峰時段重啟伺服器 (/restart 或 /stop)，新版本將完整載入！";
                        if (feedbackSender != null) feedbackSender.sendMessage(msg);
                        plugin.getComponentLogger().info("新版本已直接替換外掛檔 plugins/{}，請重啟伺服器生效。", targetJarName);
                    } else {
                        String msg = "§a[AFly] ✔ 成功下載新版本 " + target.tagName() + "！\n"
                                + "§a[AFly] 新檔案已寫入: §fplugins/" + targetJarName + "\n"
                                + "§e[AFly] 舊檔案已排定於伺服器關機時自動清除，避免多版本衝突。\n"
                                + "§6[AFly] 請於離峰時段重啟伺服器 (/restart) 完成版本升級套用！";
                        if (feedbackSender != null) feedbackSender.sendMessage(msg);
                        plugin.getComponentLogger().info("新版本已就緒 (plugins/{})，舊檔已排定清除，請重啟伺服器以套用。", targetJarName);
                    }

                    if (onComplete != null) onComplete.accept(true);

                } catch (Exception e) {
                    String err = "§c[AFly] 下載或替換外掛失敗: " + e.getMessage();
                    if (feedbackSender != null) feedbackSender.sendMessage(err);
                    plugin.getComponentLogger().error("下載或替換外掛失敗: {}", e.getMessage());
                    if (onComplete != null) onComplete.accept(false);
                } finally {
                    isDownloading.set(false);
                }
            });
        });
    }

    private ReleaseInfo selectTargetRelease(UpdateCatalog catalog, String channelChoice) {
        if (channelChoice != null) {
            String c = channelChoice.trim().toLowerCase();
            if (c.contains("beta") || c.contains("test") || c.contains("測試")) {
                return catalog.latestBeta();
            }
            if (c.contains("release") || c.contains("official") || c.contains("正式") || c.contains("stable")) {
                return catalog.latestOfficial();
            }
        }

        // 預設遵循 config.yml
        String pref = plugin.getConfig().getString("updater.channel", "RELEASE").trim().toUpperCase();
        String current = plugin.getPluginMeta().getVersion();

        if ("BETA".equals(pref)) {
            if (catalog.latestBeta() != null && isNewerVersion(current, catalog.latestBeta().tagName())) {
                return catalog.latestBeta();
            }
            if (catalog.latestOfficial() != null && isNewerVersion(current, catalog.latestOfficial().tagName())) {
                return catalog.latestOfficial();
            }
            return catalog.latestBeta() != null ? catalog.latestBeta() : catalog.latestOfficial();
        } else {
            if (catalog.latestOfficial() != null && isNewerVersion(current, catalog.latestOfficial().tagName())) {
                return catalog.latestOfficial();
            }
            if (catalog.latestBeta() != null && isNewerVersion(current, catalog.latestBeta().tagName())) {
                return catalog.latestBeta();
            }
            return catalog.latestOfficial() != null ? catalog.latestOfficial() : catalog.latestBeta();
        }
    }

    /**
     * 印出排版後的 Markdown 更新日誌
     */
    private void printFormattedMarkdown(CommandSender sender, String markdown, int maxLines) {
        List<String> lines = formatMarkdown(markdown, maxLines);
        for (String line : lines) {
            sender.sendMessage(line);
        }
    }

    private void showMarkdownSummary(CommandSender sender, String markdown, int maxLines) {
        List<String> lines = formatMarkdown(markdown, maxLines);
        for (String line : lines) {
            sender.sendMessage("  " + line);
        }
    }

    /**
     * 將 GitHub Markdown 轉為 Minecraft 聊天色彩排版
     */
    public static List<String> formatMarkdown(String markdown, int maxLines) {
        if (markdown == null || markdown.isBlank()) {
            return List.of("§7  (無更新說明)");
        }

        List<String> output = new ArrayList<>();
        String[] rawLines = markdown.replace("\r\n", "\n").replace("\r", "\n").split("\n");

        int count = 0;
        for (String line : rawLines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("```") || trimmed.startsWith("---") || trimmed.startsWith("___")) {
                continue;
            }

            // 過濾 HTML 標籤與潛在控制字元/傳統色彩碼
            trimmed = sanitizeText(trimmed.replaceAll("<[^>]*>", "")).trim();
            if (trimmed.isBlank()) continue;

            // 粗體轉換 **text** -> §e§ltext§r§7
            trimmed = trimmed.replaceAll("\\*\\*([^*]+)\\*\\*", "§e§l$1§r§7");

            if (trimmed.startsWith("# ")) {
                output.add("§6§l=== " + trimmed.substring(2) + " ===");
            } else if (trimmed.startsWith("## ")) {
                output.add("§e§l▸ " + trimmed.substring(3));
            } else if (trimmed.startsWith("### ")) {
                output.add("§b§l  • " + trimmed.substring(4));
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                output.add("§7    • §f" + trimmed.substring(2));
            } else {
                output.add("§7    " + trimmed);
            }

            count++;
            if (count >= maxLines) {
                output.add("§8    ... (更多詳細資訊請點擊發布網址查閱)");
                break;
            }
        }

        return output.isEmpty() ? List.of("§7  (無更新說明)") : output;
    }

    /**
     * 語意化版本比對 (SemVer comparison)
     * @return true 若 latestStr 較 currentStr 新
     */
    public static boolean isNewerVersion(String currentStr, String latestStr) {
        if (currentStr == null || latestStr == null) return false;

        String c = currentStr.trim().toLowerCase();
        String l = latestStr.trim().toLowerCase();

        if (c.startsWith("v")) c = c.substring(1);
        if (l.startsWith("v")) l = l.substring(1);

        if (c.equalsIgnoreCase(l)) return false;

        String[] cParts = c.split("-", 2);
        String[] lParts = l.split("-", 2);

        String[] cCore = cParts[0].split("\\.");
        String[] lCore = lParts[0].split("\\.");

        int maxLen = Math.max(cCore.length, lCore.length);
        for (int i = 0; i < maxLen; i++) {
            int cNum = 0;
            int lNum = 0;
            if (i < cCore.length) {
                try { cNum = Integer.parseInt(cCore[i]); } catch (NumberFormatException ignored) {}
            }
            if (i < lCore.length) {
                try { lNum = Integer.parseInt(lCore[i]); } catch (NumberFormatException ignored) {}
            }
            if (lNum > cNum) return true;
            if (lNum < cNum) return false;
        }

        // 若核心版本號相同（例如 1.8.0 與 1.8.0-beta.2）
        // 正式發布版 (無預發布後綴) 比任何預發布版 (beta / rc) 都新
        boolean cHasPre = cParts.length > 1;
        boolean lHasPre = lParts.length > 1;

        if (cHasPre && !lHasPre) {
            return true; // 例如 current = 1.8.0-beta.2, latest = 1.8.0 -> latest 正式版較新
        }
        if (!cHasPre && lHasPre) {
            return false; // 例如 current = 1.8.0, latest = 1.8.0-beta.3 -> current 已是正式版
        }

        if (cHasPre && lHasPre) {
            // 兩者皆有預發布標籤，進行自然數字序號解析比較（如 beta.2 vs beta.10）
            return comparePreRelease(cParts[1], lParts[1]) < 0;
        }

        return false;
    }

    private static int comparePreRelease(String pre1, String pre2) {
        String[] p1 = pre1.split("\\.");
        String[] p2 = pre2.split("\\.");
        int len = Math.max(p1.length, p2.length);

        for (int i = 0; i < len; i++) {
            if (i >= p1.length) return -1;
            if (i >= p2.length) return 1;

            String s1 = p1[i];
            String s2 = p2[i];

            boolean s1IsNum = s1.matches("\\d+");
            boolean s2IsNum = s2.matches("\\d+");

            if (s1IsNum && s2IsNum) {
                BigInteger n1 = new BigInteger(s1);
                BigInteger n2 = new BigInteger(s2);
                int cmp = n1.compareTo(n2);
                if (cmp != 0) return cmp;
            } else {
                int cmp = s1.compareToIgnoreCase(s2);
                if (cmp != 0) return cmp;
            }
        }
        return 0;
    }

    /**
     * 僅允許透過 HTTPS 連線至 GitHub 官方與資產網域，並手動追蹤有限次數的安全重導向。
     */
    private HttpURLConnection openSafeGitHubConnection(String rawUrl, String acceptHeader, int connectTimeoutMs, int readTimeoutMs) throws IOException {
        String currentUrl = rawUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!isAllowedGitHubUrl(currentUrl)) {
                throw new SecurityException("已拒絕不安全或非 GitHub 網域的更新連線");
            }
            var url = URI.create(currentUrl).toURL();
            var conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "AFly-Plugin-Updater/" + plugin.getPluginMeta().getVersion());
            if (acceptHeader != null) {
                conn.setRequestProperty("Accept", acceptHeader);
            }
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);

            int status = conn.getResponseCode();
            if (status == HttpURLConnection.HTTP_MOVED_TEMP
                    || status == HttpURLConnection.HTTP_MOVED_PERM
                    || status == HttpURLConnection.HTTP_SEE_OTHER
                    || status == 307
                    || status == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("重導向回應缺少 Location 標頭");
                }
                currentUrl = URI.create(currentUrl).resolve(location).toString();
                continue;
            }
            return conn;
        }
        throw new IOException("重導向次數超過上限 (" + MAX_REDIRECTS + ")");
    }

    public static boolean isAllowedGitHubUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) return false;
        try {
            URI uri = URI.create(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null || host.isBlank()) return false;
            String lower = host.toLowerCase(Locale.ROOT);
            return lower.equals("github.com")
                    || lower.equals("api.github.com")
                    || lower.endsWith(".github.com")
                    || lower.equals("githubusercontent.com")
                    || lower.endsWith(".githubusercontent.com");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public static String sanitizeJarFileName(String rawName) {
        if (rawName == null || rawName.isBlank()) return null;
        String trimmed = rawName.trim();
        if (trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7F || c == ':' || c == '*' || c == '?' || c == '"' || c == '<' || c == '>' || c == '|') {
                return null;
            }
        }
        if (!trimmed.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return null;
        }
        return Path.of(trimmed).getFileName().toString();
    }

    public static String sanitizeUrlForDisplay(String rawUrl) {
        String cleaned = sanitizeText(rawUrl).trim();
        return isAllowedGitHubUrl(cleaned) ? cleaned : "(不安全的連結已隱藏)";
    }

    private static String getStringField(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        return obj.get(key).getAsString();
    }

    private static boolean getBooleanField(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return false;
        }
        return obj.get(key).getAsBoolean();
    }

    private static long getLongField(JsonObject obj, String key, long fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String sanitizeText(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '§' || c == '\r' || c == '\n' || c < 0x20 || c == 0x7F) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static final class BoundedInputStream extends InputStream {
        private final InputStream delegate;
        private long remaining;

        BoundedInputStream(InputStream delegate, long maxBytes) {
            this.delegate = delegate;
            this.remaining = maxBytes;
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                throw new IOException("遠端回應大小超過安全上限");
            }
            int b = delegate.read();
            if (b != -1) {
                remaining--;
            }
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (remaining <= 0) {
                throw new IOException("遠端回應大小超過安全上限");
            }
            int toRead = (int) Math.min(len, remaining);
            int n = delegate.read(b, off, toRead);
            if (n > 0) {
                remaining -= n;
            }
            return n;
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }
    }
}
