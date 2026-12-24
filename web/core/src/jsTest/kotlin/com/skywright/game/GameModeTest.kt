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

    @Test fun practiceAcceptsWallsExactlyWhenTheyAreInFlightOrder() {
        checkProperty(seed = 83, cases = 300, generate = ::randomWallPositions) { positions ->
            val walls = positions.map { PracticeWall(it, 350f, 164f) }
            if (positions == positions.sorted()) {
                assertEquals(walls, GameMode.Practice(walls).walls)
            } else {
                assertFailsWith<IllegalArgumentException> { GameMode.Practice(walls) }
            }
        }
    }

    /** Mixes shuffled, sorted and nearly sorted positions, with repeats, so both outcomes and single swaps come up. */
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
