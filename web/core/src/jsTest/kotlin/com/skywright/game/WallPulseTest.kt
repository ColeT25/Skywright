package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals

class WallPulseTest {
    @Test fun aPulseResolvesAtTheWallUsingTheCurrentWeakBand() {
        checkProperty(
            seed = 91,
            cases = 100,
            generate = { random ->
                ArrivalCase(
                    wall =
                        TargetWall(
                            x = random.nextInt(120, 380).toFloat(),
                            center = random.nextInt(100, 601).toFloat(),
                            halfHeight = random.nextInt(20, 81).toFloat(),
                        ),
                    horizontalDistance = random.nextInt(1, 31).toFloat(),
                    bandMargin = random.nextInt(1, 20).toFloat(),
                    direction = if (random.nextBoolean()) 1f else -1f,
                )
            },
        ) { (wall, horizontalDistance, bandMargin, direction) ->
            val before = wall.x - horizontalDistance
            val after = wall.x + horizontalDistance
            val inside = wall.center + direction * (wall.halfHeight - bandMargin)
            val outside = wall.center + direction * (wall.halfHeight + bandMargin)
            val opened = wall.copy(isOpen = true)

            assertEquals(PulseResult.InFlight, wall.resolve(before, inside))
            assertEquals(PulseResult.InFlight, wall.resolve(before, outside))
            assertEquals(PulseResult.InFlight, opened.resolve(before, inside))
            assertEquals(wall.cutAt(wall.center), wall.resolve(after, inside))
            assertEquals(PulseResult.Miss(wall.x, outside.coerceIn(GameCore.TOP, GameCore.BOTTOM)), wall.resolve(after, outside))
            assertEquals(PulseResult.Spent, opened.resolve(after, inside))
        }
    }

    @Test fun arrivalAndBothEdgesOfTheWeakBandAreInclusive() {
        val wall = TargetWall(x = 140f, center = 350f, halfHeight = 30f)

        assertEquals(wall.cutAt(350f), wall.resolve(140f, 320f))
        assertEquals(wall.cutAt(350f), wall.resolve(140f, 380f))
    }

    @Test fun anArrivingPulseCanOnlyCutAheadOfTheMothsLeadingEdge() {
        val cutoff = GameCore.BIRD_X + GameCore.BIRD_RADIUS
        val wall = TargetWall(x = cutoff, center = 350f, halfHeight = 30f)
        val ahead = wall.copy(x = cutoff + 0.25f)
        val behind = wall.copy(x = cutoff - 0.25f)

        assertEquals(ahead.cutAt(350f), ahead.resolve(ahead.x, 350f))
        assertEquals(PulseResult.Spent, wall.resolve(wall.x, 350f))
        assertEquals(PulseResult.Spent, behind.resolve(behind.x, 350f))
    }

    private data class ArrivalCase(
        val wall: TargetWall,
        val horizontalDistance: Float,
        val bandMargin: Float,
        val direction: Float,
    )

    private data class TargetWall(
        val x: Float,
        val center: Float,
        val halfHeight: Float,
        val isOpen: Boolean = false,
    ) {
        fun resolve(
            pulseX: Float,
            pulseY: Float,
        ): PulseResult = resolveWallPulse(pulseX, pulseY, x, isOpen, center, halfHeight)

        fun cutAt(doorway: Float) = PulseResult.Hit(x, doorway, GameEvent.OPEN)
    }
}
