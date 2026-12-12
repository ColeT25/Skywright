package com.skywright.game

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class GameCoreTest {
    @Test fun aLaterEndlessStartGeneratesTheFirstWallAtTheChosenDifficulty() {
        val alwaysGustAndDrift =
            object : Random() {
                override fun nextBits(bitCount: Int) = 0
            }
        val game = GameCore(GameMode.Endless(sunrise = 60), 0, 300f) { alwaysGustAndDrift }
        game.start()
        assertEquals(180f, game.elapsed)
        assertEquals(120, game.secondsToDawn())
        assertEquals(170f, game.wallSpeed())
        assertEquals(0, game.score)
        assertTrue(game.nextBossAt >= game.elapsed + GameCore.BOSS_MIN_INTERVAL)
        val first = game.walls.first()
        assertEquals(164f - 32f * 0.60f, game.gapHeight(first))
        assertEquals(80f - 44f * 0.60f, first.weakHalfHeight)
        assertTrue(first.driftAmplitude > 0f)
        assertTrue(game.gusts.first().x < first.x)
        game.update(1f / 60f)
        assertTrue(game.elapsed > 180f)
        assertEquals(null, game.boss)
    }

    @Test fun anEnragedOpenerMatchesSummoningAndProvokingTheBird() {
        val shortcut =
            GameCore().apply {
                start()
                summonBoss(EnrageableBoss.NIGHT_RAVEN)
                boss?.provoke()
            }
        val direct = GameCore(GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.NIGHT_RAVEN)))
        direct.start()
        repeat(30) {
            shortcut.update(1f / 60f)
            direct.update(1f / 60f)
        }
        assertEquals(shortcut.birdY, direct.birdY)
        assertEquals(shortcut.boss?.state, direct.boss?.state)
        assertEquals(shortcut.boss?.health, direct.boss?.health)
        assertEquals(shortcut.boss?.enraged, direct.boss?.enraged)
        assertEquals(shortcut.boss?.x, direct.boss?.x)
        assertTrue(direct.walls.isEmpty())
    }

    @Test fun quickTapFlapsWithoutFiring() {
        val game = GameCore()
        game.start()
        repeat(24) { game.update(1f / 60f) }
        assertTrue(game.birdVy > 0f)
        game.takeEvents()
        game.beginPress()
        game.endPress(0.1f)
        assertTrue(game.pulses.isEmpty())
        assertEquals(0f, game.shotCooldown, 0.001f)
        assertEquals(GameCore.FLAP_SPEED, game.birdVy)
        assertEquals(listOf(GameEvent.FLAP), game.takeEvents())
    }

    @Test fun releaseFiresAtCurrentHeightButOpensAtTargetCenter() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        assertTrue(game.gliding)
        val sampled = game.birdY
        game.endPress(0.2f)
        assertFalse(game.gliding)
        assertEquals(sampled, game.pulses.single().y, 0.01f)
        assertTrue(game.shotCooldown > 0f)
        assertTrue(GameEvent.FIRE in game.takeEvents())
        repeat(25) { game.update(1f / 60f) }
        assertEquals(game.walls.first().weakCenter, game.walls.first().gapCenter!!, 0.01f)
        assertNotEquals(sampled, game.walls.first().gapCenter!!)
        assertNotEquals(sampled, game.birdY)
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
        assertTrue(game.sparks.isNotEmpty())
        assertEquals(0, draws)
    }

    @Test fun aWallAcceptsOnlyOnePulseAndAnotherHoldCannotShootWhileTheFirstIsInFlight() {
        val game = GameCore()
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(1, game.pulses.size)
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(1, game.pulses.size)
        repeat(25) { game.update(1f / 60f) }
        val first = game.walls.first()
        val opening = first.gapCenter
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(opening, first.gapCenter)
        assertFalse(first.pulsePending)
        assertTrue(game.pulses.isEmpty())
        assertTrue(game.shotCooldown > 0f)
    }

    @Test fun pausingDuringAGlideCancelsThePendingShot() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        assertTrue(game.gliding)
        game.pause()
        game.endPress(1f)
        assertFalse(game.gliding)
        assertTrue(game.pulses.isEmpty())
        game.resume()
        assertEquals(GamePhase.PLAYING, game.phase)
    }

    @Test fun glideBuildsWorldSpeedAndReturnsToTheSunrisePaceAfterRelease() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(40) { game.update(1f / 60f) }
        assertTrue(game.gliding)
        assertTrue(game.glideBoost > 0f)
        assertTrue(game.wallSpeed() > game.baseWallSpeed())
        game.endPress(40f / 60f)
        val boostedSpeed = game.wallSpeed()
        repeat(20) { game.update(1f / 60f) }
        assertTrue(game.wallSpeed() < boostedSpeed)
        assertEquals(0f, game.glideBoost, 0.001f)
        assertEquals(game.baseWallSpeed(), game.wallSpeed(), 0.001f)
    }

    @Test fun glideSettlesAtTheNewSlightlySteeperFallSpeed() {
        val game = GameCore()
        game.start()
        game.beginPress()
        repeat(85) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.phase)
        assertTrue(game.gliding)
        assertEquals(195f, game.birdVy, 0.01f)
    }

    @Test fun windMovesTheMothInItsMarkedDirectionWhileInsideTheStream() {
        fun flight(direction: Int): Float {
            val game = GameCore()
            game.walls.clear()
            game.walls += Wall(99, 800f)
            if (direction != 0) game.gusts += WindGust(40f, 112f, direction, 99)
            game.start()
            repeat(10) { game.update(1f / 60f) }
            assertEquals(GamePhase.PLAYING, game.phase)
            return game.birdY
        }
        val calm = flight(0)
        assertEquals(calm - GameCore.GUST_DRIFT / 6f, flight(-1), 0.01f)
        assertEquals(calm + GameCore.GUST_DRIFT / 6f, flight(1), 0.01f)
    }

    @Test fun campaignDraftsRampInAndOutDeterministicallyInBothDirections() {
        fun pass(direction: Int): List<Float> {
            val game = GameCore(GameMode.Level(checkNotNull(Campaign.level("1-3"))))
            game.start()
            val draft = game.gusts.single { it.direction == direction }
            return draftPass(game, draft)
        }

        for (direction in listOf(-1, 1)) {
            assertEquals(pass(direction), pass(direction))
        }
    }

    @Test fun overlappingDraftsCancelOrKeepTheirBoundedPush() {
        val game = GameCore()
        game.start()
        val step = 1f / 60f
        val up = WindGust(GameCore.BIRD_X - 35f, GameCore.GUST_WIDTH, -1, 0)
        val down = up.copy(direction = 1)
        game.gusts += listOf(up, down)
        assertEquals(0f, windSpeed(game, step), 0.01f)
        down.strength = 0.5f
        assertEquals(-GameCore.GUST_DRIFT / 2f, windSpeed(game, step), 0.01f)
        game.gusts += up.copy()
        assertEquals(-GameCore.GUST_DRIFT, windSpeed(game, step), 0.01f)
    }

    @Test fun gustsWaitForTheIntroductionAndReserveRecoverySpaceBeforeTheNextWall() {
        val alwaysGust =
            object : Random() {
                override fun nextBits(bitCount: Int) = 0
            }
        val game = GameCore(GameMode.Endless(), 0, 300f) { alwaysGust }
        game.start()
        game.walls.last().x = 900f
        game.update(1f / 60f)
        assertEquals(0f, game.gustChance(), 0f)
        assertTrue(game.gusts.isEmpty())
        repeat(1_500) {
            game.walls.clear()
            game.walls += Wall(99, 1000f, gapCenter = 350f)
            if (game.birdY > 350f && game.birdVy > 0f) game.flap()
            game.update(1f / 60f)
        }
        assertEquals(GamePhase.PLAYING, game.phase)
        assertTrue(game.gustChance() > 0f)
        game.walls.clear()
        game.walls += Wall(99, 900f, gapCenter = 350f)
        game.update(1f / 60f)
        val gust = game.gusts.single()
        val nextWall = game.walls.single { it.id == gust.nextWallId }
        assertTrue(nextWall.x - (gust.x + gust.width) >= GameCore.GUST_RECOVERY_DISTANCE)
        assertTrue((nextWall.x - gust.x - gust.width) / 250f >= 1.4f)
        game.walls.last().x = 900f
        game.update(1f / 60f)
        assertEquals(1, game.gusts.size)
        draftPass(game, gust)
    }

    @Test fun aPulseOutsideTheWeakBandDoesNotOpenTheWallAndCanBeRetried() {
        val game = GameCore()
        game.walls.clear()
        game.walls += Wall(99, 340f, baseCenter = 500f, weakHalfHeight = 30f)
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        repeat(25) { game.update(1f / 60f) }
        assertEquals(null, game.walls.first().gapCenter)
        assertTrue(GameEvent.MISS in game.takeEvents())
        assertFalse(game.walls.first().pulsePending)
        game.beginPress()
        game.endPress(0.2f)
        assertTrue(game.pulses.isEmpty())
        repeat(30) { game.update(1f / 60f) }
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(99, game.pulses.single().targetId)
    }

    @Test fun pulseThatArrivesAfterWallIsTooCloseCannotSaveBird() {
        val game = GameCore()
        game.walls.clear()
        game.walls += Wall(99, 109f)
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        game.update(1f / 60f)
        assertEquals(null, game.walls.first().gapCenter)
        assertEquals(GamePhase.OVER, game.phase)
    }

    @Test fun openGapAllowsPassageAndScoresExactlyOnce() {
        val game = GameCore()
        game.walls.clear()
        game.walls += Wall(99, 30f, gapCenter = 350f)
        game.start()
        repeat(3) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.phase)
        assertEquals(1, game.score)
    }

    @Test fun restartResetsTheRun() {
        val game = GameCore()
        game.start()
        game.walls.first().x = 20f
        game.walls.first().gapCenter = 350f
        game.update(1f / 60f)
        game.walls[1].x = GameCore.BIRD_X
        game.update(1f / 60f)
        assertEquals(GamePhase.OVER, game.phase)
        assertEquals(1, game.score)
        assertTrue(game.elapsed > 0f)

        game.restart()

        assertEquals(GamePhase.PLAYING, game.phase)
        assertEquals(0, game.score)
        assertEquals(0f, game.elapsed)
        assertEquals(listOf(340f, 740f, 1140f), game.walls.map { it.x })
        assertTrue(game.walls.all { it.gapCenter == null && !it.scored })
        assertEquals(listOf(GameEvent.FLAP), game.takeEvents())
    }

    @Test fun aRestartReplaysItsSeedUnlessGivenANewOne() {
        val game = GameCore(seed = 4)
        val firstBossAt = game.nextBossAt
        game.start()
        repeat(120) { game.update(1f / 60f) }

        game.restart()
        assertEquals(4, game.seed)
        assertEquals(firstBossAt, game.nextBossAt, "The same seed plays out the same way")

        game.restart(seed = 5)
        assertEquals(5, game.seed)
        assertEquals(GameCore(seed = 5).nextBossAt, game.nextBossAt)
        assertNotEquals(firstBossAt, game.nextBossAt, "A new seed brings a new flight")
    }

    @Test fun solidWallKillsAndPauseFreezesSimulation() {
        val game = GameCore()
        game.start()
        game.pause()
        val y = game.birdY
        game.update(0.5f)
        assertEquals(y, game.birdY)
        game.resume()
        game.walls.clear()
        game.walls += Wall(99, 105f)
        game.update(1f / 60f)
        assertEquals(GamePhase.OVER, game.phase)
        assertTrue(GameEvent.HIT in game.takeEvents())
    }

    @Test fun aimingAtVisibleWeakBandsCanClearSeveralWalls() {
        val game = GameCore()
        game.start()
        var failureState = ""
        var heldFrames = 0
        repeat(600) { frame ->
            heldFrames = TestPilot.guide(game, frame, heldFrames)
            game.update(1f / 60f)
            if (game.phase == GamePhase.OVER && failureState.isEmpty()) {
                val wall = game.walls.firstOrNull { it.x + GameCore.WALL_WIDTH >= GameCore.BIRD_X - GameCore.BIRD_RADIUS }
                failureState = "frame=$frame score=${game.score} y=${game.birdY} wall=$wall"
            }
        }
        assertEquals(GamePhase.PLAYING, game.phase, failureState)
        assertTrue(game.score >= 3)
    }

    @Test fun sunriseCapsTheDifficultyWithoutEndingEndlessFlight() {
        val game = GameCore(GameMode.Endless(), GameCore.DEFAULT_SEED, 0.5f) { Random(it) }
        assertEquals(110f, game.wallSpeed(), 0.001f)
        game.start()
        repeat(40) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.phase)
        assertTrue(game.elapsed > 0.5f)
        assertEquals(1f, game.dawnProgress(), 0.001f)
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
        game.start()
        var failureState: String? = null
        var heldFrames = 0
        var sunriseScore: Int? = null
        val encounteredGusts = mutableSetOf<Int>()
        var firstDriftAt: Float? = null
        var firstBossAt: Float? = null
        var bossStartedAt = 0f
        repeat(19_800) { frame ->
            if (game.phase == GamePhase.PLAYING) {
                heldFrames = TestPilot.guide(game, frame, heldFrames)
                val hadBoss = game.boss != null
                val scoreBefore = game.score
                game.update(1f / 60f)
                val boss = game.boss
                if (!hadBoss && boss != null) {
                    if (firstBossAt == null) firstBossAt = game.elapsed
                    bossStartedAt = game.elapsed
                    assertTrue(game.walls.none { it.x > GameCore.BIRD_X }, "Walls ahead clear before a boss")
                }
                if (boss != null) assertEquals(bossStartedAt, game.elapsed, "The dawn clock waits during a fight")
                if (hadBoss && boss == null) {
                    assertEquals(scoreBefore + GameCore.BOSS_BONUS, game.score)
                    assertTrue(game.nextBossAt - game.elapsed in GameCore.BOSS_MIN_INTERVAL..GameCore.BOSS_MAX_INTERVAL)
                }
                if (firstDriftAt == null && game.walls.any { it.driftAmplitude > 0f }) firstDriftAt = game.elapsed
                if (sunriseScore == null && game.dawnProgress() == 1f) sunriseScore = game.score
                game.gusts.filter { it.x <= GameCore.BIRD_X }.forEach { encounteredGusts += it.nextWallId }
                if (game.phase == GamePhase.OVER) {
                    failureState =
                        "frame=$frame score=${game.score} y=${game.birdY} vy=${game.birdVy} held=$heldFrames cooldown=${game.shotCooldown} target=${game.targetWall()} wall=${game.walls.firstOrNull()}"
                }
            }
        }
        if (failureState != null) return failureState
        assertTrue(game.score > checkNotNull(sunriseScore))
        assertTrue(encounteredGusts.isNotEmpty(), "The route must exercise wind, not just ordinary walls")
        assertEquals(0.16f, game.gustChance(), 0.001f)
        assertTrue(checkNotNull(firstDriftAt) >= 60f, "Drifting bands wait for the first minute")
        // Walls already in flight clear out before the boss arrives, which takes a few seconds.
        assertTrue(checkNotNull(firstBossAt) in GameCore.BOSS_MIN_INTERVAL..GameCore.BOSS_MAX_INTERVAL + 10f, "$firstBossAt")
        assertTrue(game.bossesDefeated >= 1)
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

    @Test fun releasingWithOnlyABossInViewFiresAtIt() {
        val game = GameCore()
        game.start()
        game.summonBoss()
        assertTrue(game.walls.isEmpty())
        val boss = checkNotNull(game.boss)
        assertFalse(game.canFire(), "The boss is still off screen")
        assertEquals(null, game.aimX())
        repeat(80) {
            if (game.birdY > 350f && game.birdVy > 0f) game.flap()
            game.update(1f / 60f)
        }
        assertEquals(BossState.HOVER, boss.state)
        assertTrue(game.canFire())
        assertEquals(boss.x - boss.radius, game.aimX())
        assertEquals(boss.aligned(game.birdY), game.aimAligned())
        game.summonBoss()
        assertEquals(boss, game.boss, "Summoning again keeps the current fight")

        game.beginPress()
        game.endPress(GameCore.HOLD_SECONDS)
        assertEquals(GameCore.BOSS_TARGET, game.pulses.single().targetId)
        game.takeEvents()
        repeat(40) { game.update(1f / 60f) }
        assertTrue(game.pulses.isEmpty())
        val events = game.takeEvents()
        assertTrue(GameEvent.MISS in events || GameEvent.BOSS_HIT in events)
    }

    @Test fun stayingInTheDiveLaneEndsTheRun() {
        val game = GameCore()
        game.start()
        game.summonBoss()
        repeat(1_200) {
            if (game.phase == GamePhase.PLAYING) {
                if (game.birdY > 300f && game.birdVy > 0f) game.flap()
                game.update(1f / 60f)
            }
        }
        assertEquals(GamePhase.OVER, game.phase)
        assertEquals(BossState.SWOOP, game.boss?.state)
        assertTrue(GameEvent.HIT in game.takeEvents())
    }

    @Test fun simulationRecordsDescribeThemselvesForTestFailures() {
        val records =
            listOf(
                Wall(1, 200f, baseCenter = 300f, driftAmplitude = 20f, driftPhase = 1f),
                Pulse(1, 100f, 300f),
                Spark(1f, 2f, 3f, 4f, 0.5f, warm = true),
                WindGust(10f, GameCore.GUST_WIDTH, -1, 2),
            )
        records.forEach { record ->
            assertTrue(record.toString().isNotEmpty())
            assertEquals(record.hashCode(), record.hashCode())
            assertNotEquals<Any>(record, "not a record")
        }
        val wall = records[0] as Wall
        assertEquals(wall, wall.copy())
        assertNotEquals(wall, wall.copy(driftPhase = 2f))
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

    /** Flies a boss rush, checking its rules throughout. Returns why the flight failed, or null. */
    private fun guidedBossRush(seed: Int): String? {
        val game = GameCore(GameMode.BossRush, seed)
        assertTrue(game.walls.isEmpty())
        game.start()
        game.summonBoss()
        assertEquals(null, game.boss, "Boss rush brings its own birds")
        var heldFrames = 0
        val order = mutableListOf<BossKind>()
        var failureState: String? = null
        val trace = ArrayDeque<String>()
        repeat(12_000) { frame ->
            if (game.phase == GamePhase.PLAYING) {
                heldFrames = TestPilot.guide(game, frame, heldFrames)
                val before = game.elapsed
                game.update(1f / 60f)
                trace.addLast("${game.birdY.toInt()}/${game.birdVy.toInt()}/${game.boss?.state}/${game.activeGust()?.direction}")
                if (trace.size > 90) trace.removeFirst()
                assertTrue(game.elapsed > before, "The rush clock never stops")
                game.boss?.kind?.let { if (order.lastOrNull() != it) order += it }
                if (game.phase == GamePhase.OVER) {
                    val boss = game.boss
                    failureState =
                        "frame=$frame y=${game.birdY} boss=${boss?.kind} ${boss?.state} at ${boss?.y} " +
                        "shots=${boss?.shots?.map { "${it.x},${it.y}" }} gap=${boss?.volleyGap} trace=$trace"
                }
            }
        }
        if (game.phase != GamePhase.WON) return failureState ?: "still flying: ${game.phase}"
        assertEquals(BossKind.entries.toList(), order.toList())
        assertEquals(3, game.score)
        assertEquals(1f, game.dawnProgress())
        assertTrue(game.walls.isEmpty())
        assertEquals(1, game.takeEvents().count { it == GameEvent.WIN })
        return null
    }

    @Test fun anEndlessSunriseMustBeAPercentage() {
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = 101) }
        assertFailsWith<IllegalArgumentException> { GameMode.Endless(sunrise = -1) }
    }

    @Test fun ravenDraftsUseTheSameProfileInBothDirections() {
        for (direction in listOf(-1, 1)) {
            val windDirection =
                object : Random() {
                    override fun nextBits(bitCount: Int) = if (direction < 0 && bitCount == 1) 1 else 0
                }
            val game = GameCore(GameMode.Endless(), 0, 300f) { windDirection }
            game.summonBoss(EnrageableBoss.NIGHT_RAVEN)
            game.start()
            repeat(120) { tick ->
                if (game.gusts.isEmpty()) {
                    if (tick > 0 && tick % 37 == 0) game.flap()
                    game.update(1f / 60f)
                }
            }
            val draft = game.gusts.single()
            assertEquals(direction, draft.direction)
            draftPass(game, draft)
        }
    }

    @Test fun anEnragedBossBlowsAwayDraftsAlreadyInTheSky() {
        val game = GameCore()
        game.start()
        game.summonBoss(EnrageableBoss.NIGHT_RAVEN)
        val draft = WindGust(GameCore.BIRD_X - 20f, 400f, 1, 0)
        game.gusts += draft
        game.update(1f / 60f)
        assertFalse(draft.dispersing)
        assertEquals(1f, draft.strength)
        checkNotNull(game.boss).provoke()
        game.update(1f / 60f)
        assertTrue(draft.dispersing)
        game.update(1f / 60f)
        assertTrue(draft.strength < 1f)
        assertEquals(GameCore.GUST_DRIFT * draft.strength, windSpeed(game, 1f / 60f), 0.01f)
        repeat((GameCore.GUST_DISPERSE_SECONDS * 60).toInt() + 2) {
            if (game.birdY > 300f && game.birdVy > 0f) game.flap()
            game.update(1f / 60f)
        }
        assertFalse(draft in game.gusts, "The draft is gone once it has faded")
    }

    @Test fun practiceFliesExactlyTheGivenWallsAndNeverEnds() {
        val layout = listOf(PracticeWall(260f, 350f, 246f, opened = true), PracticeWall(700f, 300f, 200f))
        val game = GameCore(GameMode.Practice(layout, speed = 90f))
        assertEquals(listOf(260f, 700f), game.walls.map { it.x })
        assertEquals(listOf(350f, null), game.walls.map { it.gapCenter }, "Only the opened wall starts open")
        assertEquals(listOf(246f, 200f), game.walls.map { it.openingHeight })
        game.start()
        game.summonBoss()
        assertEquals(null, game.boss, "Practice has no birds")
        // Hold the moth in the open doorway past the first wall, before the closed second one arrives.
        repeat(300) {
            if (game.birdY > 360f && game.birdVy > 0f) game.flap()
            game.update(1f / 60f)
        }
        assertEquals(1, game.score)
        assertEquals(GamePhase.PLAYING, game.phase, "Clearing a practice wall does not win")
        assertEquals(90f, game.baseWallSpeed())
        assertEquals(0f, game.dawnProgress(), "The sky stays at dusk")
        assertTrue(game.walls.size <= layout.size && game.gusts.isEmpty(), "Nothing new is spawned")
    }

    @Test fun summoningIsOnlyForEndless() {
        val game = GameCore(GameMode.Level(Campaign.levels.first()))
        game.summonBoss()
        assertEquals(null, game.boss)
        assertEquals(6, game.walls.size)
    }

    @Test fun driftingBandsSwayAndTheDoorwayOpensWhereTheBandWas() {
        val game = GameCore()
        game.start()
        game.walls.clear()
        val wall = Wall(99, 300f, baseCenter = 350f, weakHalfHeight = 200f, driftAmplitude = 40f)
        game.walls += wall
        assertEquals(350f, wall.weakCenter)
        game.update(0.25f)
        val swayed = wall.weakCenter
        assertNotEquals(350f, swayed)
        assertEquals(350f + 40f * kotlin.math.sin(GameCore.DRIFT_RATE * 0.25f), swayed, 0.01f)
        assertEquals(wall.weakCenterIn(0.5f), Wall(1, 0f, baseCenter = 350f, driftAmplitude = 40f).weakCenterIn(0.75f), 0.01f)
        game.beginPress()
        repeat(12) { game.update(1f / 60f) }
        game.endPress(0.2f)
        repeat(30) { game.update(1f / 60f) }
        val opened = checkNotNull(wall.gapCenter)
        repeat(10) { game.update(1f / 60f) }
        assertEquals(opened, wall.gapCenter, "An opened doorway stops moving")
        assertEquals(opened, game.lastCutY)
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
        game.start()
        var heldFrames = 0
        var failureState: String? = null
        var bossArrivedAtScore: Int? = null
        val trace = ArrayDeque<String>()
        repeat(6_000) { frame ->
            if (game.phase == GamePhase.PLAYING) {
                heldFrames = TestPilot.guide(game, frame, heldFrames)
                game.update(1f / 60f)
                trace.addLast("${game.birdY.toInt()}/${game.birdVy.toInt()}/${game.boss?.state}/$heldFrames")
                if (trace.size > 70) trace.removeFirst()
                if (bossArrivedAtScore == null && game.boss != null) bossArrivedAtScore = game.score
                if (game.phase == GamePhase.OVER) {
                    failureState =
                        "$level frame=$frame score=${game.score} y=${game.birdY} wall=${game.walls.firstOrNull()} " +
                        "vy=${game.birdVy} gliding=${game.gliding} held=$heldFrames " +
                        "boss=${game.boss?.state}@${game.boss?.y} t=${game.boss?.stateTime} lane=${game.boss?.targetY} " +
                        "enraged=${game.boss?.enraged} shots=${game.boss?.shots?.map { "${it.x},${it.y}" }} trace=$trace"
                }
            }
        }
        if (game.phase != GamePhase.WON) return failureState ?: "still flying: ${game.phase}"
        assertEquals(level.wallCount, game.score)
        assertEquals(1, game.takeEvents().count { it == GameEvent.WIN })
        assertEquals(1f, game.dawnProgress(), 0.001f)
        if (level.boss == null) {
            assertEquals(null, bossArrivedAtScore)
        } else {
            assertEquals(level.wallCount, bossArrivedAtScore, "$level boss waits for the last wall")
            assertEquals(1, game.bossesDefeated)
            assertEquals(null, game.boss)
        }
        return null
    }

    @Test fun retryRestoresTheAuthoredWallsAndBothWindDirections() {
        val game = GameCore(GameMode.Level(checkNotNull(Campaign.level("1-3"))))
        val initialWalls = game.walls.map { it.copy() }
        val initialGusts = game.gusts.map { it.copy() }
        assertEquals(listOf(-1, 1), initialGusts.map { it.direction })
        game.start()
        repeat(90) { game.update(1f / 60f) }
        assertEquals(GamePhase.OVER, game.phase)

        game.restart()

        assertEquals(GamePhase.PLAYING, game.phase)
        assertEquals(initialWalls, game.walls)
        assertEquals(initialGusts, game.gusts)
        assertEquals(0, game.score)
    }

    /** Fly a real draft from approach to clear air, starting just before its leading edge. */
    private fun draftPass(
        game: GameCore,
        draft: WindGust,
    ): List<Float> {
        val step = 1f / 60f
        draft.x = GameCore.BIRD_X + 8f
        game.invincible = true
        val push =
            List(90) { tick ->
                if (tick % 37 == 0) game.flap()
                val wind = windSpeed(game, step) * draft.direction
                assertTrue(game.birdY in (GameCore.TOP + GameCore.BIRD_RADIUS + 1f)..(GameCore.BOTTOM - GameCore.BIRD_RADIUS - 1f))
                wind
            }
        assertEquals(0f, push.first(), 0.01f, "Calm before the draft")
        assertEquals(0f, push.last(), 0.01f, "Calm after the draft")
        assertTrue(push.count { abs(it - GameCore.GUST_DRIFT) < 0.01f } >= 20, "Sustained full-strength push")
        assertTrue(push.all { it in -0.01f..GameCore.GUST_DRIFT + 0.01f }, "The push stays in the marked direction")
        val firstFull = push.indexOfFirst { abs(it - GameCore.GUST_DRIFT) < 0.01f }
        val lastFull = push.indexOfLast { abs(it - GameCore.GUST_DRIFT) < 0.01f }
        val changes = push.zipWithNext { before, after -> after - before }
        assertTrue(changes.take(firstFull).all { it in -0.01f..40f }, "The push ramps up on entry")
        assertTrue(changes.drop(lastFull).all { it in -40f..0.01f }, "The push ramps down on exit")
        return push
    }

    private fun windSpeed(
        game: GameCore,
        step: Float,
    ): Float {
        val before = game.birdY
        game.update(step)
        return (game.birdY - before) / step - game.birdVy
    }
}
