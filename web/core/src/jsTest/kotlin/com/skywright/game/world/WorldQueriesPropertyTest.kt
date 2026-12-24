package com.skywright.game.world

import com.skywright.game.AimTargetKind
import com.skywright.game.BossFight
import com.skywright.game.BossKind
import com.skywright.game.BossState
import com.skywright.game.CalmBoss
import com.skywright.game.GamePhase
import com.skywright.game.Moth
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.WallMovement
import com.skywright.game.WallPlacement
import com.skywright.game.World
import com.skywright.game.WorldLayout
import com.skywright.game.checkProperty
import com.skywright.game.flyTo
import com.skywright.game.placeAt
import com.skywright.game.recharge
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

class WorldQueriesPropertyTest {
    @Test fun theFirstVisibleClosedWallIsTheTarget() {
        checkProperty(seed = 15, cases = 100, generate = ::randomTargetWall) { candidate ->
            val placements =
                listOf(
                    candidate.copy(x = Moth.X + Moth.RADIUS),
                    candidate.copy(x = candidate.x - 1f, opened = true),
                    candidate,
                    candidate.copy(x = Playfield.WIDTH),
                    candidate.copy(x = Playfield.WIDTH + 1f),
                )
            val world = World(WorldLayout(walls = placements))
            val first = world.walls[2]
            val atFarEdge = world.walls[3]

            assertSame(first, world.targetWall())
            first.cut(candidate.center)
            assertSame(atFarEdge, world.targetWall())
            atFarEdge.cut(candidate.center)
            assertNull(world.targetWall())

            val justAhead = World(WorldLayout(walls = listOf(placements.first().copy(x = placements.first().x + 1f))))
            assertSame(justAhead.walls.single(), justAhead.targetWall())
        }
    }

    @Test fun theBossIsATargetOnlyWhenHittableAndNoWallTakesPriority() {
        checkProperty(seed = 23, cases = 40, generate = { BossKind.entries.random(it) }) { kind ->
            val world = World(WorldLayout(boss = OpeningBoss.Calm(kind)))
            val boss = assertNotNull(world.boss)

            assertNull(world.aimTarget(), "The boss starts out of range")
            boss.advanceTo(BossState.HOVER)
            assertEquals(AimTargetKind.BOSS, world.aimTarget()?.kind)
            world.addWall(WallPlacement(230f, 350f))
            assertEquals(AimTargetKind.WALL, world.aimTarget()?.kind, "The visible closed wall has priority")
            world.walls.single().cut(350f)
            assertEquals(AimTargetKind.BOSS, world.aimTarget()?.kind, "Opening the wall exposes the boss")
            boss.advanceTo(BossState.SWOOP)
            assertNull(world.aimTarget(), "Diving makes the boss untargetable")
        }
    }

    @Test fun firingRequiresActivePlayAReadyShotAndAnAvailableTarget() {
        checkProperty(
            seed = 37,
            cases = 100,
            generate = { random -> FiringScenario(randomTargetWall(random), random.nextInt(0, 89) / 100f, random.nextBoolean()) },
        ) { (placement, rechargedFor, targetsBoss) ->
            val opener = if (targetsBoss) OpeningBoss.Calm(CalmBoss.GREY_OWL) else null

            fun newWorld() =
                World(WorldLayout(walls = listOf(placement.copy(opened = targetsBoss)), boss = opener)).apply {
                    boss?.advanceTo(BossState.HOVER)
                }

            for (phase in GamePhase.entries) {
                val world = newWorld().apply { flyTo(phase) }
                assertEquals(phase == GamePhase.PLAYING, world.canFire(), "phase $phase")
            }
            val world = newWorld().apply { begin() }
            world.moth.startRecharge()
            world.moth.advance(rechargedFor)
            assertFalse(world.canFire(), "recharging")
            world.recharge()
            assertTrue(world.canFire())

            val wall = world.walls.single()
            assertTrue(world.fire())
            assertSame(if (targetsBoss) world.boss else wall, world.pulse?.target)
            world.recharge()
            assertFalse(world.canFire(), "pulse in flight")
            world.endPulse()
            assertTrue(world.canFire())

            val openSky = World(WorldLayout(walls = listOf(placement.copy(opened = true)))).apply { begin() }
            assertFalse(openSky.canFire(), "no target")
        }
    }

    @Test fun aimingAtWallsUsesTheirPositionAndCurrentWeakBand() {
        checkProperty(seed = 52, cases = 100, generate = ::randomTargetWall) { placement ->
            val drifting = placement.copy(movement = WallMovement.DriftUntilCut(placement.weakHalfHeight + 16f), driftPhase = 1.57f)
            val world = World(WorldLayout(walls = listOf(drifting)))
            val wall = world.walls.single()
            val center = wall.weakCenter
            val halfHeight = placement.weakHalfHeight

            assertEquals(placement.x, world.aimTarget()?.x)
            assertFalse(world.alignedAt(placement.center), "The wall has drifted away from its original center")
            for (direction in listOf(-1, 1)) {
                assertTrue(world.alignedAt(center + direction * (halfHeight - 1f)))
                assertFalse(world.alignedAt(center + direction * (halfHeight + 1f)))
            }

            val stationary = World(WorldLayout(walls = listOf(placement)))
            assertTrue(stationary.alignedAt(placement.center - halfHeight))
            assertTrue(stationary.alignedAt(placement.center + halfHeight))
        }
    }

    @Test fun aimingFallsBackToTheBossAndClearsWhenThereIsNoTarget() {
        checkProperty(seed = 64, cases = 40, generate = { BossKind.entries.random(it) }) { kind ->
            val wall = WallPlacement(230f, 180f, weakHalfHeight = 24f)
            val world = World(WorldLayout(walls = listOf(wall), boss = OpeningBoss.Calm(kind)))
            val boss = assertNotNull(world.boss)
            boss.advanceTo(BossState.HOVER)

            assertEquals(wall.x, world.aimTarget()?.x)
            assertFalse(world.alignedAt(boss.y), "The wall has aiming priority")
            world.walls.single().cut(wall.center)

            assertEquals(boss.x - boss.radius, world.aimTarget()?.x)
            for (direction in listOf(-1, 1)) {
                assertTrue(world.alignedAt(boss.y + direction * (boss.hitRadius - 1f)))
                assertFalse(world.alignedAt(boss.y + direction * (boss.hitRadius + 1f)))
            }

            boss.advanceTo(BossState.SWOOP)
            assertNull(world.aimTarget()?.x)
            assertFalse(world.alignedAt(boss.y))
        }
    }

    private fun randomTargetWall(random: Random): WallPlacement =
        WallPlacement(
            x = random.nextInt(120, 350).toFloat(),
            center = random.nextInt(220, 481).toFloat(),
            weakHalfHeight = random.nextInt(12, 45).toFloat(),
        )

    private fun World.alignedAt(y: Float): Boolean {
        moth.placeAt(y)
        return aimTarget()?.aligned == true
    }

    private fun BossFight.advanceTo(expected: BossState) {
        repeat(360) {
            if (state == expected) return
            update(1f / 60f, mothY = 350f)
        }
        fail("${kind.id} did not reach $expected from its test setup, ended in $state")
    }

    private data class FiringScenario(
        val wall: WallPlacement,
        val rechargedFor: Float,
        val targetsBoss: Boolean,
    )
}
