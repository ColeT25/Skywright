package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AuthoredWallTest {
    @Test fun aWallWithoutItsOwnSizeUsesTheLevelsDoorway() {
        val placed = WallPlacement.authored(LevelWall(320f, 350f), defaultOpeningHeight = 200f)

        assertEquals(200f, placed.openingHeight)
        assertEquals(98f, placed.weakHalfHeight)
    }

    @Test fun aWallsOwnSizeReplacesTheLevelsDoorwayAndItsBand() {
        val placed = WallPlacement.authored(LevelWall(320f, 350f, openingHeight = 150f), defaultOpeningHeight = 200f)

        assertEquals(150f, placed.openingHeight)
        assertEquals(73f, placed.weakHalfHeight)
    }

    @Test fun anAuthoredDoorwayMustBeARealSizeAtLeastTheMinimum() {
        for (height in listOf(Float.NaN, Float.POSITIVE_INFINITY, -150f, 0f, Wall.MIN_OPENING_HEIGHT - 0.5f)) {
            assertFailsWith<IllegalArgumentException>("$height") { LevelWall(320f, 350f, openingHeight = height) }
        }
        assertEquals(Wall.MIN_OPENING_HEIGHT, LevelWall(320f, 350f, openingHeight = Wall.MIN_OPENING_HEIGHT).openingHeight)
    }

    @Test fun aWallCarriesItsClosingIntoTheSky() {
        val closing = WallClosing(rate = 30f)
        val placed = WallPlacement.authored(LevelWall(320f, 350f, closing = closing), defaultOpeningHeight = 200f)
        val wall = World(WorldLayout(listOf(placed))).walls.single()

        assertEquals(closing, placed.closing)
        assertEquals(closing, wall.closing)
        assertEquals(null, WallPlacement.authored(LevelWall(320f, 350f), 200f).closing)
    }

    @Test fun aDraftEndsItsWallsRecoveryDistanceShortOfTheWall() {
        val usual = WallPlacement.authored(LevelWall(1000f, 350f, wind = 1), defaultOpeningHeight = 200f)
        val short = WallPlacement.authored(LevelWall(1000f, 350f, wind = -1, windRecovery = 180f), defaultOpeningHeight = 200f)

        assertEquals(1000f - WallPlacement.GUST_RECOVERY_DISTANCE, assertNotNull(usual.gust).x + WindGust.DEFAULT_WIDTH)
        assertEquals(GustPlacement(1000f - 180f - WindGust.DEFAULT_WIDTH, -1), short.gust)
    }

    @Test fun aDraftMustLeaveAtLeastTheMinimumRecovery() {
        for (recovery in listOf(WallPlacement.MIN_GUST_RECOVERY_DISTANCE - 1f, 0f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException>("$recovery") { LevelWall(1000f, 350f, wind = 1, windRecovery = recovery) }
        }
        val least = LevelWall(1000f, 350f, wind = 1, windRecovery = WallPlacement.MIN_GUST_RECOVERY_DISTANCE)
        assertEquals(WallPlacement.MIN_GUST_RECOVERY_DISTANCE, least.windRecovery)
    }

    @Test fun anyBandHitOpensTheAuthoredDoorwayAroundTheBand() {
        checkProperty(
            seed = 61,
            cases = 100,
            generate = { random ->
                val height = random.nextInt(Wall.MIN_OPENING_HEIGHT.toInt(), 301).toFloat()
                val center = random.nextInt(260, 441).toFloat()
                val offset = random.nextFloat() * 2f - 1f
                Triple(height, center, offset)
            },
        ) { (height, center, offset) ->
            val placed = WallPlacement.authored(LevelWall(200f, center, openingHeight = height), defaultOpeningHeight = 200f)
            assertTrue(placed.weakHalfHeight < height / 2f, "The band sits inside the doorway")
            val wall = World(WorldLayout(listOf(placed))).walls.single()

            val result = wall.receivePulse(wall.x, center + offset * wall.weakHalfHeight)

            assertIs<PulseResult.Hit>(result)
            assertEquals(WallOpening(center - height / 2f, center + height / 2f), wall.opening)
        }
    }

    @Test fun aLevelFliesEachWallAtItsOwnSize() {
        val level =
            FlightLevel(
                chapter = 9,
                number = 1,
                title = "Narrow Test",
                speed = 120f,
                openingHeight = 200f,
                walls = listOf(LevelWall(200f, 350f, openingHeight = 150f), LevelWall(620f, 350f)),
            )
        val game = GameCore(GameMode.Level(level))
        val world = game.world
        assertEquals(listOf(150f, 200f), world.walls.map { it.openingHeight })

        val narrow = world.walls.first()
        world.begin()
        world.moth.placeAt(narrow.weakCenter)
        assertTrue(world.fire())
        repeat(60) { world.advancePulse(1f / 60f) }
        val opening = assertNotNull(narrow.opening)
        assertEquals(WallOpening(275f, 425f), opening)

        // Bring the wall over the moth: it clears either edge of the narrower doorway, and no further.
        world.scrollSky(narrow.x - (Moth.X - 24f), 0f)
        world.moth.placeAt(opening.top + Moth.RADIUS)
        assertFalse(world.mothCrashed())
        world.moth.placeAt(opening.bottom - Moth.RADIUS)
        assertFalse(world.mothCrashed())
        world.moth.placeAt(opening.top + Moth.RADIUS - 0.25f)
        assertTrue(world.mothCrashed())
        world.moth.placeAt(opening.bottom - Moth.RADIUS + 0.25f)
        assertTrue(world.mothCrashed())
    }
}
