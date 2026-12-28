package com.skywright.game

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** What a fight promises whichever bird is flying and whenever the bursts land. */
class BossFightPropertyTest {
    private val step = 1f / 60f

    @Test fun anyFightEndsInHitsAtMostOneEnrageAndThenADefeat() {
        checkProperty(seed = 151, cases = 60, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            val random = Random(fight.flightSeed)
            val blows = mutableListOf<GameEvent>()
            while (!boss.defeated) {
                repeat(random.nextInt(0, 90)) { boss.update(step, fight.mothY) }
                boss.flyUntilHittable(fight.mothY)
                val health = boss.health
                blows += assertNotNull(boss.strike(boss.y))
                assertEquals(health - 1, boss.health, "Each blow costs one health")
            }
            assertEquals(expectedBlows(fight.kind), blows)
        }
    }

    @Test fun aVolleyLeavesEachBirdsOpeningClearAndNoWiderThanItsSpacingAllows() {
        checkProperty(
            seed = 167,
            cases = 200,
            generate = { random ->
                val kind = BossKind.entries.random(random)
                val enraged = kind is EnrageableBoss && random.nextBoolean()
                val gap = random.nextInt((Playfield.TOP + 100f).toInt(), (Playfield.BOTTOM - 100f).toInt() + 1).toFloat()
                Triple(kind, enraged, gap)
            },
        ) { (kind, enraged, gap) ->
            val boss = BossFight(kind)
            if (enraged) boss.provoke()
            val tuning =
                when (kind) {
                    is CalmBoss -> kind.tuning
                    is EnrageableBoss -> kind.tuning
                }
            val half = (if (enraged) tuning.enragedVolleyGap else tuning.volleyGap) / 2f
            val heights = boss.volleyHeights(gap)
            val above = heights.filter { it < gap }.maxOrNull()
            val below = heights.filter { it > gap }.minOrNull()

            // The whole opening is clear of every blast's edge...
            assertTrue(heights.all { abs(it - gap) - BossFight.SHOT_RADIUS >= half }, "$heights around $gap")
            // ...and the nearest blasts on each side sit within one lane of it, so the bird's gap decides the opening.
            above?.let { assertTrue(gap - it - BossFight.SHOT_RADIUS <= half + BossFight.VOLLEY_SPACING, "above at $it") }
            below?.let { assertTrue(it - gap - BossFight.SHOT_RADIUS <= half + BossFight.VOLLEY_SPACING, "below at $it") }
            assertTrue(2f * half > 2f * Moth.RADIUS * 3f, "A ${2f * half} opening leaves the moth room to move")
        }
    }

    @Test fun phasesBeginAtTheirHealthAndOnlyTheEnrageRoars() {
        val phased = EnrageableBoss.entries.filter { it.phases.isNotEmpty() }
        checkProperty(seed = 197, cases = 40, generate = { randomFight(it).copy(kind = phased.random(it), provoked = false) }) { fight ->
            val kind = fight.kind as EnrageableBoss
            val boss = BossFight(kind)
            val random = Random(fight.flightSeed)
            while (!boss.defeated) {
                repeat(random.nextInt(0, 90)) { boss.update(step, fight.mothY) }
                boss.flyUntilHittable(fight.mothY)
                val event = assertNotNull(boss.strike(boss.y))
                if (boss.defeated) break
                assertEquals(kind.phases.count { boss.health <= it.health }, boss.phase, "Phases reached at ${boss.health} HP")
                val retreat = kind.phases.firstOrNull { it.health == boss.health }?.retreat
                when {
                    boss.health == kind.enrageAt -> {
                        assertEquals(GameEvent.BOSS_ENRAGE, event)
                        assertEquals(BossState.ENRAGE, boss.state)
                    }
                    retreat != null -> {
                        assertEquals(GameEvent.BOSS_HIT, event)
                        assertEquals(BossState.RETREAT, boss.state, "A calm retreat leaves at once")
                        assertFalse(boss.enraged)
                        assertTrue(boss.shots.isEmpty(), "A retreating bird takes its blasts with it")
                    }
                    else -> assertEquals(GameEvent.BOSS_HIT, event)
                }
                if (retreat != null) assertEquals(retreat, boss.retreat)
            }
        }
    }

    @Test fun aBurstThatMissesChangesNothing() {
        checkProperty(seed = 157, cases = 100, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            val random = Random(fight.flightSeed)
            repeat(random.nextInt(0, 600)) { boss.update(step, fight.mothY) }
            val before = boss.snapshot()

            assertNull(boss.strike(boss.y + boss.hitRadius + 1f))
            assertNull(boss.strike(boss.y - boss.hitRadius - 1f))

            assertEquals(before, boss.snapshot())
        }
    }

    @Test fun aBurstCannotLandWhileTheBirdIsUnhittable() {
        checkProperty(seed = 163, cases = 60, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            val random = Random(fight.flightSeed)
            repeat(random.nextInt(0, 900)) {
                boss.update(step, fight.mothY)
                if (!boss.hittable()) {
                    val before = boss.snapshot()
                    assertNull(boss.strike(boss.y), "in ${boss.state}")
                    assertEquals(before, boss.snapshot())
                }
            }
        }
    }

    @Test fun flyingOnlyReportsAttacksNeverTheResultOfABlow() {
        val attacks = setOf(GameEvent.BOSS_CRY, GameEvent.BOSS_CHARGE, GameEvent.BOSS_FIRE, GameEvent.BOSS_PULSE)
        checkProperty(seed = 167, cases = 40, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            if (fight.provoked) boss.provoke()
            repeat(1_800) {
                val reported = boss.update(step, fight.mothY).events
                assertTrue(reported.all { it in attacks }, "$reported")
            }
        }
    }

