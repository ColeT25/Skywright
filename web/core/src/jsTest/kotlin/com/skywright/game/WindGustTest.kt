package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindGustTest {
    @Test fun gustsRampSymmetricallyFromCalmToTheirCurrentStrength() {
        checkProperty(
            seed = 64,
            cases = 100,
            generate = { random ->
                Draft(
                    x = random.nextInt(-200, 401).toFloat(),
                    width = random.nextInt(8, 161).toFloat(),
                    strength = random.nextInt(0, 17) / 16f,
                )
            },
        ) { (x, width, strength) ->
            val down = WindGust(x, width, 1).fadedTo(strength)
            val up = WindGust(x, width, -1).fadedTo(strength)
            assertEquals(0f, down.pushAt(x - 1f))
            assertEquals(0f, down.pushAt(x + width + 1f))
            assertEquals(0f, down.pushAt(x))
            assertEquals(strength, down.pushAt(x + width / 2f))

            val offsets = (0..16).map { width * it / 32f }
            val entry = offsets.map { down.pushAt(x + it) }
            assertTrue(entry.all { it in 0f..strength })
            assertTrue(entry.zipWithNext().all { (before, after) -> before <= after })
            for ((offset, push) in offsets.zip(entry)) {
                assertEquals(push, down.pushAt(x + width - offset), 0.000001f)
                assertEquals(-push, up.pushAt(x + offset), 0.000001f)
            }
        }
    }

    @Test fun aDraftUsesSmoothRampsOnWideAndNarrowSpans() {
        for ((width, rampWidth) in listOf(112f to 20f, 16f to 8f)) {
            val draft = WindGust(0f, width, 1)
            assertEquals(0.15625f, draft.pushAt(rampWidth / 4f))
            assertEquals(0.5f, draft.pushAt(rampWidth / 2f))
            assertEquals(0.84375f, draft.pushAt(rampWidth * 3f / 4f))
            assertEquals(1f, draft.pushAt(rampWidth))
        }
    }

    @Test fun overlappingDraftsCancelBeforeTheNetPushIsClamped() {
        val up = WindGust(0f, 112f, -1)
        val down = WindGust(0f, 112f, 1)
        val weakerUp = WindGust(0f, 112f, -1).fadedTo(0.75f)
        val weakerDown = WindGust(0f, 112f, 1).fadedTo(0.5f)
        val center = 56f

        assertEquals(0f, windPushAt(emptyList(), center))
        assertEquals(0f, windPushAt(listOf(up, weakerDown), 113f))
        assertEquals(0f, windPushAt(listOf(up, down), center))
        assertEquals(-0.5f, windPushAt(listOf(up, weakerDown), center))
        assertEquals(-1f, windPushAt(listOf(up, weakerUp, weakerDown), center))
        assertEquals(1f, windPushAt(listOf(down, weakerDown), center))
    }

    @Test fun aDraftScrollsAndOnlyFadesOnceItIsDispersing() {
        checkProperty(
            seed = 71,
            cases = 100,
            generate = { random -> random.nextInt(0, 101).toFloat() to random.nextInt(1, 21) / 100f },
        ) { (scroll, dt) ->
            val calm = WindGust(200f, 112f, 1)
            val dispersing = WindGust(200f, 112f, -1).apply { disperse() }

            listOf(calm, dispersing).forEach { it.advance(scroll, dt) }

            assertEquals(200f - scroll, calm.x)
            assertEquals(200f - scroll, dispersing.x)
            assertEquals(1f, calm.strength)
            assertEquals(1f - dt / GameCore.GUST_DISPERSE_SECONDS, dispersing.strength)
        }
    }

    @Test fun aDispersingDraftFadesToNothingAndNoFurther() {
        val draft = WindGust(200f, 112f, 1).apply { disperse() }

        draft.advance(0f, GameCore.GUST_DISPERSE_SECONDS * 2f)

        assertEquals(0f, draft.strength)
    }

    private data class Draft(
        val x: Float,
        val width: Float,
        val strength: Float,
    )
}
