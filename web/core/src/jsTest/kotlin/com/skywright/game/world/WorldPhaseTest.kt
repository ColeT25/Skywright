package com.skywright.game.world

import com.skywright.game.GameCore
import com.skywright.game.GamePhase
import com.skywright.game.GamePhase.OVER
import com.skywright.game.GamePhase.PAUSED
import com.skywright.game.GamePhase.PLAYING
import com.skywright.game.GamePhase.READY
import com.skywright.game.GamePhase.WON
import com.skywright.game.World
import com.skywright.game.flyTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every phase against every change, so a flight's lifecycle has nowhere left to surprise anyone. */
class WorldPhaseTest {
    /** The only changes a flight can make. */
    private val allowed =
        mapOf(
            (READY to "begin") to PLAYING,
            (PLAYING to "pause") to PAUSED,
            (PLAYING to "win") to WON,
            (PLAYING to "crash") to OVER,
            (PAUSED to "resume") to PLAYING,
        )

    /** Changes a client can ask for at any time: refused quietly when they don't apply. */
    private val requests: Map<String, World.() -> Boolean> =
        mapOf("begin" to World::begin, "pause" to World::pause, "resume" to World::resume)

    /** Changes only the engine makes: refused loudly, because reaching one is a bug. */
    private val engineChanges: Map<String, World.() -> Unit> = mapOf("win" to World::win, "crash" to World::crash)

    @Test fun aClientRequestChangesThePhaseOnlyWhenItApplies() {
        for (from in GamePhase.entries) {
            for ((name, request) in requests) {
                val world = World().apply { flyTo(from) }
                val expected = allowed[from to name]

                assertEquals(expected != null, world.request(), "$name from $from")

                assertEquals(expected ?: from, world.phase, "$name from $from")
            }
        }
    }

    @Test fun theEngineCanOnlyEndAFlightThatIsUnderway() {
        for (from in GamePhase.entries) {
            for ((name, change) in engineChanges) {
                val world = World().apply { flyTo(from) }
                val expected = allowed[from to name]

                if (expected != null) {
                    world.change()
                    assertEquals(expected, world.phase, "$name from $from")
                } else {
                    assertFailsWith<IllegalStateException>("$name from $from") { world.change() }
                    assertEquals(from, world.phase, "$name from $from")
                }
            }
        }
    }

    @Test fun onlyAFlightUnderwayCanFlap() {
        for (phase in GamePhase.entries) {
            val world = World().apply { flyTo(phase) }
            val before = world.moth.vy

            assertEquals(phase == PLAYING, world.flap(), "in $phase")

            assertEquals(if (phase == PLAYING) GameCore.FLAP_SPEED else before, world.moth.vy, "in $phase")
        }
    }

    @Test fun pausingLetsGoOfAHold() {
        val world = World().apply { flyTo(PLAYING) }
        world.moth.beginHold()

        assertTrue(world.pause())

        assertFalse(world.moth.pressed)
    }

    @Test fun aRefusedPauseLeavesAHoldAlone() {
        val world = World()
        world.moth.beginHold()

        assertFalse(world.pause())

        assertTrue(world.moth.pressed)
    }
}
