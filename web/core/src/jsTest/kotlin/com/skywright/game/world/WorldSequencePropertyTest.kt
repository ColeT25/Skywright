package com.skywright.game.world

import com.skywright.game.BossKind
import com.skywright.game.GustPlacement
import com.skywright.game.Moth
import com.skywright.game.Wall
import com.skywright.game.WallPlacement
import com.skywright.game.WindGust
import com.skywright.game.World
import com.skywright.game.assertInvariants
import com.skywright.game.checkProperty
import com.skywright.game.recharge
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Applies generated sequences of operations to a [World], reaching orderings that
 * real flights rarely do. Each operation checks what it alone promises, then the
 * world's invariants must still hold. Exact rules have their own focused tests.
 */
class WorldSequencePropertyTest {
    @Test fun anySequenceOfOperationsKeepsTheWorldConsistent() {
        checkProperty(seed = 131, cases = 300, generate = ::randomOperations) { operations ->
            val world = World()
            world.begin()
            for ((index, operation) in operations.withIndex()) {
                apply(operation, world)
                world.assertInvariants("after operation ${index + 1} ($operation)")
            }
        }
    }

    private fun apply(
        operation: Operation,
        world: World,
    ) {
        val wallsBefore = world.walls.toList()
        val gustsBefore = world.gusts.toList()
        val pulse = world.pulse
        val targetWall = pulse?.target as? Wall
        when (operation) {
            is Operation.AddWall -> {
                val x = (wallsBefore.lastOrNull()?.x ?: Moth.X) + operation.spacing
                val gustX = x - WallPlacement.GUST_RECOVERY_DISTANCE - WindGust.DEFAULT_WIDTH
                val gust = operation.gustDirection?.let { GustPlacement(gustX, it) }
                world.addWall(WallPlacement(x, operation.center, opened = operation.opened, gust = gust))

                assertEquals(wallsBefore, world.walls.dropLast(1))
                val added = world.walls.last()
                assertEquals(x, added.x)
                assertEquals(if (operation.opened) operation.center else null, added.gapCenter)
                assertEquals(
                    gustsBefore.map { it.x to it.direction } + listOfNotNull(gust?.let { it.x to it.direction }),
                    world.gusts.map { it.x to it.direction },
                )
            }
            is Operation.AddBossGust -> {
                world.addBossGust(operation.direction)

                assertEquals(gustsBefore, world.gusts.dropLast(1))
                assertEquals(operation.direction, world.gusts.last().direction)
            }
            Operation.Fire -> {
                val couldFire = world.canFire()
                val aim = world.aimTarget()

                assertEquals(couldFire, world.fire())

                if (couldFire) {
                    val fired = assertNotNull(world.pulse)
                    assertEquals(aim, fired.target.aimFrom(world.moth.y), "A burst flies at what the aim guide showed")
                    assertEquals(world.moth.y, fired.y)
                    assertTrue(world.moth.shotCooldown > 0f, "Firing starts the recharge")
                } else {
                    assertSame(pulse, world.pulse)
                }
            }
            Operation.Recharge -> world.recharge()
            Operation.EndPulse -> {
                world.endPulse()

                assertNull(world.pulse)
                if (targetWall != null) assertFalse(world.isPulseTarget(targetWall), "Ending a pulse releases its target")
            }
            is Operation.BringBoss ->
                if (world.boss == null) {
                    world.spawnBoss(operation.kind)
                    val boss = assertNotNull(world.boss)
                    repeat(600) { if (!boss.hittable()) boss.update(1f / 60f, mothY = 350f) }
                    assertTrue(boss.hittable(), "${operation.kind.id} settles where a burst can reach it")
                }
            is Operation.Scroll -> {
                world.scrollSky(operation.distance, dt = 0f)
            }
            Operation.CleanUp -> {
                world.removeSpentObstacles()

                assertEquals(wallsBefore.filter { it in world.walls }, world.walls, "Cleanup only removes walls")
                assertEquals(gustsBefore.filter { it in world.gusts }, world.gusts, "Cleanup only removes drafts")
                if (targetWall != null) assertTrue(targetWall in world.walls, "Cleanup keeps the pulse's target")
                assertSame(pulse, world.pulse, "Cleanup leaves the pulse flying")
            }
            Operation.ClearSky -> {
                world.clearSky()

                assertTrue(world.walls.isEmpty() && world.gusts.isEmpty())
                assertNull(world.pulse)
            }
        }
    }

    private fun randomOperations(random: Random): List<Operation> =
        List(random.nextInt(1, 61)) {
            when (random.nextInt(13)) {
                0, 1, 2 ->
                    Operation.AddWall(
                        spacing = random.nextInt(0, 401).toFloat(),
                        center = random.nextInt(220, 481).toFloat(),
                        opened = random.nextInt(4) == 0,
                        gustDirection = if (random.nextInt(3) == 0) random.nextDirection() else null,
                    )
                3 -> Operation.AddBossGust(random.nextDirection())
                4, 5 -> Operation.Fire
                6, 7 -> Operation.Recharge
                8 -> Operation.EndPulse
                9 -> Operation.Scroll(random.nextInt(0, 201).toFloat())
                10 -> Operation.CleanUp
                11 -> Operation.BringBoss(BossKind.entries.random(random))
                else -> if (random.nextInt(3) == 0) Operation.ClearSky else Operation.Scroll(random.nextInt(0, 201).toFloat())
            }
        }

    private fun Random.nextDirection(): Int = if (nextBoolean()) 1 else -1

    private sealed interface Operation {
        data class AddWall(
            val spacing: Float,
            val center: Float,
            val opened: Boolean,
            val gustDirection: Int?,
        ) : Operation

        data class AddBossGust(
            val direction: Int,
        ) : Operation

        data object Fire : Operation

        data object Recharge : Operation

        data class BringBoss(
            val kind: BossKind,
        ) : Operation

        data object EndPulse : Operation

        data class Scroll(
            val distance: Float,
        ) : Operation

        data object CleanUp : Operation

        data object ClearSky : Operation
    }
}
