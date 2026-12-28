package com.skywright.game

import kotlin.math.PI
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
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
        game.endPress(GLIDE_HOLD_SECONDS)
        val wall = game.world.walls.first()
        assertTrue(game.world.isPulseTarget(wall))

        game.summonEndlessBoss()

        assertNotNull(game.world.boss)
        assertFalse(game.world.isPulseTarget(wall))
        assertTrue(game.world.walls.isEmpty())
        assertTrue(game.world.pulse == null)
    }

    @Test fun aSecondPressDuringAHoldDoesNothing() {
        val game = GameCore(GameMode.Practice(emptyList()))
        game.beginPress()
        game.update(0.1f)
        val heldFor = game.world.moth.pressTime
        val velocity = game.world.moth.vy
        game.takeEvents()

        game.beginPress()

        assertEquals(emptyList(), game.takeEvents(), "A second finger doesn't flap")
        assertEquals(heldFor, game.world.moth.pressTime, "Nor does it restart the hold")
        assertEquals(velocity, game.world.moth.vy)
    }

    @Test fun quickTapFlapsWithoutFiring() {
        val game = GameCore()
        game.start()
        repeat(24) { game.update(1f / 60f) }
        assertTrue(game.world.moth.vy > 0f)
        game.takeEvents()
        game.beginPress()
        game.endPress(0.1f)
        assertTrue(game.world.pulse == null)
        assertEquals(0f, game.world.moth.shotCooldown, 0.001f)
        assertEquals(Moth.FLAP_SPEED, game.world.moth.vy)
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
            assertNotNull(game.world.pulse).y,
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
        game.endPress(GLIDE_HOLD_SECONDS)
        game.takeEvents()
        val wall = game.world.walls.single()
        val pulse = assertNotNull(game.world.pulse)
        assertTrue(game.world.isPulseTarget(wall))
        assertTrue(pulse.x + Pulse.SPEED * step < wall.x, "The pulse can only reach the wall after it scrolls")

        game.update(step)

        assertEquals(365f, wall.gapCenter)
        assertFalse(game.world.isPulseTarget(wall))
        assertTrue(game.world.pulse == null)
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
        assertTrue(game.effects.sparks.isNotEmpty())
        assertEquals(0, draws)
    }

    @Test fun aWallAcceptsOnlyOnePulseAndAnotherHoldCannotShootWhileTheFirstIsInFlight() {
        val game = GameCore()
        game.start()
        game.beginPress()
        game.endPress(0.2f)
        val firstPulse = assertNotNull(game.world.pulse)
        game.beginPress()
        game.endPress(0.2f)
        assertSame(firstPulse, game.world.pulse)
        repeat(25) { game.update(1f / 60f) }
        val first = game.world.walls.first()
        val opening = first.gapCenter
        game.beginPress()
        game.endPress(0.2f)
        assertEquals(opening, first.gapCenter)
        assertFalse(game.world.isPulseTarget(first))
        assertTrue(game.world.pulse == null)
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
        assertTrue(game.world.pulse == null)
        game.resume()
        assertEquals(GamePhase.PLAYING, game.world.phase)
    }

    @Test fun glideBoostChangesTheScrollAndWindSampleOnTheThresholdTick() {
        val game = GameCore(GameMode.Practice(emptyList(), speed = 120f))
        val step = 0.2f
        // The new boost scrolls the sky 25.2 pixels and samples 10 pixels into the draft.
        game.world.addGust(WindGust(98.6f, WindGust.DEFAULT_WIDTH, 1))
        game.beginPress()
        val startY = game.world.moth.y

        game.update(step)

        assertTrue(game.world.moth.gliding)
        assertEquals(6f, game.world.moth.glideBoost, 0.001f)
        assertEquals(25.2f, game.world.distanceTravelled, 0.001f)
        assertEquals(-32f, game.world.moth.vy, 0.001f)
        assertEquals(startY + (-32f + WindGust.FULL_PUSH_SPEED / 2f) * step, game.world.moth.y, 0.001f)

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
            gustDirection?.let { game.world.addGust(WindGust(Moth.X - 9f, WindGust.DEFAULT_WIDTH, it)) }
            game.start()
            game.update(step)
            return game.world.moth
        }

        val calm = fly()
        for (direction in listOf(-1, 1)) {
            val windy = fly(direction)
            assertEquals(calm.vy, windy.vy)
            assertEquals(direction * WindGust.FULL_PUSH_SPEED * step / 2f, windy.y - calm.y, 0.001f)
        }
    }

    @Test fun endlessRefillPutsADraftBeforeItsWallAndSkipsTheFollowingGap() {
        var gustRoll = 0.5f
        val seeded = Random(19)
        val random =
            object : Random() {
                override fun nextBits(bitCount: Int) = seeded.nextBits(bitCount)

                override fun nextFloat() = gustRoll
            }
        // At 30 seconds drafts are eligible and drifting walls are still disabled.
        val game = GameCore(GameMode.Endless(sunrise = 10), 19, 300f, invincible = true) { random }
        val existingWalls = game.world.walls.toList()
        assertTrue(game.world.gusts.isEmpty())
        // Refills start once the last wall comes within 920 pixels.
        game.world.scrollSky(existingWalls.last().x - 900f, dt = 0f)
        gustRoll = 0f
        game.start()
        game.update(1f / 60f)

        val newWall = game.world.walls.single { it !in existingWalls }
        val gust = game.world.gusts.single()
        assertTrue(gust.x > existingWalls.last().x)
        assertTrue(gust.x + gust.width < newWall.x)

        game.world.scrollSky(newWall.x - 900f, dt = 0f)
        game.update(1f / 60f)

        assertEquals(2, game.world.walls.count { it !in existingWalls })
        assertEquals(listOf(gust), game.world.gusts)
    }

    @Test fun aPulseOutsideTheWeakBandDoesNotOpenTheWallAndCanBeRetried() {
        val game = GameCore(GameMode.Practice(emptyList()))
        game.world.addWall(WallPlacement(340f, 500f, weakHalfHeight = 30f))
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
        assertFalse(game.world.isPulseTarget(game.world.walls.first()))
        game.beginPress()
        game.endPress(0.2f)
        assertTrue(game.world.pulse == null)
        repeat(30) { game.update(1f / 60f) }
        game.beginPress()
        game.endPress(0.2f)
        assertSame(game.world.walls.single(), assertNotNull(game.world.pulse).target)
    }

    @Test fun pulseThatArrivesAfterWallIsTooCloseCannotSaveBird() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(109f, 350f, 164f))))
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
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(30f, 350f, 164f, opened = true))))
        game.start()
        repeat(3) { game.update(1f / 60f) }
        assertEquals(GamePhase.PLAYING, game.world.phase)
        assertEquals(1, game.world.score)
    }

    @Test fun aFinishedFlightTakesNoMoreInput() {
        // The moth has just cleared an open wall, and is two ticks from a closed one.
        val layout = listOf(PracticeWall(20f, 350f, 164f, opened = true), PracticeWall(110f, 350f, 164f))
        val game = GameCore(GameMode.Practice(layout))
        game.start()
        game.update(1f / 60f)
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
        assertEquals(listOf(20f, 110f), next.world.walls.map { it.x })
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
                val wall = game.world.walls.firstOrNull { it.x + Wall.WIDTH >= Moth.X - Moth.RADIUS }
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
        val encounteredGusts = mutableSetOf<WindGust>()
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
                    assertTrue(world.walls.none { it.x > Moth.X }, "Walls ahead clear before a boss")
                }
                if (boss != null) assertEquals(bossStartedAt, rules.dawnClock, "The dawn clock waits during a fight")
                if (hadBoss && boss == null) {
                    assertEquals(scoreBefore + EndlessRules.BOSS_BONUS, world.score)
                    assertTrue(rules.nextBossAt - rules.dawnClock in EndlessRules.BOSS_MIN_INTERVAL..EndlessRules.BOSS_MAX_INTERVAL)
                }
                if (firstDriftAt == null && world.walls.any { it.driftAmplitude > 0f }) firstDriftAt = rules.dawnClock
                if (sunriseScore == null && game.progress() == 1f) sunriseScore = world.score
                world.gusts.filter { it.x <= Moth.X }.forEach { encounteredGusts += it }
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
        assertTrue(checkNotNull(firstBossAt) in EndlessRules.BOSS_MIN_INTERVAL..EndlessRules.BOSS_MAX_INTERVAL + 10f, "$firstBossAt")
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
        game.world.moth.placeAt(if (aligned) boss.y else missY)
        game.start()
        game.beginPress()
        game.endPress(GLIDE_HOLD_SECONDS)
        val pulse = assertNotNull(game.world.pulse)
        assertSame(boss, pulse.target)
        // Fly the pulse to one and a half steps short of the boss.
        val shortOfBoss = boss.x - boss.radius - Pulse.SPEED * step * 1.5f
        assertEquals(PulseResult.InFlight, game.world.advancePulse((shortOfBoss - pulse.x) / Pulse.SPEED))
        // Move the moth to the opposite aim height after release.
        game.world.moth.placeAt(if (aligned) missY else boss.y)
        game.takeEvents()

        game.update(step)
        assertSame(pulse, game.world.pulse)
        assertEquals(initialHealth, boss.health)
        assertTrue(game.takeEvents().isEmpty())

        game.update(step)
        assertTrue(game.world.pulse == null)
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
                Wall(200f, baseCenter = 300f, movement = WallMovement.DriftUntilCut(20f), driftPhase = 1f),
                Pulse(BossFight(CalmBoss.GREY_OWL), 100f, 300f),
                Spark(1f, 2f, 3f, 4f, 0.5f, warm = true),
                WindGust(10f, WindGust.DEFAULT_WIDTH, -1),
            )
        assertEquals(
            listOf(
                "Wall(x=200, gapCenter=null, scored=false, openAge=0, baseCenter=300, " +
                    "weakHalfHeight=80, openingHeight=164, missAge=0, driftAmplitude=20, driftPhase=1, closing=null)",
                "Pulse(target=BossFight(kind=owl, state=ENTER, health=3), x=100, y=300)",
                "Spark(x=1, y=2, vx=3, vy=4, life=0.5, warm=true)",
                "WindGust(x=10, width=112, direction=-1, strength=1, dispersing=false)",
            ),
            records.map { it.toString() },
        )
        val spark = records[2] as Spark
        assertEquals(3f, spark.vx)
        assertEquals(4f, spark.vy)
        assertEquals(WindGust.DEFAULT_WIDTH, (records[3] as WindGust).width)
        assertEquals(5, EndlessRules.BOSS_BONUS)
    }

    @Test fun bossRushFightsEveryBirdInOrderAgainstTheClock() {
        // Every bird on one life. The pilot clears the first five birds on about 16 seeds in 20. It then
        // beats the Nightjar on about two of every three runs that reach it, after five birds' worth of
        // chances to arrive out of position, which takes the rush to about 11.
        assertMostSeedsClear("Boss rush", atLeast = 11) { seed -> guidedBossRush(seed) }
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
        repeat(24_000) { frame ->
            if (world.phase == GamePhase.PLAYING) {
                heldFrames = pilot.guide(game, frame, heldFrames)
                val before = world.flightTime
                game.update(1f / 60f)
                trace.addLast(
                    "${world.moth.y.toInt()}/${world.moth.vy.toInt()}/${world.boss?.state}/${windPushAt(world.gusts, Moth.X)}",
                )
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
            assertEquals(WindGust.DEFAULT_WIDTH, draft.width)
        }
    }

    @Test fun anEnragedBossBlowsAwayDraftsAlreadyInTheSky() {
        val game = GameCore()
        val step = 1f / 60f
        game.start()
        game.summonEndlessBoss(EnrageableBoss.NIGHT_RAVEN)
        val draft = WindGust(Moth.X - 20f, 400f, 1)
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
        val wind = WindGust.FULL_PUSH_SPEED * draft.strength
        game.update(step)
        assertEquals(before + (game.world.moth.vy + wind) * step, game.world.moth.y, 0.001f)
        repeat((WindGust.DISPERSE_SECONDS * 60).toInt() + 2) {
            if (game.world.moth.y > 300f && game.world.moth.vy > 0f) game.flap()
            game.update(step)
        }
        assertFalse(draft in game.world.gusts, "The draft is gone once it has faded")
    }

    @Test fun draftsKeepBlowingThroughStormCrowsIntermissionUntilItReturns() {
        val crow = EnrageableBoss.STORM_CROW
        val game = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(crow)), invincible = true)
        val boss = assertNotNull(game.world.boss)
        val step = 1f / 60f
        game.start()
        repeat(600) { if (boss.state != BossState.HOVER) game.update(step) }
        repeat(crow.health - crow.enrageAt) { assertNotNull(boss.strike(boss.y)) }
        assertTrue(boss.enraged && boss.inIntermission)
        val draft = WindGust(Moth.X - 20f, 50_000f, 1)
        game.world.addGust(draft)

        repeat(3_000) {
            if (boss.inIntermission) {
                game.update(step)
                assertFalse(draft.dispersing, "The roar only blows drafts away once the bird is back, in ${boss.state}")
                assertEquals(1f, draft.strength)
            }
        }
        assertFalse(boss.inIntermission)

        game.update(step)
        assertTrue(draft.dispersing, "The returning bird blows the draft away")
    }

    @Test fun aWallScoresOnlyOnceItsBackEdgeIsPastTheMoth() {
        // A quarter-second tick at this speed scrolls exactly 30 pixels, onto the scoring line.
        val line = Moth.X - Moth.RADIUS - Wall.WIDTH
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(line + 30f, 350f, 246f, opened = true)), speed = 120f))
        game.start()

        game.update(0.25f)
        assertEquals(
            line,
            game.world.walls
                .single()
                .x,
        )
        assertEquals(0, game.score, "Level with the moth's back edge isn't past it yet")

        game.takeEvents()
        game.update(0.01f)
        assertEquals(1, game.score)
        assertEquals(listOf(GameEvent.SCORE), game.takeEvents())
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
        assertEquals(90f, game.wallSpeed())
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
        game.world.addWall(WallPlacement(120f, 350f, movement = WallMovement.DriftUntilCut(40f)))
        val wall = game.world.walls.single()
        val centerAfterScroll = wall.weakCenterIn(step)
        assertNotEquals(wall.weakCenter, centerAfterScroll)
        game.beginPress()
        game.endPress(GLIDE_HOLD_SECONDS)
        game.takeEvents()

        game.update(step)

        assertEquals(centerAfterScroll, assertNotNull(wall.gapCenter), 0.001f)
        assertEquals(listOf(GameEvent.OPEN), game.takeEvents())
    }

    @Test fun worldFourTeachesMotionAndDraftsBeforeCombiningThem() {
        val levels = Campaign.chapters.single { it.number == 4 }.levels
        val first = levels.first()
        assertIs<WallMovement.DriftThroughCut>(first.walls.first().movement)
        assertTrue(first.walls.any { it.movement == WallMovement.Stationary })
        assertTrue(first.walls.any { it.movement is WallMovement.DriftUntilCut })
        assertTrue(first.walls.all { it.wind == 0 })

        val second = levels[1]
        assertTrue(second.walls.filter { it.wind != 0 }.all { it.movement == WallMovement.Stationary })
        val world = GameCore(GameMode.Level(second)).world
        assertEquals(listOf(-1, 1), world.gusts.map { it.direction })
        // Each draft ends the recovery distance short of the wall it leads into: the second and third.
        assertEquals(
            listOf(world.walls[1].x, world.walls[2].x),
            world.gusts.map { it.x + it.width + WallPlacement.GUST_RECOVERY_DISTANCE },
        )
        assertTrue(levels[2].walls.any { it.wind != 0 && it.movement is WallMovement.DriftThroughCut })
    }

    @Test fun wallCollisionUsesTheOpeningAfterItDriftsThisTick() {
        val game = GameCore(GameMode.Practice(emptyList()))
        val step = 0.1f
        game.world.addWall(
            WallPlacement(
                x = Moth.X,
                center = 350f,
                opened = true,
                movement = WallMovement.DriftThroughCut(50f),
                driftPhase = PI.toFloat(),
            ),
        )
        val wall = game.world.walls.single()
        game.start()
        game.takeEvents()
        // After this tick's climb, the moth is just inside where the bottom edge was before it drifted up.
        val climb = (Moth.FLAP_SPEED + Moth.GRAVITY * step) * step
        game.world.moth.placeAt(assertNotNull(wall.opening).bottom - Moth.RADIUS - 2f - climb)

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
        val firstBlows = List(crow.health - crow.enrageAt) { assertNotNull(boss.strike(boss.y)) }
        assertEquals(1, firstBlows.count { it == GameEvent.BOSS_ENRAGE })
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
        assertEquals(110f, game.wallSpeed())
        assertFalse(boss.hittable())

        // Clearing the front of the last wall is insufficient while its back edge is in range.
        val last = world.walls.last()
        repeat(1_000) {
            if (last.x >= Moth.X - Moth.RADIUS) game.update(step)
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
        assertTrue(events.none { it in listOf(GameEvent.BOSS_CRY, GameEvent.BOSS_CHARGE, GameEvent.BOSS_FIRE, GameEvent.BOSS_DOWN) })

        advanceUntil(BossState.ENTER)
        assertTrue(boss.enraged)
        assertEquals(crow.enrageAt, boss.health)
        advanceUntil(BossState.HOVER)
        assertNotNull(boss.strike(boss.y))
        advanceUntil(BossState.CHARGE)
        assertTrue(GameEvent.BOSS_CHARGE in game.takeEvents())
        assertFalse(boss.inIntermission)
        val lastBlows = List(boss.health) { assertNotNull(boss.strike(boss.y)) }
        assertEquals(1, lastBlows.count { it == GameEvent.BOSS_DOWN })
        assertFalse(GameEvent.BOSS_ENRAGE in lastBlows)
    }

    @Test fun theNightjarRetreatsTwiceThroughItsOwnGauntletsBeforeItFalls() {
        val level = checkNotNull(Campaign.level("6-5"))
        val game = GameCore(GameMode.Level(level), invincible = true)
        val world = game.world
        val step = 1f / 60f
        game.start()
        repeat(3_000) { if (world.boss == null) game.update(step) }
        val boss = assertNotNull(world.boss)
        assertEquals(EnrageableBoss.NIGHTJAR, boss.kind)

        fun advanceUntil(state: BossState) {
            repeat(3_000) {
                if (boss.state == state) return
                game.update(step)
            }
            error("Expected $state but reached ${boss.state}")
        }

        fun strikeWhenHittable() {
            repeat(3_000) {
                if (boss.hittable()) return assertNotNull(boss.strike(boss.y)).let { }
                game.update(step)
            }
            error("${boss.state} never became hittable")
        }

        for ((index, retreat) in EnrageableBoss.NIGHTJAR.retreats.withIndex()) {
            repeat(3) { strikeWhenHittable() }
            advanceUntil(BossState.GAUNTLET)
            val gauntlet = world.walls.takeLast(retreat.walls.size)
            assertEquals(retreat.walls.map { it.x }, gauntlet.map { it.x }, "Gauntlet ${index + 1}'s walls fly in")
            assertEquals(retreat.walls.map { it.openingHeight ?: retreat.openingHeight }, gauntlet.map { it.openingHeight })
            assertEquals(minOf(level.speed, retreat.maxBaseSpeed), game.wallSpeed())
            assertEquals(index == 1, boss.enraged, "Only the second retreat follows the roar")
            advanceUntil(BossState.RECOVER)
            game.takeEvents()
            var warningShown = 0f
            repeat(3_000) {
                if (boss.state == BossState.HOVER) return@repeat
                game.update(step)
                val view = assertNotNull(game.frame().boss)
                if (view.state == BossState.SWEEP_WARNING) warningShown = maxOf(warningShown, view.sweepWarning)
                if (view.state == BossState.SWEEP) assertEquals(1f, view.sweepWarning)
                if (view.state != BossState.SWEEP_WARNING && view.state != BossState.SWEEP) assertEquals(0f, view.sweepWarning)
            }
            assertEquals(BossState.HOVER, boss.state)
            assertEquals(retreat.sweeps.size, game.takeEvents().count { it == GameEvent.BOSS_SWEEP }, "Sweeps after gauntlet ${index + 1}")
            if (retreat.sweeps.isNotEmpty()) assertTrue(warningShown > 0.9f, "Each warning fills before its pass")
            assertEquals(null, boss.retreat)
            assertEquals(level.wallCount, world.score, "Gauntlet walls earn nothing")
        }
        assertTrue(boss.enraged)
        repeat(4) { strikeWhenHittable() }
        assertTrue(boss.defeated)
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
        repeat(9_000) { frame ->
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
