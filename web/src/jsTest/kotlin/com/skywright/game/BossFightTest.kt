package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BossFightTest {
    private val step = 1f / 60f

    private fun runUntil(
        boss: BossFight,
        mothY: Float = 400f,
        events: MutableList<GameEvent> = mutableListOf(),
        done: (BossFight) -> Boolean,
    ) {
        repeat(2_000) {
            if (done(boss)) return
            boss.update(step, mothY, events)
        }
        error("Boss never reached the expected state: ${boss.state}")
    }

    @Test fun entersThenHoversThenLocksOntoTheMothBeforeDiving() {
        val boss = BossFight(BossKind.GREY_OWL)
        val events = mutableListOf<GameEvent>()
        assertEquals(BossState.ENTER, boss.state)
        assertFalse(boss.hittable(), "An off-screen boss cannot be hit")
        runUntil(boss, events = events) { it.state == BossState.HOVER }
        assertEquals(BossFight.HOME_X, boss.x)
        assertTrue(boss.hittable())
        runUntil(boss, mothY = 420f, events = events) { it.state == BossState.TELEGRAPH }
        assertEquals(420f, boss.targetY)
        assertEquals(listOf(GameEvent.BOSS_CRY), events)
        runUntil(boss, mothY = 200f) { it.state == BossState.SWOOP }
        assertEquals(420f, boss.targetY, "The dive lane stays where it was telegraphed")
        assertFalse(boss.hittable(), "A diving boss cannot be hit")
        boss.update(step, 200f, events)
        assertEquals(420f, boss.y)
    }

    @Test fun diveCatchesAMothThatStaysInTheLane() {
        val boss = BossFight(BossKind.KESTREL)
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
        val boss = BossFight(BossKind.KESTREL)
        runUntil(boss) { it.state == BossState.SWOOP }
        runUntil(boss) { it.state == BossState.RETURN }
        runUntil(boss) { it.state != BossState.RETURN }
        assertEquals(BossState.TELEGRAPH, boss.state)
        runUntil(boss) { it.state == BossState.RETURN }
        runUntil(boss) { it.state != BossState.RETURN }
        assertEquals(BossState.HOVER, boss.state)
    }

    @Test fun burstsOnlyLandNearTheBirdAndTheLastOneDefeatsIt() {
        val boss = BossFight(BossKind.GREY_OWL)
        val events = mutableListOf<GameEvent>()
        runUntil(boss) { it.state == BossState.HOVER }
        assertFalse(boss.strike(boss.y + BossFight.HIT_RADIUS + 1f, events))
        repeat(boss.kind.health - 1) { assertTrue(boss.strike(boss.y, events)) }
        assertEquals(2, boss.damage)
        assertTrue(boss.hitFlash > 0f)
        assertTrue(boss.strike(boss.y, events))
        assertEquals(listOf(GameEvent.BOSS_HIT, GameEvent.BOSS_HIT, GameEvent.BOSS_DOWN), events)
        assertTrue(boss.defeated)
        assertFalse(boss.hittable())
        assertFalse(boss.touches(boss.x, boss.y, GameCore.BIRD_RADIUS), "A falling bird is harmless")
        runUntil(boss) { it.gone }
        assertTrue(boss.spin > 0f)
    }

    @Test fun theNightRavenRaisesWindEachTimeItSettles() {
        val boss = BossFight(BossKind.NIGHT_RAVEN)
        runUntil(boss) { it.state == BossState.HOVER }
        assertTrue(boss.windRequested)
        assertFalse(BossFight(BossKind.GREY_OWL).also { owl -> runUntil(owl) { it.state == BossState.HOVER } }.windRequested)
    }

    @Test fun campaignHasThreeChaptersOfFiveEndingInBosses() {
        assertEquals(3, Campaign.chapters.size)
        Campaign.chapters.forEachIndexed { index, chapter ->
            assertEquals(index + 1, chapter.number)
            assertEquals(5, chapter.levels.size)
            assertEquals(BossKind.entries[index], chapter.levels.last().boss)
            assertTrue(chapter.levels.dropLast(1).all { it.boss == null })
        }
        assertEquals(15, Campaign.levels.size)
        assertEquals(listOf("First Flight", "Paper Maze", "Crosswinds"), Campaign.levels.take(3).map { it.title })
        assertEquals("2-1", Campaign.levels[5].code)
        assertEquals(Campaign.levels[6], Campaign.levels[5].next)
        assertNull(Campaign.levels.last().next)
        assertNotNull(Campaign.level("3-5"))
        assertNull(Campaign.level("4-1"))
        assertEquals("1-3 Crosswinds", Campaign.levels[2].toString())
    }
}
