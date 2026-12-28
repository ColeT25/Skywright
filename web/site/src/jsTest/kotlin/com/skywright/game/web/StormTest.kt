package com.skywright.game.web

import com.skywright.game.BossMove
import com.skywright.game.BossState
import com.skywright.game.Campaign
import com.skywright.game.EnrageableBoss
import com.skywright.game.FlightFrame
import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
import com.skywright.game.SweepPass
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StormTest {
    private val hunting = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.NIGHTJAR)), 19).apply { start() }.frame()
    private val bird = checkNotNull(hunting.boss)
    private val moonless = hunting.copy(boss = bird.copy(phase = 1))
    private val enraged = hunting.copy(boss = bird.copy(phase = 2, enraged = true))

    @Test fun itRainsOnlyOnceTheNightjarsMoonIsGoneAndHarderAfterItsRoar() {
        assertEquals(0f, Storm.rain(hunting), "The hunt is dry")
        assertEquals(0.5f, Storm.rain(moonless))
        assertEquals(1f, Storm.rain(enraged))
        assertEquals(0f, Storm.rain(hunting.copy(boss = null)))
        val crow = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.STORM_CROW)), 19).frame()
        assertEquals(0f, Storm.rain(crow.copy(boss = crow.boss?.copy(phase = 1))), "Only the Nightjar brings the storm")
    }

    @Test fun theRainEasesAsDawnBreaks() {
        val finale = GameCore(GameMode.Level(checkNotNull(Campaign.level("6-5"))), 19).frame()
        val falling = bird.copy(phase = 2, enraged = true, state = BossState.DEFEATED, health = 0)

        assertEquals(1f, Storm.rain(finale.copy(boss = falling)))
        assertEquals(0.5f, Storm.rain(finale.copy(boss = falling.copy(stateTime = Sunrise.FINALE_DAWN_SECONDS / 2f))), 0.001f)
        assertEquals(0f, Storm.rain(finale.copy(boss = falling.copy(stateTime = Sunrise.FINALE_DAWN_SECONDS))))
    }

    @Test fun noRainMeansNoLightning() {
        val storm = Storm(random = Random(1))
        assertTrue(strikes(storm, hunting, seconds = 30f).isEmpty())
        assertEquals(0f, storm.flash)
    }

    @Test fun lightningStrikesNowAndThenThroughTheMoonlessNight() {
        val storm = Storm(random = Random(2))
        val times = strikes(storm, moonless, seconds = 40f)

        assertEquals(Storm.FIRST_STRIKE_SECONDS, times.first(), 0.051f)
        val gaps = times.zipWithNext { a, b -> b - a }
        assertTrue(gaps.isNotEmpty())
        assertTrue(gaps.all { it in Storm.MIN_INTERVAL_SECONDS - 0.051f..Storm.MAX_INTERVAL_SECONDS + 0.051f }, "$gaps")
        assertTrue(storm.boltX in 40f..320f)
    }

    @Test fun lightningWaitsUntilNoWarningIsShowing() {
        val warnings =
            listOf(
                moonless.copy(boss = moonless.boss?.copy(state = BossState.TELEGRAPH)),
                moonless.copy(boss = moonless.boss?.copy(state = BossState.CHARGE, charging = BossMove.VOLLEY)),
                enraged.copy(boss = enraged.boss?.copy(state = BossState.SWEEP_WARNING, sweep = SweepPass(58f, 400f, 1.1f))),
            )
        for (warning in warnings) {
            val storm = Storm(random = Random(3))
            assertTrue(strikes(storm, warning, seconds = 10f, events = listOf(GameEvent.BOSS_SWEEP)).isEmpty(), "${warning.boss?.state}")
            // The strike that was held back lands as soon as the warning is gone.
            assertTrue(storm.advance(STEP, moonless, emptyList()))
        }
    }

    @Test fun everySweepStrikesAsTheBirdRoars() {
        val storm = Storm(random = Random(4))
        val sweeping = enraged.copy(boss = enraged.boss?.copy(state = BossState.SWEEP, sweep = SweepPass(58f, 400f, 1.1f)))
        assertFalse(storm.advance(STEP, sweeping, emptyList()))

        assertTrue(storm.advance(STEP, sweeping, listOf(GameEvent.BOSS_SWEEP)))
        assertEquals(1f, storm.flash)
        assertEquals(Storm.PEAK, storm.flashAlpha)
        // Never two flashes too close together.
        assertFalse(storm.advance(0.5f, sweeping, listOf(GameEvent.BOSS_SWEEP)))
        assertTrue(storm.advance(0.6f, sweeping, listOf(GameEvent.BOSS_SWEEP)))
    }

    @Test fun aFlashFadesQuicklyAndAGentleOneOnlyGlows() {
        val storm = Storm(random = Random(5))
        storm.advance(Storm.FIRST_STRIKE_SECONDS, moonless, emptyList())
        storm.advance(Storm.FADE_SECONDS / 2f, moonless, emptyList())
        assertEquals(0.5f, storm.flash, 0.001f)
        storm.advance(Storm.FADE_SECONDS, moonless, emptyList())
        assertEquals(0f, storm.flash)

        val gentle = Storm(gentle = true, random = Random(5))
        gentle.advance(Storm.FIRST_STRIKE_SECONDS, moonless, emptyList())
        assertEquals(Storm.GENTLE_PEAK, gentle.flashAlpha)
        gentle.advance(Storm.FADE_SECONDS, moonless, emptyList())
        assertTrue(gentle.flash > 0.5f, "A gentle glow lingers instead of flashing")
    }

    @Test fun aPausedFlightHasNoLightning() {
        val storm = Storm(random = Random(6))
        assertTrue(strikes(storm, moonless.copy(phase = GamePhase.PAUSED), seconds = 20f).isEmpty())
    }

    /** When [storm] strikes over [seconds] of [frame], stepping a frame at a time. */
    private fun strikes(
        storm: Storm,
        frame: FlightFrame,
        seconds: Float,
        events: List<GameEvent> = emptyList(),
    ): List<Float> {
        val times = mutableListOf<Float>()
        var elapsed = 0f
        while (elapsed < seconds) {
            elapsed += STEP
            if (storm.advance(STEP, frame, events)) times += elapsed
        }
        return times
    }

    private companion object {
        const val STEP = 0.05f
    }
}
