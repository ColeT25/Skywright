package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Checks the authored data itself: every level and every bird's gauntlet must
 * keep the fairness rules the campaign teaches, so a new layout can't quietly
 * break them. Whether a layout can actually be flown is checked by flying it.
 */
class CampaignTest {
    /** An authored layout as the world would place it. */
    private class Layout(
        val name: String,
        val walls: List<WallPlacement>,
    )

    private val layouts =
        Campaign.levels.map { level -> Layout("$level", level.walls.map { WallPlacement.authored(it, level.openingHeight) }) } +
            EnrageableBoss.entries.flatMap { bird ->
                bird.retreats.mapIndexed { index, retreat ->
                    Layout("${bird.title} gauntlet ${index + 1}", retreat.walls.map { WallPlacement.authored(it, retreat.openingHeight) })
                }
            }

    @Test fun chaptersAndLevelsAreNumberedInOrder() {
        assertEquals((1..Campaign.chapters.size).toList(), Campaign.chapters.map { it.number })
        for (chapter in Campaign.chapters) {
            assertEquals((1..chapter.levels.size).toList(), chapter.levels.map { it.number }, chapter.title)
            assertTrue(chapter.levels.all { it.chapter == chapter.number }, chapter.title)
        }
        assertEquals(
            Campaign.levels.size,
            Campaign.levels
                .map { it.code }
                .toSet()
                .size,
        )
    }

    @Test fun eachChapterEndsInItsOnlyBoss() {
        for (chapter in Campaign.chapters) {
            val bosses = chapter.levels.map { it.boss }
            assertTrue(bosses.last() != null, "${chapter.title} ends in a boss")
            assertTrue(bosses.dropLast(1).all { it == null }, "${chapter.title} has a boss only at the end")
        }
    }

    @Test fun wallsComeInFlightOrder() {
        for (layout in layouts) {
            val xs = layout.walls.map { it.x }
            assertTrue(xs.zipWithNext().all { (a, b) -> a < b }, "${layout.name}: $xs")
        }
    }

    @Test fun everyDoorwayIsAtLeastTheMinimumSize() {
        for (layout in layouts) {
            for (wall in layout.walls) {
                assertTrue(wall.openingHeight >= Wall.MIN_OPENING_HEIGHT, "${layout.name} wall at ${wall.x}: ${wall.openingHeight}")
            }
        }
    }

    @Test fun everyClosingDoorwayStartsTallerThanItsFloor() {
        for (layout in layouts) {
            for (wall in layout.walls) {
                val closing = wall.closing ?: continue
                assertTrue(
                    closing.floor < wall.openingHeight,
                    "${layout.name} wall at ${wall.x}: ${wall.openingHeight} closes to ${closing.floor}",
                )
            }
        }
    }

    @Test fun everyDraftLeavesAtLeastTheLeastRecoveryBeforeItsWall() {
        for (layout in layouts) {
            for (wall in layout.walls) {
                val gust = wall.gust ?: continue
                val recovery = wall.x - (gust.x + WindGust.DEFAULT_WIDTH)
                assertTrue(recovery >= WallPlacement.MIN_GUST_RECOVERY_DISTANCE, "${layout.name} wall at ${wall.x}: $recovery")
            }
        }
    }

    @Test fun everyDoorwayStaysInsideTheSkyWithRoomToSpareWhereverItDrifts() {
        for (layout in layouts) {
            for (wall in layout.walls) {
                val reach = wall.openingHeight / 2f + wall.movement.amplitude
                val context = "${layout.name} wall at ${wall.x}"
                assertTrue(wall.center - reach >= Playfield.TOP + SKY_MARGIN, "$context reaches ${wall.center - reach}")
                assertTrue(wall.center + reach <= Playfield.BOTTOM - SKY_MARGIN, "$context reaches ${wall.center + reach}")
            }
        }
    }

    @Test fun everyDraftStartsOnlyOnceThePreviousWallIsPassed() {
        for (layout in layouts) {
            layout.walls.forEachIndexed { index, wall ->
                val gust = wall.gust ?: return@forEachIndexed
                // A layout's first draft has to start ahead of the moth instead.
                val passed = layout.walls.getOrNull(index - 1)?.let { it.x + Wall.WIDTH } ?: (Moth.X + Moth.RADIUS)
                assertTrue(gust.x >= passed, "${layout.name}: the draft before ${wall.x} starts at ${gust.x}, before $passed")
            }
        }
    }

    @Test fun everySweepCanBeEscapedFromAnywhereTheLastOneLeftClear() {
        for (bird in EnrageableBoss.entries) {
            for (retreat in bird.retreats) {
                // Before the first pass, the moth can be anywhere in the sky.
                var clear = listOf(Playfield.TOP to Playfield.BOTTOM)
                retreat.sweeps.forEachIndexed { index, pass ->
                    val next = clearOf(pass)
                    val context = "${bird.title} sweep ${index + 1}"
                    assertTrue(next.isNotEmpty(), "$context leaves no room")
                    for ((top, bottom) in clear) {
                        var y = top + Moth.RADIUS
                        while (y <= bottom - Moth.RADIUS) {
                            val from = y
                            assertTrue(next.any { reachable(from, it, pass.warningSeconds) }, "$context: a moth at $from can't get clear")
                            y += 2f
                        }
                    }
                    clear = next
                }
            }
        }
    }

    /** The stretches of sky a pass leaves clear, each tall enough for the moth with room to spare. */
    private fun clearOf(pass: SweepPass): List<Pair<Float, Float>> =
        listOf(Playfield.TOP to pass.top, pass.bottom to Playfield.BOTTOM).filter { (top, bottom) ->
            bottom - top >= MIN_CLEAR
        }

    /** Whether a moth at [from] can be wholly inside [zone] within [seconds], climbing slowly or falling fast. */
    private fun reachable(
        from: Float,
        zone: Pair<Float, Float>,
        seconds: Float,
    ): Boolean {
        val highest = zone.first + Moth.RADIUS
        val lowest = zone.second - Moth.RADIUS
        return when {
            from in highest..lowest -> true
            from > lowest -> from - lowest <= SWEEP_CLIMB_RATE * seconds
            else -> highest - from <= fallFromRest(seconds)
        }
    }

    /** How far the moth falls from rest in [seconds], speeding up until it reaches its fall limit. */
    private fun fallFromRest(seconds: Float): Float {
        val untilLimit = FALL_LIMIT / Moth.GRAVITY
        return if (seconds <= untilLimit) {
            Moth.GRAVITY * seconds * seconds / 2f
        } else {
            FALL_LIMIT * untilLimit / 2f + FALL_LIMIT * (seconds - untilLimit)
        }
    }

    private val WallMovement.amplitude: Float
        get() =
            when (this) {
                WallMovement.Stationary -> 0f
                is WallMovement.DriftUntilCut -> amplitude
                is WallMovement.DriftThroughCut -> amplitude
            }

    private companion object {
        /** Space between a doorway's farthest reach and the edge of the sky: one moth's width. */
        const val SKY_MARGIN = Moth.RADIUS * 2f

        /** A climb a player can hold with steady flaps, kept conservative. */
        const val SWEEP_CLIMB_RATE = 170f

        /** How fast the moth can fall, as [Moth] limits it. */
        const val FALL_LIMIT = 430f

        /** The least clear sky a sweep may leave: about four moths tall. */
        const val MIN_CLEAR = 96f
    }
}
