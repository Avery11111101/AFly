package io.github.avery11111102.afly;

import io.github.avery11111102.afly.update.UpdateListener;
import io.github.avery11111102.afly.update.UpdateService;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AFly — 依 Residence 領地內外差異化收費的「付費飛行」原生插件。
 * 作者：avery11111102
 */
public class AFly extends JavaPlugin implements FlightContext {

    public static final String USE_PERM = "afly.use";
    public static final String BYPASS_PERM = "fly.charge.bypass";
    public static final String ADMIN_PERM = "afly.admin";

    private Economy economy;
    private ResidenceHook residence;
    private Lang lang;
    private UpdateService updateService;

    // 設定值
    private long intervalTicks;
    private double costWild;
    private double costRes;
    private boolean allowResidenceAdmin = true;
    private boolean notifyOwner;
    private boolean showBalance;
    private Set<GameMode> chargedModes = EnumSet.noneOf(GameMode.class);

    // 允許飛行的地點
    private final Set<String> allowedWorlds = new HashSet<>();
    private boolean allowInsideResidence;
    private boolean allowOutsideResidence;
    private boolean verticalColumnCheck;
    private boolean keepFlyingAcrossRegions;
    private DoubleTapFallMode doubleTapFallMode = DoubleTapFallMode.KEEP_FLYING;

    // 目前因「禁飛區」被擋下飛行的玩家（用於去重提示 + 回到可飛區自動恢復）
    private final Set<UUID> blockedFlight = ConcurrentHashMap.newKeySet();

    // 摔落傷害保護：系統造成的墜落（被擋下/沒錢/邊界拉下）給予一次性免傷
    private final FallProtectionState fallProtection = new FallProtectionState();
    // 玩家「自行」在半空雙擊關閉飛行後，處於自願墜落中的狀態（直到重新起飛、落地或離線）
    private final Set<UUID> intentionalFall = ConcurrentHashMap.newKeySet();
    // 未起飛卻從高處墜落（超過 2.5 格）的玩家：暫時收回 allowFlight 以正常結算摔落傷害
    private final Map<UUID, Double> nonFlightPeakY = new ConcurrentHashMap<>();
    private final Set<UUID> unprotectedFall = ConcurrentHashMap.newKeySet();

    // 執行期狀態
    private final Set<UUID> flyEnabled = ConcurrentHashMap.newKeySet();
    private final Set<UUID> activeFlying = ConcurrentHashMap.newKeySet();
    private final Set<UUID> wasFlying = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> lastZone = new ConcurrentHashMap<>();

    // 飛行明細：本次飛行起始時間（毫秒）與累計花費
    private final Map<UUID, Long> flightStart = new ConcurrentHashMap<>();
    private final Map<UUID, Double> flightSpent = new ConcurrentHashMap<>();

    private PlayerData playerData;
    private ChargeTask chargeTask;
    private ScheduledTask scheduledTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        lang = new Lang(this);

