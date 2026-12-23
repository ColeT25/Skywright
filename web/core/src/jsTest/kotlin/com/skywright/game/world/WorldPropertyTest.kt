package com.skywright.game.world

import com.skywright.game.BossKind
import com.skywright.game.BossState
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GamePhase
import com.skywright.game.GustPlacement
import com.skywright.game.OpeningBoss
import com.skywright.game.Spark
import com.skywright.game.WallPlacement
import com.skywright.game.World
import com.skywright.game.WorldLayout
import com.skywright.game.checkProperty
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorldPropertyTest {
    @Test fun openingLayoutsStartReadyAndExposeTheirChosenBoss() {
        checkProperty(seed = 9, cases = 100, generate = ::randomOpeningLayout) { layout ->
            val world = World(layout)
            assertEquals(GamePhase.READY, world.phase)
            assertEquals(0, world.score)
            assertEquals(0, world.bossesDefeated)
            assertEquals(0f, world.flightTime)
            assertEquals(0f, world.distanceTravelled)
            assertFalse(world.moth.gliding)
            assertEquals(0f, world.moth.shotCooldown)
            assertEquals(world.moth.y, world.guideY)
            assertEquals(0f, world.guideLife)
            assertTrue(world.pulses.isEmpty())
            assertTrue(world.sparks.isEmpty())

            val opener = layout.boss
            if (opener == null) {
                assertNull(world.boss)
            } else {
                val boss = assertNotNull(world.boss)
                assertEquals(opener.kind, boss.kind)
                assertEquals(BossState.ENTER, boss.state)
                assertEquals(opener is OpeningBoss.Enraged, boss.enraged)
                val openingHealth = if (opener is OpeningBoss.Enraged) opener.kind.enrageAt else opener.kind.health
                assertEquals(openingHealth, boss.health)
            }
        }
    }

    @Test fun generatedLayoutsKeepDraftsLinkedToTheirOwnWalls() {
        checkProperty(seed = 41, cases = 200, generate = ::randomLayout) { layout ->
            val world = World(layout)
            val wallIds = world.walls.map { it.id }
            assertEquals(layout.walls.size, world.walls.size)
            assertEquals(wallIds.size, wallIds.distinct().size)

            val expectedGusts =
                layout.walls.zip(world.walls).mapNotNull { (placement, wall) ->
                    assertEquals(placement.x, wall.x)
                    assertEquals(if (placement.opened) placement.center else null, wall.gapCenter)
                    placement.gust?.let { Triple(wall.id, it.x, it.direction) }
                }
            assertEquals(expectedGusts, world.gusts.map { Triple(it.nextWallId, it.x, it.direction) })
        }
    }

    @Test fun generatedCleanupSequencesKeepWallPulsesAndPendingTargetsInSync() {
        checkProperty(seed = 92, cases = 200, generate = ::randomPulseScenario) { scenario ->
            val world = World(scenario.layout)
            val target = world.walls.single()
            world.addPulse(target, x = GameCore.BIRD_X + 14f, y = target.baseCenter)
            assertPulseInvariant(world, "after firing")

            for ((index, action) in scenario.actions.withIndex()) {
                when (action) {
                    PulseAction.MOVE_WALL_OFFSCREEN -> target.x = -100f
                    PulseAction.CLEAN_UP -> world.removeSpentObstacles(offscreenX = -40f)
                    PulseAction.REMOVE_PULSE -> world.removePulse(world.pulses.single())
                    PulseAction.CLEAR_SKY -> world.clearSky()
                }
                assertPulseInvariant(world, "after action ${index + 1} ($action)")
            }

            assertTrue(world.pulses.isEmpty())
            assertTrue(world.walls.isEmpty())
            assertFalse(target.pulsePending)
        }
    }

    @Test fun sparkCleanupRetainsOnlySparksWithRemainingLifeInOrder() {
        checkProperty(
            seed = 103,
            cases = 100,
            generate = { random -> listOf(0, random.nextInt(1, 101), random.nextInt(-100, 0), random.nextInt(1, 101)).shuffled(random) },
        ) { lifetimes ->
            val world = World()
            val sparks =
                lifetimes.mapIndexed { index, lifetime -> Spark(index.toFloat(), 350f, 0f, 0f, lifetime / 100f, warm = index % 2 == 0) }
            sparks.forEach(world::addSpark)

            assertEquals(sparks, world.sparks)
            world.removeExpiredSparks()
            assertEquals(sparks.filter { it.life > 0f }, world.sparks)
        }
    }

    @Test fun drainingKeepsEveryEventInOrderIncludingRepeatedEvents() {
        checkProperty(
            seed = 109,
            cases = 100,
            generate = { random ->
                val repeated = GameEvent.entries.random(random)
                listOf(repeated, repeated) + List(random.nextInt(0, 13)) { GameEvent.entries.random(random) }
            },
        ) { events ->
            val world = World()
            events.forEach(world::recordEvent)
            assertEquals(events, world.takeEvents())
            assertTrue(world.takeEvents().isEmpty())
        }
    }

    private fun assertPulseInvariant(
        world: World,
        step: String,
    ) {
        assertTrue(world.pulses.size <= 1, step)
        val pendingWalls = world.walls.filter { it.pulsePending }.map { it.id }
        assertEquals(world.pulses.map { it.targetId }, pendingWalls, step)
    }

    private fun randomLayout(random: Random): WorldLayout =
        WorldLayout(walls = List(random.nextInt(0, 9)) { index -> randomWall(random, 260f + 650f * index) })

    private fun randomOpeningLayout(random: Random): WorldLayout {
        val layout = randomLayout(random)
        val boss =
            when (random.nextInt(3)) {
                0 -> null
                1 -> OpeningBoss.Calm(BossKind.entries.random(random))
                else -> OpeningBoss.Enraged(EnrageableBoss.entries.random(random))
            }
        return layout.copy(boss = boss)
    }

    private fun randomWall(
        random: Random,
        x: Float,
    ): WallPlacement =
        WallPlacement(
            x,
            center = random.nextInt(220, 481).toFloat(),
            opened = random.nextBoolean(),
            gust =
                if (random.nextBoolean()) {
                    GustPlacement(x - GameCore.GUST_RECOVERY_DISTANCE - GameCore.GUST_WIDTH, if (random.nextBoolean()) 1 else -1)
                } else {
                    null
                },
        )

    private fun randomPulseScenario(random: Random): PulseScenario {
        val target = randomWall(random, x = random.nextInt(200, 331).toFloat()).copy(opened = false)
        val actions =
            buildList {
                if (random.nextBoolean()) add(PulseAction.CLEAN_UP)
                add(PulseAction.MOVE_WALL_OFFSCREEN)
                repeat(random.nextInt(1, 5)) { add(PulseAction.CLEAN_UP) }
                add(if (random.nextBoolean()) PulseAction.REMOVE_PULSE else PulseAction.CLEAR_SKY)
                add(PulseAction.CLEAN_UP)
            }
        return PulseScenario(WorldLayout(walls = listOf(target)), actions)
    }

    private data class PulseScenario(
        val layout: WorldLayout,
        val actions: List<PulseAction>,
    )

    private enum class PulseAction { MOVE_WALL_OFFSCREEN, CLEAN_UP, REMOVE_PULSE, CLEAR_SKY }
}