    @Test fun onlyCalmBirdsThatStirTheWindRaiseDrafts() {
        val windy = setOf(EnrageableBoss.NIGHT_RAVEN, EnrageableBoss.NIGHTJAR)
        checkProperty(seed = 173, cases = 40, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            if (fight.provoked) boss.provoke()
            val raised = List(1_800) { boss.update(step, fight.mothY) }.count { it.raisesDraft }
            if (fight.kind in windy && !fight.provoked) {
                assertTrue(raised > 0)
            } else {
                assertEquals(0, raised)
            }
        }
    }

    @Test fun eachRetreatOpensItsGauntletOnceAndInOrder() {
        checkProperty(seed = 179, cases = 40, generate = ::randomFight) { fight ->
            val boss = BossFight(fight.kind)
            val opened = mutableListOf<Retreat?>()
            var ticks = 0
            while (!boss.defeated) {
                if (ticks++ > 60_000) fail("${fight.kind.id} never fell, ended in ${boss.state}")
                val stepped = boss.update(step, fight.mothY)
                if (stepped.opensGauntlet) {
                    assertEquals(BossState.GAUNTLET, boss.state)
                    assertFalse(boss.hittable(), "A bird away on a retreat can't be hit")
                    opened += boss.retreat
                }
                // Stay a while, so a gauntlet reported on every tick in it would show up here.
                if (boss.state == BossState.GAUNTLET && boss.stateTime >= 0.5f) boss.finishGauntlet()
                if (boss.hittable()) boss.strike(boss.y)
            }
            assertEquals<List<Retreat?>>((fight.kind as? EnrageableBoss)?.retreats.orEmpty(), opened)
        }
    }

    @Test fun aVolleyOpensInsideTheSkyAndTheWayTheDraftPushes() {
        checkProperty(
            seed = 181,
            cases = 300,
            generate = { random ->
                Volley(
                    mothY = random.nextInt(58, 661).toFloat(),
                    draft = random.nextInt(-1, 2),
                    distance = listOf(BossFight.VOLLEY_SHIFT, BossFight.FOLLOW_UP_VOLLEY_SHIFT).random(random),
                )
            },
        ) { (mothY, draft, distance) ->
            val gap = volleyGapFor(mothY, draft, distance)

            val lowestGap = Playfield.TOP + 100f
            val highestGap = Playfield.BOTTOM - 100f
            assertTrue(gap in lowestGap..highestGap, "The opening stays inside the sky: $gap")
            if (gap > lowestGap && gap < highestGap) assertEquals(distance, abs(gap - mothY), "The moth moves the full distance")
            if (draft < 0) assertTrue(gap <= maxOf(mothY, lowestGap), "The opening is the way an updraft pushes")
            if (draft > 0) assertTrue(gap >= minOf(mothY, highestGap), "The opening is the way a downdraft pushes")
            if (draft == 0 && mothY > BossFight.HOME_Y) assertTrue(gap <= mothY, "A low moth climbs to the opening")
            if (draft == 0 && mothY < BossFight.HOME_Y) assertTrue(gap >= mothY, "A high moth drops to the opening")
        }
    }

    @Test fun aBlastFliesAtFullSpeedTowardTheMothsHeightInsideTheSky() {
        checkProperty(
            seed = 191,
            cases = 300,
            generate = { random ->
                Blast(
                    fromX = random.nextInt(160, 400).toFloat(),
                    fromY = random.nextInt(60, 660).toFloat(),
                    mothY = random.nextInt(-100, 821).toFloat(),
                )
            },
        ) { (fromX, fromY, mothY) ->
            val (vx, vy) = blastVelocity(fromX, fromY, mothY)

            assertTrue(vx < 0f, "A blast flies toward the moth")
            assertEquals(BossFight.BLAST_SPEED, hypot(vx, vy), 0.01f)
            val aimedAt = mothY.coerceIn(Playfield.TOP + BossFight.SHOT_RADIUS, Playfield.BOTTOM - BossFight.SHOT_RADIUS)
            val crossesAt = fromY + vy * (Moth.X - fromX) / vx
            assertEquals(aimedAt, crossesAt, 0.01f)
        }
    }

    private fun expectedBlows(kind: BossKind): List<GameEvent> {
        val beforeDefeat = List(kind.health - 1) { GameEvent.BOSS_HIT }.toMutableList()
        if (kind is EnrageableBoss) beforeDefeat[kind.health - kind.enrageAt - 1] = GameEvent.BOSS_ENRAGE
        return beforeDefeat + GameEvent.BOSS_DOWN
    }

    private fun BossFight.flyUntilHittable(mothY: Float) {
        repeat(6_000) {
            if (hittable()) return
            if (state == BossState.GAUNTLET) finishGauntlet()
            update(step, mothY)
        }
        fail("${kind.id} never became hittable, ended in $state")
    }

    private fun BossFight.snapshot() = listOf(state, health, hitFlash, stateTime, enraged, charging, x, y, shots.size)

    private fun randomFight(random: Random) =
        Fight(
            kind = BossKind.entries.random(random),
            mothY = random.nextInt(100, 621).toFloat(),
            provoked = random.nextBoolean(),
            flightSeed = random.nextInt(),
        )

    private data class Volley(
        val mothY: Float,
        val draft: Int,
        val distance: Float,
    )

    private data class Blast(
        val fromX: Float,
        val fromY: Float,
        val mothY: Float,
    )

    private data class Fight(
        val kind: BossKind,
        val mothY: Float,
        val provoked: Boolean,
        val flightSeed: Int,
    )
}
