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
            val paused = game.world.flightSnapshot()

            repeat(input.pausedFrames) {
                game.update(step)
                assertEquals(GamePhase.PAUSED, game.world.phase)
                assertEquals(paused, game.world.flightSnapshot())
            }
            assertEquals(emptyList(), game.takeEvents())

            game.resume()
            game.update(step)

            val resumed = game.world.flightSnapshot()
            assertEquals(GamePhase.PLAYING, game.world.phase)
            assertEquals(paused.flightTime + step, resumed.flightTime, absoluteTolerance = 0.000001f)
            assertTrue(resumed.pulseX > paused.pulseX, "The pulse moves again")
            assertTrue(resumed.shotCooldown < paused.shotCooldown, "The shot cooldown ticks again")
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
        val guideLife: Float,
    )

    private fun World.flightSnapshot() =
        FlightSnapshot(
            flightTime = flightTime,
            distanceTravelled = distanceTravelled,
            mothY = moth.y,
            mothVelocity = moth.vy,
            shotCooldown = moth.shotCooldown,
            wallX = walls.single().x,
            pulseX = pulses.single().x,
            guideLife = guideLife,
        )
}
