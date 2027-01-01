package io.github.avery11111102.afly;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResidenceAdminPermissionTest {

    @Test
    @DisplayName("ResidenceHook.hasAdminPermission 支援 playerHas(Player, String, boolean) 反射判定")
    void detectsAdminViaPlayerStringSignature() {
        ResidenceHook hook = new ResidenceHook();
        UUID adminId = UUID.randomUUID();
        UUID guestId = UUID.randomUUID();
        Player admin = fakePlayer(adminId, "CoAdmin");
        Player guest = fakePlayer(guestId, "Guest");

        Object claimed = new FakeResidenceWithPlayerPerms(Set.of(adminId));

        assertTrue(hook.hasAdminPermission(claimed, admin));
        assertFalse(hook.hasAdminPermission(claimed, guest));
    }

    @Test
    @DisplayName("ResidenceHook.hasAdminPermission 支援 playerHas(UUID, String, boolean) 反射判定")
    void detectsAdminViaUuidStringSignature() {
        ResidenceHook hook = new ResidenceHook();
        UUID adminId = UUID.randomUUID();
        Player admin = fakePlayer(adminId, "CoAdmin");
        Player guest = fakePlayer(UUID.randomUUID(), "Guest");

        Object claimed = new FakeResidenceWithUuidPerms(Set.of(adminId));

        assertTrue(hook.hasAdminPermission(claimed, admin));
        assertFalse(hook.hasAdminPermission(claimed, guest));
    }

    @Test
    @DisplayName("ResidenceHook.hasAdminPermission 支援傳統 playerHas(String, String, boolean) 反射判定")
    void detectsAdminViaNameStringSignature() {
        ResidenceHook hook = new ResidenceHook();
        Player admin = fakePlayer(UUID.randomUUID(), "CoAdmin");
        Player guest = fakePlayer(UUID.randomUUID(), "Guest");

        Object claimed = new FakeResidenceWithNamePerms(Set.of("CoAdmin"));

        assertTrue(hook.hasAdminPermission(claimed, admin));
        assertFalse(hook.hasAdminPermission(claimed, guest));
    }

    @Test
    @DisplayName("ResidenceHook.isOwner 優先比對 UUID，舊版退回名稱比對")
    void detectsOwnerByUuidOrName() {
        ResidenceHook hook = new ResidenceHook();
        UUID ownerId = UUID.randomUUID();
        Player owner = fakePlayer(ownerId, "OwnerRenamed");
        Player other = fakePlayer(UUID.randomUUID(), "Other");

        assertTrue(hook.isOwner(new FakeResidenceUuidOwner(ownerId, "OldName"), owner));
        assertFalse(hook.isOwner(new FakeResidenceUuidOwner(ownerId, "OldName"), other));

        Player legacyOwner = fakePlayer(UUID.randomUUID(), "LegacyOwner");
        assertTrue(hook.isOwner(new FakeResidenceNameOwner("legacyowner"), legacyOwner));
        assertFalse(hook.isOwner(new FakeResidenceNameOwner("legacyowner"), other));
    }

    @Test
    @DisplayName("設定檔自動升級：偵測缺少 cost.allow-residence-admin 並補齊預設值同時保留既有設定")
    void configAutoUpgradeAddsMissingKeyAndPreservesUserValues() {
        String oldDiskYaml = """
                language: zh_TW
                cost:
                  wilderness: 8.0
                  residence: 2.0
                """;
        String newTemplateYaml = """
                language: zh_TW
                cost:
                  wilderness: 5.0
                  residence: 1.0
                  allow-residence-admin: true
                """;

        YamlConfiguration current = YamlConfiguration.loadConfiguration(new StringReader(oldDiskYaml));
        YamlConfiguration template = YamlConfiguration.loadConfiguration(new StringReader(newTemplateYaml));
        // 模擬 Bukkit getConfig() 帶有 JAR defaults 的情境
        current.setDefaults(YamlConfiguration.loadConfiguration(new StringReader(newTemplateYaml)));

        assertTrue(AFly.hasMissingKeys(current, template), "即使有 defaults，也應偵測到磁碟設定缺少新版鍵");

        AFly.copyUserValuesToTemplate(current, template);

        assertEquals(8.0, template.getDouble("cost.wilderness"));
        assertEquals(2.0, template.getDouble("cost.residence"));
        assertTrue(template.getBoolean("cost.allow-residence-admin"), "新鍵應套用模板預設值 true");
        assertFalse(AFly.hasMissingKeys(template, YamlConfiguration.loadConfiguration(new StringReader(newTemplateYaml))));
    }

    private static Player fakePlayer(UUID id, String name) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("getUniqueId".equals(method.getName())) return id;
                    if ("getName".equals(method.getName())) return name;
                    if ("equals".equals(method.getName())) return proxy == args[0];
                    if ("hashCode".equals(method.getName())) return id.hashCode();
                    if ("toString".equals(method.getName())) return "FakePlayer(" + name + ")";
                    return null;
                }
        );
    }

    public static final class FakeResidenceWithPlayerPerms {
        private final PlayerPerms perms;
        FakeResidenceWithPlayerPerms(Set<UUID> admins) { this.perms = new PlayerPerms(admins); }
        public PlayerPerms getPermissions() { return perms; }
    }

    public static final class PlayerPerms {
        private final Set<UUID> admins;
        PlayerPerms(Set<UUID> admins) { this.admins = admins; }
        public boolean playerHas(Player player, String flag, boolean def) {
            return "admin".equalsIgnoreCase(flag) && !def && admins.contains(player.getUniqueId());
        }
    }

    public static final class FakeResidenceWithUuidPerms {
        private final UuidPerms perms;
        FakeResidenceWithUuidPerms(Set<UUID> admins) { this.perms = new UuidPerms(admins); }
        public UuidPerms getPermissions() { return perms; }
    }

    public static final class UuidPerms {
        private final Set<UUID> admins;
        UuidPerms(Set<UUID> admins) { this.admins = admins; }
        public boolean playerHas(UUID uuid, String flag, boolean def) {
            return "admin".equalsIgnoreCase(flag) && !def && admins.contains(uuid);
        }
    }

    public static final class FakeResidenceWithNamePerms {
        private final NamePerms perms;
        FakeResidenceWithNamePerms(Set<String> admins) { this.perms = new NamePerms(admins); }
        public NamePerms getPermissions() { return perms; }
    }

    public static final class NamePerms {
        private final Set<String> admins;
        NamePerms(Set<String> admins) { this.admins = admins; }
        public boolean playerHas(String playerName, String flag, boolean def) {
            return "admin".equalsIgnoreCase(flag) && !def && admins.contains(playerName);
        }
    }

    public static final class FakeResidenceUuidOwner {
        private final UUID ownerUuid;
        private final String ownerName;
        FakeResidenceUuidOwner(UUID ownerUuid, String ownerName) {
            this.ownerUuid = ownerUuid;
            this.ownerName = ownerName;
        }
        public UUID getOwnerUUID() { return ownerUuid; }
        public String getOwner() { return ownerName; }
    }

    public static final class FakeResidenceNameOwner {
        private final String ownerName;
        FakeResidenceNameOwner(String ownerName) { this.ownerName = ownerName; }
        public String getOwner() { return ownerName; }
    }
}
