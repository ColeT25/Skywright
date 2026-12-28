package com.skywright.game

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlightFrameTest {
    @Test fun aFrameKeepsTheAimAndSceneFromTheMomentItWasRead() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(160f, 350f, 164f))))
        val ready = game.frame()
        assertEquals(GamePhase.READY, ready.phase)
        assertEquals(AimTarget(AimTargetKind.WALL, 160f, aligned = true), ready.aim.target)
        assertFalse(ready.aim.canFire)
        assertEquals(ShotStatus.READY, ready.aim.status)
        assertEquals(1f, ready.aim.charge)

        game.beginPress()
        assertTrue(game.aimState().canFire)
        game.endPress(GLIDE_HOLD_SECONDS)
        val fired = game.frame()
        assertEquals(ShotStatus.IN_FLIGHT, fired.aim.status)
        assertEquals(PulseView(110f, 350f), fired.aim.pulse)
        assertEquals(0f, fired.aim.charge)

        game.update(0.1f)
        val opened = game.frame()
        assertNotNull(opened.walls.single().opening)
        assertEquals(ShotStatus.RECHARGING, opened.aim.status)
        assertTrue(opened.aim.charge > 0f && opened.aim.charge < 1f)
        assertNull(opened.aim.pulse)
        assertNull(opened.aim.target)
        assertEquals(160f, fired.walls.single().x)
        assertNull(fired.walls.single().opening)
        assertEquals(PulseView(110f, 350f), fired.aim.pulse)
        assertEquals(listOf(GameEvent.FLAP, GameEvent.FIRE, GameEvent.OPEN), game.takeEvents())
    }

    @Test fun aClosingWallShowsHowItClosesAndWhileItShrinks() {
        val level =
            FlightLevel(
                chapter = 9,
                number = 1,
                title = "Closing Test",
                speed = 120f,
                openingHeight = 200f,
                walls = listOf(LevelWall(200f, 350f, closing = WallClosing(rate = 30f)), LevelWall(620f, 350f)),
            )
        val game = GameCore(GameMode.Level(level))
        val (closing, steady) = game.frame().walls
        assertEquals(30f, closing.closingRate)
        assertEquals(140f, closing.closingFloor)
        assertFalse(closing.shrinking)
        assertNull(steady.closingRate)
        assertNull(steady.closingFloor)
        assertFalse(steady.shrinking)

        game.world.walls
            .first()
            .cut(350f)
        assertTrue(
            game
                .frame()
                .walls
                .first()
                .shrinking,
        )
        game.world.scrollSky(0f, 2f)
        val shrunk = game.frame().walls.first()
        assertFalse(shrunk.shrinking)
        assertEquals(WallOpening(280f, 420f), shrunk.opening)
    }

    @Test fun firingShowsTheShotGuideAtTheMothsHeightUntilItFades() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(340f, 350f, 164f))))
        val step = 1f / 60f
        assertNull(game.frame().shotGuide)

        game.beginPress()
        game.endPress(GLIDE_HOLD_SECONDS)
        val firedFrom = game.frame().moth.y
        assertEquals(ShotGuide(firedFrom, SkyEffects.GUIDE_SECONDS), game.frame().shotGuide)

        game.update(step)
        val fading = assertNotNull(game.frame().shotGuide)
        assertEquals(firedFrom, fading.y, "The guide stays where the shot left")
        assertEquals(SkyEffects.GUIDE_SECONDS - step, fading.life, 0.0001f)

        game.update(SkyEffects.GUIDE_SECONDS)
        assertNull(game.frame().shotGuide)
    }

    @Test fun aCutThrowsCoolSparksFromTheDoorway() {
        // The band's center is away from the shot's height, and the doorway opens at the center.
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(160f, 400f, 164f))))
        val step = 0.1f
        game.beginPress()
        game.endPress(GLIDE_HOLD_SECONDS)
        assertTrue(game.frame().sparks.isEmpty())

        game.update(step)

        val frame = game.frame()
        assertEquals(SkyEffects.BURST_SPARKS, frame.sparks.size)
        assertTrue(frame.sparks.none { it.warm })
        assertTrue(frame.sparks.all { it.flewFrom(frame.walls.single().x, 400f, step) })
    }

    @Test fun aMissFlashesTheWallAndThrowsWarmSparksFromTheShotsHeight() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(160f, 550f, 164f))))
        val step = 0.1f
        game.beginPress()
        game.endPress(GLIDE_HOLD_SECONDS)
        assertEquals(
            0f,
            game
                .frame()
                .walls
                .single()
                .missAge,
        )

        game.update(step)

        val frame = game.frame()
        assertTrue(GameEvent.MISS in game.takeEvents())
        assertEquals(0.42f, frame.walls.single().missAge)
        assertEquals(SkyEffects.BURST_SPARKS, frame.sparks.size)
        assertTrue(frame.sparks.all { it.warm })
        assertTrue(frame.sparks.all { it.flewFrom(frame.walls.single().x, 350f, step) })

        game.update(step)
        assertEquals(
            0.42f - step,
            game
                .frame()
                .walls
                .single()
                .missAge,
            0.0001f,
        )
    }

    @Test fun aimIdentifiesABossOnceItIsInRange() {
        val game = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(CalmBoss.GREY_OWL)))
        game.start()
        assertNull(game.aimState().target)

        game.update(0.6f)

        val frame = game.frame()
        val boss = assertNotNull(frame.boss)
        val target = assertNotNull(frame.aim.target)
        assertEquals(AimTargetKind.BOSS, target.kind)
        assertEquals(boss.x - boss.radius, target.x)
        assertTrue(frame.aim.canFire)
    }

    /** Sparks move on the tick they appear, so one is within a tick's flight of where it started. */
    private fun SparkView.flewFrom(
        startX: Float,
        startY: Float,
        seconds: Float,
    ): Boolean = hypot(x - startX, y - startY) <= 160.1f * seconds
}
