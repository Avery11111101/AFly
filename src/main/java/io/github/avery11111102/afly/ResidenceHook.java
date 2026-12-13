package io.github.avery11111102.afly;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 以反射呼叫 Residence 外掛的 API，避免在編譯期硬依賴特定 Residence 版本。
 * 兼容 Residence 4.x / 5.x 以及現代 Residence 6.x（例如 6.0.3.3）。
 * 對應方法：
 *   策略 1 (Residence 6.x): ResidenceApi.getResidenceManager() (靜態)
 *   策略 2 (Residence 6.x): Residence.getAPI().getResidenceManager()
 *   策略 3 (傳統靜態):       Residence.getResidenceManager() (靜態)
 *   策略 4 (傳統實例):       Residence(實例).getResidenceManager()
 *
 * 管理器方法：
 *   ResidenceManager.getByLoc(Location)     -> ClaimedResidence(可能為 null)
 * 領地方法：
 *   ClaimedResidence.getName()              -> String 領地名稱
 *   ClaimedResidence.getOwner()             -> String 擁有者名稱（向後相容）
 *   ClaimedResidence.getOwnerUUID()         -> UUID（新版 Residence）
 */
public class ResidenceHook {

    private final Plugin residence;
    private final AFly plugin;

    private Method getManagerMethod;
    private Object managerTarget; // 若為實例方法則為 residence 或 api 物件，靜態則為 null
    private boolean managerIsStatic;

    private Method getByLoc;
    private volatile boolean loggedQueryError = false;
    private Method getName;
    private Method getOwner;
    private Method getOwnerUUID;
    private boolean ownerUUIDResolved;
    private boolean broken;
    private String hookStrategy = "none";

    public ResidenceHook(AFly plugin, Plugin residence) {
        this.plugin = plugin;
        this.residence = residence;
        initHook();
    }

    private void initHook() {
        if (residence == null) {
            this.broken = true;
            return;
        }

        ClassLoader cl = residence.getClass().getClassLoader();

        // 策略 1: Residence 6.x / 5.x 官方靜態 API 類別
        // com.bekvon.bukkit.residence.api.ResidenceApi.getResidenceManager()
        try {
            Class<?> apiClass = Class.forName("com.bekvon.bukkit.residence.api.ResidenceApi", true, cl);
            Method m = apiClass.getMethod("getResidenceManager");
            this.getManagerMethod = m;
            this.managerTarget = null;
            this.managerIsStatic = true;
            this.hookStrategy = "ResidenceApi.getResidenceManager() [Static]";
            return;
        } catch (Throwable ignored) {
        }

        // 策略 2: Residence.getAPI().getResidenceManager()
        try {
            Method getApiMethod = residence.getClass().getMethod("getAPI");
            Object apiObj = getApiMethod.invoke(residence);
            if (apiObj != null) {
                Method m = apiObj.getClass().getMethod("getResidenceManager");
                this.getManagerMethod = m;
                this.managerTarget = apiObj;
                this.managerIsStatic = false;
                this.hookStrategy = "Residence#getAPI()#getResidenceManager() [Instance]";
                return;
            }
        } catch (Throwable ignored) {
        }

        // 策略 3: Residence.getResidenceManager() (靜態或實例)
        try {
            Method m = residence.getClass().getMethod("getResidenceManager");
            boolean isStatic = java.lang.reflect.Modifier.isStatic(m.getModifiers());
            this.getManagerMethod = m;
            this.managerTarget = isStatic ? null : residence;
            this.managerIsStatic = isStatic;
            this.hookStrategy = "Residence#getResidenceManager() [" + (isStatic ? "Static" : "Instance") + "]";
            return;
        } catch (Throwable ignored) {
        }

        // 策略 4: 從主類 com.bekvon.bukkit.residence.Residence 靜態尋找
        try {
            Class<?> resMainClass = Class.forName("com.bekvon.bukkit.residence.Residence", true, cl);
            Method m = resMainClass.getMethod("getResidenceManager");
            boolean isStatic = java.lang.reflect.Modifier.isStatic(m.getModifiers());
            this.getManagerMethod = m;
            this.managerTarget = isStatic ? null : residence;
            this.managerIsStatic = isStatic;
            this.hookStrategy = "Residence(Class)#getResidenceManager() [" + (isStatic ? "Static" : "Instance") + "]";
            return;
        } catch (Throwable t) {
            this.broken = true;
            plugin.getComponentLogger().error("ResidenceHook 初始化失敗，無法解析 ResidenceManager 方法：", t);
        }
    }

