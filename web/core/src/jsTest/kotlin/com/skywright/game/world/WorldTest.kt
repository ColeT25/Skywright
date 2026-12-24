package com.skywright.game.world

import com.skywright.game.CalmBoss
import com.skywright.game.EnrageableBoss
import com.skywright.game.GLIDE_HOLD_SECONDS
import com.skywright.game.GamePhase
import com.skywright.game.GustPlacement
import com.skywright.game.Moth
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.Wall
import com.skywright.game.WallPlacement
import com.skywright.game.World
import com.skywright.game.WorldLayout
import com.skywright.game.recharge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WorldTest {
    @Test fun openingAndLaterWallsBringTheirDrafts() {
        val openingWall = WallPlacement(260f, 320f, opened = true, gust = GustPlacement(25f, -1))
        val world = World(WorldLayout(walls = listOf(openingWall)))

        world.addWall(WallPlacement(750f, 370f, gust = GustPlacement(520f, 1)))

        val (first, second) = world.walls
        assertEquals(320f, first.gapCenter)
        assertNull(second.gapCenter)
        assertEquals(listOf(25f, 520f), world.gusts.map { it.x })
        assertEquals(listOf(-1, 1), world.gusts.map { it.direction })
    }

    @Test fun targetingSkipsWallsThatAreOpenOrOutsideTheVisibleRange() {
        val nearEdge = Moth.X + Moth.RADIUS
        val world =
            World(
                WorldLayout(
                    walls =
                        listOf(
                            WallPlacement(nearEdge, 350f),
                            WallPlacement(nearEdge + 1f, 350f, opened = true),
                            WallPlacement(Playfield.WIDTH, 350f),
                            WallPlacement(Playfield.WIDTH + 1f, 350f),
                        ),
                ),
            )
        val visibleWall = world.walls[2]

        assertSame(visibleWall, world.targetWall())

        visibleWall.cut(350f)
        assertNull(world.targetWall())
    }

    @Test fun aBurstOccupiesItsTargetUntilItEnds() {
        val world = World(WorldLayout(walls = listOf(WallPlacement(260f, 350f))))
        world.begin()
        val wall = world.walls.single()
        assertTrue(world.canFire())

        assertTrue(world.fire())
        val pulse = assertNotNull(world.pulse)
        assertSame(wall, pulse.target)
        assertEquals(world.moth.y, pulse.y)
        assertEquals(Moth.SHOT_COOLDOWN, world.moth.shotCooldown)
        assertTrue(world.isPulseTarget(wall))

        world.recharge()
        assertFalse(world.canFire())
        assertFalse(world.fire(), "Only one burst flies at a time")
        assertSame(pulse, world.pulse)

        world.endPulse()

        assertNull(world.pulse)
        assertFalse(world.isPulseTarget(wall))
        assertTrue(world.canFire())
    }

    @Test fun offscreenCleanupKeepsTheTargetOfAnInFlightPulse() {
        val placements = listOf(WallPlacement(100f, 350f), WallPlacement(260f, 350f))
        val world = World(WorldLayout(walls = placements))
        world.begin()
        val (other, target) = world.walls
        assertTrue(world.fire())
        // Far enough that both walls are wholly past the cleanup line.
        world.scrollSky(400f, dt = 0f)
        assertTrue(other.x + Wall.WIDTH < World.OFFSCREEN_X && target.x + Wall.WIDTH < World.OFFSCREEN_X)

        world.removeSpentObstacles()

        assertEquals(listOf(target), world.walls)
        world.endPulse()
        world.removeSpentObstacles()
        assertTrue(world.walls.isEmpty())
    }

    @Test fun clearingTheSkyRemovesDraftsAndReleasesThePulseTarget() {
        val opening = WallPlacement(300f, 350f, gust = GustPlacement(90f, 1))
        val world = World(WorldLayout(walls = listOf(opening)))
        world.begin()
        val target = world.walls.single()
        assertTrue(world.fire())

        world.clearSky()

        assertTrue(world.walls.isEmpty())
        assertTrue(world.gusts.isEmpty())
        assertNull(world.pulse)
        assertFalse(world.isPulseTarget(target))
    }

    @Test fun aSecondBirdCannotReplaceTheOneFlying() {
        val world = World(WorldLayout(boss = OpeningBoss.Calm(CalmBoss.GREY_OWL)))
        val flying = world.boss

        assertFailsWith<IllegalStateException> { world.spawnBoss(EnrageableBoss.KESTREL) }

        assertSame(flying, world.boss)
    }

    @Test fun wallsMustArriveInFlightOrder() {
        val world = World(WorldLayout(walls = listOf(WallPlacement(300f, 350f))))

        assertFailsWith<IllegalStateException> { world.addWall(WallPlacement(299f, 350f)) }
        assertEquals(listOf(300f), world.walls.map { it.x })

        world.addWall(WallPlacement(300f, 350f))
        assertEquals(listOf(300f, 300f), world.walls.map { it.x }, "Walls side by side are still in order")
    }

    @Test fun winningOrCrashingEndsTheRunAndCancelsTheHold() {
        assertRunEnds(GamePhase.WON, World::win)
        assertRunEnds(GamePhase.OVER, World::crash)
    }

    private fun assertRunEnds(
        expected: GamePhase,
        end: World.() -> Unit,
    ) {
        val world = World()
        world.begin()
        world.beginHold()
        world.moth.advance(GLIDE_HOLD_SECONDS)
        assertTrue(world.moth.gliding)

        world.end()

        assertEquals(expected, world.phase)
        assertFalse(world.moth.pressed)
        assertFalse(world.moth.gliding)
        assertEquals(0f, world.moth.pressTime)
    }
}
