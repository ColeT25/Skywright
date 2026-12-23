package com.skywright.game.rules

import com.skywright.game.Campaign
import com.skywright.game.CompletionDecision
import com.skywright.game.LevelRules
import kotlin.test.Test
import kotlin.test.assertEquals

class LevelRulesTest {
    @Test fun aLevelWithoutABossWinsOnlyAfterItsLastWall() {
        val level = Campaign.levels.first()
        val rules = LevelRules(level)

        assertEquals(
            CompletionDecision.KeepFlying,
            rules.completionAfterStep(level.wallCount - 1, bossPresent = false, bossesDefeated = 0),
        )
        assertEquals(
            CompletionDecision.Win,
            rules.completionAfterStep(level.wallCount, bossPresent = false, bossesDefeated = 0),
        )
    }

    @Test fun aBossLevelRequestsItsBossAndWaitsForItToClear() {
        val level = checkNotNull(Campaign.level("1-5"))
        val rules = LevelRules(level)

        assertEquals(
            CompletionDecision.SpawnBoss(checkNotNull(level.boss)),
            rules.completionAfterStep(level.wallCount, bossPresent = false, bossesDefeated = 0),
        )
        assertEquals(
            CompletionDecision.KeepFlying,
            rules.completionAfterStep(level.wallCount, bossPresent = true, bossesDefeated = 0),
        )
        assertEquals(
            CompletionDecision.Win,
            rules.completionAfterStep(level.wallCount, bossPresent = false, bossesDefeated = 1),
        )
    }
}
