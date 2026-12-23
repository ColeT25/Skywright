package com.skywright.game

import kotlin.math.PI
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class GameCoreTest {
    @Test fun anEndlessGameReportsTheTimeLeftFromTheChosenSunrise() {
        val game = GameCore(GameMode.Endless(sunrise = 60))

        assertEquals(120, game.secondsToDawn())
    }

    @Test fun anEnragedOpenerMatchesSummoningAndProvokingTheBird() {
        val shortcut =
            GameCore().apply {
                start()
                summonEndlessBoss(EnrageableBoss.NIGHT_RAVEN)
                world.boss?.provoke()
            }
        val direct = GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.NIGHT_RAVEN)))
        direct.start()
        repeat(30) {
            shortcut.update(1f / 60f)
            direct.update(1f / 60f)
        }
        assertEquals(shortcut.world.moth.y, direct.world.moth.y)
        assertEquals(shortcut.world.boss?.state, direct.world.boss?.state)
        assertEquals(shortcut.world.boss?.health, direct.world.boss?.health)
        assertEquals(shortcut.world.boss?.enraged, direct.world.boss?.enraged)
        assertEquals(shortcut.world.boss?.x, direct.world.boss?.x)
        assertTrue(direct.world.walls.isEmpty())
    }

    @Test fun summoningABossClearsAnInFlightWallPulse() {
        val game = GameCore()
        game.beginPress()
        game.endPress(GameCore.HOLD_SECONDS)
        val wall = game.world.walls.first()
        val pulse = game.world.pulses.single()
        assertTrue(wall.pulsePending)
        assertEquals(wall.id, pulse.targetId)

        game.summonEndlessBoss()

        assertNotNull(game.world.boss)
        assertFalse(wall.pulsePending)
        assertTrue(game.world.walls.isEmpty())
        assertTrue(game.world.pulses.isEmpty())
    }

    @Test fun quickTapFlapsWithoutFiring() {
        val game = GameCore()
        game.start()
        repeat(24) { game.update(1f / 60f) }
        assertTrue(game.world.moth.vy > 0f)
        game.takeEvents()
        game.beginPress()
        game.endPress(0.1f)
        assertTrue(game.world.pulses.isEmpty())
        assertEquals(0f, game.world.moth.shotCooldown, 0.001f)
        assertEquals(GameCore.FLAP_SPEED, game.world.moth.vy)
        assertEquals(listOf(GameEvent.FLAP), game.takeEvents())
    }

    @Test fun releaseFiresAtCurrentHeightButOpensAtTargetCenter() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        assertTrue(game.world.moth.gliding)
        val sampled = game.world.moth.y
        game.endPress(0.2f)
        assertFalse(game.world.moth.gliding)
        assertEquals(
            sampled,
            game.world.pulses
                .single()
                .y,
            0.01f,
        )
        assertTrue(game.world.moth.shotCooldown > 0f)
        assertTrue(GameEvent.FIRE in game.takeEvents())
        repeat(25) { game.update(1f / 60f) }
        assertEquals(
            game.world.walls
                .first()
                .weakCenter,
            game.world.walls
                .first()
                .gapCenter!!,
            0.01f,
        )
        assertNotEquals(
            sampled,
            game.world.walls
                .first()
                .gapCenter!!,
        )
        assertNotEquals(sampled, game.world.moth.y)
    }

    @Test fun aPulseCutsAClosedWallUsingItsPositionAfterScrolling() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(120f, 365f, 164f))))
        val step = 1f / 60f
        game.beginPress()
        game.endPress(GameCore.HOLD_SECONDS)
        game.takeEvents()
        val wall = game.world.walls.single()
        val pulse = game.world.pulses.single()
        assertTrue(wall.pulsePending)
        assertTrue(pulse.x + GameCore.PULSE_SPEED * step < wall.x, "The pulse can only reach the wall after it scrolls")

        game.update(step)

        assertEquals(365f, wall.gapCenter)
        assertFalse(wall.pulsePending)
        assertTrue(game.world.pulses.isEmpty())
        assertEquals(listOf(GameEvent.OPEN), game.takeEvents())
    }

    @Test fun burstSparksLeaveTheGameplayRandomStreamUntouched() {
        var draws = 0
        val counting =
            object : Random() {
                override fun nextBits(bitCount: Int): Int {
                    draws++
                    return 0
                }
            }
        // Level walls are authored, so opening one should be the only source of randomness.
        val game = GameCore(GameMode.Level(Campaign.levels.first()), 0, 300f) { counting }
        game.start()
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        game.endPress(0.2f)
        repeat(25) { game.update(1f / 60f) }
        assertTrue(GameEvent.OPEN in game.takeEvents())
        assertTrue(game.world.sparks.isNotEmpty())
        assertEquals(0, draws)
    }

    @Test fun aWallAcceptsOnlyOnePulseAndAnotherHoldCannotShootWhileTheFirstIsInFlight() {
        val game = GameCore()
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(1, game.world.pulses.size)
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(1, game.world.pulses.size)
        repeat(25) { game.update(1f / 60f) }
        val first = game.world.walls.first()
        val opening = first.gapCenter
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(opening, first.gapCenter)
        assertFalse(first.pulsePending)
        assertTrue(game.world.pulses.isEmpty())
        assertTrue(game.world.moth.shotCooldown > 0f)
    }

    @Test fun pausingDuringAGlideCancelsThePendingShot() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        assertTrue(game.world.moth.gliding)
        game.pause()
        game.endPress(1f)
        assertFalse(game.world.moth.gliding)
        assertTrue(game.world.pulses.isEmpty())
        game.resume()
        assertEquals(GamePhase.PLAYING, game.world.phase)
    }

    @Test fun glideBoostChangesTheScrollAndWindSampleOnTheThresholdTick() {
        val game = GameCore(GameMode.Practice(emptyList(), speed = 120f))
        val step = 0.2f
        // The new boost scrolls the sky 25.2 pixels and samples 10 pixels into the draft.
        game.world.addGust(WindGust(98.6f, GameCore.GUST_WIDTH, 1, 0))
        game.beginPress()
        val startY = game.world.moth.y

        game.update(step)

        assertTrue(game.world.moth.gliding)
        assertEquals(6f, game.world.moth.glideBoost, 0.001f)
        assertEquals(25.2f, game.world.distanceTravelled, 0.001f)
        assertEquals(-32f, game.world.moth.vy, 0.001f)
        assertEquals(startY + (-32f + GameCore.GUST_DRIFT / 2f) * step, game.world.moth.y, 0.001f)

        game.endPress(step)
        game.update(0.1f)

        assertFalse(game.world.moth.gliding)
        assertEquals(0f, game.world.moth.glideBoost)
        assertEquals(37.2f, game.world.distanceTravelled, 0.001f)
    }

    @Test fun aTickMovesTheMothUsingWindHalfwayThroughTheScroll() {
        val mode = GameMode.Practice(emptyList(), speed = 120f)
        val step = 1f / 60f

        fun fly(gustDirection: Int? = null): Moth {
            val game = GameCore(mode)
            // A two-pixel scroll samples one pixel ahead, halfway up the draft's 20-pixel ramp.
            gustDirection?.let { game.world.addGust(WindGust(GameCore.BIRD_X - 9f, GameCore.GUST_WIDTH, it, 0)) }
            game.start()
            game.update(step)
            return game.world.moth
        }

        val calm = fly()
        for (direction in listOf(-1, 1)) {
            val windy = fly(direction)
            assertEquals(calm.vy, windy.vy)
            assertEquals(direction * GameCore.GUST_DRIFT * step / 2f, windy.y - calm.y, 0.001f)
        }
    }

    @Test fun endlessRefillLinksADraftAndSkipsTheFollowingGap() {
        var gustRoll = 0.5f
        val seeded = Random(19)
        val random =
            object : Random() {
                override fun nextBits(bitCount: Int) = seeded.nextBits(bitCount)

                override fun nextFloat() = gustRoll
            }
        // At 30 seconds drafts are eligible and drifting walls are still disabled.
        val game = GameCore(GameMode.Endless(sunrise = 10), 19, 300f) { random }
        val existingWalls = game.world.walls.toList()
        assertTrue(game.world.gusts.isEmpty())
        existingWalls.last().x = 900f
        gustRoll = 0f
        game.start()
        game.update(1f / 60f)

        val newWall = game.world.walls.single { it !in existingWalls }
        val gust = game.world.gusts.single()
        assertEquals(newWall.id, gust.nextWallId)
        assertTrue(gust.x > existingWalls.last().x)
        assertTrue(gust.x + gust.width < newWall.x)

        newWall.x = 900f
        game.update(1f / 60f)

        assertEquals(existingWalls.size + 2, game.world.walls.size)
        assertEquals(listOf(gust), game.world.gusts)
    }

    @Test fun aPulseOutsideTheWeakBandDoesNotOpenTheWallAndCanBeRetried() {
        val game = GameCore()
        game.world.replaceWalls(Wall(99, 340f, baseCenter = 500f, weakHalfHeight = 30f))
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        repeat(25) { game.update(1f / 60f) }
        assertEquals(
            null,
            game.world.walls
                .first()
                .gapCenter,
        )
        assertTrue(GameEvent.MISS in game.takeEvents())
        assertFalse(
            game.world.walls
                .first()
                .pulsePending,
        )
        game.beginPress()
        game.endPress(0.2f)
        assertTrue(game.world.pulses.isEmpty())
        repeat(30) { game.update(1f / 60f) }
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(
            99,
            game.world.pulses
                .single()
                .targetId,
        )
    }

    @Test fun pulseThatArrivesAfterWallIsTooCloseCannotSaveBird() {
        val game = GameCore()
        game.world.replaceWalls(Wall(99, 109f))
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        game.update(1f / 60f)
        assertEquals(
            null,
            game.world.walls
                .first()
                .gapCenter,
        )
        assertEquals(GamePhase.OVER, game.world.phase)
    }

    @Test fun openGapAllowsPassageAndScoresExactlyOnce() {
        val game = GameCore()
        game.world.replaceWalls(Wall(99, 30f, gapCenter = 350f))
        game.start()
        repeat(3) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.world.phase)
        assertEquals(1, game.world.score)
    }

    @Test fun aFinishedFlightTakesNoMoreInput() {
        val game = GameCore()
        game.start()
        game.world.walls
            .first()
            .x = 20f
        game.world.walls
            .first()
            .cut(350f)
        game.update(1f / 60f)
        game.world.walls[1].x = GameCore.BIRD_X
        game.update(1f / 60f)
        assertEquals(GamePhase.OVER, game.world.phase)
        assertEquals(1, game.world.score)
        game.takeEvents()

        game.beginPress()
        game.endPress(0.5f)

        assertEquals(GamePhase.OVER, game.world.phase, "A new run is a new game, not this one restarted")
        assertEquals(1, game.world.score)
        assertTrue(game.takeEvents().isEmpty())
        val next = GameCore(game.mode)
        assertEquals(0, next.world.score)
        assertEquals(listOf(340f, 740f, 1140f), next.world.walls.map { it.x })
    }

    @Test fun eachSeedGivesItsOwnFlight() {
        val first = GameCore(seed = 4)
        assertEquals(4, first.seed)
        assertEquals(first.endlessRules.nextBossAt, GameCore(seed = 4).endlessRules.nextBossAt, "The same seed plays out the same way")
        assertNotEquals(first.endlessRules.nextBossAt, GameCore(seed = 5).endlessRules.nextBossAt, "A new seed brings a new flight")
    }

    @Test fun aSolidWallEndsTheFlightOnContact() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(105f, 350f, 164f))))
        game.start()
        game.takeEvents()

        game.update(1f / 60f)

        assertEquals(GamePhase.OVER, game.world.phase)
        assertEquals(listOf(GameEvent.HIT), game.takeEvents())
    }

    @Test fun aFlightConfiguredAsInvincibleIgnoresWallContact() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(105f, 350f, 164f))), invincible = true)
        game.start()
        game.takeEvents()

        game.update(1f / 60f)

        assertEquals(GamePhase.PLAYING, game.phase)
        assertTrue(game.takeEvents().isEmpty())
    }

    @Test fun aimingAtVisibleWeakBandsCanClearSeveralWalls() {
        val game = GameCore()
        val pilot = TestPilot()
        game.start()
        var failureState = ""
        var heldFrames = 0
        repeat(600) { frame ->
            heldFrames = pilot.guide(game, frame, heldFrames)
            game.update(1f / 60f)
            if (game.world.phase == GamePhase.OVER && failureState.isEmpty()) {
                val wall = game.world.walls.firstOrNull { it.x + GameCore.WALL_WIDTH >= GameCore.BIRD_X - GameCore.BIRD_RADIUS }
                failureState = "frame=$frame score=${game.world.score} y=${game.world.moth.y} wall=$wall"
            }
        }
        assertEquals(GamePhase.PLAYING, game.world.phase, failureState)
        assertTrue(game.world.score >= 3)
    }

    @Test fun sunriseCapsTheDifficultyWithoutEndingEndlessFlight() {
        val game = GameCore(GameMode.Endless(), GameCore.DEFAULT_SEED, 0.5f) { Random(it) }
        assertEquals(110f, game.wallSpeed(), 0.001f)
        game.start()
        repeat(40) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.world.phase)
        assertTrue(game.endlessRules.dawnClock > 0.5f)
        assertEquals(1f, game.progress(), 0.001f)
        assertEquals(0, game.secondsToDawn())
        assertEquals(210f, game.wallSpeed(), 0.001f)
        assertFalse(GameEvent.WIN in game.takeEvents())
    }

    @Test fun aGuidedRouteKeepsScoringPastTheFiveMinuteSunriseOnMostSeeds() {
        assertMostSeedsClear("Endless", atLeast = 17) { seed -> guidedEndlessFlight(seed) }
    }

    /** Flies 5.5 minutes of Endless, checking its rules throughout. Returns why the flight failed, or null. */
    private fun guidedEndlessFlight(seed: Int): String? {
        val game = GameCore(seed = seed)
        val pilot = TestPilot()
        val world = game.world
        game.start()
        var failureState: String? = null
        var heldFrames = 0
        var sunriseScore: Int? = null
        val encounteredGusts = mutableSetOf<Int>()
        var firstDriftAt: Float? = null
        var firstBossAt: Float? = null
        var bossStartedAt = 0f
        repeat(19_800) { frame ->
            if (world.phase == GamePhase.PLAYING) {
                heldFrames = pilot.guide(game, frame, heldFrames)
                val hadBoss = world.boss != null
                val scoreBefore = world.score
                game.update(1f / 60f)
                val rules = game.endlessRules
                val boss = world.boss
                if (!hadBoss && boss != null) {
                    if (firstBossAt == null) firstBossAt = rules.dawnClock
                    bossStartedAt = rules.dawnClock
                    assertTrue(world.walls.none { it.x > GameCore.BIRD_X }, "Walls ahead clear before a boss")
                }
                if (boss != null) assertEquals(bossStartedAt, rules.dawnClock, "The dawn clock waits during a fight")
                if (hadBoss && boss == null) {
                    assertEquals(scoreBefore + GameCore.BOSS_BONUS, world.score)
                    assertTrue(rules.nextBossAt - rules.dawnClock in GameCore.BOSS_MIN_INTERVAL..GameCore.BOSS_MAX_INTERVAL)
                }
                if (firstDriftAt == null && world.walls.any { it.driftAmplitude > 0f }) firstDriftAt = rules.dawnClock
                if (sunriseScore == null && game.progress() == 1f) sunriseScore = world.score
                world.gusts.filter { it.x <= GameCore.BIRD_X }.forEach { encounteredGusts += it.nextWallId }
                if (world.phase == GamePhase.OVER) {
                    failureState =
                        "frame=$frame score=${world.score} y=${world.moth.y} vy=${world.moth.vy} held=$heldFrames cooldown=${world.moth.shotCooldown} target=${world.targetWall()} wall=${world.walls.firstOrNull()}"
                }
            }
        }
        if (failureState != null) return failureState
        assertTrue(world.score > checkNotNull(sunriseScore))
        assertTrue(encounteredGusts.isNotEmpty(), "The route must exercise wind, not just ordinary walls")
        assertEquals(0.16f, game.gustChance(), 0.001f)
        assertTrue(checkNotNull(firstDriftAt) >= 60f, "Drifting bands wait for the first minute")
        // Walls already in flight clear out before the boss arrives, which takes a few seconds.
        assertTrue(checkNotNull(firstBossAt) in GameCore.BOSS_MIN_INTERVAL..GameCore.BOSS_MAX_INTERVAL + 10f, "$firstBossAt")
        assertTrue(world.bossesDefeated >= 1)
        return null
    }

    /**
     * The test pilot is a capable player, not a perfect one, so long flights are
     * judged across [SEEDS]. A rule broken on any seed fails at once; a flight the
     * pilot loses only counts against [atLeast]. This keeps the tests from hanging on
     * one lucky random sequence while still catching a flight that gets harder.
     */
    private fun assertMostSeedsClear(
        flight: String,
        atLeast: Int,
        fly: (seed: Int) -> String?,
    ) {
        val failures = SEEDS.mapNotNull { seed -> fly(seed)?.let { "seed $seed: $it" } }
        assertTrue(
            SEEDS.count() - failures.size >= atLeast,
            "$flight: the pilot cleared ${SEEDS.count() - failures.size} of ${SEEDS.count()} seeds, " +
                "expected at least $atLeast.\n${failures.joinToString("\n")}",
        )
    }

    private companion object {
        val SEEDS = 1..20
    }

    @Test fun anAlignedPulseHitsTheBossOnceOnArrival() {
        assertBossPulseImpact(aligned = true, expectedEvent = GameEvent.BOSS_HIT, expectedDamage = 1)
    }

    @Test fun aMisalignedPulseMissesTheBossWithoutDamagingIt() {
        assertBossPulseImpact(aligned = false, expectedEvent = GameEvent.MISS, expectedDamage = 0)
    }

    private fun assertBossPulseImpact(
        aligned: Boolean,
        expectedEvent: GameEvent,
        expectedDamage: Int,
    ) {
        val game = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(CalmBoss.GREY_OWL)))
        val boss = assertNotNull(game.world.boss)
        val step = 1f / 60f
        boss.update(1f, BossFight.HOME_Y)
        assertEquals(BossState.HOVER, boss.state)
        val initialHealth = boss.health
        val missY = boss.y + boss.hitRadius + 20f
        game.world.moth.y = if (aligned) boss.y else missY
        game.start()
        game.beginPress()
        game.endPress(GameCore.HOLD_SECONDS)
        val pulse = game.world.pulses.single()
        assertEquals(GameCore.BOSS_TARGET, pulse.targetId)
        // Place the fired pulse one and a half steps short of the boss.
        pulse.x = boss.x - boss.radius - GameCore.PULSE_SPEED * step * 1.5f
        // Move the moth to the opposite aim height after release.
        game.world.moth.y = if (aligned) missY else boss.y
        game.takeEvents()

        game.update(step)
        assertSame(pulse, game.world.pulses.single())
        assertEquals(initialHealth, boss.health)
        assertTrue(game.takeEvents().isEmpty())

        game.update(step)
        assertTrue(game.world.pulses.isEmpty())
        assertEquals(initialHealth - expectedDamage, boss.health)
        assertEquals(listOf(expectedEvent), game.takeEvents())
    }

    @Test fun stayingInTheDiveLaneEndsTheRun() {
        val game = GameCore()
        game.start()
        game.summonEndlessBoss()
        repeat(1_200) {
            if (game.world.phase == GamePhase.PLAYING) {
                if (game.world.moth.y > 300f && game.world.moth.vy > 0f) game.flap()
                game.update(1f / 60f)
            }
        }
        assertEquals(GamePhase.OVER, game.world.phase)
        assertEquals(BossState.SWOOP, game.world.boss?.state)
        assertTrue(GameEvent.HIT in game.takeEvents())
    }

    @Test fun simulationRecordsDescribeThemselvesForTestFailures() {
        val records =
            listOf(
                Wall(1, 200f, baseCenter = 300f, movement = WallMovement.DriftUntilCut(20f), driftPhase = 1f),
                Pulse(1, 100f, 300f),
                Spark(1f, 2f, 3f, 4f, 0.5f, warm = true),
                WindGust(10f, GameCore.GUST_WIDTH, -1, 2),
            )
        assertEquals(
            listOf(
                "Wall(id=1, x=200, gapCenter=null, pulsePending=false, scored=false, openAge=0, baseCenter=300, " +
                    "weakHalfHeight=80, openingHeight=164, missAge=0, driftAmplitude=20, driftPhase=1)",
                "Pulse(targetId=1, x=100, y=300)",
                "Spark(x=1, y=2, vx=3, vy=4, life=0.5, warm=true)",
                "WindGust(x=10, width=112, direction=-1, nextWallId=2, strength=1, dispersing=false)",
            ),
            records.map { it.toString() },
        )
        val spark = records[2] as Spark
        assertEquals(3f, spark.vx)
        assertEquals(4f, spark.vy)
        assertEquals(GameCore.GUST_WIDTH, (records[3] as WindGust).width)
        assertEquals(-1, GameCore.BOSS_TARGET)
        assertEquals(5, GameCore.BOSS_BONUS)
    }

    @Test fun bossRushFightsEveryBirdInOrderAgainstTheClock() {
        assertMostSeedsClear("Boss rush", atLeast = 17) { seed -> guidedBossRush(seed) }
    }

    @Test fun bossRushKeepsItsOpeningTimerPerFlight() {
        val first = GameCore(GameMode.BossRush).apply { start() }
        val second = GameCore(GameMode.BossRush).apply { start() }
        val step = 1f / 60f

        repeat(35) {
            first.update(step)
            second.update(step)
        }
        assertEquals(null, first.world.boss)
        assertEquals(null, second.world.boss)

        repeat(30) { first.update(step) }
        assertEquals(CalmBoss.GREY_OWL, first.world.boss?.kind)
        assertEquals(null, second.world.boss)

        repeat(30) { second.update(step) }
        assertEquals(CalmBoss.GREY_OWL, second.world.boss?.kind)
    }

    /** Flies a boss rush, checking its rules throughout. Returns why the flight failed, or null. */
    private fun guidedBossRush(seed: Int): String? {
        val game = GameCore(GameMode.BossRush, seed)
        val pilot = TestPilot()
        val world = game.world
        assertTrue(world.walls.isEmpty())
        game.start()
        assertEquals(null, world.boss, "Boss rush brings its own birds after a breather")
        var heldFrames = 0
        val order = mutableListOf<BossKind>()
        var failureState: String? = null
        val trace = ArrayDeque<String>()
        repeat(12_000) { frame ->
            if (world.phase == GamePhase.PLAYING) {
                heldFrames = pilot.guide(game, frame, heldFrames)
                val before = world.flightTime
                game.update(1f / 60f)
                trace.addLast("${world.moth.y.toInt()}/${world.moth.vy.toInt()}/${world.boss?.state}/${world.activeGust()?.direction}")
                if (trace.size > 90) trace.removeFirst()
                assertTrue(world.flightTime > before, "The rush clock never stops")
                world.boss?.kind?.let { if (order.lastOrNull() != it) order += it }
                if (world.phase == GamePhase.OVER) {
                    val boss = world.boss
                    failureState =
                        "frame=$frame y=${world.moth.y} boss=${boss?.kind} ${boss?.state} at ${boss?.y} " +
                        "shots=${boss?.shots?.map { "${it.x},${it.y}" }} gap=${boss?.volleyGap} trace=$trace"
                }
            }
        }
        if (world.phase != GamePhase.WON) return failureState ?: "still flying: ${world.phase}"
        assertEquals(BossKind.entries.toList(), order.toList())
        assertEquals(BossKind.entries.size, world.score)
        assertEquals(1f, game.progress())
        assertTrue(world.walls.isEmpty())
        assertEquals(1, game.takeEvents().count { it == GameEvent.WIN })
        return null
    }

    @Test fun anEndlessSunriseMustBeAPercentage() {
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = 101) }
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = -1) }
    }

    @Test fun ravenDraftsSpawnInTheSampledDirection() {
        for (direction in listOf(-1, 1)) {
            val windDirection =
                object : Random() {
                    override fun nextBits(bitCount: Int) = if (direction < 0 && bitCount == 1) 1 else 0
                }
            val game = GameCore(GameMode.Endless(), 0, 300f) { windDirection }
            game.summonEndlessBoss(EnrageableBoss.NIGHT_RAVEN)
            game.start()
            repeat(120) { tick ->
                if (game.world.gusts.isEmpty()) {
                    if (tick > 0 && tick % 37 == 0) game.flap()
                    game.update(1f / 60f)
                }
            }
            val draft = game.world.gusts.single()
            assertEquals(direction, draft.direction)
            assertEquals(GameCore.GUST_WIDTH, draft.width)
        }
    }

    @Test fun anEnragedBossBlowsAwayDraftsAlreadyInTheSky() {
        val game = GameCore()
        val step = 1f / 60f
        game.start()
        game.summonEndlessBoss(EnrageableBoss.NIGHT_RAVEN)
        val draft = WindGust(GameCore.BIRD_X - 20f, 400f, 1, 0)
        game.world.addGust(draft)
        game.update(step)
        assertFalse(draft.dispersing)
        assertEquals(1f, draft.strength)
        checkNotNull(game.world.boss).provoke()
        game.update(step)
        assertTrue(draft.dispersing)
        game.update(step)
        assertTrue(draft.strength < 1f)
        val before = game.world.moth.y
        val wind = GameCore.GUST_DRIFT * draft.strength
        game.update(step)
        assertEquals(before + (game.world.moth.vy + wind) * step, game.world.moth.y, 0.001f)
        repeat((GameCore.GUST_DISPERSE_SECONDS * 60).toInt() + 2) {
            if (game.world.moth.y > 300f && game.world.moth.vy > 0f) game.flap()
            game.update(step)
        }
        assertFalse(draft in game.world.gusts, "The draft is gone once it has faded")
    }

    @Test fun practiceFliesExactlyTheGivenWallsAndNeverEnds() {
        val layout = listOf(PracticeWall(260f, 350f, 246f, opened = true), PracticeWall(700f, 300f, 200f))
        val game = GameCore(GameMode.Practice(layout, speed = 90f))
        assertEquals(listOf(260f, 700f), game.world.walls.map { it.x })
        assertEquals(listOf(350f, null), game.world.walls.map { it.gapCenter }, "Only the opened wall starts open")
        assertEquals(listOf(246f, 200f), game.world.walls.map { it.openingHeight })
        game.start()
        assertEquals(null, game.world.boss, "Practice has no birds")
        // Hold the moth in the open doorway past the first wall, before the closed second one arrives.
        repeat(300) {
            if (game.world.moth.y > 360f && game.world.moth.vy > 0f) game.flap()
            game.update(1f / 60f)
        }
        assertEquals(1, game.world.score)
        assertEquals(GamePhase.PLAYING, game.world.phase, "Clearing a practice wall does not win")
        assertEquals(90f, game.baseWallSpeed())
        assertEquals(0f, game.progress(), "The sky stays at dusk")
        assertTrue(game.world.walls.size <= layout.size && game.world.gusts.isEmpty(), "Nothing new is spawned")
    }

    @Test fun everyModePlaysByItsOwnRules() {
        assertTrue(GameCore(GameMode.Level(Campaign.levels.first())).rules is LevelRules)
        assertTrue(GameCore(GameMode.Endless()).rules is EndlessRules)
        assertTrue(GameCore(GameMode.BossRush).rules is RushRules)
        assertTrue(GameCore(GameMode.Practice(emptyList())).rules is PracticeRules)
    }

    @Test fun aPulseCutsAtTheBandPositionAfterItDrifts() {
        val game = GameCore(GameMode.Practice(emptyList()))
        val step = 1f / 60f
        val wall = Wall(0, 120f, movement = WallMovement.DriftUntilCut(40f))
        game.world.replaceWalls(wall)
        val centerAfterScroll = wall.weakCenterIn(step)
        assertNotEquals(wall.weakCenter, centerAfterScroll)
        game.beginPress()
        game.endPress(GameCore.HOLD_SECONDS)
        game.takeEvents()

        game.update(step)

        assertEquals(centerAfterScroll, assertNotNull(wall.gapCenter), 0.001f)
        assertEquals(listOf(GameEvent.OPEN), game.takeEvents())
    }

    @Test fun worldFourTeachesMotionAndDraftsBeforeCombiningThem() {
        val levels = Campaign.chapters.last().levels
        val first = levels.first()
        assertIs<WallMovement.DriftThroughCut>(first.walls.first().movement)
        assertTrue(first.walls.any { it.movement == WallMovement.Stationary })
        assertTrue(first.walls.any { it.movement is WallMovement.DriftUntilCut })
        assertTrue(first.walls.all { it.wind == 0 })

        val second = levels[1]
        assertTrue(second.walls.filter { it.wind != 0 }.all { it.movement == WallMovement.Stationary })
        val world = GameCore(GameMode.Level(second)).world
        assertEquals(listOf(-1, 1), world.gusts.map { it.direction })
        assertEquals(listOf(1, 2), world.gusts.map { draft -> world.walls.indexOfFirst { it.id == draft.nextWallId } })
        for (draft in world.gusts) {
            val wall = world.walls.single { it.id == draft.nextWallId }
            assertEquals(GameCore.GUST_RECOVERY_DISTANCE, wall.x - draft.x - draft.width)
        }
        assertTrue(levels[2].walls.any { it.wind != 0 && it.movement is WallMovement.DriftThroughCut })
    }

    @Test fun wallCollisionUsesTheOpeningAfterItDriftsThisTick() {
        val game = GameCore(GameMode.Practice(emptyList()))
        val step = 0.1f
        val wall =
            Wall(
                id = 0,
                x = GameCore.BIRD_X,
                gapCenter = 350f,
                movement = WallMovement.DriftThroughCut(50f),
                driftPhase = PI.toFloat(),
            )
        game.world.replaceWalls(wall)
        game.start()
        game.takeEvents()
        val moth = game.world.moth
        // Stay just inside the bottom edge until the opening drifts up.
        moth.y = assertNotNull(wall.opening).bottom - GameCore.BIRD_RADIUS - 2f
        moth.vy = -GameCore.GRAVITY * step

        game.update(step)

        assertEquals(GamePhase.OVER, game.world.phase)
        assertEquals(listOf(GameEvent.HIT), game.takeEvents())
    }

    @Test fun stormCrowReturnsOnlyAfterTheLastGauntletWallAndRecovery() {
        val crow = EnrageableBoss.STORM_CROW
        val game = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(crow)), invincible = true)
        val world = game.world
        val boss = assertNotNull(world.boss)
        val step = 1f / 60f
        game.start()

        fun advanceUntil(state: BossState) {
            repeat(1_200) {
                if (boss.state == state) return
                game.update(step)
            }
            error("Expected $state but reached ${boss.state}")
        }

        advanceUntil(BossState.HOVER)
        repeat(crow.health - crow.enrageAt) { assertTrue(boss.strike(boss.y)) }
        assertEquals(BossState.ENRAGE, boss.state)
        assertTrue(world.walls.isEmpty())
        advanceUntil(BossState.RETREAT)
        assertTrue(world.walls.isEmpty())
        advanceUntil(BossState.GAUNTLET)
        assertEquals(BossFight.OFFSCREEN_X, boss.x)
        assertEquals(3, world.walls.size)
        assertTrue(world.walls.any { it.driftAmplitude == 0f })
        assertTrue(world.walls.any { it.driftAmplitude > 0f })
        assertTrue(world.gusts.isEmpty())
        assertEquals(110f, game.baseWallSpeed())
        assertFalse(boss.hittable())

        // Clearing the front of the last wall is insufficient while its back edge is in range.
        val last = world.walls.last()
        repeat(1_000) {
            if (last.x >= GameCore.BIRD_X - GameCore.BIRD_RADIUS) game.update(step)
        }
        assertEquals(BossState.GAUNTLET, boss.state)
        assertFalse(last.scored)
        assertTrue(boss.shots.isEmpty())

        advanceUntil(BossState.RECOVER)
        assertTrue(world.walls.all { it.scored })
        assertEquals(0, world.score)
        assertEquals(0, world.bossesDefeated)
        repeat(59) { game.update(step) }
        assertEquals(BossState.RECOVER, boss.state)
        assertFalse(boss.hittable())
        assertTrue(boss.shots.isEmpty())
        val events = game.takeEvents()
        assertEquals(1, events.count { it == GameEvent.BOSS_ENRAGE })
        assertTrue(events.none { it in listOf(GameEvent.BOSS_CRY, GameEvent.BOSS_CHARGE, GameEvent.BOSS_FIRE, GameEvent.BOSS_DOWN) })

        advanceUntil(BossState.ENTER)
        assertTrue(boss.enraged)
        assertEquals(crow.enrageAt, boss.health)
        advanceUntil(BossState.HOVER)
        assertTrue(boss.strike(boss.y))
        advanceUntil(BossState.CHARGE)
        assertTrue(GameEvent.BOSS_CHARGE in game.takeEvents())
        assertFalse(boss.inIntermission)
        repeat(boss.health) { assertTrue(boss.strike(boss.y)) }
        game.takeEvents().also {
            assertEquals(1, it.count { event -> event == GameEvent.BOSS_DOWN })
            assertFalse(GameEvent.BOSS_ENRAGE in it)
        }
    }

    @Test fun everyLevelCanBeClearedThroughItsFinalWall() {
        // Only the Night Raven's drafts depend on the seed, so the other levels clear every seed or none.
        for (level in Campaign.levels) {
            assertMostSeedsClear(level.toString(), atLeast = 15) { seed -> guidedLevel(level, seed) }
        }
    }

    /** Flies [level], checking its rules on a win. Returns why the flight failed, or null. */
    private fun guidedLevel(
        level: FlightLevel,
        seed: Int,
    ): String? {
        val game = GameCore(GameMode.Level(level), seed)
        val pilot = TestPilot()
        val world = game.world
        game.start()
        var heldFrames = 0
        var failureState: String? = null
        var bossArrivedAtScore: Int? = null
        val trace = ArrayDeque<String>()
        repeat(6_000) { frame ->
            if (world.phase == GamePhase.PLAYING) {
                heldFrames = pilot.guide(game, frame, heldFrames)
                game.update(1f / 60f)
                trace.addLast("${world.moth.y.toInt()}/${world.moth.vy.toInt()}/${world.boss?.state}/$heldFrames")
                if (trace.size > 70) trace.removeFirst()
                if (bossArrivedAtScore == null && world.boss != null) bossArrivedAtScore = world.score
                if (world.phase == GamePhase.OVER) {
                    failureState =
                        "$level frame=$frame score=${world.score} y=${world.moth.y} wall=${world.walls.firstOrNull()} " +
                        "vy=${world.moth.vy} gliding=${world.moth.gliding} held=$heldFrames " +
                        "boss=${world.boss?.state}@${world.boss?.y} t=${world.boss?.stateTime} lane=${world.boss?.targetY} " +
                        "enraged=${world.boss?.enraged} shots=${world.boss?.shots?.map { "${it.x},${it.y}" }} trace=$trace"
                }
            }
        }
        if (world.phase != GamePhase.WON) return failureState ?: "still flying: ${world.phase}"
        assertEquals(level.wallCount, world.score)
        assertEquals(1, game.takeEvents().count { it == GameEvent.WIN })
        assertEquals(1f, game.progress(), 0.001f)
        if (level.boss == null) {
            assertEquals(null, bossArrivedAtScore)
        } else {
            assertEquals(level.wallCount, bossArrivedAtScore, "$level boss waits for the last wall")
            assertEquals(1, world.bossesDefeated)
            assertEquals(null, world.boss)
        }
        return null
    }

    @Test fun aNewGameOfALevelLaysOutTheSameAuthoredWallsAndBothWindDirections() {
        val game = GameCore(GameMode.Level(checkNotNull(Campaign.level("1-3"))))
        val initialWalls = game.world.walls.map { it.toString() }
        val initialGusts = game.world.gusts.map { it.toString() }
        assertEquals(listOf(-1, 1), game.world.gusts.map { it.direction })
        game.start()
        repeat(90) { game.update(1f / 60f) }
        assertEquals(GamePhase.OVER, game.world.phase)

        val retry = GameCore(game.mode)

        assertEquals(initialWalls, retry.world.walls.map { it.toString() })
        assertEquals(initialGusts, retry.world.gusts.map { it.toString() })
        assertEquals(0, retry.world.score)
    }

    private fun GameCore.gustChance(): Float = endlessRules.gustChance()

    private val GameCore.endlessRules: EndlessRules get() = rules as EndlessRules
}
