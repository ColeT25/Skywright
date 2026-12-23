package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

class LevelRulesTest {
    @Test fun aLevelWithoutABossWinsOnlyAfterItsLastWall() {
        val level = Campaign.levels.first()
        val rules = LevelRules(level)
        val spawnBoss: (BossKind) -> Unit = { fail("Unexpected boss $it") }
        var wins = 0
        val win: () -> Unit = { wins++ }

        rules.afterStep(level.wallCount - 1, false, 0, spawnBoss, win)
        assertEquals(0, wins)

        rules.afterStep(level.wallCount, false, 0, spawnBoss, win)
        assertEquals(1, wins)
    }

    @Test fun aBossLevelRequestsItsBossAndWaitsForItToClear() {
        val level = checkNotNull(Campaign.level("1-5"))
        val rules = LevelRules(level)
        val spawns = mutableListOf<BossKind>()
        var wins = 0
        val win: () -> Unit = { wins++ }

        rules.afterStep(level.wallCount, false, 0, spawns::add, win)
        assertEquals(listOf(checkNotNull(level.boss)), spawns)
        assertEquals(0, wins)

        rules.afterStep(level.wallCount, true, 0, spawns::add, win)
        assertEquals(1, spawns.size)
        assertEquals(0, wins)

        rules.afterStep(level.wallCount, false, 1, spawns::add, win)
        assertEquals(1, spawns.size)
        assertEquals(1, wins)
    }
}
