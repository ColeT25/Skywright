package com.skywright.game.rules

import com.skywright.game.BossKind
import com.skywright.game.BossReward
import com.skywright.game.CompletionDecision
import com.skywright.game.EndlessRules
import com.skywright.game.FlightProgress
import com.skywright.game.GameMode
import com.skywright.game.ModeOpening
import com.skywright.game.ModeStep
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.StepFacts
import com.skywright.game.WallAnchor
import com.skywright.game.WallMovement
import com.skywright.game.WallPlacement
import com.skywright.game.WindGust
import com.skywright.game.checkProperty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EndlessRulesPropertyTest {
    @Test fun sunriseAndScoringKeepTheCompletionDecisionOpen() {
        val rules = EndlessRules.start(GameMode.Endless(sunrise = 100), dawnSeconds = 300f, firstBossRoll = 0.5f)
        checkProperty(
            seed = 31,
            cases = 100,
            generate = { random -> EndlessProgress(random.nextInt(0, 251), random.nextInt(0, 17)) },
        ) { (wallsCleared, bossesDefeated) ->
            val score = wallsCleared + bossesDefeated * EndlessRules.BOSS_BONUS
            for (bossPresent in listOf(false, true)) {
                assertEquals(
                    CompletionDecision.KeepFlying,
                    rules.completionAfterStep(score, bossPresent, bossesDefeated),
                    "boss present: $bossPresent",
                )
            }
        }
    }

    @Test fun dawnAdvancesOnlyBetweenBossesAndDifficultyCapsAtSunrise() {
        checkProperty(
            seed = 67,
            cases = 100,
            generate = { random -> DawnFlight(random.nextInt(0, 101), random.nextInt(0, 401), random.nextFloat()) },
        ) { (sunrise, seconds, roll) ->
            val original = EndlessRules.start(GameMode.Endless(sunrise), dawnSeconds = 300f, firstBossRoll = roll)
            val facts = FlightProgress(score = 17, bossesDefeated = 2, bossDamage = 2, bossHealth = 3)
            val startingDawn = sunrise * 3f
            assertEquals(startingDawn, original.dawnClock)
            assertTrue(original.nextBossAt - startingDawn in EndlessRules.BOSS_MIN_INTERVAL..EndlessRules.BOSS_MAX_INTERVAL)
            val firstInterval = EndlessRules.BOSS_MIN_INTERVAL + roll * (EndlessRules.BOSS_MAX_INTERVAL - EndlessRules.BOSS_MIN_INTERVAL)
            assertEquals(startingDawn + firstInterval, original.nextBossAt, 0.001f)
            assertEquals(original, original.beforeStep(bossPresent = true, dt = seconds.toFloat()))

            val next = original.beforeStep(bossPresent = false, dt = seconds.toFloat())
            val elapsed = startingDawn + seconds
            val progress = (elapsed / 300f).coerceAtMost(1f)
            assertEquals(elapsed, next.dawnClock)
            assertEquals(startingDawn, original.dawnClock)
            assertEquals(progress, next.progress(facts))
            assertEquals(110f + 100f * progress, next.baseSpeed(facts), 0.001f)
            assertEquals((300 - elapsed.toInt()).coerceAtLeast(0), next.secondsToDawn())
            val fractionalStep = next.beforeStep(bossPresent = false, dt = 0.25f)
            assertEquals(next.secondsToDawn(), fractionalStep.secondsToDawn())
            assertEquals(if (elapsed < 25f) 0f else 0.06f + 0.10f * progress, next.gustChance(), 0.001f)
        }
    }

    @Test fun openingChoosesAnOpenerIntroWallsOrGeneratedWalls() {
        checkProperty(
            seed = 71,
            cases = 70,
            generate = { OpeningInputs(it.nextInt(1, 101), BossKind.entries.random(it), it.nextFloat()) },
        ) { (sunrise, kind, roll) ->
            val intro = EndlessRules.start(GameMode.Endless(), 300f, roll)
            val introLayout = assertIs<ModeOpening.Layout>(intro.opening).layout
            assertEquals(listOf(340f, 740f, 1140f), introLayout.walls.map { it.x })

            val opener = OpeningBoss.Calm(kind)
            val opening = EndlessRules.start(GameMode.Endless(sunrise, opener), 300f, roll)
            val bossLayout = assertIs<ModeOpening.Layout>(opening.opening).layout
            assertTrue(bossLayout.walls.isEmpty())
            assertEquals(opener, bossLayout.boss)

            val later = EndlessRules.start(GameMode.Endless(sunrise), 300f, roll)
            assertEquals(ModeOpening.GenerateWalls(later), later.opening)
        }
    }

    @Test fun dueBossesWaitForWallClearsAndDefeatsRequestANewDeadline() {
        checkProperty(
            seed = 73,
            cases = 100,
            generate = { random ->
                BossTiming(
                    random.nextInt(0, 17),
                    random.nextInt(0, 251),
                    random.nextFloat(),
                    random.nextFloat(),
                    BossKind.entries.random(random),
                )
            },
        ) { (defeated, score, openingRoll, laterRoll, requestedBoss) ->
            val starting = EndlessRules.start(GameMode.Endless(), 300f, openingRoll)
            val beforeBoss = StepFacts(score, bossPresent = false, bossesDefeated = defeated, allWallsScored = false, lastWall = null)
            val expectedBird = BossKind.entries.getOrElse(defeated) { BossKind.entries.last() }
            assertEquals(ModeStep.FillSky(starting, null), starting.afterStep(beforeBoss, 1f / 60f))
            assertEquals(ModeStep.Apply(starting), starting.afterStep(beforeBoss.copy(lastWall = WallAnchor(920f, 350f)), 1f / 60f))

            val due = starting.beforeStep(bossPresent = false, dt = starting.nextBossAt)
            val waiting = assertIs<ModeStep.Apply>(due.afterStep(beforeBoss, 1f / 60f))
            assertEquals(CompletionDecision.KeepFlying, waiting.decision)
            val clearSky = beforeBoss.copy(allWallsScored = true)
            val late = assertIs<EndlessRules>(waiting.rules).beforeStep(bossPresent = false, dt = 0.75f)
            val spawn = assertIs<ModeStep.Apply>(late.afterStep(clearSky, 1f / 60f))
            assertEquals(CompletionDecision.SpawnBoss(expectedBird), spawn.decision)
            assertEquals(ModeStep.Apply(due), due.afterStep(clearSky.copy(bossPresent = true), 1f / 60f))
            assertEquals(CompletionDecision.SpawnBoss(expectedBird, clearSky = true), due.summon(false, defeated).decision)
            assertEquals(ModeStep.Apply(due), due.summon(true, defeated))
            assertEquals(CompletionDecision.SpawnBoss(requestedBoss, clearSky = true), due.summon(false, defeated, requestedBoss).decision)
            assertEquals(ModeStep.Apply(due), due.summon(true, defeated, requestedBoss))

            val reward = assertIs<BossReward.Reschedule>(spawn.rules.afterBossDefeated(score, defeated + 1))
            val rescheduled = reward.rules.scheduleBoss(laterRoll)
            assertEquals(score + EndlessRules.BOSS_BONUS, reward.score)
            assertEquals(late.dawnClock, rescheduled.dawnClock)
            val interval = EndlessRules.BOSS_MIN_INTERVAL + laterRoll * (EndlessRules.BOSS_MAX_INTERVAL - EndlessRules.BOSS_MIN_INTERVAL)
            assertEquals(late.dawnClock + interval, rescheduled.nextBossAt, 0.001f)
            assertEquals(ModeStep.FillSky(rescheduled, null), rescheduled.afterStep(clearSky, 1f / 60f))
        }
    }

    @Test fun wallPlansUseSuppliedChoicesAndReserveSpaceForDraftRecovery() {
        checkProperty(
            seed = 79,
            cases = 100,
            generate = { random ->
                val phaseRoll = if (random.nextBoolean()) random.nextFloat() else null
                WallChoices(random.nextInt(20, 101), random.nextInt(0, 3), random.nextInt(-68, 69), random.nextBoolean(), phaseRoll)
            },
        ) { (sunrise, spacing, offset, gust, phase) ->
            val rules = EndlessRules.start(GameMode.Endless(sunrise), 300f, 0.5f)
            val anchor = WallAnchor(130f, 350f)
            val plan = assertNotNull(rules.nextWall(anchor))
            assertTrue(plan.gustChance > 0f)
            assertTrue(plan.driftChance > 0f)
            val placement = plan.place(spacing, offset, gustDirection = if (gust) -1 else null, driftPhaseRoll = phase)
            assertEquals(350f + offset, placement.center)
            assertTrue(placement.openingHeight in 132f..164f)
            assertTrue(placement.weakHalfHeight in 36f..80f)
            if (phase == null) {
                assertEquals(WallMovement.Stationary, placement.movement)
                assertEquals(0f, placement.driftPhase)
            } else {
                assertEquals(phase * 6.283185f, placement.driftPhase)
                assertIs<WallMovement.DriftUntilCut>(placement.movement)
            }
            if (gust) {
                val draft = assertNotNull(placement.gust)
                assertEquals(-1, draft.direction)
                assertTrue(placement.x - draft.x - WindGust.DEFAULT_WIDTH >= WallPlacement.GUST_RECOVERY_DISTANCE)
            } else {
                assertNull(placement.gust)
                assertEquals(anchor.x + 390f + spacing * 18f, placement.x)
            }

            val next = rules.withWallPlaced(placement)
            val nextPlan = assertNotNull(next.nextWall(WallAnchor(placement.x, placement.center)))
            assertEquals(if (gust) 0f else plan.gustChance, nextPlan.gustChance)
            assertNull(next.nextWall(WallAnchor(Playfield.WIDTH + 560f, 350f)))
        }
    }

    private data class EndlessProgress(
        val wallsCleared: Int,
        val bossesDefeated: Int,
    )

    private data class DawnFlight(
        val sunrise: Int,
        val seconds: Int,
        val roll: Float,
    )

    private data class OpeningInputs(
        val sunrise: Int,
        val kind: BossKind,
        val roll: Float,
    )

    private data class BossTiming(
        val defeated: Int,
        val score: Int,
        val openingRoll: Float,
        val laterRoll: Float,
        val requestedBoss: BossKind,
    )

    private data class WallChoices(
        val sunrise: Int,
        val spacing: Int,
        val offset: Int,
        val gust: Boolean,
        val phase: Float?,
    )
}