    public boolean isBroken() {
        return broken || residence == null;
    }

    public String getHookStrategy() {
        return hookStrategy;
    }

    /** 取得 ResidenceManager 實例 */
    private Object getManagerInstance() {
        if (isBroken() || getManagerMethod == null) return null;
        try {
            return managerIsStatic ? getManagerMethod.invoke(null) : getManagerMethod.invoke(managerTarget);
        } catch (Throwable t) {
            if (!loggedQueryError) {
                loggedQueryError = true;
                plugin.getComponentLogger().warn("取得 ResidenceManager 實例失敗: {}", t.getMessage());
            }
            return null;
        }
    }

    /** 對單一座標進行原始 Residence API 3D 查詢。 */
    public Object queryByLoc(Location loc) {
        if (isBroken() || loc == null) return null;
        try {
            Object manager = getManagerInstance();
            if (manager == null) return null;
            if (getByLoc == null || !getByLoc.getDeclaringClass().isAssignableFrom(manager.getClass())) {
                getByLoc = manager.getClass().getMethod("getByLoc", Location.class);
            }
            return getByLoc.invoke(manager, loc);
        } catch (Throwable t) {
            if (!loggedQueryError) {
                loggedQueryError = true;
                plugin.getComponentLogger().warn("查詢 Residence 領地座標失敗: {}", t.getMessage());
            }
            return null;
        }
    }

    /**
     * 回傳該座標所在的領地物件，荒野或不可用時回傳 null。
     *
     * @param loc 玩家當前所在位置
     * @param allowVerticalColumn 若為 true，當玩家實時高空座標查無領地時，向下探測垂直投影柱（解決未輸入 /res select vert 的高空誤判）
     */
    public Object getResidence(Location loc, boolean allowVerticalColumn) {
        if (isBroken() || loc == null) return null;

        // 1. 原始精準 3D 座標查詢
        Object res = queryByLoc(loc);
        if (res != null || !allowVerticalColumn || loc.getWorld() == null) {
            return res;
        }

        // 2. 垂直投影探測：若啟用垂直柱且玩家所在高度查無領地
        World world = loc.getWorld();
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        int playerY = loc.getBlockY();

        // (A) 優先以該 X/Z 投影位置之地表最高固體方塊高度進行判定
        int highestY = world.getHighestBlockYAt(x, z);
        if (playerY >= highestY) {
            Location groundLoc = new Location(world, loc.getX(), highestY, loc.getZ());
            res = queryByLoc(groundLoc);
            if (res != null) return res;
        }

        // (B) 階梯式向下步進探測（因可能領地包覆在半空建築或地下室）
        int minY = Math.max(world.getMinHeight(), highestY - 30);
        for (int y = playerY - 2; y >= minY; y -= 4) {
            Location stepLoc = new Location(world, loc.getX(), y, loc.getZ());
            res = queryByLoc(stepLoc);
            if (res != null) return res;
        }

        return null;
    }

    /** 向後相容預設查詢（不啟用垂直投影柱）。 */
    public Object getResidence(Location loc) {
        return getResidence(loc, false);
    }

    public String nameOf(Object claimed) {
        if (claimed == null) return null;
        try {
            if (getName == null) getName = claimed.getClass().getMethod("getName");
            Object r = getName.invoke(claimed);
            return r == null ? null : r.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    public String ownerOf(Object claimed) {
        if (claimed == null) return null;
        try {
            if (getOwner == null) getOwner = claimed.getClass().getMethod("getOwner");
            Object r = getOwner.invoke(claimed);
            return r == null ? null : r.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 新版 Residence 可取得擁有者 UUID；舊版回 null（呼叫端會 fallback 用名稱）。 */
    public UUID ownerUUIDOf(Object claimed) {
        if (claimed == null) return null;
        try {
            if (!ownerUUIDResolved) {
                ownerUUIDResolved = true;
                try {
                    getOwnerUUID = claimed.getClass().getMethod("getOwnerUUID");
                } catch (NoSuchMethodException ignore) {
                    getOwnerUUID = null;
                }
            }
            if (getOwnerUUID == null) return null;
            Object r = getOwnerUUID.invoke(claimed);
            if (r instanceof UUID u) return u;
            if (r != null) return UUID.fromString(r.toString());
            return null;
        } catch (Throwable t) {
            return null;
        }
    }
}
