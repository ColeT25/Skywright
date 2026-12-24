package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MothTest {
    @Test fun aFlapSetsTheClimbWhateverTheMothWasDoing() {
        checkProperty(seed = 73, cases = 50, generate = { it.nextInt(0, 151) / 100f }) { falling ->
            val moth = Moth().apply { advance(falling) }

            moth.flap()

            assertEquals(GameCore.FLAP_SPEED, moth.vy)
        }
    }

    @Test fun aHoldBecomesAGlideOnceItLastsLongEnoughAndCancellingEndsIt() {
        val moth = Moth()

        moth.beginHold()
        assertTrue(moth.pressed)
        assertFalse(moth.gliding)

        moth.advance(GameCore.HOLD_SECONDS / 2f)
        assertEquals(GameCore.HOLD_SECONDS / 2f, moth.pressTime)
        assertFalse(moth.gliding)

        moth.advance(GameCore.HOLD_SECONDS)
        assertTrue(moth.gliding)

        moth.cancelHold()
        assertFalse(moth.pressed)
        assertFalse(moth.gliding)
        assertEquals(0f, moth.pressTime)
    }

    @Test fun aNewHoldStartsCountingAgain() {
        val moth = Moth()
        moth.beginHold()
        moth.advance(GameCore.HOLD_SECONDS)
        assertTrue(moth.gliding)

        moth.beginHold()

        assertFalse(moth.gliding)
        assertEquals(0f, moth.pressTime)
    }

    @Test fun advancingMatchesThePureMotionAndRunsTheRecharge() {
        checkProperty(
            seed = 79,
            cases = 100,
            generate = { it.nextInt(1, 121) / 100f },
        ) { dt ->
            val moth = Moth().apply { startRecharge() }
            moth.beginHold()
            moth.flap()
            val expected = advanceMothMotion(pressed = true, pressTime = 0f, gliding = false, glideBoost = 0f, vy = moth.vy, dt = dt)

            moth.advance(dt)

            assertEquals(expected, MothMotion(moth.pressTime, moth.gliding, moth.glideBoost, moth.vy))
            assertEquals(maxOf(0f, GameCore.SHOT_COOLDOWN - dt), moth.shotCooldown, "The recharge stops at zero")
        }
    }
}
