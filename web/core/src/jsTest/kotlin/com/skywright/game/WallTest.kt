package com.skywright.game

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class WallTest {
    @Test fun aDriftingBandCanBeSampledAtAFuturePhase() {
        val wall = Wall(0, 300f, baseCenter = 350f, movement = WallMovement.DriftUntilCut(40f))
        val quarterCycle = PI.toFloat() / (2f * GameCore.DRIFT_RATE)

        assertEquals(350f, wall.weakCenter)
        assertEquals(390f, wall.weakCenterIn(quarterCycle), 0.001f)
        assertEquals(310f, wall.weakCenterIn(quarterCycle * 3f), 0.001f)
        assertEquals(0f, wall.driftPhase)
    }

    @Test fun cuttingEitherKeepsTheDoorwayFixedOrLetsItKeepDrifting() {
        checkProperty(
            seed = 53,
            cases = 100,
            generate = { random ->
                DriftCase(
                    center = random.nextInt(240, 481).toFloat(),
                    amplitude = random.nextInt(10, 61).toFloat(),
                    phase = random.nextInt(-30, 31) / 10f,
                    step = random.nextInt(1, 51) / 100f,
                )
            },
        ) { (center, amplitude, phase, step) ->
            val fixed = Wall(0, 300f, baseCenter = center, movement = WallMovement.DriftUntilCut(amplitude), driftPhase = phase)
            val moving = Wall(1, 300f, baseCenter = center, movement = WallMovement.DriftThroughCut(amplitude), driftPhase = phase)
            val cutCenter = fixed.weakCenterIn(step)
            val cutPhase = phase + GameCore.DRIFT_RATE * step

            for (wall in listOf(fixed, moving)) {
                assertNull(wall.opening)
                wall.advance(10f, step)
                assertEquals(cutPhase, wall.driftPhase)
                assertEquals(cutCenter, wall.weakCenter, 0.001f)
                wall.cut(cutCenter)
                assertEquals(cutPhase, wall.driftPhase, "Cutting preserves the phase")
                assertEquals(WallOpening(cutCenter - 82f, cutCenter + 82f), wall.opening)
            }
            val nextCenter = moving.weakCenterIn(step)

            fixed.advance(10f, step)
            moving.advance(10f, step)

            assertEquals(cutPhase, fixed.driftPhase)
            assertEquals(WallOpening(cutCenter - 82f, cutCenter + 82f), fixed.opening)
            assertEquals(cutPhase + GameCore.DRIFT_RATE * step, moving.driftPhase)
            assertEquals(WallOpening(nextCenter - 82f, nextCenter + 82f), moving.opening)
        }
    }

    @Test fun driftingWallsRequirePositiveFiniteAmplitude() {
        for (amplitude in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { WallMovement.DriftUntilCut(amplitude) }
            assertFailsWith<IllegalArgumentException> { WallMovement.DriftThroughCut(amplitude) }
        }
    }

    private data class DriftCase(
        val center: Float,
        val amplitude: Float,
        val phase: Float,
        val step: Float,
    )
}
