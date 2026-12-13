package io.github.avery11111102.afly;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;

/**
 * 供 {@link FlightListener} 存取核心飛行狀態的內部介面，便於單元測試隔離 Bukkit 伺服器環境。
 */
interface FlightContext {

    Set<UUID> flyEnabled();

    Set<GameMode> chargedModes();

    boolean flightAllowedAt(Player p);

    void clearIntentionalFall(UUID id);

    void clearActiveFlying(UUID id);

    void clearNonFlightFall(UUID id);

    void protectNextFall(UUID id);

    Set<UUID> blockedFlight();

    Lang lang();

    boolean isFallEnded(Player p);

    void clearFallProtection(UUID id);

    boolean shouldSuspendAllowFlight(UUID id);

    void markActiveFlying(UUID id);

    boolean isPlayerOnGround(Player p);

    boolean keepFlyingAcrossRegions();

    boolean isActiveFlying(UUID id);

    boolean isIntentionalFall(UUID id);

    void markIntentionalFall(UUID id);

    boolean isFallProtected(UUID id);

    void trackNonFlightFall(Player p, double fromY, double toY);

    void clearSession(UUID id);

    void endFlight(Player p);

    boolean hasSufficientBalance(Player p);

    DoubleTapFallMode doubleTapFallMode();

    boolean consumeFallProtection(UUID id);

    boolean consumeUnprotectedFall(UUID id);
}
