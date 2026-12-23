package com.skywright.game

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class EndlessRulesTest {
    @Test fun aLaterSunriseSetsTheInitialDifficulty() {
        val rules = EndlessRules(GameMode.Endless(sunrise = 60), dawnSeconds = 300f, random = Random(0))

        assertEquals(180f, rules.dawnClock)
        assertEquals(170f, rules.baseSpeed(), 0.001f)
        val firstWall = rules.initialLayout.walls.first()
        assertEquals(144.8f, firstWall.openingHeight, 0.001f)
        assertEquals(53.6f, firstWall.weakHalfHeight, 0.001f)
    }
}
