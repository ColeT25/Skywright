package com.skywright.game

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Throws generated sequences of public calls at a flight. World throws on changes
 * only the engine should make, so this is what shows that no client can reach them.
 */
class GameCoreInputPropertyTest {
    @Test fun invalidTimeStepsLeaveTheFlightAndEventsAlone() {
        val game = GameCore()
        game.start()
        val started = game.frame()

        for (dt in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -STEP)) {
            game.update(dt)
            assertEquals(started, game.frame(), "Frame after update($dt)")
        }
        assertEquals(listOf(GameEvent.FLAP), game.takeEvents())
        game.update(STEP)
        assertEquals(STEP, game.frame().flightTime)
    }

    @Test fun noSequenceOfPublicCallsBreaksAFlight() {
        val phasesSeen = mutableSetOf<GamePhase>()

        checkProperty(seed = 331, cases = 150, generate = ::randomFlight) { flight ->
            val game = GameCore(flight.mode(), flight.seed, flight.invincible)
            var phase = game.phase
            phasesSeen += phase

            for ((index, input) in flight.inputs.withIndex()) {
                input.applyTo(game)
                val now = game.phase
                val step = "after input ${index + 1} ($input)"
                game.world.assertInvariants(step)
                if (phase == GamePhase.OVER || phase == GamePhase.WON) assertEquals(phase, now, "A finished flight stays finished $step")
                if (phase != GamePhase.READY) assertNotEquals(GamePhase.READY, now, "A flight never starts over $step")
                phase = now
                phasesSeen += now
            }
        }

        assertEquals(GamePhase.entries.toSet(), phasesSeen, "The generated flights should reach every phase")
    }

    @Test fun inputsDoNothingToAFinishedFlight() {
        checkProperty(
            seed = 337,
            cases = 60,
            generate = { random -> List(random.nextInt(1, 30)) { randomInput(random) } },
        ) { inputs ->
            val game = GameCore(GameMode.Practice(listOf(PracticeWall(GameCore.BIRD_X, 350f, 164f))))
            game.start()
            game.update(STEP)
            assertEquals(GamePhase.OVER, game.phase, "The moth flew straight into the wall")
            game.takeEvents()
            val finished = game.frame()

            inputs.forEach { it.applyTo(game) }

            assertEquals(finished, game.frame())
            assertEquals(emptyList(), game.takeEvents())
        }
    }

    private fun randomFlight(random: Random): Flight =
        Flight(
            modeChoice = random.nextInt(MODES.size),
            seed = random.nextInt(),
            // An invincible flight can't crash, and a long one has time to reach birds and wins.
            invincible = random.nextBoolean(),
            inputs = List(random.nextInt(1, 3_000)) { randomInput(random) },
        )

    private fun randomInput(random: Random): Input =
        when (random.nextInt(16)) {
            0 -> Input.Start
            1 -> Input.Pause
            2, 3 -> Input.Resume
            4, 5 -> Input.BeginPress
            6, 7 -> Input.EndPress(random.nextInt(0, 40) / 100f)
            8 -> Input.CancelPress
            9 -> Input.Flap
            else -> Input.Tick(random.nextInt(1, 11) / 100f)
        }

    private data class Flight(
        val modeChoice: Int,
        val seed: Int,
        val invincible: Boolean,
        val inputs: List<Input>,
    ) {
        fun mode(): GameMode = MODES[modeChoice]
    }

    private sealed interface Input {
        fun applyTo(game: GameCore)

        data object Start : Input {
            override fun applyTo(game: GameCore) = game.start()
        }

        data object Pause : Input {
            override fun applyTo(game: GameCore) = game.pause()
        }

        data object Resume : Input {
            override fun applyTo(game: GameCore) = game.resume()
        }

        data object BeginPress : Input {
            override fun applyTo(game: GameCore) = game.beginPress()
        }

        data class EndPress(
            val heldSeconds: Float,
        ) : Input {
            override fun applyTo(game: GameCore) = game.endPress(heldSeconds)
        }

        data object CancelPress : Input {
            override fun applyTo(game: GameCore) = game.cancelPress()
        }

        data object Flap : Input {
            override fun applyTo(game: GameCore) = game.flap()
        }

        data class Tick(
            val dt: Float,
        ) : Input {
            override fun applyTo(game: GameCore) = game.update(dt)
        }
    }

    private companion object {
        const val STEP = 1f / 60f

        val MODES: List<GameMode> =
            listOf(
                GameMode.Level(Campaign.levels.first()),
                GameMode.Level(checkNotNull(Campaign.level("1-5"))),
                GameMode.Level(Campaign.levels.last()),
                GameMode.Endless(),
                GameMode.Endless(sunrise = 60),
                GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.STORM_CROW)),
                GameMode.Endless(opener = OpeningBoss.Enraged(EnrageableBoss.NIGHT_RAVEN)),
                GameMode.BossRush,
                GameMode.Practice(listOf(PracticeWall(260f, 350f, 246f), PracticeWall(700f, 300f, 200f))),
            )
    }
}
