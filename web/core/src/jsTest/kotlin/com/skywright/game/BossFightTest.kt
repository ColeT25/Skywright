package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BossFightTest {
    private val step = 1f / 60f

    /** Flies [boss] until [done], returning each step it took on the way. */
    private fun stepsUntil(
        boss: BossFight,
        mothY: Float = 400f,
        done: (BossFight) -> Boolean,
    ): List<BossStep> {
        val steps = mutableListOf<BossStep>()
        repeat(2_000) {
            if (done(boss)) return steps
            steps += boss.update(step, mothY)
        }
        error("Boss never reached the expected state: ${boss.state}")
    }

    /** Flies [boss] until [done], returning the events it reported on the way. */
    private fun runUntil(
        boss: BossFight,
        mothY: Float = 400f,
        done: (BossFight) -> Boolean,
    ): List<GameEvent> = stepsUntil(boss, mothY, done).flatMap { it.events }

    @Test fun entersThenHoversThenLocksOntoTheMothBeforeDiving() {
        val boss = BossFight(CalmBoss.GREY_OWL)
        assertEquals(BossState.ENTER, boss.state)
        assertFalse(boss.hittable(), "An off-screen boss cannot be hit")
        runUntil(boss) { it.state == BossState.HOVER }
        assertEquals(BossFight.HOME_X, boss.x)
        assertTrue(boss.hittable())
        val approach = runUntil(boss, mothY = 420f) { it.state == BossState.TELEGRAPH }
        assertEquals(420f, boss.targetY)
        assertEquals(listOf(GameEvent.BOSS_CRY), approach)
        runUntil(boss, mothY = 200f) { it.state == BossState.SWOOP }
        assertEquals(420f, boss.targetY, "The dive lane stays where it was telegraphed")
        assertFalse(boss.hittable(), "A diving boss cannot be hit")
        boss.update(step, 200f)
        assertEquals(420f, boss.y)
    }

    @Test fun diveCatchesAMothThatStaysInTheLane() {
        val boss = BossFight(EnrageableBoss.KESTREL)
        runUntil(boss, mothY = 300f) { it.state == BossState.SWOOP }
        var caught = false
        runUntil(boss, mothY = 300f) {
            caught = caught || it.touches(GameCore.BIRD_X, 300f, GameCore.BIRD_RADIUS)
            it.state != BossState.SWOOP
        }
        assertTrue(caught)
        assertFalse(boss.touches(GameCore.BIRD_X, 420f, GameCore.BIRD_RADIUS))
    }

    @Test fun doubleSwoopBirdsTelegraphAgainBeforeHovering() {
        val boss = BossFight(EnrageableBoss.KESTREL)
        runUntil(boss) { it.state == BossState.SWOOP }
        runUntil(boss) { it.state == BossState.RETURN }
        runUntil(boss) { it.state != BossState.RETURN }
        assertEquals(BossState.TELEGRAPH, boss.state)
        runUntil(boss) { it.state == BossState.RETURN }
        runUntil(boss) { it.state != BossState.RETURN }
        assertEquals(BossState.HOVER, boss.state)
    }

    @Test fun burstsOnlyLandNearTheBirdAndTheLastOneDefeatsIt() {
        val boss = BossFight(CalmBoss.GREY_OWL)
        runUntil(boss) { it.state == BossState.HOVER }
        assertNull(boss.strike(boss.y + boss.hitRadius + 1f))
        repeat(boss.kind.health - 1) { assertEquals(GameEvent.BOSS_HIT, boss.strike(boss.y)) }
        assertEquals(2, boss.damage)
        assertTrue(boss.hitFlash > 0f)
        assertEquals(GameEvent.BOSS_DOWN, boss.strike(boss.y))
        assertTrue(boss.defeated)
        assertFalse(boss.hittable())
        assertFalse(boss.touches(boss.x, boss.y, GameCore.BIRD_RADIUS), "A falling bird is harmless")
        runUntil(boss) { it.gone }
        assertTrue(boss.spin > 0f)
    }

    @Test fun largerBirdsAreSlowerAndEasierToHit() {
        val owl = BossFight(CalmBoss.GREY_OWL)
        val kestrel = BossFight(EnrageableBoss.KESTREL)
        assertTrue(owl.radius > kestrel.radius)
        assertTrue(owl.hitRadius > kestrel.hitRadius)
        assertTrue(CalmBoss.GREY_OWL.tuning.swoopSpeed < EnrageableBoss.KESTREL.tuning.swoopSpeed)
        assertEquals(BossFight.BASE_RADIUS * CalmBoss.GREY_OWL.scale, owl.radius)
    }

    @Test fun aChargedBlastFliesAtTheMothsHeightWhenItFires() {
        val boss = BossFight(CalmBoss.GREY_OWL)
        // The owl dives first, then blasts.
        runUntil(boss) { it.state == BossState.SWOOP }
        assertEquals(GameEvent.BOSS_CHARGE, runUntil(boss) { it.state == BossState.CHARGE }.last())
        assertEquals(BossMove.BLAST, boss.charging)
        assertEquals(0f, boss.chargeProgress)
        boss.update(step, 300f)
        assertTrue(boss.chargeProgress > 0f)
        assertEquals(GameEvent.BOSS_FIRE, runUntil(boss, mothY = 250f) { it.state != BossState.CHARGE }.last())
        assertEquals(BossState.HOVER, boss.state)
        assertEquals(null, boss.charging)
        val shot = boss.shots.single()
        // The blast leaves the beak, exactly where the charge was drawn...
        assertEquals(boss.x + BossFight.BEAK_X * boss.kind.scale, shot.x, 2f)
        assertEquals(boss.y + BossFight.BEAK_Y * boss.kind.scale, shot.y, 2f)
        assertTrue(boss.shotHits(shot.x, shot.y, GameCore.BIRD_RADIUS))
        // ...and is aimed at where the moth was when it fired.
        assertEquals(250f, shot.heightAt(GameCore.BIRD_X), 0.5f)
        assertEquals(BossFight.BLAST_SPEED, kotlin.math.sqrt(shot.vx * shot.vx + shot.vy * shot.vy), 0.1f)
        val startX = shot.x
        val startY = shot.y
        boss.update(0.1f, 250f)
        assertEquals(startX + shot.vx * 0.1f, shot.x, 0.01f)
        assertEquals(startY + shot.vy * 0.1f, shot.y, 0.01f)
        runUntil(boss) { it.shots.isEmpty() }
    }

    @Test fun hittingABirdWhileItChargesCancelsTheAttack() {
        val boss = BossFight(CalmBoss.GREY_OWL)
        runUntil(boss) { it.state == BossState.SWOOP }
        runUntil(boss) { it.state == BossState.CHARGE }
        assertEquals(GameEvent.BOSS_HIT, boss.strike(boss.y))
        assertEquals(BossState.HOVER, boss.state)
        assertEquals(null, boss.charging)
        assertTrue(boss.shots.isEmpty())
    }

    @Test fun theRavenChainsMovesWithoutHoveringBetweenThem() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        runUntil(boss) { it.state == BossState.SWOOP }
        var hovered = false
        runUntil(boss) {
            hovered = hovered || it.state == BossState.HOVER
            it.state == BossState.CHARGE
        }
        assertFalse(hovered, "The blast follows the dives directly")
        assertEquals(BossMove.BLAST, boss.charging)
        runUntil(boss) { it.state == BossState.HOVER }
        runUntil(boss) { it.state != BossState.HOVER }
        assertEquals(BossState.TELEGRAPH, boss.state)
        runUntil(boss) { it.state == BossState.CHARGE }
        assertEquals(BossMove.VOLLEY, boss.charging, "A volley follows the second set of dives")
        runUntil(boss) { it.state != BossState.CHARGE }
        assertEquals(BossState.HOVER, boss.state)
    }

    @Test fun theRavenIsLargeAndFastButHardToHit() {
        val raven = BossFight(EnrageableBoss.NIGHT_RAVEN)
        val kestrel = BossFight(EnrageableBoss.KESTREL)
        assertTrue(raven.radius > kestrel.radius)
        assertTrue(EnrageableBoss.NIGHT_RAVEN.tuning.swoopSpeed > EnrageableBoss.KESTREL.tuning.swoopSpeed)
        assertTrue(raven.hitRadius < raven.radius * BossFight.BASE_HIT_RADIUS / BossFight.BASE_RADIUS)
    }

    @Test fun enragedBirdsKeepChargingWhenHit() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        boss.provoke()
        runUntil(boss) { it.state == BossState.CHARGE }
        val move = boss.charging
        assertEquals(GameEvent.BOSS_HIT, boss.strike(boss.y))
        assertEquals(EnrageableBoss.NIGHT_RAVEN.enrageAt - 1, boss.health)
        assertEquals(BossState.CHARGE, boss.state, "The charge carries on")
        assertEquals(move, boss.charging)
        assertTrue(GameEvent.BOSS_FIRE in runUntil(boss) { it.state != BossState.CHARGE })
    }

    @Test fun volleysFillTheSkyExceptForAnOpeningAwayFromTheMoth() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        runUntil(boss) { it.state == BossState.SWOOP }
        runUntil(boss) { it.state == BossState.HOVER }
        runUntil(boss, mothY = 500f) { it.state == BossState.CHARGE }
        assertEquals(BossMove.VOLLEY, boss.charging)
        assertEquals(320f, boss.volleyGap)
        val heights = boss.volleyHeights()
        assertTrue(heights.size >= 9)
        assertTrue(heights.none { kotlin.math.abs(it - boss.volleyGap) < BossFight.VOLLEY_GAP / 2f })
        // Neighboring blasts overlap enough that the moth cannot slip between them.
        heights.zipWithNext().filter { (a, b) -> b - a < 100f }.forEach { (a, b) ->
            assertTrue(b - a - 2 * BossFight.SHOT_RADIUS < 2 * GameCore.BIRD_RADIUS)
        }
        runUntil(boss, mothY = 500f) { it.state != BossState.CHARGE }
        // Every blast bursts out of the beak, then fans out to its lane.
        val beakY = boss.shots.first().y
        assertTrue(boss.shots.all { it.y == beakY })
        assertEquals(heights, boss.shots.map { it.laneY })
        assertEquals(heights, boss.shots.map { it.heightAt(GameCore.BIRD_X) })
        repeat((BossFight.VOLLEY_FAN_SECONDS / step).toInt() + 2) { boss.update(step, 500f) }
        assertEquals(heights, boss.shots.map { it.y })
        assertTrue(boss.shots.all { it.vy == 0f })
        assertFalse(boss.shotHits(boss.shots.first().x, boss.volleyGap, GameCore.BIRD_RADIUS))
        assertTrue(boss.shotHits(boss.shots.first().x, 500f, GameCore.BIRD_RADIUS))
    }

    @Test fun theKestrelEnragesForItsLastHitAndAttacksFasterAndTwice() {
        val boss = BossFight(EnrageableBoss.KESTREL)
        runUntil(boss) { it.state == BossState.HOVER }
        repeat(2) { assertEquals(GameEvent.BOSS_HIT, boss.strike(boss.y)) }
        assertFalse(boss.enraged)
        assertEquals(1f, boss.tempo)
        assertEquals(GameEvent.BOSS_ENRAGE, boss.strike(boss.y))
        assertEquals(1, boss.health)
        assertTrue(boss.enraged)
        assertEquals(BossState.ENRAGE, boss.state)
        assertFalse(boss.hittable(), "The roar gives the player a moment to react")
        assertEquals(BossFight.ENRAGED_TEMPO, boss.tempo)
        runUntil(boss) { it.state == BossState.HOVER }
        assertEquals(1f, boss.fury, 0.02f)
        // The kestrel dives again, then fires its blast twice in a row while enraged.
        val events = runUntil(boss) { it.state == BossState.CHARGE } + runUntil(boss) { it.state != BossState.CHARGE }
        assertEquals(2, events.count { it == GameEvent.BOSS_FIRE })
        assertEquals(2, boss.shots.size)
        assertTrue(GameEvent.BOSS_PULSE in events, "An enraged bird's heartbeat keeps sounding")
    }

    @Test fun enragedWarningsNeverDropBelowTheMinimum() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        runUntil(boss) { it.state == BossState.HOVER }
        repeat(3) { boss.strike(boss.y) }
        assertTrue(boss.enraged)
        runUntil(boss) { it.state == BossState.HOVER }
        runUntil(boss) { it.state == BossState.TELEGRAPH }
        var realSeconds = 0f
        runUntil(boss) {
            if (it.state == BossState.TELEGRAPH) realSeconds += step
            it.state == BossState.SWOOP
        }
        assertTrue(realSeconds >= BossFight.MIN_WARNING - step, "$realSeconds")
        assertTrue(realSeconds < EnrageableBoss.NIGHT_RAVEN.tuning.telegraphSeconds, "Yet the raven's tempo still shortens it")
    }

    @Test fun provokingStartsTheFightEnragedButNotForCalmBirds() {
        val raven = BossFight(EnrageableBoss.NIGHT_RAVEN)
        raven.provoke()
        assertTrue(raven.enraged)
        assertEquals(EnrageableBoss.NIGHT_RAVEN.enrageAt, raven.health)
        val owl = BossFight(CalmBoss.GREY_OWL)
        owl.provoke()
        assertFalse(owl.enraged)
        assertEquals(CalmBoss.GREY_OWL.health, owl.health)
    }

    @Test fun furyFadesAfterTheBirdFalls() {
        val boss = BossFight(EnrageableBoss.KESTREL)
        runUntil(boss) { it.state == BossState.HOVER }
        repeat(3) { boss.strike(boss.y) }
        runUntil(boss) { it.state == BossState.HOVER }
        assertEquals(GameEvent.BOSS_DOWN, boss.strike(boss.y))
        assertTrue(boss.defeated)
        runUntil(boss) { it.fury == 0f }
    }

    @Test fun calmBirdsNeverEnrageAndDefeatClearsTheirBlasts() {
        val boss = BossFight(CalmBoss.GREY_OWL)
        runUntil(boss) { it.state == BossState.SWOOP }
        runUntil(boss) { it.state == BossState.CHARGE }
        runUntil(boss) { it.state == BossState.HOVER }
        assertTrue(boss.shots.isNotEmpty())
        val blows = List(CalmBoss.GREY_OWL.health) { boss.strike(boss.y) }
        assertFalse(GameEvent.BOSS_ENRAGE in blows)
        assertTrue(boss.defeated)
        assertTrue(boss.shots.isEmpty())
    }

    @Test fun aBirdDefeatedMidChargeStopsShowingTheCharge() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        boss.provoke()
        runUntil(boss) { it.charging == BossMove.VOLLEY }
        repeat(boss.health) { assertNotNull(boss.strike(boss.y)) }
        assertTrue(boss.defeated)
        // Otherwise the volley lanes and opening keep being drawn as the bird falls.
        assertNull(boss.charging)
        assertEquals(0f, boss.chargeProgress)
    }

    @Test fun volleyOpeningsFollowTheDraftThatIsPushingTheMoth() {
        for ((draft, expected) in listOf(1 to 380f + BossFight.VOLLEY_SHIFT, -1 to 380f - BossFight.VOLLEY_SHIFT)) {
            val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
            runUntil(boss) { it.state == BossState.SWOOP }
            runUntil(boss) { it.state == BossState.HOVER }
            repeat(2_000) {
                if (boss.charging == BossMove.VOLLEY) return@repeat
                boss.update(step, 380f, draft)
            }
            assertEquals(BossMove.VOLLEY, boss.charging)
            assertEquals(expected, boss.volleyGap, "draft $draft")
        }
    }

    @Test fun anEnragedRavenStopsRaisingDrafts() {
        val boss = BossFight(EnrageableBoss.NIGHT_RAVEN)
        runUntil(boss) { it.state == BossState.HOVER }
        boss.provoke()
        val steps = stepsUntil(boss) { it.state == BossState.RETURN } + stepsUntil(boss) { it.state != BossState.RETURN }
        assertTrue(steps.none { it.raisesDraft })
    }

    @Test fun theNightRavenRaisesWindEachTimeItSettles() {
        val raven = stepsUntil(BossFight(EnrageableBoss.NIGHT_RAVEN)) { it.state == BossState.HOVER }
        assertEquals(1, raven.count { it.raisesDraft })
        assertTrue(stepsUntil(BossFight(CalmBoss.GREY_OWL)) { it.state == BossState.HOVER }.none { it.raisesDraft })
    }

    @Test fun stormCrowClearsLiveShotsWhenTheRetreatIsTelegraphed() {
        val crow = BossFight(EnrageableBoss.STORM_CROW)
        runUntil(crow) { it.state == BossState.HOVER }
        repeat(2) { assertEquals(GameEvent.BOSS_HIT, crow.strike(crow.y)) }
        assertEquals(5, crow.health)
        runUntil(crow) { it.shots.isNotEmpty() }
        assertEquals(GameEvent.BOSS_ENRAGE, crow.strike(crow.y))
        assertEquals(4, crow.health)
        assertEquals(BossState.ENRAGE, crow.state)
        assertTrue(crow.inIntermission)
        assertTrue(crow.shots.isEmpty())
        assertNull(crow.strike(crow.y))
    }

    @Test fun birdsEscalateInAnUnbrokenRankOrder() {
        // A duplicate or skipped rank would silently reorder boss rush and Endless.
        assertEquals(BossKind.entries.indices.toList(), BossKind.entries.map { it.rank })
        assertEquals(CalmBoss.entries.size + EnrageableBoss.entries.size, BossKind.entries.size)
        assertEquals(
            listOf(CalmBoss.GREY_OWL, EnrageableBoss.KESTREL, EnrageableBoss.NIGHT_RAVEN, EnrageableBoss.STORM_CROW),
            BossKind.entries,
        )
    }

    @Test fun everyBirdHasItsOwnIdAndOnlyEnrageableBirdsAnswerAsEnrageable() {
        assertEquals(
            BossKind.entries.size,
            BossKind.entries
                .map { it.id }
                .toSet()
                .size,
            "Ids must be unique",
        )
        BossKind.entries.forEach { assertEquals(it, BossKind.withId(it.id)) }
        assertEquals(EnrageableBoss.NIGHT_RAVEN, EnrageableBoss.withId("raven"))
        assertNull(EnrageableBoss.withId("owl"), "The owl exists but has no enraged phase")
        assertNull(BossKind.withId("eagle"))
    }

    @Test fun campaignHasFourChaptersOfFiveEndingInBosses() {
        assertEquals(4, Campaign.chapters.size)
        Campaign.chapters.forEachIndexed { index, chapter ->
            assertEquals(index + 1, chapter.number)
            assertEquals(5, chapter.levels.size)
            assertEquals(BossKind.entries[index], chapter.levels.last().boss)
            assertTrue(chapter.levels.dropLast(1).all { it.boss == null })
        }
        assertEquals(20, Campaign.levels.size)
        assertEquals(listOf("First Flight", "Paper Maze", "Crosswinds"), Campaign.levels.take(3).map { it.title })
        assertEquals("2-1", Campaign.levels[5].code)
        assertEquals(Campaign.levels[6], Campaign.levels[5].next)
        assertNull(Campaign.levels.last().next)
        val raven = assertNotNull(Campaign.level("3-5"))
        assertEquals(assertNotNull(Campaign.level("4-1")), raven.next)
        assertEquals("4-5", Campaign.levels.last().code)
        assertEquals("1-3 Crosswinds", Campaign.levels[2].toString())
    }
}
