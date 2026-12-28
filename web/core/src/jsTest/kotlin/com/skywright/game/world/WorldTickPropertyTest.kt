package com.skywright.game.world

import com.skywright.game.BossFight
import com.skywright.game.BossKind
import com.skywright.game.BossState
import com.skywright.game.CalmBoss
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameEvent
import com.skywright.game.Moth
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.PulseResult
import com.skywright.game.Wall
import com.skywright.game.WallAnchor
import com.skywright.game.WallPlacement
import com.skywright.game.WindGust
import com.skywright.game.World
import com.skywright.game.WorldLayout
import com.skywright.game.checkProperty
import com.skywright.game.placeAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

/** What each of the world's steps promises on its own. */
class WorldTickPropertyTest {
    private val step = 1f / 60f
    private val scoringLine = Moth.X - Moth.RADIUS - Wall.WIDTH

    @Test fun clocksAccumulateAndRunTheMoth() {
        checkProperty(seed = 241, cases = 50, generate = { random ->
            List(random.nextInt(1, 20)) { random.nextInt(1, 51) / 100f }
        }) { steps ->
            val world = World()
            world.moth.startRecharge()

            steps.forEach(world::advanceClocks)

            assertEquals(steps.sumOf { it.toDouble() }.toFloat(), world.flightTime, 0.001f)
            assertEquals(maxOf(0f, Moth.SHOT_COOLDOWN - steps.sum()), world.moth.shotCooldown, 0.01f)
        }
    }

    @Test fun theMothMovesOnItsVelocityAndTheWind() {
        checkProperty(
            seed = 251,
            cases = 100,
            generate = { random -> Triple(random.nextInt(0, 81) / 100f, random.nextInt(1, 26) / 100f, random.nextInt(-1, 2)) },
        ) { (flapAgo, dt, direction) ->
            val world = World()
            world.moth.flap()
            world.moth.advance(flapAgo)
            val velocity = world.moth.vy
            // Wide enough that the whole of the moth's span feels it at full strength.
            if (direction != 0) world.addGust(WindGust(Moth.X - 200f, 400f, direction))
            val startY = world.moth.y

            val wind = world.moveMoth(scroll = 0f, dt)

            assertEquals(direction.toFloat(), wind)
            assertEquals(startY + (velocity + direction * WindGust.FULL_PUSH_SPEED) * dt, world.moth.y, 0.001f)
        }
    }

    @Test fun scrollingMovesEverythingInTheSkyTogether() {
        checkProperty(seed = 257, cases = 100, generate = { random ->
            random.nextInt(0, 301).toFloat() to random.nextInt(1, 5)
        }) { (scroll, ticks) ->
            val world = World(WorldLayout(walls = listOf(WallPlacement(300f, 350f), WallPlacement(800f, 350f))))
            world.addGust(WindGust(500f, 112f, 1))

            repeat(ticks) { world.scrollSky(scroll, step) }

            val travelled = scroll * ticks
            assertEquals(listOf(300f - travelled, 800f - travelled), world.walls.map { it.x })
            assertEquals(500f - travelled, world.gusts.single().x)
            assertEquals(travelled, world.distanceTravelled)
        }
    }

    @Test fun theMothCrashesOnlyOncePastTheTopOrBottomOfTheSky() {
        val top = Playfield.TOP + Moth.RADIUS
        val bottom = Playfield.BOTTOM - Moth.RADIUS
        for ((y, crashed) in listOf(top to false, top - 0.5f to true, bottom to false, bottom + 0.5f to true)) {
            val world = World()
            world.moth.placeAt(y)
            assertEquals(crashed, world.mothCrashed(), "at $y")
        }
    }

    @Test fun theMothCrashesIntoAWallButPassesThroughItsDoorway() {
        val closed = World(WorldLayout(walls = listOf(WallPlacement(Moth.X, 350f))))
        assertTrue(closed.mothCrashed())
        val opened = World(WorldLayout(walls = listOf(WallPlacement(Moth.X, 350f, opened = true))))
        assertFalse(opened.mothCrashed())
    }

