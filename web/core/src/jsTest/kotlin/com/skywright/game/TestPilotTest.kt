package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Checks the scripted pilot's own choices, which the long simulation tests rely on. */
class TestPilotTest {
    /** Where each wall was when it was cut, and how tall its doorway was when the moth cleared it. */
    private class Cut(
        val x: Float,
        var doorwayWhenCleared: Float? = null,
    )

    private fun fly(vararg walls: LevelWall): Pair<GamePhase, List<Cut?>> {
        val level = FlightLevel(9, 1, "Pilot Test", speed = 130f, openingHeight = 204f, walls = walls.toList())
        val game = GameCore(GameMode.Level(level))
        val pilot = TestPilot()
        val sky = game.world.walls.toList()
        val cuts = MutableList<Cut?>(sky.size) { null }
        game.start()
        var held = 0
        repeat(6_000) { frame ->
            if (game.phase != GamePhase.PLAYING) return@repeat
            held = pilot.guide(game, frame, held)
            game.update(1f / 60f)
            sky.forEachIndexed { index, wall ->
                if (cuts[index] == null && wall.gapCenter != null) cuts[index] = Cut(wall.x)
                val cut = cuts[index]
                if (cut != null && wall.scored && cut.doorwayWhenCleared == null) cut.doorwayWhenCleared = wall.doorwayHeight
            }
        }
        return game.phase to cuts
    }

    @Test fun thePilotCutsAClosingWallLateButInTimeToRetry() {
        val (phase, cuts) = fly(LevelWall(320f, 350f, closing = WallClosing()), LevelWall(900f, 350f))
        assertEquals(GamePhase.WON, phase)
        val closing = assertNotNull(cuts[0])
        val steady = assertNotNull(cuts[1])

        assertTrue(closing.x < steady.x, "Cut the closing wall at ${closing.x}, the steady one at ${steady.x}")
        // The last cut that leaves a recharge's worth of travel for a second shot to still land.
        val lastWithRetry = Moth.X + Moth.RADIUS + 12f + 130f * Moth.SHOT_COOLDOWN
        assertTrue(closing.x > lastWithRetry, "A miss at ${closing.x} leaves no time to retry")
        assertTrue(closing.x < lastWithRetry + 40f, "Cut the closing wall early, at ${closing.x}")
        assertTrue(assertNotNull(closing.doorwayWhenCleared) > WallClosing().floor, "${closing.doorwayWhenCleared}")
    }

    @Test fun thePilotClearsClosingWallsThatDriftOrFollowADraft() {
        val (phase, cuts) =
            fly(
                LevelWall(320f, 350f, movement = WallMovement.DriftUntilCut(45f), closing = WallClosing(rate = 35f)),
                LevelWall(1040f, 300f, wind = -1, closing = WallClosing()),
                LevelWall(1520f, 380f, movement = WallMovement.DriftThroughCut(28f), closing = WallClosing(rate = 30f)),
                LevelWall(2240f, 400f, wind = 1, windRecovery = 200f, closing = WallClosing()),
            )

        assertEquals(GamePhase.WON, phase)
        assertTrue(cuts.all { it != null })
    }
}
