package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GameCorePropertyTest {
    @Test fun pausingFreezesTheFlightWithAPulseInFlight() {
        checkProperty(
            seed = 23,
            cases = 100,
            generate = { random ->
                PauseCase(
                    wallX = random.nextInt(270, 341).toFloat(),
                    flyingFrames = random.nextInt(1, 5),
                    pausedFrames = random.nextInt(1, 61),
                )
            },
        ) { input ->
            val game = GameCore(GameMode.Practice(listOf(PracticeWall(input.wallX, 350f, 164f))))
            val step = 1f / 60f
            game.beginPress()
            game.endPress(GameCore.HOLD_SECONDS)
            repeat(input.flyingFrames) { game.update(step) }
            assertTrue(game.world.moth.shotCooldown > 0f)

            game.pause()
            game.takeEvents()
            val paused = game.flightSnapshot()
            val pausedFrame = game.frame()

            repeat(input.pausedFrames) {
                game.update(step)
                assertEquals(GamePhase.PAUSED, game.world.phase)
                assertEquals(paused, game.flightSnapshot())
                assertEquals(pausedFrame, game.frame())
            }
            assertEquals(emptyList(), game.takeEvents())

            game.resume()
            game.update(step)

            val resumed = game.flightSnapshot()
            assertEquals(GamePhase.PLAYING, game.world.phase)
            assertEquals(paused.flightTime + step, resumed.flightTime, absoluteTolerance = 0.000001f)
            assertTrue(resumed.pulseX > paused.pulseX, "The pulse moves again")
            assertTrue(resumed.shotCooldown < paused.shotCooldown, "The shot cooldown ticks again")
        }
    }

    @Test fun takingEventsDrainsThemInOrderAndReadingAFrameDoesNot() {
        checkProperty(
            seed = 109,
            cases = 100,
            generate = { random -> random.nextInt(0, 7) to random.nextInt(0, 7) },
        ) { (flapsBefore, flapsAfter) ->
            val game = GameCore(GameMode.Practice(listOf(PracticeWall(300f, 350f, 164f))))
            game.start()
            repeat(flapsBefore) { game.flap() }
            game.beginPress()
            game.endPress(GameCore.HOLD_SECONDS)
            repeat(flapsAfter) { game.flap() }
            game.frame()

            val flaps = List(1 + flapsBefore + 1) { GameEvent.FLAP }
            assertEquals(flaps + GameEvent.FIRE + List(flapsAfter) { GameEvent.FLAP }, game.takeEvents())
            assertEquals(emptyList(), game.takeEvents())
        }
    }

    private data class PauseCase(
        val wallX: Float,
        val flyingFrames: Int,
        val pausedFrames: Int,
    )

    private data class FlightSnapshot(
        val flightTime: Float,
        val distanceTravelled: Float,
        val mothY: Float,
        val mothVelocity: Float,
        val shotCooldown: Float,
        val wallX: Float,
        val pulseX: Float,
        val guideLife: Float?,
    )

    private fun GameCore.flightSnapshot() =
        FlightSnapshot(
            flightTime = flightTime,
            distanceTravelled = world.distanceTravelled,
            mothY = world.moth.y,
            mothVelocity = world.moth.vy,
            shotCooldown = world.moth.shotCooldown,
            wallX = world.walls.single().x,
            pulseX = checkNotNull(world.pulse).x,
            guideLife = effects.guide?.life,
        )
}