    @Test fun theMothCrashesIntoABirdOrItsBlastAndNothingElseInTheirFight() {
        checkProperty(seed = 263, cases = 30, generate = { BossKind.entries.random(it) }) { kind ->
            val world = World(WorldLayout(boss = OpeningBoss.Calm(kind)))
            val boss = assertNotNull(world.boss)
            val x = Moth.X
            val y = world.moth.y
            val radius = Moth.RADIUS
            var touchedBird = false
            var touchedBlast = false

            repeat(3_000) {
                val bird = boss.touches(x, y, radius)
                val blast = boss.shotHits(x, y, radius)
                touchedBird = touchedBird || (bird && !blast)
                touchedBlast = touchedBlast || (blast && !bird)
                assertEquals(bird || blast, world.mothCrashed(), "in ${boss.state}")
                boss.update(step, y)
            }

            assertTrue(touchedBird, "${kind.id} never dived into a moth that stayed still")
            assertTrue(touchedBlast, "${kind.id} never fired at a moth that stayed still")
        }
    }

    @Test fun keepingTheMothInTheSkyOnlyMovesItWhenItHasLeft() {
        checkProperty(seed = 269, cases = 100, generate = { it.nextInt(-100, 821).toFloat() }) { y ->
            val top = Playfield.TOP + Moth.RADIUS
            val bottom = Playfield.BOTTOM - Moth.RADIUS
            val world = World()
            world.moth.placeAt(y)

            world.keepMothInSky()

            assertTrue(world.moth.y in top..bottom)
            if (y in top..bottom) assertEquals(y, world.moth.y)
            assertFalse(world.mothCrashed())
        }
    }

    @Test fun everyClearedWallScoresOnceAndTheRestWait() {
        checkProperty(
            seed = 271,
            cases = 100,
            generate = { random -> random.nextInt(1, 5) to random.nextInt(0, 4) },
        ) { (cleared, waiting) ->
            val past = List(cleared) { index -> WallPlacement(scoringLine - 10f - 20f * (cleared - index), 350f, opened = true) }
            // Level with the line isn't past it, and neither is anything further along.
            val ahead = List(waiting) { index -> WallPlacement(scoringLine + 200f * index, 350f, opened = true) }
            val world = World(WorldLayout(walls = past + ahead))

            assertEquals(cleared, world.scoreClearedWalls())

            assertEquals(cleared, world.score)
            assertEquals(List(cleared) { true } + List(waiting) { false }, world.walls.map { it.scored })
            assertEquals(waiting == 0, world.allWallsScored())
            assertEquals(0, world.scoreClearedWalls(), "A wall scores only once")
            assertEquals(cleared, world.score)
        }
    }

    @Test fun aGauntletsWallsEarnNothingAndClearingThemAllEndsIt() {
        val world = World(WorldLayout(walls = listOf(WallPlacement(scoringLine - 1f, 350f), WallPlacement(300f, 350f))))
        world.spawnBoss(EnrageableBoss.STORM_CROW)
        val boss = assertNotNull(world.boss)
        boss.flyToGauntlet()

        assertEquals(0, world.scoreClearedWalls())
        assertEquals(0, world.score)
        assertTrue(world.walls.first().scored)
        assertEquals(BossState.GAUNTLET, boss.state, "A wall is still to come")

        world.scrollSky(400f, step)

        assertEquals(0, world.scoreClearedWalls())
        assertEquals(0, world.score)
        assertEquals(BossState.RECOVER, boss.state)
    }

    @Test fun aBirdRetiresOnlyOnceItHasFallenOutOfView() {
        checkProperty(seed = 277, cases = 30, generate = { BossKind.entries.random(it) }) { kind ->
            val world = World()
            assertFalse(world.retireBossIfGone(), "There's no bird to retire")

            world.spawnBoss(kind)
            val boss = assertNotNull(world.boss)
            boss.defeat()
            assertFalse(world.retireBossIfGone(), "It has only just started to fall")
            assertEquals(0, world.bossesDefeated)

            repeat(2_000) { if (!boss.gone) boss.update(step, mothY = 350f) }

            assertTrue(world.retireBossIfGone())
            assertNull(world.boss)
            assertEquals(1, world.bossesDefeated)
            assertFalse(world.retireBossIfGone(), "It only retires once")
        }
    }

