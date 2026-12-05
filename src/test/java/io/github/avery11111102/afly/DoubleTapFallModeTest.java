package io.github.avery11111102.afly;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DoubleTapFallModeTest {

    @Test
    void parsesValidModesAndAliases() {
        assertEquals(DoubleTapFallMode.KEEP_FLYING, DoubleTapFallMode.fromConfig("KEEP_FLYING"));
        assertEquals(DoubleTapFallMode.KEEP_FLYING, DoubleTapFallMode.fromConfig("hover"));
        assertEquals(DoubleTapFallMode.KEEP_FLYING, DoubleTapFallMode.fromConfig(""));
        assertEquals(DoubleTapFallMode.KEEP_FLYING, DoubleTapFallMode.fromConfig(null));

        assertEquals(DoubleTapFallMode.ALLOW_FALL_DAMAGE, DoubleTapFallMode.fromConfig("ALLOW_FALL_DAMAGE"));
        assertEquals(DoubleTapFallMode.ALLOW_FALL_DAMAGE, DoubleTapFallMode.fromConfig("fall_damage"));
        assertEquals(DoubleTapFallMode.ALLOW_FALL_DAMAGE, DoubleTapFallMode.fromConfig("damage"));

        assertEquals(DoubleTapFallMode.ALLOW_NO_DAMAGE, DoubleTapFallMode.fromConfig("ALLOW_NO_DAMAGE"));
        assertEquals(DoubleTapFallMode.ALLOW_NO_DAMAGE, DoubleTapFallMode.fromConfig("no_damage"));
        assertEquals(DoubleTapFallMode.ALLOW_NO_DAMAGE, DoubleTapFallMode.fromConfig("safe"));
    }

    @Test
    void returnsNullForUnknownMode() {
        assertNull(DoubleTapFallMode.fromConfig("invalid_mode"));
    }
}