        if (!setupEconomy()) {
            getComponentLogger().error("找不到 Vault 經濟服務，AFly 停用。");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        Plugin resPlugin = getServer().getPluginManager().getPlugin("Residence");
        if (resPlugin == null) {
            getComponentLogger().error("找不到 Residence，AFly 停用。");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        residence = new ResidenceHook(this, resPlugin);
        if (residence.isBroken()) {
            getComponentLogger().warn("Residence API 反射初始化失敗，領地判斷可能無法運作。");
        } else {
            getComponentLogger().info("已成功連結 Residence API（解析途徑：{}）。", residence.getHookStrategy());
        }

        playerData = new PlayerData(this);
        playerData.load();

        reloadAll();

        AFlyCommand cmd = new AFlyCommand(this);
        getCommand("afly").setExecutor(cmd);
        getCommand("afly").setTabCompleter(cmd);

        getServer().getPluginManager().registerEvents(new FlightListener(this), this);

        updateService = new UpdateService(this);
        getServer().getPluginManager().registerEvents(new UpdateListener(this, updateService), this);
        updateService.handleStartupCheck();

        getComponentLogger().info("AFly 已啟用。");
    }

    @Override
    public void onDisable() {
        if (scheduledTask != null) {
            scheduledTask.cancel();
            scheduledTask = null;
        }
        for (UUID id : flyEnabled) {
            Player p = getServer().getPlayer(id);
            if (p != null && chargedModes.contains(p.getGameMode())) {
                p.setFlying(false);
                p.setAllowFlight(false);
            }
        }
        if (playerData != null) playerData.save();
        flyEnabled.clear();
        wasFlying.clear();
        lastZone.clear();
        flightStart.clear();
        flightSpent.clear();
        blockedFlight.clear();
        fallProtection.clearAll();
        intentionalFall.clear();
    }

    /** 重新讀取設定與語言檔，並重啟扣款排程。 */
    public void reloadAll() {
        reloadConfig();
        String language = getConfig().getString("language", "en");
        if (!Lang.isValidLanguageCode(language)) {
            getComponentLogger().warn("config.yml 中 language 格式無效：{}，已回退為 en。", language);
            language = "en";
        }
        applyLocalizedConfig(language);
        FileConfiguration c = getConfig();

        intervalTicks = Math.max(1L, c.getLong("interval-ticks", 20L));
        costWild = sanitizeCost("cost.wilderness", c.getDouble("cost.wilderness", 5.0), 5.0);
        costRes = sanitizeCost("cost.residence", c.getDouble("cost.residence", 1.0), 1.0);
        allowResidenceAdmin = c.getBoolean("cost.allow-residence-admin", true);
        notifyOwner = c.getBoolean("notify-owner", true);
        showBalance = c.getBoolean("actionbar-show-balance", true);

        allowedWorlds.clear();
        for (String w : c.getStringList("flight-allowed.worlds")) {
            allowedWorlds.add(w.toLowerCase(Locale.ROOT));
        }
        allowInsideResidence = c.getBoolean("flight-allowed.inside-residence", true);
        allowOutsideResidence = c.getBoolean("flight-allowed.outside-residence", true);
        verticalColumnCheck = c.getBoolean("vertical-column-check", false);
        keepFlyingAcrossRegions = c.getBoolean("keep-flying-across-regions", true);
        String rawFallMode = c.getString("double-tap-fall-mode", "KEEP_FLYING");
        DoubleTapFallMode parsedFallMode = DoubleTapFallMode.fromConfig(rawFallMode);
        if (parsedFallMode == null) {
            getComponentLogger().warn("config.yml 中未知的 double-tap-fall-mode：{}，已回退為 KEEP_FLYING。", rawFallMode);
            doubleTapFallMode = DoubleTapFallMode.KEEP_FLYING;
        } else {
            doubleTapFallMode = parsedFallMode;
        }

        chargedModes = EnumSet.noneOf(GameMode.class);
        for (String s : c.getStringList("charged-gamemodes")) {
            try {
                chargedModes.add(GameMode.valueOf(s.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                getComponentLogger().warn("config.yml 中未知的遊戲模式：{}", s);
            }
        }
        if (chargedModes.isEmpty()) {
            chargedModes.add(GameMode.SURVIVAL);
            chargedModes.add(GameMode.ADVENTURE);
        }

        lang.load(language);

        if (scheduledTask != null) {
            scheduledTask.cancel();
            scheduledTask = null;
        }
        chargeTask = new ChargeTask(this);
        scheduledTask = getServer().getGlobalRegionScheduler().runAtFixedRate(
                this,
                task -> chargeTask.run(),
                intervalTicks,
                intervalTicks
        );
    }

    /**
     * 讓 config.yml 的「註解」跟隨所選語言：
     * 預設為英文；當 language 改成有對應模板（config_&lt;lang&gt;.yml）的語言並 /afly reload 後，
     * 會以該語言模板重生 config.yml，但「保留使用者目前的所有設定值」。
     * 透過資料夾內的 .config-lang 標記檔避免每次 reload 都重寫。
     * 此外，當設定檔缺少新版鍵（如 vertical-column-check、updater 等）時，會自動觸發升級補齊。
     */
    private void applyLocalizedConfig(String language) {
        try {
            Path marker = getDataFolder().toPath().resolve(".config-lang");
            String current = Files.exists(marker)
                    ? Files.readString(marker, StandardCharsets.UTF_8).trim()
                    : null;

            String resource = language.equalsIgnoreCase("en") ? "config.yml" : "config_" + language + ".yml";
            YamlConfiguration template;
            try (InputStream in = getResource(resource)) {
                if (in == null) {
                    // 無對應語言模板：保留現有 config，僅記錄避免重複嘗試
                    Files.writeString(marker, language, StandardCharsets.UTF_8);
                    return;
                }
                try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    template = YamlConfiguration.loadConfiguration(reader);
                }
            }

            // 必須使用 contains(key, true) 忽略 JAR 預設值，才能真實偵測磁碟上的 config.yml 是否缺漏新版鍵
            boolean missingKeys = hasMissingKeys(getConfig(), template);
            if (language.equals(current) && !missingKeys) return;

            // 把使用者目前的設定值套到語言模板上（保留註解、換成該語言，新鍵保留模板預設值）
            copyUserValuesToTemplate(getConfig(), template);
            template.save(new File(getDataFolder(), "config.yml"));
            Files.writeString(marker, language, StandardCharsets.UTF_8);
            reloadConfig();
        } catch (Exception e) {
            getComponentLogger().warn("無法切換或升級 config.yml：{}", e.getMessage());
        }
    }

    /** 檢查目前磁碟設定是否缺少模板中的任一葉節點鍵（忽略 defaults）。 */
    static boolean hasMissingKeys(FileConfiguration current, FileConfiguration template) {
        for (String key : template.getKeys(true)) {
            if (!template.isConfigurationSection(key) && !current.contains(key, true)) {
                return true;
            }
        }
        return false;
    }

    /** 將使用者已設定於磁碟的葉節點值複製至語言模板，缺漏鍵則保留模板預設值與註解。 */
    static void copyUserValuesToTemplate(FileConfiguration current, FileConfiguration template) {
        for (String key : current.getKeys(true)) {
            if (!current.isConfigurationSection(key) && current.isSet(key)) {
                template.set(key, current.get(key));
            }
        }
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) return false;
        RegisteredServiceProvider<Economy> rsp =
                getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        economy = rsp.getProvider();
        return economy != null;
    }

    private double sanitizeCost(String key, double value, double fallback) {
        if (!Double.isFinite(value) || value < 0.0) {
            getComponentLogger().warn("config.yml 中 {} 數值無效 ({})，已回退為 {}", key, value, fallback);
            return fallback;
        }
        return value;
    }

    /** 金額格式化：整數不顯示小數，否則保留兩位。 */
    public String fmt(double d) {
        if (!Double.isFinite(d)) {
            return "0";
        }
        if (d == Math.floor(d)) {
            return String.valueOf((long) d);
        }
        return String.format(Locale.US, "%.2f", d);
    }

    // ---- 飛行明細 / 工作階段 ----

    /** 記錄一次飛行的開始（起飛時呼叫）。 */
    public void startSession(UUID id) {
        flightStart.put(id, System.currentTimeMillis());
        flightSpent.put(id, 0.0);
    }

    /** 累加本次飛行花費。 */
    public void addSpent(UUID id, double amount) {
        flightSpent.merge(id, amount, Double::sum);
    }

    /** 清除一次飛行的暫存狀態（不顯示明細）。 */
    public void clearSession(UUID id) {
        flightStart.remove(id);
        flightSpent.remove(id);
        activeFlying.remove(id);
        wasFlying.remove(id);
        lastZone.remove(id);
        clearNonFlightFall(id);
    }

    /** 結束飛行：若玩家有開啟明細，顯示「飛了多久 + 共花多少」，然後清除狀態。 */
    public void endFlight(Player p) {
        UUID id = p.getUniqueId();
        Long start = flightStart.get(id);
        Double spent = flightSpent.get(id);
        clearSession(id);
        if (start == null) return; // 沒有實際飛行工作階段
        if (!playerData.showSummary(id)) return;

        long seconds = Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
        Map<String, String> ph = new HashMap<>();
        ph.put("duration", formatDuration(seconds));
        ph.put("spent", fmt(spent == null ? 0.0 : spent));
        p.sendMessage(lang.component("summary-line", ph));
        p.sendMessage(lang.component("summary-hint"));
    }

    private String formatDuration(long seconds) {
        long m = seconds / 60L;
        long s = seconds % 60L;
        String minUnit = lang.raw("dur-min");
        String secUnit = lang.raw("dur-sec");
        return (m > 0 ? m + minUnit : "") + s + secUnit;
    }

    /** 遊戲內語言切換：寫入 config 的 language，重生本地化 config.yml 並重載。 */
    public void setLanguage(String language) {
        if (!Lang.isValidLanguageCode(language)) {
            getComponentLogger().warn("已拒絕無效的語言代碼：{}", language);
            return;
        }
        getConfig().set("language", language);
        saveConfig();
        reloadAll();
    }

    // ---- 允許飛行的地點 ----

    public boolean keepFlyingAcrossRegions() {
        return keepFlyingAcrossRegions;
    }

    public Set<UUID> blockedFlight() {
        return blockedFlight;
    }

    // ---- 摔落傷害保護 ----

    /** 標記：此玩家接下來的墜落屬「系統造成」，給予一次性免傷。 */
    public void protectNextFall(UUID id) {
        fallProtection.protectNextFall(id);
    }

    /** 清除玩家的系統摔落保護標記。 */
    public void clearFallProtection(UUID id) {
        fallProtection.clearFallProtection(id);
    }

    /** 消耗一次摔落保護（仍在時效內回傳 true）。 */
    public boolean consumeFallProtection(UUID id) {
        return fallProtection.consumeFallProtection(id);
    }

    /** 玩家是否仍處於系統摔落保護時效內。 */
    public boolean isFallProtected(UUID id) {
        return fallProtection.isFallProtected(id);
    }

    /** 記錄玩家已實際進入飛行狀態（用於區分跨界被拉下與單純起跳）。 */
    public void markActiveFlying(UUID id) {
        activeFlying.add(id);
    }

    /** 玩家是否處於實際飛行狀態。 */
    public boolean isActiveFlying(UUID id) {
        return activeFlying.contains(id);
    }

    /** 清除玩家的實際飛行狀態。 */
    public void clearActiveFlying(UUID id) {
        activeFlying.remove(id);
    }

    /** 記錄玩家在半空中自行雙擊關閉飛行，進入自願墜落狀態。 */
    public void markIntentionalFall(UUID id) {
        intentionalFall.add(id);
    }

    /** 玩家是否正處於半空自行雙擊關閉飛行後的自願墜落狀態。 */
    public boolean isIntentionalFall(UUID id) {
        return intentionalFall.contains(id);
    }

    /** 清除玩家的自願墜落狀態（重新起飛、落地、離線或關閉飛行時呼叫）。 */
    public void clearIntentionalFall(UUID id) {
        intentionalFall.remove(id);
    }

    /** 在 ALLOW_FALL_DAMAGE 模式下自願墜落，或未起飛卻高處墜落期間，須暫時收回 allowFlight 才會觸發原版摔落傷害。 */
    public boolean shouldSuspendAllowFlight(UUID id) {
        return unprotectedFall.contains(id)
                || (intentionalFall.contains(id) && doubleTapFallMode == DoubleTapFallMode.ALLOW_FALL_DAMAGE);
    }

    /**
     * 追蹤玩家未起飛狀態下的自由落體高度；墜落超過 2.5 格時暫時收回 allowFlight，
     * 讓原版正常結算摔落傷害，避免開啟 /afly 卻未起飛時獲得免費免傷。
     */
    public void trackNonFlightFall(Player p, double fromY, double toY) {
        UUID id = p.getUniqueId();
        double peak = Math.max(nonFlightPeakY.getOrDefault(id, fromY), Math.max(fromY, toY));
        nonFlightPeakY.put(id, peak);
        double drop = peak - toY;
        if (drop >= 2.5) {
            unprotectedFall.add(id);
            if (p.getFallDistance() < (float) drop) {
                p.setFallDistance((float) drop);
            }
            if (p.getAllowFlight()) {
                p.setAllowFlight(false);
            }
        }
    }

    /** 消耗未起飛高處墜落標記（落地受傷時呼叫）。 */
    public boolean consumeUnprotectedFall(UUID id) {
        nonFlightPeakY.remove(id);
        return unprotectedFall.remove(id);
    }

    /** 清除未起飛高處墜落的追蹤狀態。 */
    public void clearNonFlightFall(UUID id) {
        nonFlightPeakY.remove(id);
        unprotectedFall.remove(id);
    }

    /** 玩家是否已結束墜落狀態（落地、入水/岩漿、攀爬、騎乘或滑翔）。 */
    public boolean isFallEnded(Player player) {
        return isPlayerOnGround(player) || player.isInsideVehicle() || player.isGliding();
    }

    public DoubleTapFallMode doubleTapFallMode() {
        return doubleTapFallMode;
    }

    public boolean worldAllowed(String worldName) {
        return allowedWorlds.isEmpty() || allowedWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }

    public boolean zoneAllowed(boolean insideResidence) {
        return insideResidence ? allowInsideResidence : allowOutsideResidence;
    }

    /** 該玩家當前位置是否允許付費飛行（世界 + 領地內/外）。 */
    public boolean flightAllowedAt(Player p) {
        if (!worldAllowed(p.getWorld().getName())) return false;
        boolean inRes = residence.getResidence(p.getLocation(), verticalColumnCheck) != null;
        return zoneAllowed(inRes);
    }

    /** 計算玩家當前位置的單次飛行費率（自己領地或具共同管理權限且已開啟優惠時算 costRes，其餘算 costWild）。 */
    public double currentFlightCost(Player p) {
        Object res = residence.getResidence(p.getLocation(), verticalColumnCheck);
        if (res != null) {
            if (residence.isOwner(res, p)
                    || (allowResidenceAdmin && residence.hasAdminPermission(res, p))) {
                return Math.max(0.0, costRes);
            }
        }
        return Math.max(0.0, costWild);
    }

    /** 玩家是否具備足夠餘額支付當前位置的至少一個計費週期（或免付費）。 */
    public boolean hasSufficientBalance(Player p) {
        if (p.hasPermission(BYPASS_PERM) || !chargedModes.contains(p.getGameMode())) {
            return true;
        }
        double cost = currentFlightCost(p);
        if (cost <= 0.0) return true;
        return economy != null && economy.getBalance(p) >= cost;
    }

    /**
     * 伺服器端實體碰撞判定：判斷玩家是否處於地面（或液體/攀爬物上）。
     * 摒棄 MC 26.1+ 已廢棄的客戶端回報方法 Player#isOnGround()。
     */
    public boolean isPlayerOnGround(Player player) {
        if (player.isInWater() || player.isInLava() || player.isClimbing()) {
            return true;
        }
        BoundingBox box = player.getBoundingBox();
        World world = player.getWorld();
        double minY = box.getMinY();
        int minX = (int) Math.floor(box.getMinX());
        int maxX = (int) Math.floor(box.getMaxX());
        int minZ = (int) Math.floor(box.getMinZ());
        int maxZ = (int) Math.floor(box.getMaxZ());
        int checkY = (int) Math.floor(minY - 0.1);

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Block b = world.getBlockAt(x, checkY, z);
                if (!b.isPassable()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 可用語言清單：內建 en/zh_TW + 玩家自行新增於 lang/ 的 *.yml。 */
    public List<String> availableLanguages() {
        Set<String> set = new TreeSet<>();
        set.add("en");
        set.add("zh_TW");
        File langDir = new File(getDataFolder(), "lang");
        File[] files = langDir.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files != null) {
            for (File f : files) {
                String n = f.getName();
                set.add(n.substring(0, n.length() - 4));
            }
        }
        return new ArrayList<>(set);
    }

    // ---- getters ----
    public Economy economy() { return economy; }
    public ResidenceHook residence() { return residence; }
    public Lang lang() { return lang; }
    public PlayerData playerData() { return playerData; }
    public double costWild() { return costWild; }
    public double costRes() { return costRes; }
    public boolean allowResidenceAdmin() { return allowResidenceAdmin; }
    public boolean notifyOwner() { return notifyOwner; }
    public boolean showBalance() { return showBalance; }
    public boolean verticalColumnCheck() { return verticalColumnCheck; }
    public Set<GameMode> chargedModes() { return chargedModes; }
    public Set<UUID> flyEnabled() { return flyEnabled; }
    public Set<UUID> wasFlying() { return wasFlying; }
    public Map<UUID, String> lastZone() { return lastZone; }
    public File getPluginFile() { return getFile(); }
    public UpdateService updateService() { return updateService; }
}
