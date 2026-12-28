package com.skywright.game.rules

import com.skywright.game.BossKind
import com.skywright.game.Campaign
import com.skywright.game.CompletionDecision
import com.skywright.game.FlightLevel
import com.skywright.game.FlightProgress
import com.skywright.game.LevelRules
import com.skywright.game.LevelWall
import com.skywright.game.ModeOpening
import com.skywright.game.ModeStep
import com.skywright.game.Moth
import com.skywright.game.StepFacts
import com.skywright.game.Wall
import com.skywright.game.WindGust
import com.skywright.game.checkProperty
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LevelRulesPropertyTest {
    @Test fun completionFollowsTheAuthoredWallAndBossSequence() {
        for (boss in listOf(null) + BossKind.entries) {
            checkProperty(
                seed = 29,
                cases = 100,
                generate = { random ->
                    val wallCount = random.nextInt(0, 41)
                    val incompleteScore = if (wallCount > 0) random.nextInt(wallCount) else null
                    LevelProgress(wallCount, incompleteScore, boss)
                },
            ) { (wallCount, incompleteScore, finalBoss) ->
                val level =
                    FlightLevel(
                        chapter = 1,
                        number = 1,
                        title = "Completion fixture",
                        speed = 110f,
                        openingHeight = 164f,
                        walls = List(wallCount) { index -> LevelWall(260f + 400f * index, 350f) },
                        boss = finalBoss,
                    )
                val rules = LevelRules(level)

                if (incompleteScore != null) {
                    assertEquals(
                        CompletionDecision.KeepFlying,
                        rules.completionAfterStep(incompleteScore, bossPresent = false, bossesDefeated = 0),
                    )
                }
                if (finalBoss == null) {
                    assertEquals(CompletionDecision.Win, rules.completionAfterStep(wallCount, bossPresent = false, bossesDefeated = 0))
                } else {
                    assertEquals(
                        CompletionDecision.SpawnBoss(finalBoss),
                        rules.completionAfterStep(wallCount, bossPresent = false, bossesDefeated = 0),
                    )
                    assertEquals(
                        CompletionDecision.KeepFlying,
                        rules.completionAfterStep(wallCount, bossPresent = true, bossesDefeated = 0),
                    )
                    assertEquals(CompletionDecision.Win, rules.completionAfterStep(wallCount, bossPresent = false, bossesDefeated = 1))
                }

                val facts = StepFacts(wallCount, bossPresent = false, bossesDefeated = 0, allWallsScored = true, lastWall = null)
                val expected = finalBoss?.let { CompletionDecision.SpawnBoss(it) } ?: CompletionDecision.Win
                assertEquals(ModeStep.Apply(rules, expected), rules.afterStep(facts, 1f / 60f))
                if (finalBoss != null) {
                    val defeated = facts.copy(bossesDefeated = 1)
                    assertEquals(ModeStep.Apply(rules, CompletionDecision.Win), rules.afterStep(defeated, 1f / 60f))
                }
            }
        }
    }

    @Test fun openingLayoutsUseTheAuthoredGeometryAndPace() {
        checkProperty(seed = 51, cases = 100, generate = { Campaign.levels.random(it) }) { level ->
            val rules = LevelRules(level)
            val layout = assertIs<ModeOpening.Layout>(rules.opening).layout
            assertEquals(null, layout.boss)
            assertEquals(level.wallCount, layout.walls.size)
            for ((authored, placed) in level.walls.zip(layout.walls)) {
                assertEquals(authored.x, placed.x)
                assertEquals(authored.center, placed.center)
                assertEquals(authored.movement, placed.movement)
                val openingHeight = authored.openingHeight ?: level.openingHeight
                assertEquals(openingHeight, placed.openingHeight)
                assertEquals(openingHeight / 2f - 2f, placed.weakHalfHeight)
                assertEquals(authored.wind, placed.gust?.direction ?: 0)
                assertEquals(authored.closing, placed.closing)
                placed.gust?.let { assertEquals(authored.x - authored.windRecovery, it.x + WindGust.DEFAULT_WIDTH) }
            }
            assertEquals(level.speed, rules.baseSpeed(FlightProgress(0, 0)))
            assertEquals(level.speed, rules.baseSpeed(FlightProgress(level.wallCount, if (level.boss == null) 0 else 1)))
        }
    }

    @Test fun wallProgressInterpolatesBetweenConsecutiveWallClears() {
        val levels = Campaign.levels.filter { it.wallCount > 0 }
        checkProperty(
            seed = 53,
            cases = 100,
            generate = { random ->
                val level = levels.random(random)
                WallProgress(level, random.nextInt(level.wallCount), random.nextInt(1, 100) / 100f)
            },
        ) { (level, cleared, fraction) ->
            val rules = LevelRules(level)
            val offset = Wall.WIDTH + Moth.RADIUS - Moth.X
            val previous = level.walls.getOrNull(cleared - 1)?.let { it.x + offset } ?: 0f
            val next = level.walls[cleared].x + offset
            val distance = previous + (next - previous) * fraction

            assertEquals(cleared + fraction, rules.wallProgress(cleared, distance), 0.001f)
            assertEquals(cleared.toFloat(), rules.wallProgress(cleared, previous - 1f))
            assertEquals((cleared + 1).toFloat(), rules.wallProgress(cleared, next + 1f))
            assertEquals(level.wallCount.toFloat(), rules.wallProgress(level.wallCount, next + 1f))
        }
    }

    @Test fun progressMeasuresWallClearsAndBossDamageTogether() {
        checkProperty(
            seed = 57,
            cases = 100,
            generate = { random ->
                val level = Campaign.levels.random(random)
                val bossHealth = level.boss?.health ?: 0
                LevelDamage(level, random.nextInt(0, level.wallCount + 1), random.nextInt(0, bossHealth + 1))
            },
        ) { (level, cleared, damage) ->
            val rules = LevelRules(level)
            val health = level.boss?.health ?: 0
            val total = level.wallCount + health
            val progress = rules.progress(FlightProgress(cleared, 0))
            assertEquals(cleared.toFloat() / total, progress, 0.001f)

            val atBoss = rules.progress(FlightProgress(level.wallCount, 0, damage, level.boss?.health))
            assertTrue(atBoss >= progress)
            assertEquals((level.wallCount + damage).toFloat() / total, atBoss, 0.001f)
            assertEquals(1f, rules.progress(FlightProgress(level.wallCount, if (health == 0) 0 else 1)))
        }
    }

    private data class LevelProgress(
        val wallCount: Int,
        val incompleteScore: Int?,
        val boss: BossKind?,
    )

    private data class WallProgress(
        val level: FlightLevel,
        val cleared: Int,
        val fraction: Float,
    )

    private data class LevelDamage(
        val level: FlightLevel,
        val cleared: Int,
        val damage: Int,
    )
}
