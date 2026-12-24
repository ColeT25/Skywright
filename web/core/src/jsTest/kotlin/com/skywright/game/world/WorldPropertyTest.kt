package com.skywright.game.world

import com.skywright.game.BossKind
import com.skywright.game.BossState
import com.skywright.game.EnrageableBoss
import com.skywright.game.GamePhase
import com.skywright.game.GustPlacement
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.Wall
import com.skywright.game.WallPlacement
import com.skywright.game.WindGust
import com.skywright.game.World
import com.skywright.game.WorldLayout
import com.skywright.game.assertInvariants
import com.skywright.game.checkProperty
import com.skywright.game.fadedTo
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
            assertNull(world.pulse)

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

    @Test fun generatedLayoutsPlaceEachWallAndItsDraft() {
        checkProperty(seed = 41, cases = 200, generate = ::randomLayout) { layout ->
            val world = World(layout)
            assertEquals(layout.walls.size, world.walls.size)

            val expectedGusts =
                layout.walls.zip(world.walls).mapNotNull { (placement, wall) ->
                    assertEquals(placement.x, wall.x)
                    assertEquals(if (placement.opened) placement.center else null, wall.gapCenter)
                    placement.gust?.let { it.x to it.direction }
                }
            assertEquals(expectedGusts, world.gusts.map { it.x to it.direction })
        }
    }

    @Test fun generatedCleanupSequencesKeepWallPulsesAndPendingTargetsInSync() {
        checkProperty(seed = 92, cases = 200, generate = ::randomPulseScenario) { scenario ->
            val world = World(scenario.layout)
            val target = world.walls.single()
            world.begin()
            assertTrue(world.fire())
            world.assertInvariants("after firing")

            for ((index, action) in scenario.actions.withIndex()) {
                when (action) {
                    PulseAction.MOVE_WALL_OFFSCREEN -> world.scrollSky(target.x + 100f, dt = 0f)
                    PulseAction.CLEAN_UP -> world.removeSpentObstacles()
                    PulseAction.END_PULSE -> world.endPulse()
                    PulseAction.CLEAR_SKY -> world.clearSky()
                }
                world.assertInvariants("after action ${index + 1} ($action)")
            }

            assertNull(world.pulse)
            assertTrue(world.walls.isEmpty())
            assertFalse(world.isPulseTarget(target))
        }
    }

    @Test fun cleanupRemovesOnlyWallsAndDraftsCompletelyPastTheLine() {
        checkProperty(
            seed = 97,
            cases = 100,
            generate = { it.nextInt(8, 161).toFloat() },
        ) { gustWidth ->
            val wallAtLine = World.OFFSCREEN_X - Wall.WIDTH
            val world =
                World(
                    WorldLayout(walls = listOf(wallAtLine - 0.5f, wallAtLine, wallAtLine + 0.5f).map { WallPlacement(it, 350f) }),
                )
            val gustAtLine = World.OFFSCREEN_X - gustWidth
            val pastLine = WindGust(gustAtLine - 0.5f, gustWidth, 1)
            val atLine = WindGust(gustAtLine, gustWidth, -1)
            val faded = WindGust(Playfield.WIDTH, gustWidth, 1).fadedTo(0f)
            val fading = WindGust(Playfield.WIDTH, gustWidth, -1).fadedTo(0.01f)
            listOf(pastLine, atLine, faded, fading).forEach(world::addGust)

            world.removeSpentObstacles()

            assertEquals(listOf(wallAtLine, wallAtLine + 0.5f), world.walls.map { it.x })
            assertEquals(listOf(atLine, fading), world.gusts)
        }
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
                    GustPlacement(x - WallPlacement.GUST_RECOVERY_DISTANCE - WindGust.DEFAULT_WIDTH, if (random.nextBoolean()) 1 else -1)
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
                add(if (random.nextBoolean()) PulseAction.END_PULSE else PulseAction.CLEAR_SKY)
                add(PulseAction.CLEAN_UP)
            }
        return PulseScenario(WorldLayout(walls = listOf(target)), actions)
    }

    private data class PulseScenario(
        val layout: WorldLayout,
        val actions: List<PulseAction>,
    )

    private enum class PulseAction { MOVE_WALL_OFFSCREEN, CLEAN_UP, END_PULSE, CLEAR_SKY }
}