    @Test fun theScoreCanRiseButNeverFall() {
        checkProperty(seed = 317, cases = 50, generate = { random -> random.nextInt(0, 100) to random.nextInt(1, 100) }) { (start, rise) ->
            val world = World()
            world.awardScore(start)
            world.awardScore(start)
            assertEquals(start, world.score, "Awarding the same total is fine")

            world.awardScore(start + rise)
            assertEquals(start + rise, world.score)

            assertFailsWith<IllegalStateException> { world.awardScore(start + rise - 1) }
            assertEquals(start + rise, world.score)
        }
    }

    @Test fun theLastWallAnchorsTheNextOne() {
        assertNull(World().lastWallAnchor())
        val world = World(WorldLayout(walls = listOf(WallPlacement(300f, 350f), WallPlacement(800f, 420f))))
        assertEquals(WallAnchor(800f, 420f), world.lastWallAnchor())
    }

    @Test fun anEmptySkyCountsAsFullyScored() {
        assertTrue(World().allWallsScored())
    }

    @Test fun theSkyScrollsAtTheBaseSpeedPlusAnyGlide() {
        checkProperty(
            seed = 281,
            cases = 100,
            generate = { random -> random.nextInt(90, 221).toFloat() to random.nextInt(0, 201) / 100f },
        ) { (base, heldFor) ->
            val world = World()
            world.moth.beginHold()
            world.moth.advance(heldFor)
            val boost = world.moth.glideBoost
            assertEquals(base + boost, world.scrollSpeed(base))

            world.spawnBoss(CalmBoss.GREY_OWL)
            assertEquals(base + boost, world.scrollSpeed(base), "A calm bird leaves the pace alone")
        }
    }

    @Test fun anEnragedBirdSpeedsTheSkyUpAsItsFuryRises() {
        checkProperty(seed = 283, cases = 30, generate = { it.nextInt(90, 221).toFloat() }) { base ->
            val world = World(WorldLayout(boss = OpeningBoss.Enraged(EnrageableBoss.KESTREL)))
            val boss = assertNotNull(world.boss)
            assertEquals(base, world.scrollSpeed(base), "Fury takes time to rise")

            repeat(600) { boss.update(step, mothY = 350f) }

            assertEquals(1f, boss.fury)
            assertEquals(base * (1f + World.ENRAGED_SCROLL), world.scrollSpeed(base))
        }
    }

    @Test fun aGauntletHoldsTheSkyToAPaceItCanBeFlownAt() {
        val world = World()
        world.spawnBoss(EnrageableBoss.STORM_CROW)
        assertNotNull(world.boss).flyToGauntlet()
        val cap = BossFight.GAUNTLET_MAX_BASE_SPEED

        assertEquals(cap, world.scrollSpeed(cap + 50f))
        assertEquals(cap - 50f, world.scrollSpeed(cap - 50f), "A slower sky stays slow")
        world.moth.beginHold()
        world.moth.advance(1f)
        assertTrue(world.moth.glideBoost > 0f)
        assertEquals(cap + world.moth.glideBoost, world.scrollSpeed(cap + 50f), "Gliding still adds its boost")
    }

    @Test fun thereIsNoBossStepWithoutABirdAndNoPulseResultWithoutABurst() {
        val world = World()

        assertNull(world.stepBoss(step, wind = 0f))
        assertNull(world.advancePulse(step))
    }

    @Test fun aFuriousBirdBlowsDraftsAwayButACalmOneLeavesThemBe() {
        checkProperty(seed = 293, cases = 30, generate = { it.nextBoolean() }) { provoked ->
            val opener = if (provoked) OpeningBoss.Enraged(EnrageableBoss.KESTREL) else OpeningBoss.Calm(EnrageableBoss.KESTREL)
            val world = World(WorldLayout(boss = opener))
            val draft = WindGust(200f, 112f, 1)
            world.addGust(draft)

            world.stepBoss(step, wind = 0f)

            assertEquals(provoked, draft.dispersing)
        }
    }

