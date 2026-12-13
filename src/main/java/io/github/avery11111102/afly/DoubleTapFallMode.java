package io.github.avery11111102.afly;

import java.util.Locale;

/**
 * 玩家開啟飛行後，在半空中雙擊空白鍵關閉飛行的行為模式。
 */
public enum DoubleTapFallMode {

    /** 繼續飄著：不允許在半空中透過雙擊關閉飛行而墜落，維持飛行狀態。 */
    KEEP_FLYING,

    /** 允許掉落（傷害照舊）：允許雙擊關閉飛行並往下掉，落地時照常計算原版摔落傷害。 */
    ALLOW_FALL_DAMAGE,

    /** 允許掉落（無傷）：允許雙擊關閉飛行並往下掉，且免除本次墜落的摔落傷害。 */
    ALLOW_NO_DAMAGE;

    /**
     * 從設定檔字串解析模式，空值或 null 會回傳 {@link #KEEP_FLYING}，未知的非空字串會回傳 {@code null}。
     */
    public static DoubleTapFallMode fromConfig(String value) {
        if (value == null || value.isBlank()) {
            return KEEP_FLYING;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "ALLOW_FALL_DAMAGE", "FALL_DAMAGE", "DAMAGE" -> ALLOW_FALL_DAMAGE;
            case "ALLOW_NO_DAMAGE", "NO_DAMAGE", "SAFE" -> ALLOW_NO_DAMAGE;
            case "KEEP_FLYING", "HOVER", "KEEP" -> KEEP_FLYING;
            default -> null;
        };
    }
}
