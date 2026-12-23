package com.skywright.game.rules

import com.skywright.game.EndlessRules
import com.skywright.game.FlightProgress
import com.skywright.game.GameMode
import com.skywright.game.ModeOpening
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class EndlessRulesTest {
    @Test fun gustsBecomeEligibleAtExactlyTwentyFiveSeconds() {
        val opening = EndlessRules.start(GameMode.Endless(), dawnSeconds = 300f, firstBossRoll = 0f)
        val justBefore = opening.beforeStep(bossPresent = false, dt = 24.75f)
        assertEquals(0f, justBefore.gustChance())
        val atThreshold = justBefore.beforeStep(bossPresent = false, dt = 0.25f)
        assertEquals(0.06f + 0.10f * (25f / 300f), atThreshold.gustChance(), 0.001f)
    }

    @Test fun aLaterSunriseSetsTheInitialDifficulty() {
        val rules = EndlessRules.start(GameMode.Endless(sunrise = 60), dawnSeconds = 300f, firstBossRoll = 0f)

        assertEquals(180f, rules.dawnClock)
        assertEquals(170f, rules.baseSpeed(FlightProgress(0, 0)), 0.001f)
        val opening = assertIs<ModeOpening.GenerateWalls>(rules.opening)
        val firstWall = assertNotNull(opening.rules.nextWall(null)).place(0, 0, gustDirection = null, driftPhaseRoll = null)
        assertEquals(144.8f, firstWall.openingHeight, 0.001f)
        assertEquals(53.6f, firstWall.weakHalfHeight, 0.001f)
    }
}
