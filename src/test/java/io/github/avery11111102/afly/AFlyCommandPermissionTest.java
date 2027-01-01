package io.github.avery11111102.afly;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AFlyCommandPermissionTest {

    @Test
    @DisplayName("afly.use 未設定時預設放行，避免 LuckPerms 或熱重載鎖死一般玩家")
    void allowsUnsetUsePermission() {
        AFlyCommand cmd = new AFlyCommand(null);
        CommandSender player = fakeSender(Map.of());
        assertTrue(cmd.canUse(player));
    }

    @Test
    @DisplayName("afly.use 明確設為 true 時放行")
    void allowsExplicitTrueUsePermission() {
        AFlyCommand cmd = new AFlyCommand(null);
        CommandSender player = fakeSender(Map.of(AFly.USE_PERM, true));
        assertTrue(cmd.canUse(player));
    }

    @Test
    @DisplayName("afly.use 明確設為 false（否定權限）時拒絕")
    void deniesExplicitFalseUsePermission() {
        AFlyCommand cmd = new AFlyCommand(null);
        CommandSender player = fakeSender(Map.of(AFly.USE_PERM, false));
        assertFalse(cmd.canUse(player));
    }

    @Test
    @DisplayName("具 afly.admin 權限時即使 afly.use 為 false 也放行")
    void allowsAdminEvenWhenUseDenied() {
        AFlyCommand cmd = new AFlyCommand(null);
        CommandSender admin = fakeSender(Map.of(AFly.USE_PERM, false, AFly.ADMIN_PERM, true));
        assertTrue(cmd.canUse(admin));
    }

    private static CommandSender fakeSender(Map<String, Boolean> perms) {
        return (CommandSender) Proxy.newProxyInstance(
                CommandSender.class.getClassLoader(),
                new Class<?>[]{CommandSender.class},
                (proxy, method, args) -> {
                    if ("isPermissionSet".equals(method.getName())) {
                        return perms.containsKey((String) args[0]);
                    }
                    if ("hasPermission".equals(method.getName())) {
                        return Boolean.TRUE.equals(perms.get((String) args[0]));
                    }
                    return null;
                }
        );
    }
}
