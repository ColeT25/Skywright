package com.skywright.game.rules

import com.skywright.game.BossKind
import com.skywright.game.BossReward
import com.skywright.game.CompletionDecision
import com.skywright.game.FlightProgress
import com.skywright.game.GameCore
import com.skywright.game.ModeOpening
import com.skywright.game.ModeStep
import com.skywright.game.RushRules
import com.skywright.game.StepFacts
import com.skywright.game.WorldLayout
import com.skywright.game.checkProperty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RushRulesPropertyTest {
    @Test fun theCompletionQueryDefersToTheRushStepAtEveryFightMilestone() {
        val rules = RushRules()
        for (bossesDefeated in 0..BossKind.entries.size) {
            val bossPresence = if (bossesDefeated < BossKind.entries.size) listOf(false, true) else listOf(false)
            for (bossPresent in bossPresence) {
                assertEquals(
                    CompletionDecision.KeepFlying,
                    rules.completionAfterStep(score = bossesDefeated, bossPresent, bossesDefeated),
                    "bosses defeated: $bossesDefeated, boss present: $bossPresent",
                )
            }
        }
    }

    @Test fun rushProgressMeasuresBossDamageAndCapsSpeedForTheLastBird() {
        val rules = RushRules()
        checkProperty(
            seed = 83,
            cases = 100,
            generate = { random ->
                val defeated = random.nextInt(BossKind.entries.size)
                val health = BossKind.entries[defeated].health
                FlightProgress(defeated, defeated, random.nextInt(0, health + 1), health)
            },
        ) { flight ->
            val beforeFight = FlightProgress(flight.score, flight.bossesDefeated)
            val afterFight = FlightProgress(flight.score + 1, flight.bossesDefeated + 1)
            val progress = rules.progress(flight)
            val speed = rules.baseSpeed(flight)

            assertEquals(ModeOpening.Layout(WorldLayout()), rules.opening)
            assertTrue(progress in rules.progress(beforeFight)..rules.progress(afterFight))
            assertEquals(
                (flight.bossesDefeated + flight.bossDamage.toFloat() / checkNotNull(flight.bossHealth)) / BossKind.entries.size,
                progress,
                0.001f,
            )
            assertTrue(speed in rules.baseSpeed(beforeFight)..rules.baseSpeed(afterFight))
            assertTrue(speed in 110f..210f)
            assertEquals(1f, rules.progress(FlightProgress(BossKind.entries.size, BossKind.entries.size)))
            if (flight.bossesDefeated == BossKind.entries.lastIndex) assertEquals(210f, speed)
        }
    }

    @Test fun theBreatherTicksBetweenBirdsAndTheFinalBirdEndsTheRush() {
        checkProperty(
            seed = 89,
            cases = 100,
            generate = { random -> RushMilestone(random.nextInt(1, BossKind.entries.size + 1), random.nextInt(1, 20) / 8f) },
        ) { (defeated, elapsed) ->
            val opening = RushRules()
            assertEquals(GameCore.RUSH_OPENING, opening.breather)
            val reward = BossReward.Apply(defeated, RushRules(GameCore.RUSH_BREATHER))
            assertEquals(reward, opening.afterBossDefeated(score = defeated - 1, bossesDefeated = defeated))

            val facts = StepFacts(defeated, bossPresent = false, bossesDefeated = defeated, allWallsScored = true, lastWall = null)
            assertEquals(ModeStep.Apply(reward.rules), reward.rules.afterStep(facts.copy(bossPresent = true), elapsed))
            if (defeated == BossKind.entries.size) {
                assertEquals(ModeStep.Apply(reward.rules, CompletionDecision.Win), reward.rules.afterStep(facts, elapsed))
            } else {
                val remaining = GameCore.RUSH_BREATHER - elapsed
                val next = RushRules(remaining)
                assertEquals(ModeStep.Apply(next), reward.rules.afterStep(facts, elapsed))
                val spawn = CompletionDecision.SpawnBoss(BossKind.entries[defeated])
                assertEquals(ModeStep.Apply(RushRules(0f), spawn), next.afterStep(facts, remaining))
            }
        }
    }

    private data class RushMilestone(
        val defeated: Int,
        val elapsed: Float,
    )
}
