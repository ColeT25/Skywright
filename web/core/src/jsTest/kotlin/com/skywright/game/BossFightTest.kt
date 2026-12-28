package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
            caught = caught || it.touches(Moth.X, 300f, Moth.RADIUS)
            it.state != BossState.SWOOP
        }
        assertTrue(caught)
        assertFalse(boss.touches(Moth.X, 420f, Moth.RADIUS))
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
        assertFalse(boss.touches(boss.x, boss.y, Moth.RADIUS), "A falling bird is harmless")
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
        assertTrue(boss.shotHits(shot.x, shot.y, Moth.RADIUS))
        // ...and is aimed at where the moth was when it fired.
        assertEquals(250f, shot.heightAt(Moth.X), 0.5f)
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

    @Test fun aBirdsVolleyGapsMustNarrowWhenEnragedAndStayWideEnoughToFly() {
        fun tuning(
            calm: Float,
            enraged: Float,
        ) = BossTuning(2f, 1f, 500f, 1, 60f, listOf(listOf(BossMove.VOLLEY)), volleyGap = calm, enragedVolleyGap = enraged)

        assertFailsWith<IllegalArgumentException> { tuning(120f, 130f) }
        assertFailsWith<IllegalArgumentException> { tuning(120f, BossFight.MIN_VOLLEY_GAP - 1f) }
        assertFailsWith<IllegalArgumentException> { tuning(120f, Float.NaN) }
        assertEquals(BossFight.MIN_VOLLEY_GAP, tuning(BossFight.MIN_VOLLEY_GAP, BossFight.MIN_VOLLEY_GAP).enragedVolleyGap)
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
            assertTrue(b - a - 2 * BossFight.SHOT_RADIUS < 2 * Moth.RADIUS)
        }
        runUntil(boss, mothY = 500f) { it.state != BossState.CHARGE }
        // Every blast bursts out of the beak, then fans out to its lane.
        val beakY = boss.shots.first().y
        assertTrue(boss.shots.all { it.y == beakY })
        assertEquals(heights, boss.shots.map { it.laneY })
        assertEquals(heights, boss.shots.map { it.heightAt(Moth.X) })
        repeat((BossFight.VOLLEY_FAN_SECONDS / step).toInt() + 2) { boss.update(step, 500f) }
        assertEquals(heights, boss.shots.map { it.y })
        assertTrue(boss.shots.all { it.vy == 0f })
        assertFalse(boss.shotHits(boss.shots.first().x, boss.volleyGap, Moth.RADIUS))
        assertTrue(boss.shotHits(boss.shots.first().x, 500f, Moth.RADIUS))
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
            listOf(
                CalmBoss.GREY_OWL,
                EnrageableBoss.KESTREL,
                EnrageableBoss.NIGHT_RAVEN,
                EnrageableBoss.STORM_CROW,
                EnrageableBoss.SHRIKE,
                EnrageableBoss.NIGHTJAR,
            ),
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

    @Test fun everyChapterHasFiveLevelsEndingInTheNextBird() {
        assertEquals(BossKind.entries.size, Campaign.chapters.size)
        Campaign.chapters.forEachIndexed { index, chapter ->
            assertEquals(index + 1, chapter.number)
            assertEquals(5, chapter.levels.size)
            assertEquals(BossKind.entries[index], chapter.levels.last().boss)
            assertTrue(chapter.levels.dropLast(1).all { it.boss == null })
        }
        assertEquals(5 * Campaign.chapters.size, Campaign.levels.size)
        assertEquals(listOf("First Flight", "Paper Maze", "Crosswinds"), Campaign.levels.take(3).map { it.title })
        assertEquals("2-1", Campaign.levels[5].code)
        assertEquals(Campaign.levels[6], Campaign.levels[5].next)
        assertNull(Campaign.levels.last().next)
        assertEquals(assertNotNull(Campaign.level("4-1")), assertNotNull(Campaign.level("3-5")).next)
        assertEquals(assertNotNull(Campaign.level("5-1")), assertNotNull(Campaign.level("4-5")).next)
        assertEquals("${Campaign.chapters.size}-5", Campaign.levels.last().code)
        assertEquals("1-3 Crosswinds", Campaign.levels[2].toString())
    }

    @Test fun theShrikeIsSmallWithATightHitboxAndNarrowVolleys() {
        val shrike = BossFight(EnrageableBoss.SHRIKE)
        val others = (BossKind.entries - EnrageableBoss.SHRIKE).map(::BossFight)
        assertTrue(others.all { shrike.hitRadius < it.hitRadius }, "The smallest target of any bird")
        assertEquals(BossFight.BASE_HIT_RADIUS * 0.8f * 0.8f, shrike.hitRadius, 0.001f)
        val tuning = EnrageableBoss.SHRIKE.tuning
        assertEquals(128f, tuning.volleyGap)
        assertEquals(110f, tuning.enragedVolleyGap)

        // Its bob is the widest of any bird for the size of its hitbox, so timing the shot matters most.
        fun BossFight.bobPerHitRadius() =
            when (val kind = kind) {
                is CalmBoss -> kind.tuning.bobAmplitude
                is EnrageableBoss -> kind.tuning.bobAmplitude
            } / hitRadius
        assertTrue(others.all { shrike.bobPerHitRadius() > it.bobPerHitRadius() })
    }

    @Test fun theShrikeDivesThreeTimesAndCyclesItsCombosWithoutRaisingDrafts() {
        val shrike = BossFight(EnrageableBoss.SHRIKE)
        val actions = mutableListOf<String>()
        var last = shrike.state
        var lastTime = shrike.stateTime
        var drafts = 0
        repeat(6_000) {
            if (actions.size >= 17) return@repeat
            if (shrike.update(step, 400f).raisesDraft) drafts++
            // A chained charge stays in CHARGE, but starts its clock again.
            if (shrike.state != last || shrike.stateTime < lastTime) {
                when (shrike.state) {
                    BossState.HOVER -> actions += "hover"
                    BossState.TELEGRAPH -> actions += "dive"
                    BossState.CHARGE -> actions += assertNotNull(shrike.charging).name
                    else -> Unit
                }
                last = shrike.state
            }
            lastTime = shrike.stateTime
        }
        assertEquals(
            listOf(
                "hover",
                "dive",
                "dive",
                "dive",
                "hover",
                "BLAST",
                "BLAST",
                "hover",
                "VOLLEY",
                "hover",
                "dive",
                "dive",
                "dive",
                "BLAST",
                "hover",
                "dive",
                "dive",
            ),
            actions,
        )
        assertEquals(0, drafts)
    }

    @Test fun theShrikeEnragesForItsLastTwoHits() {
        val shrike = BossFight(EnrageableBoss.SHRIKE)
        runUntil(shrike) { it.state == BossState.HOVER }
        val blows = List(4) { assertNotNull(shrike.strike(shrike.y)) }
        assertEquals(listOf(GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_ENRAGE), blows)
        assertEquals(2, shrike.health)
        assertTrue(shrike.enraged)
        assertEquals(BossState.ENRAGE, shrike.state)
    }

    /**
     * Flies [boss] until it has done [count] things: hovered, warned of a dive,
     * or started a charge. A chained charge counts again. Gauntlets end at once.
     */
    private fun actions(
        boss: BossFight,
        count: Int,
        drafts: MutableList<Boolean> = mutableListOf(),
    ): List<String> {
        val seen = mutableListOf<String>()
        var last = boss.state
        var lastTime = boss.stateTime
        repeat(20_000) {
            if (seen.size >= count) return seen
            if (boss.state == BossState.GAUNTLET) boss.finishGauntlet()
            drafts += boss.update(step, 400f).raisesDraft
            if (boss.state != last || boss.stateTime < lastTime) {
                when (boss.state) {
                    BossState.HOVER -> seen += "hover"
                    BossState.TELEGRAPH -> seen += "dive"
                    BossState.CHARGE -> seen += assertNotNull(boss.charging).name
                    else -> Unit
                }
                last = boss.state
            }
            lastTime = boss.stateTime
        }
        error("Saw only $seen")
    }

    /** Lands [hits] bursts on [boss], each once it can be hit. */
    private fun strikeWhenHittable(
        boss: BossFight,
        hits: Int,
    ): List<GameEvent> =
        List(hits) {
            runUntil(boss) { it.hittable() }
            assertNotNull(boss.strike(boss.y))
        }

    @Test fun theNightjarIsTheBiggestBirdWithThreePhases() {
        val nightjar = EnrageableBoss.NIGHTJAR
        assertTrue(BossKind.entries.all { it.scale <= nightjar.scale })
        assertEquals(10, nightjar.health)
        assertEquals(listOf(7, 4), nightjar.phaseHealths)
        assertEquals(4, nightjar.enrageAt)
        assertEquals(BossFight.BASE_HIT_RADIUS * 1.5f * 0.65f, BossFight(nightjar).hitRadius, 0.001f)
        assertEquals(listOf(4, 5), nightjar.retreats.map { it.walls.size })
        assertEquals(listOf(200f, 190f), nightjar.retreats.map { it.openingHeight })
        assertEquals(listOf(145f, 150f), nightjar.retreats.map { it.maxBaseSpeed })
    }

    @Test fun theNightjarFightsDifferentlyInEachPhase() {
        val nightjar = BossFight(EnrageableBoss.NIGHTJAR)
        val huntDrafts = mutableListOf<Boolean>()
        assertEquals(
            listOf("hover", "dive", "dive", "BLAST", "hover", "BLAST", "VOLLEY", "hover", "dive", "dive", "VOLLEY", "hover"),
            actions(nightjar, 12, huntDrafts),
        )
        assertTrue(huntDrafts.any { it }, "The hunt stirs up drafts")

        assertEquals(listOf(GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_HIT), strikeWhenHittable(nightjar, 3))
        assertEquals(BossState.RETREAT, nightjar.state)
        assertEquals(1, nightjar.phase)
        assertFalse(nightjar.enraged)
        val moonlessDrafts = mutableListOf<Boolean>()
        assertEquals(
            listOf(
                "hover",
                "dive",
                "dive",
                "dive",
                "BLAST",
                "BLAST",
                "hover",
                "BLAST",
                "VOLLEY",
                "hover",
                "dive",
                "dive",
                "dive",
                "BLAST",
                "VOLLEY",
                "hover",
            ),
            actions(nightjar, 16, moonlessDrafts),
        )
        assertTrue(moonlessDrafts.none { it }, "The moonless night is still")

        assertEquals(listOf(GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_ENRAGE), strikeWhenHittable(nightjar, 3))
        assertEquals(BossState.ENRAGE, nightjar.state)
        assertEquals(2, nightjar.phase)
        // Enraged, every volley and blast comes twice.
        assertEquals(
            listOf(
                "hover",
                "dive",
                "dive",
                "dive",
                "VOLLEY",
                "VOLLEY",
                "hover",
                "dive",
                "dive",
                "dive",
                "BLAST",
                "BLAST",
                "hover",
                "VOLLEY",
                "VOLLEY",
                "BLAST",
                "BLAST",
                "hover",
            ),
            actions(nightjar, 18),
        )
        assertTrue(nightjar.enraged)
        assertEquals(
            listOf(GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_DOWN),
            strikeWhenHittable(nightjar, 4),
        )
    }

    @Test fun aCalmRetreatCriesAndLeavesWithoutARoar() {
        val nightjar = BossFight(EnrageableBoss.NIGHTJAR)
        strikeWhenHittable(nightjar, 2)
        runUntil(nightjar) { it.state == BossState.CHARGE }
        runUntil(nightjar) { it.shots.isNotEmpty() || it.state != BossState.CHARGE }
        assertNotNull(nightjar.strike(nightjar.y))
        assertEquals(BossState.RETREAT, nightjar.state)
        assertNull(nightjar.charging)
        assertTrue(nightjar.shots.isEmpty())
        assertFalse(nightjar.hittable())
        assertEquals(listOf(GameEvent.BOSS_CRY), nightjar.update(step, 400f).events)
        assertEquals(0f, nightjar.fury)
    }

    /** Strikes the Nightjar down to its second retreat and flies it home from the gauntlet. */
    private fun nightjarBackFromItsSecondRetreat(): BossFight {
        val nightjar = BossFight(EnrageableBoss.NIGHTJAR)
        strikeWhenHittable(nightjar, 3)
        runUntil(nightjar) { it.state == BossState.GAUNTLET }
        nightjar.finishGauntlet()
        strikeWhenHittable(nightjar, 3)
        runUntil(nightjar) { it.state == BossState.GAUNTLET }
        nightjar.finishGauntlet()
        runUntil(nightjar) { it.state == BossState.SWEEP_WARNING }
        return nightjar
    }

    @Test fun theNightjarSweepsFiveTimesOnceBeforeItSettlesEnraged() {
        val nightjar = nightjarBackFromItsSecondRetreat()
        val passes =
            EnrageableBoss.NIGHTJAR.retreats
                .last()
                .sweeps
        assertEquals(5, passes.size)
        val warned = mutableListOf<SweepPass>()
        val events = mutableListOf<GameEvent>()
        repeat(3_000) {
            if (nightjar.state == BossState.HOVER) return@repeat
            if (nightjar.state == BossState.SWEEP_WARNING && warned.lastOrNull() !== nightjar.sweep) warned += assertNotNull(nightjar.sweep)
            if (nightjar.sweeping) assertFalse(nightjar.hittable(), "A sweeping bird can't be hit")
            events += nightjar.update(step, 400f).events
        }
        assertEquals(passes, warned)
        assertEquals(5, events.count { it == GameEvent.BOSS_SWEEP })
        assertEquals(BossState.HOVER, nightjar.state)
        assertTrue(nightjar.enraged)
        assertNull(nightjar.sweep)
        repeat(3_600) {
            nightjar.update(step, 400f)
            assertFalse(nightjar.sweeping, "The sweeps come only once")
        }
    }

    @Test fun aSweepsWakeHitsOnlyInsideItsBandAndOnlyAsItPasses() {
        val nightjar = nightjarBackFromItsSecondRetreat()
        val band = assertNotNull(nightjar.sweep)
        val inside = (band.top + band.bottom) / 2f
        val outside = band.bottom + Moth.RADIUS + 1f
        assertFalse(nightjar.touches(Moth.X, inside, Moth.RADIUS), "A warning alone hits nothing")

        runUntil(nightjar) { it.state == BossState.SWEEP && it.x - it.radius < Moth.X + Moth.RADIUS }
        assertTrue(nightjar.touches(Moth.X, inside, Moth.RADIUS))
        assertTrue(nightjar.touches(Moth.X, band.top - Moth.RADIUS + 1f, Moth.RADIUS), "The wake reaches the band's edge")
        assertFalse(nightjar.touches(Moth.X, outside, Moth.RADIUS))
        assertFalse(nightjar.touches(Moth.X, band.top - Moth.RADIUS, Moth.RADIUS))

        runUntil(nightjar) { it.x + BossFight.SWEEP_WAKE < Moth.X - Moth.RADIUS || it.state != BossState.SWEEP }
        assertFalse(nightjar.touches(Moth.X, inside, Moth.RADIUS), "Once the wake has passed, the band is safe")
    }

    @Test fun aNightjarStartedEnragedSkipsItsSweeps() {
        val nightjar = BossFight(EnrageableBoss.NIGHTJAR)
        nightjar.provoke()
        assertEquals(2, nightjar.phase)
        repeat(3_600) {
            nightjar.update(step, 400f)
            assertFalse(nightjar.sweeping)
        }
    }

    @Test fun aSweepMustCrossTheSkyAfterAFairWarning() {
        assertFailsWith<IllegalArgumentException> { SweepPass(400f, 300f, 1f) }
        assertFailsWith<IllegalArgumentException> { SweepPass(Playfield.TOP - 1f, 300f, 1f) }
        assertFailsWith<IllegalArgumentException> { SweepPass(100f, Playfield.BOTTOM + 1f, 1f) }
        assertFailsWith<IllegalArgumentException> { SweepPass(100f, 300f, BossFight.MIN_WARNING - 0.01f) }
    }
}
