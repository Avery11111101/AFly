package io.github.avery11111102.afly;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 管理系統造成墜落時的一次性摔落保護（6 秒 TTL）。
 */
final class FallProtectionState {

    static final long FALL_PROTECT_MS = 6000L;

    private final Map<UUID, Long> fallProtectUntil = new ConcurrentHashMap<>();
    private final LongSupplier clock;

    FallProtectionState() {
        this(System::currentTimeMillis);
    }

    FallProtectionState(LongSupplier clock) {
        this.clock = clock;
    }

    /** 標記：此玩家接下來的墜落屬「系統造成」，給予一次性免傷。 */
    void protectNextFall(UUID id) {
        fallProtectUntil.put(id, clock.getAsLong() + FALL_PROTECT_MS);
    }

    /** 清除玩家的系統摔落保護標記。 */
    void clearFallProtection(UUID id) {
        fallProtectUntil.remove(id);
    }

    /** 消耗一次摔落保護（仍在時效內回傳 true）。 */
    boolean consumeFallProtection(UUID id) {
        Long until = fallProtectUntil.remove(id);
        return until != null && until >= clock.getAsLong();
    }

    /** 玩家是否仍處於系統摔落保護時效內。 */
    boolean isFallProtected(UUID id) {
        Long until = fallProtectUntil.get(id);
        return until != null && until >= clock.getAsLong();
    }

    /** 清除所有玩家的摔落保護狀態。 */
    void clearAll() {
        fallProtectUntil.clear();
    }
}