    @Test fun theBirdFeelsTheDirectionOfTheWindWhateverItsStrength() {
        checkProperty(seed = 307, cases = 60, generate = { random ->
            random.nextInt(1, 101) / 100f to (if (random.nextBoolean()) 1 else -1)
        }) { (push, direction) ->
            val world = World()
            world.spawnBoss(EnrageableBoss.NIGHT_RAVEN)
            val twin = BossFight(EnrageableBoss.NIGHT_RAVEN)

            repeat(3_000) {
                world.stepBoss(step, wind = push * direction)
                twin.update(step, world.moth.y, direction)
            }

            assertEquals(twin.volleyGap, assertNotNull(world.boss).volleyGap)
        }
    }

    @Test fun aBirdLeavingForItsGauntletSendsTheWallsInOnce() {
        val world = World()
        world.spawnBoss(EnrageableBoss.STORM_CROW)
        val boss = assertNotNull(world.boss)
        repeat(6_000) {
            if (boss.state != BossState.GAUNTLET) {
                if (boss.hittable()) boss.strike(boss.y)
                world.stepBoss(step, wind = 0f)
            }
        }
        assertEquals(BossState.GAUNTLET, boss.state)
        assertEquals(
            EnrageableBoss.STORM_CROW.retreats
                .single()
                .walls
                .map { it.x },
            world.walls.map { it.x },
        )

        repeat(60) { world.stepBoss(step, wind = 0f) }

        assertEquals(
            EnrageableBoss.STORM_CROW.retreats
                .single()
                .walls.size,
            world.walls.size,
        )
    }

    @Test fun aDraftFromABirdStartsJustPastTheEdgeOfTheSky() {
        checkProperty(seed = 311, cases = 10, generate = { if (it.nextBoolean()) 1 else -1 }) { direction ->
            val world = World()

            world.addBossGust(direction)

            val draft = world.gusts.single()
            assertEquals(direction, draft.direction)
            assertTrue(draft.x > Playfield.WIDTH)
            assertEquals(WindGust.DEFAULT_WIDTH, draft.width)
        }
    }

    @Test fun aBurstFliesOnUntilItsTargetReceivesItAndThenEnds() {
        checkProperty(seed = 313, cases = 100, generate = { it.nextInt(150, 361).toFloat() }) { wallX ->
            val world = World(WorldLayout(walls = listOf(WallPlacement(wallX, 350f))))
            world.begin()
            assertTrue(world.fire())
            val pulse = assertNotNull(world.pulse)
            val wall = world.walls.single()
            val start = pulse.x
            val dt = 0.01f

            var result: PulseResult? = null
            var ticks = 0
            while (ticks++ < 200) {
                result = world.advancePulse(dt)
                if (result != PulseResult.InFlight) break
                assertSame(pulse, world.pulse, "It keeps flying until it arrives")
                assertTrue(pulse.x < wall.x)
            }

            assertTrue(pulse.x >= wall.x, "It flew from $start to ${pulse.x}")
            assertEquals(PulseResult.Hit(wall.x, 350f, GameEvent.OPEN), result)
            assertEquals(350f, wall.gapCenter)
            assertNull(world.pulse)
            assertNull(world.advancePulse(dt), "Nothing is flying now")
        }
    }

    private fun BossFight.defeat() {
        var blows = 0
        repeat(6_000) {
            if (defeated) return
            if (state == BossState.GAUNTLET) finishGauntlet()
            if (hittable()) {
                strike(y)
                blows++
            }
            if (!defeated) update(step, mothY = 350f)
        }
        fail("${kind.id} never fell after $blows blows, ended in $state")
    }

    private fun BossFight.flyToGauntlet() {
        repeat(6_000) {
            if (state == BossState.GAUNTLET) return
            if (hittable()) strike(y)
            update(step, mothY = 350f)
        }
        fail("${kind.id} never reached its gauntlet, ended in $state")
    }
}
