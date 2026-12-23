package com.skywright.game.world

import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GamePhase
import com.skywright.game.GustPlacement
import com.skywright.game.WallPlacement
import com.skywright.game.World
import com.skywright.game.WorldLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WorldTest {
    @Test fun openingAndLaterWallsGetDistinctIdsAndTheirOwnDrafts() {
        val openingWall = WallPlacement(260f, 320f, opened = true, gust = GustPlacement(25f, -1))
        val world = World(WorldLayout(walls = listOf(openingWall)))

        world.addWall(WallPlacement(750f, 370f, gust = GustPlacement(520f, 1)))

        val (first, second) = world.walls
        val (updraft, downdraft) = world.gusts
        assertEquals(320f, first.gapCenter)
        assertNull(second.gapCenter)
        assertNotEquals(first.id, second.id)
        assertEquals(first.id, updraft.nextWallId)
        assertEquals(second.id, downdraft.nextWallId)
        assertEquals(listOf(25f, 520f), world.gusts.map { it.x })
        assertEquals(listOf(-1, 1), world.gusts.map { it.direction })
    }

    @Test fun targetingSkipsWallsThatAreOpenOrOutsideTheVisibleRange() {
        val nearEdge = GameCore.BIRD_X + GameCore.BIRD_RADIUS
        val world =
            World(
                WorldLayout(
                    walls =
                        listOf(
                            WallPlacement(nearEdge, 350f),
                            WallPlacement(nearEdge + 1f, 350f, opened = true),
                            WallPlacement(GameCore.WIDTH, 350f),
                            WallPlacement(GameCore.WIDTH + 1f, 350f),
                        ),
                ),
            )
        val visibleWall = world.walls[2]

        assertSame(visibleWall, world.targetWall())

        visibleWall.cut(350f)
        assertNull(world.targetWall())
    }

    @Test fun aWallPulseOccupiesItsTargetUntilThePulseIsRemoved() {
        val world = World(WorldLayout(walls = listOf(WallPlacement(260f, 350f))))
        world.phase = GamePhase.PLAYING
        val wall = world.walls.single()
        assertTrue(world.canFire())

        world.addPulse(wall, x = 120f, y = 350f)
        val pulse = world.pulses.single()
        assertEquals(wall.id, pulse.targetId)
        assertTrue(wall.pulsePending)
        assertFalse(world.canFire())
        assertFailsWith<IllegalStateException> { world.addPulse(wall, x = 120f, y = 350f) }

        world.removePulse(pulse)

        assertTrue(world.pulses.isEmpty())
        assertFalse(wall.pulsePending)
        assertTrue(world.canFire())
    }

    @Test fun offscreenCleanupKeepsTheTargetOfAnInFlightPulse() {
        val placements = listOf(WallPlacement(100f, 350f), WallPlacement(260f, 350f))
        val world = World(WorldLayout(walls = placements))
        val (other, target) = world.walls
        world.addPulse(target, x = 120f, y = 350f)
        other.x = -200f
        target.x = -100f

        world.removeSpentObstacles(offscreenX = -40f)

        assertEquals(listOf(target), world.walls)
        world.removePulse(world.pulses.single())
        world.removeSpentObstacles(offscreenX = -40f)
        assertTrue(world.walls.isEmpty())
    }

    @Test fun winningCancelsTheHoldAndDrainingEventsPreservesTheirOrder() {
        val world = World()
        world.phase = GamePhase.PLAYING
        world.moth.pressed = true
        world.moth.pressTime = 0.2f
        world.moth.gliding = true
        world.recordEvent(GameEvent.FLAP)

        world.win()

        assertEquals(GamePhase.WON, world.phase)
        assertFalse(world.moth.pressed)
        assertFalse(world.moth.gliding)
        assertEquals(0f, world.moth.pressTime)
        assertEquals(listOf(GameEvent.FLAP, GameEvent.WIN), world.takeEvents())
        assertTrue(world.takeEvents().isEmpty())
    }
}
