package com.skywright.game

import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WallClosingTest {
    private fun closingWall(
        openingHeight: Float = 200f,
        closing: WallClosing = WallClosing(rate = 20f, floor = 140f),
        movement: WallMovement = WallMovement.Stationary,
    ) = Wall(
        300f,
        baseCenter = 350f,
        weakHalfHeight = openingHeight / 2f - 2f,
        openingHeight = openingHeight,
        movement = movement,
        closing = closing,
    )

    @Test fun closingDefaultsToAModerateRateAndTheSmallestFixedDoorway() {
        assertEquals(WallClosing(rate = 25f, floor = 140f), WallClosing())
    }

    @Test fun aCutDoorwayShrinksAroundItsCenterUntilItReachesItsFloor() {
        val wall = closingWall()
        wall.cut(350f)
        assertEquals(WallOpening(250f, 450f), wall.opening)
        assertTrue(wall.shrinking)

        wall.advance(0f, 1f)
        assertEquals(WallOpening(260f, 440f), wall.opening)
        assertTrue(wall.shrinking)

        wall.advance(0f, 2f)
        assertEquals(WallOpening(280f, 420f), wall.opening)
        assertFalse(wall.shrinking)

        wall.advance(0f, 5f)
        assertEquals(140f, wall.doorwayHeight)
        assertEquals(WallOpening(280f, 420f), wall.opening)
    }

    @Test fun aClosedWallKeepsItsSizeUntilItIsCut() {
        val wall = closingWall()
        wall.advance(0f, 5f)

        assertNull(wall.opening)
        assertEquals(200f, wall.doorwayHeight)
        assertFalse(wall.shrinking)

        wall.cut(350f)
        assertEquals(WallOpening(250f, 450f), wall.opening)
    }

    @Test fun aWallThatDoesNotCloseKeepsItsDoorway() {
        val wall = Wall(300f, baseCenter = 350f, openingHeight = 200f)
        wall.cut(350f)
        wall.advance(0f, 10f)

        assertEquals(WallOpening(250f, 450f), wall.opening)
        assertFalse(wall.shrinking)
    }

    @Test fun aDriftingDoorwayShrinksAroundWhereverItHasDrifted() {
        val wall = closingWall(movement = WallMovement.DriftThroughCut(40f))
        wall.cut(wall.weakCenter)
        wall.advance(0f, 1.5f)

        val opening = assertNotNull(wall.opening)
        assertEquals(wall.weakCenter, (opening.top + opening.bottom) / 2f, 0.001f)
        assertEquals(170f, opening.bottom - opening.top, 0.001f)
        assertEquals(170f, wall.doorwayHeight, 0.001f)
    }

    @Test fun closingMustHaveARealRateAndAFloorNoSmallerThanTheMinimumDoorway() {
        for (rate in listOf(0f, -5f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException>("rate $rate") { WallClosing(rate = rate) }
        }
        for (floor in listOf(Wall.MIN_OPENING_HEIGHT - 0.5f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException>("floor $floor") { WallClosing(floor = floor) }
        }
        assertEquals(Wall.MIN_OPENING_HEIGHT, WallClosing(floor = Wall.MIN_OPENING_HEIGHT).floor)
    }

    @Test fun aDoorwayMustBeTallerThanTheFloorItClosesTo() {
        assertFailsWith<IllegalArgumentException> { closingWall(openingHeight = 140f) }
        assertFailsWith<IllegalArgumentException> { closingWall(openingHeight = 130f) }
        assertEquals(141f, closingWall(openingHeight = 141f).openingHeight)
    }

    @Test fun aMothJustInsideAClosingDoorwayIsCaughtOnTheTickItShrinksPast() {
        val world =
            World(
                WorldLayout(
                    listOf(
                        WallPlacement(
                            x = Moth.X - 24f,
                            center = 350f,
                            openingHeight = 200f,
                            opened = true,
                            closing = WallClosing(rate = 60f),
                        ),
                    ),
                ),
            )
        val wall = world.walls.single()
        world.moth.placeAt(assertNotNull(wall.opening).top + Moth.RADIUS + 1f)
        assertFalse(world.mothCrashed())

        // 0.03 s closes each edge by 0.9: still clear.
        world.scrollSky(0f, 0.03f)
        assertFalse(world.mothCrashed())

        // Another 0.01 s brings the top edge 1.2 closer in total, past the moth.
        world.scrollSky(0f, 0.01f)
        assertTrue(world.mothCrashed())
    }

    @Test fun aClosingDoorwayNeverGrowsNeverPassesItsFloorAndStaysCentered() {
        checkProperty(
            seed = 67,
            cases = 100,
            generate = { random ->
                val floor = random.nextInt(Wall.MIN_OPENING_HEIGHT.toInt(), 200).toFloat()
                val height = floor + random.nextInt(1, 120)
                val rate = random.nextInt(5, 81).toFloat()
                val drifts = random.nextBoolean()
                val steps = List(random.nextInt(1, 200)) { random.nextInt(1, 10) / 60f }
                ClosingCase(height, WallClosing(rate, floor), drifts, steps)
            },
        ) { case ->
            val movement = if (case.drifts) WallMovement.DriftThroughCut(30f) else WallMovement.Stationary
            val wall = closingWall(case.height, case.closing, movement)
            wall.cut(wall.weakCenter)
            var previous = case.height
            var elapsed = 0f
            for (step in case.steps) {
                wall.advance(0f, step)
                elapsed += step
                val opening = assertNotNull(wall.opening)
                val height = opening.bottom - opening.top
                assertTrue(height <= previous + 0.001f, "The doorway grew from $previous to $height")
                assertTrue(height >= case.closing.floor - 0.001f, "The doorway shrank past its floor to $height")
                val expected = maxOf(case.closing.floor, case.height - case.closing.rate * elapsed)
                assertEquals(expected, height, 0.01f)
                assertEquals(wall.weakCenter, (opening.top + opening.bottom) / 2f, 0.001f)
                previous = height
            }
            val closeTime = (case.height - case.closing.floor) / case.closing.rate
            wall.advance(0f, closeTime + 0.01f)
            assertEquals(case.closing.floor, wall.doorwayHeight)
            assertFalse(wall.shrinking)
        }
    }

    @Test fun aStationaryDoorwayClosesWhereItWasCut() {
        val wall = closingWall(movement = WallMovement.DriftUntilCut(40f), closing = WallClosing())
        wall.advance(0f, PI.toFloat() / 4f)
        val center = wall.weakCenter
        wall.cut(center)
        wall.advance(0f, 1f)

        assertEquals(WallOpening(center - 87.5f, center + 87.5f), wall.opening)
    }

    private data class ClosingCase(
        val height: Float,
        val closing: WallClosing,
        val drifts: Boolean,
        val steps: List<Float>,
    )
}
