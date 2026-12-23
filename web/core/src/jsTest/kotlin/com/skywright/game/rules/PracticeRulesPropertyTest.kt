package com.skywright.game.rules

import com.skywright.game.BossReward
import com.skywright.game.CompletionDecision
import com.skywright.game.FlightProgress
import com.skywright.game.GameMode
import com.skywright.game.ModeOpening
import com.skywright.game.ModeStep
import com.skywright.game.PracticeRules
import com.skywright.game.PracticeWall
import com.skywright.game.StepFacts
import com.skywright.game.checkProperty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PracticeRulesPropertyTest {
    @Test fun practiceKeepsFlyingThroughAndPastItsLastWall() {
        checkProperty(
            seed = 37,
            cases = 100,
            generate = { random ->
                val wallCount = random.nextInt(0, 17)
                PracticeProgress(wallCount, random.nextInt(0, wallCount + 1))
            },
        ) { (wallCount, score) ->
            val walls = List(wallCount) { index -> PracticeWall(260f + 400f * index, 350f, 164f) }
            val rules = PracticeRules(GameMode.Practice(walls))

            assertEquals(CompletionDecision.KeepFlying, rules.completionAfterStep(score, bossPresent = false, bossesDefeated = 0))
            assertEquals(CompletionDecision.KeepFlying, rules.completionAfterStep(wallCount, bossPresent = false, bossesDefeated = 0))
            val facts = StepFacts(wallCount, bossPresent = false, bossesDefeated = 0, allWallsScored = true, lastWall = null)
            assertEquals(ModeStep.Apply(rules), rules.afterStep(facts, 1f / 60f))
        }
    }

    @Test fun practiceKeepsItsChosenLayoutAndSpeedAsTheMothFlies() {
        checkProperty(
            seed = 61,
            cases = 80,
            generate = { random -> PracticeSetup(random.nextInt(0, 17), random.nextInt(90, 221)) },
        ) { (wallCount, chosenSpeed) ->
            val walls = List(wallCount) { index -> PracticeWall(260f + 400f * index, 350f, 164f, opened = index % 2 == 0) }
            val rules = PracticeRules(GameMode.Practice(walls, speed = chosenSpeed.toFloat()))
            val layout = assertIs<ModeOpening.Layout>(rules.opening).layout
            assertEquals(null, layout.boss)
            assertEquals(walls.map { it.x to it.opened }, layout.walls.map { it.x to it.opened })
            assertEquals(rules, rules.beforeStep(false, 1f / 60f))
            assertEquals(BossReward.Apply(wallCount, rules), rules.afterBossDefeated(wallCount, 0))
            val flight = FlightProgress(wallCount, 0)
            assertEquals(chosenSpeed.toFloat(), rules.baseSpeed(flight))
            assertEquals(0f, rules.progress(flight))
            assertEquals(0, rules.secondsToDawn())
            assertEquals(wallCount.toFloat(), rules.wallProgress(wallCount, 250f))
        }
    }

    private data class PracticeProgress(
        val wallCount: Int,
        val score: Int,
    )

    private data class PracticeSetup(
        val wallCount: Int,
        val speed: Int,
    )
}
