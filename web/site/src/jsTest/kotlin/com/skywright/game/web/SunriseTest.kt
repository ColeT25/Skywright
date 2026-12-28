package com.skywright.game.web

import com.skywright.game.BossState
import com.skywright.game.Campaign
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SunriseTest {
    @Test fun firstFlightRaisesTheSunSmoothlyFromHorizonToDawn() {
        // A First Flight win: a 12-tick hold to open each wall, then quick flaps through it.
        val walls =
            listOf(
                listOf(43, 77, 115, 154, 192),
                listOf(236, 270, 308, 347, 385, 420),
                listOf(460, 494, 533, 571, 610, 649),
                listOf(691, 725, 764, 802, 841, 878),
                listOf(917, 951, 989, 1028, 1066, 1107),
                listOf(1148, 1182, 1220, 1259, 1297),
            )
        val inputs =
            walls.flatMap { wall ->
                listOf(wall.first() to true, wall.first() + 12 to false) + wall.drop(1).flatMap { listOf(it to true, it to false) }
            }
        val (core, heights) = fly("1-1", inputs)

        assertEquals(GamePhase.WON, core.phase)
        assertEquals(690f, heights.first())
        assertEquals(180f, heights.last())
        assertTrue(heights.zipWithNext().count { (before, after) -> after < before } > 100, "The sun climbs through the flight")
        assertTrue(largestRise(heights) < 3f, "No jumps between walls: ${largestRise(heights)}")
    }

    @Test fun greyOwlSunriseStaysContinuousThroughTheBossesDefeat() {
        val (core, heights) = fly("1-5", OWL_WIN)

        assertEquals(GamePhase.WON, core.phase)
        assertEquals(690f, heights.first())
        assertEquals(180f, heights.last())
        // The walls, the boss's entrance, and each hit share one continuous arc.
        assertTrue(largestRise(heights) < 12f, "${largestRise(heights)}")
        assertTrue(heights.zipWithNext().all { (before, after) -> after <= before }, "The sun never sinks back")
    }

    @Test fun greyOwlsFirstHitEasesTheSunPartWayToItsNextMilestone() {
        val (core, heights) = fly("1-5", OWL_WIN, ticks = 465)

        assertEquals(2, core.score)
        assertTrue(heights.last() in 390f..480f, "${heights.last()}")
    }

    @Test fun aLaterEndlessStartBeginsWithTheSunPartWayUp() {
        val core = GameCore(GameMode.Endless(sunrise = 60), 7).apply { start() }

        assertEquals(384f, Sunrise.sunY(Sunrise.progress(core.frame())), 0.01f)
    }

    @Test fun theFinalFlightHoldsTheNightUntilItsBirdFallsThenDawnBreaks() {
        val start = GameCore(GameMode.Level(checkNotNull(Campaign.level("6-5"))), 19).apply { start() }.frame()
        assertEquals(0f, Sunrise.progress(start))
        val bird = checkNotNull(nightjarFight().boss)

        fun falling(seconds: Float) = start.copy(boss = bird.copy(state = BossState.DEFEATED, health = 0, stateTime = seconds))
        assertEquals(0f, Sunrise.progress(start.copy(boss = bird.copy(health = 1))), "Night holds until the last hit")
        assertEquals(0f, Sunrise.progress(falling(0f)))
        assertEquals(0.5f, Sunrise.progress(falling(Sunrise.FINALE_DAWN_SECONDS / 2f)), 0.001f)
        assertEquals(1f, Sunrise.progress(falling(Sunrise.FINALE_DAWN_SECONDS)))
        assertEquals(1f, Sunrise.progress(start.copy(phase = GamePhase.WON, boss = null)))

        val steps = (0..24).map { Sunrise.progress(falling(it * 0.05f)) }
        assertTrue(steps.zipWithNext().all { (before, after) -> after >= before }, "Dawn only brightens: $steps")
    }

    @Test fun theNightjarDeepensTheNightUntilDawnLiftsIt() {
        val hunting = nightjarFight()
        val bird = checkNotNull(hunting.boss)
        assertEquals(0.45f, Sunrise.gloom(hunting), 0.001f)
        assertEquals(0.75f, Sunrise.gloom(hunting.copy(boss = bird.copy(phase = 1))), 0.001f)
        assertEquals(0f, Sunrise.gloom(hunting.copy(boss = null)))
        val crow = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.STORM_CROW)), 19).frame()
        assertEquals(0f, Sunrise.gloom(crow), "Only the Nightjar deepens the night")

        val finale = GameCore(GameMode.Level(checkNotNull(Campaign.level("6-5"))), 19).frame()
        val dawn = finale.copy(boss = bird.copy(state = BossState.DEFEATED, health = 0, stateTime = Sunrise.FINALE_DAWN_SECONDS))
        assertEquals(0f, Sunrise.gloom(dawn), "The gloom lifts as the sun comes up")
    }

    private fun nightjarFight() = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.NIGHTJAR)), 19).frame()

    @Test fun theSunArcsLeftAsItRises() {
        assertEquals(286f, Sunrise.sunX(0f), 0.01f)
        assertEquals(256f, Sunrise.sunX(1f), 0.01f)
        assertTrue(Sunrise.sunX(0.5f) in 256f..286f)
    }

    /** Applies each press or release once [inputs]' tick has passed, as a recorded flight would, and logs the sun's height. */
    private fun fly(
        level: String,
        inputs: List<Pair<Int, Boolean>>,
        ticks: Int = 3_000,
    ): Pair<GameCore, List<Float>> {
        val core = GameCore(GameMode.Level(checkNotNull(Campaign.level(level))), 19).apply { start() }
        val heights = mutableListOf(sunY(core))
        var next = 0
        var heldSince = 0
        for (tick in 0 until ticks) {
            while (next < inputs.size && inputs[next].first == tick) {
                if (inputs[next++].second) {
                    core.beginPress()
                    heldSince = tick
                } else {
                    core.endPress((tick - heldSince) / 60f)
                }
            }
            if (core.phase != GamePhase.PLAYING) break
            core.step()
            heights += sunY(core)
        }
        return core to heights
    }

    private fun sunY(core: GameCore): Float = Sunrise.sunY(Sunrise.progress(core.frame()))

    private fun largestRise(heights: List<Float>): Float = heights.zipWithNext().maxOf { (before, after) -> before - after }

    private companion object {
        /** Alternating presses and releases from a Grey Owl win, in simulation ticks. */
        val OWL_WIN =
            listOf(
                9,
                81,
                90,
                135,
                144,
                173,
                182,
                236,
                245,
                274,
                283,
                333,
                342,
                354,
                363,
                438,
                447,
                492,
                501,
                528,
                537,
                564,
                573,
                644,
                653,
                680,
                689,
                734,
                743,
                770,
                779,
                833,
                842,
                917,
                926,
                953,
                971,
                998,
                1007,
                1034,
                1043,
                1091,
            ).mapIndexed { index, tick -> tick to (index % 2 == 0) }
    }
}
