package com.skywright.game

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GameModeTest {
    @Test fun anEndlessSunriseMustBeAPercentage() {
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = 101) }
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = -1) }
    }

    @Test fun practiceFliesWallsInOrderRegardlessOfHowTheyWereSupplied() {
        checkProperty(seed = 83, cases = 300, generate = ::randomWallPositions) { positions ->
            val walls = positions.mapIndexed { index, x -> PracticeWall(x, 350f + index, 164f) }
            val expected = walls.sortedBy { it.x }.map { it.x to it.center }
            val game = GameCore(GameMode.Practice(walls))

            assertEquals(expected, game.frame().walls.map { it.x to it.weakCenter })
        }
    }

    @Test fun practiceRejectsNonFinitePositionAndSpeed() {
        for (value in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { PracticeWall(value, 350f, 164f) }
            assertFailsWith<IllegalArgumentException> { GameMode.Practice(emptyList(), speed = value) }
        }
    }

    @Test fun practiceRejectsInvalidOpeningGeometryBeforeFlight() {
        for (opened in listOf(true, false)) {
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, Playfield.TOP, 164f, opened) }
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, Playfield.BOTTOM, 164f, opened) }
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, 350f, 0f, opened) }
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, 350f, -164f, opened) }
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, 350f, Float.POSITIVE_INFINITY, opened) }
            assertFailsWith<IllegalArgumentException> { PracticeWall(260f, Float.NaN, 164f, opened) }
        }
    }

    @Test fun aPracticeOpeningMayTouchEitherSkyBoundary() {
        val walls =
            listOf(
                PracticeWall(260f, Playfield.TOP + 82f, 164f, opened = true),
                PracticeWall(400f, Playfield.BOTTOM - 82f, 164f, opened = true),
            )
        val game = GameCore(GameMode.Practice(walls, speed = 0f))
        game.start()
        game.update(1f / 60f)

        assertEquals(GamePhase.PLAYING, game.phase)
        val (topWall, bottomWall) = game.frame().walls
        assertEquals(Playfield.TOP, topWall.opening?.top)
        assertEquals(Playfield.BOTTOM, bottomWall.opening?.bottom)
    }

    /** Mixes shuffled, sorted and nearly sorted layouts, including walls at the same x. */
    private fun randomWallPositions(random: Random): List<Float> {
        val positions = List(random.nextInt(0, 9)) { random.nextInt(2, 14) * 50f }
        val sorted = positions.sorted()
        return when (random.nextInt(3)) {
            0 -> positions
            1 -> sorted
            else -> {
                if (sorted.size < 2) return sorted
                val swapAt = random.nextInt(sorted.lastIndex)
                sorted.toMutableList().apply {
                    this[swapAt] = sorted[swapAt + 1]
                    this[swapAt + 1] = sorted[swapAt]
                }
            }
        }
    }
}
