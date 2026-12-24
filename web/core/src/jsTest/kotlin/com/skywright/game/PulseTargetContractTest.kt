package com.skywright.game

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** What every kind of target promises a burst, whichever one it is. */
class PulseTargetContractTest {
    @Test fun aBurstShortOfWhereTheGuideSaysItArrivesIsInFlightAndChangesNothing() {
        checkProperty(seed = 211, cases = 200, generate = ::randomTarget) { case ->
            val target = case.make()
            val arrival = target.aimFrom(350f).x
            val before = target.toString()

            assertEquals(PulseResult.InFlight, target.receivePulse(arrival - case.shortBy, case.pulseY))

            assertEquals(before, target.toString())
        }
    }

    @Test fun aBurstLandsWhereTheGuideSaysItArrivesExactlyWhenTheGuideSaysItIsAligned() {
        checkProperty(seed = 223, cases = 200, generate = ::randomTarget) { case ->
            val target = case.make()
            val aim = target.aimFrom(case.pulseY)
            val before = target.toString()

            val result = target.receivePulse(aim.x, case.pulseY)

            if (aim.aligned) {
                assertIs<PulseResult.Hit>(result)
                assertNotEquals(before, target.toString(), "A hit changes its target")
            } else {
                val miss = assertIs<PulseResult.Miss>(result)
                assertTrue(miss.x <= GameCore.WIDTH, "The miss shows on screen: $miss")
                assertTrue(miss.y in GameCore.TOP..GameCore.BOTTOM, "The miss shows in the sky: $miss")
            }
        }
    }

    @Test fun aHitReportsWhatItDidToTheTarget() {
        checkProperty(seed = 227, cases = 100, generate = ::randomTarget) { case ->
            val target = case.make()
            val pulseY = case.alignedY()

            val hit = assertIs<PulseResult.Hit>(target.receivePulse(target.aimFrom(pulseY).x, pulseY))

            when (target) {
                is Wall -> {
                    assertEquals(GameEvent.OPEN, hit.event)
                    assertEquals(target.gapCenter, hit.y, "Sparks fly from the doorway")
                    assertEquals(target.x, hit.x)
                }
                is BossFight -> {
                    assertEquals(GameEvent.BOSS_HIT, hit.event)
                    assertEquals(pulseY, hit.y, "Sparks fly from where the burst struck")
                    assertEquals(target.x, hit.x)
                }
                else -> error("Unknown target: $target")
            }
        }
    }

    @Test fun aBurstThatReachesAWallItCanNoLongerCutIsSpentAndChangesNothing() {
        checkProperty(
            seed = 229,
            cases = 100,
            generate = { random -> random.nextInt(58, 661).toFloat() to random.nextBoolean() },
        ) { (pulseY, alreadyOpen) ->
            // An open wall ahead of the moth, or a closed one already too close to open.
            val placement =
                if (alreadyOpen) {
                    WallPlacement(300f, 350f, opened = true)
                } else {
                    WallPlacement(GameCore.BIRD_X + GameCore.BIRD_RADIUS, 350f)
                }
            val wall = World(WorldLayout(walls = listOf(placement))).walls.single()
            val before = wall.toString()

            assertEquals(PulseResult.Spent, wall.receivePulse(wall.x, pulseY))

            assertEquals(before, wall.toString())
        }
    }

    @Test fun aBurstThatReachesABirdItCannotHitMissesOnScreen() {
        checkProperty(
            seed = 233,
            cases = 100,
            generate = { random -> BossKind.entries.random(random) to random.nextInt(-40, 761).toFloat() },
        ) { (kind, pulseY) ->
            // A bird still flying in is beyond the edge of the screen and out of reach.
            val bird = BossFight(kind)
            assertTrue(bird.x > GameCore.WIDTH && !bird.hittable())
            val before = bird.toString()

            val miss = assertIs<PulseResult.Miss>(bird.receivePulse(bird.aimFrom(pulseY).x, pulseY))

            assertEquals(GameCore.WIDTH, miss.x)
            assertTrue(miss.y in GameCore.TOP..GameCore.BOTTOM, "The miss shows in the sky: $miss")
            assertEquals(before, bird.toString())
        }
    }

    private fun randomTarget(random: Random): TargetCase =
        if (random.nextBoolean()) {
            WallCase(
                x = random.nextInt(120, 361).toFloat(),
                center = random.nextInt(180, 541).toFloat(),
                halfHeight = random.nextInt(20, 81).toFloat(),
                driftPhase = random.nextInt(0, 63) / 10f,
                drifts = random.nextBoolean(),
                pulseY = random.nextInt(-40, 761).toFloat(),
                shortBy = random.nextInt(1, 60).toFloat(),
            )
        } else {
            BirdCase(
                kind = BossKind.entries.random(random),
                pulseY = random.nextInt(-40, 761).toFloat(),
                shortBy = random.nextInt(1, 60).toFloat(),
            )
        }

    private sealed interface TargetCase {
        val pulseY: Float
        val shortBy: Float

        fun make(): PulseTarget

        /** A height a burst lands from on this target, away from the target's own center. */
        fun alignedY(): Float
    }

    private data class WallCase(
        val x: Float,
        val center: Float,
        val halfHeight: Float,
        val driftPhase: Float,
        val drifts: Boolean,
        override val pulseY: Float,
        override val shortBy: Float,
    ) : TargetCase {
        private fun movement() = if (drifts) WallMovement.DriftUntilCut(30f) else WallMovement.Stationary

        override fun make() =
            World(
                WorldLayout(
                    walls = listOf(WallPlacement(x, center, weakHalfHeight = halfHeight, movement = movement(), driftPhase = driftPhase)),
                ),
            ).walls.single()

        override fun alignedY() = make().let { it.weakCenter + it.weakHalfHeight / 2f }
    }

    private data class BirdCase(
        val kind: BossKind,
        override val pulseY: Float,
        override val shortBy: Float,
    ) : TargetCase {
        override fun make() =
            BossFight(kind).apply {
                repeat(600) { if (state != BossState.HOVER) update(1f / 60f, mothY = 350f) }
            }

        override fun alignedY() = make().let { it.y + it.hitRadius / 2f }
    }
}
