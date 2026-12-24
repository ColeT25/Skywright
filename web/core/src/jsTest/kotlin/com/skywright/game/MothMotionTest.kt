package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MothMotionTest {
    @Test fun reachingTheHoldThresholdChangesGravityAndBoostOnThatStep() {
        val threshold = GLIDE_HOLD_SECONDS
        val before = advanceMothMotion(true, 0f, false, 0f, -280f, threshold - 0.01f)
        val at = advanceMothMotion(true, 0f, false, 0f, -280f, threshold)
        val falling = advanceMothMotion(true, 0f, false, 0f, 80f, threshold)

        assertFalse(before.gliding)
        assertEquals(threshold - 0.01f, before.pressTime)
        assertEquals(-280f + Moth.GRAVITY * (threshold - 0.01f), before.vy)
        assertEquals(0f, before.glideBoost)
        assertTrue(at.gliding)
        assertEquals(threshold, at.pressTime)
        assertEquals(-105f + Moth.GLIDE_GRAVITY * threshold, at.vy)
        assertEquals(Moth.GLIDE_BOOST_ACCEL * threshold, at.glideBoost)
        assertEquals(80f + Moth.GLIDE_GRAVITY * threshold, falling.vy)
    }

    @Test fun anOngoingGlideKeepsItsHoldTimeAndClampsBoostAndFallSpeed() {
        checkProperty(
            seed = 77,
            cases = 100,
            generate = { random -> random.nextInt(1, 61) / 60f },
        ) { step ->
            val pressTime = GLIDE_HOLD_SECONDS
            val building = advanceMothMotion(true, pressTime, true, 0f, -180f, step)
            val falling = advanceMothMotion(true, pressTime, true, Moth.GLIDE_BOOST_MAX, 195f, step)
            val released = advanceMothMotion(false, 0f, false, Moth.GLIDE_BOOST_MAX, 430f, step)

            assertTrue(building.gliding)
            assertEquals(pressTime, building.pressTime)
            assertEquals(-180f + Moth.GLIDE_GRAVITY * step, building.vy)
            assertEquals(Moth.GLIDE_BOOST_ACCEL * step, building.glideBoost)
            assertEquals(195f, falling.vy)
            assertEquals(Moth.GLIDE_BOOST_MAX, falling.glideBoost)
            assertFalse(released.gliding)
            assertEquals(0f, released.pressTime)
            assertEquals(430f, released.vy)
            assertEquals((Moth.GLIDE_BOOST_MAX - Moth.GLIDE_BOOST_DECEL * step).coerceAtLeast(0f), released.glideBoost)
        }
    }
}
