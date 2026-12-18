package com.skywright.game.agent

import com.skywright.game.Campaign
import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AgentRunTest {
    @Test fun aTimedCommandLetsTheTurnPassBeforeTheInputLands() {
        val run = AgentRun(RunSetup("1-1"))
        run.perform(Command.Flap)
        assertEquals(RunSetup.DEFAULT_TURN_TICKS, run.tick)
        assertEquals(GameCore.FLAP_SPEED, run.core.world.moth.vy)
        assertEquals(listOf(Input(9, true), Input(9, false)), run.inputs)
    }

    @Test fun freeModeKeepsTimeStillBetweenCommands() {
        val run = AgentRun(RunSetup("1-1", turnTicks = 0))
        run.perform(Command.Flap)
        assertEquals(0, run.tick)
        run.perform(Command.Wait(30))
        assertEquals(30, run.tick)
    }

    @Test fun onlyAGlideOfAtLeastTheHoldThresholdFires() {
        val short = AgentRun(RunSetup("1-1", turnTicks = 0))
        short.perform(Command.Glide(AgentRun.ticksFor(150.0)))
        assertFalse(GameEvent.FIRE in short.lastMoveEvents)

        val long = AgentRun(RunSetup("1-1", turnTicks = 0))
        long.perform(Command.Glide(AgentRun.ticksFor(250.0)))
        assertTrue(GameEvent.FIRE in long.lastMoveEvents)
        assertEquals(1, long.core.world.pulses.size)
    }

    @Test fun pressAndReleaseSpanSeveralCommands() {
        val run = AgentRun(RunSetup("1-1"))
        run.perform(Command.Press)
        assertTrue(run.holding)
        assertFailsWith<IllegalStateException> { run.perform(Command.Flap) }
        run.perform(Command.Wait(6))
        assertTrue(run.core.world.moth.gliding)
        run.perform(Command.Release)
        assertFalse(run.holding)
        assertTrue(GameEvent.FIRE in run.lastMoveEvents)
        assertFailsWith<IllegalStateException> { run.perform(Command.Release) }
    }

    @Test fun replayingTheInputLogRebuildsTheSameFlight() {
        val run = AgentRun(RunSetup("endless", seed = 7))
        listOf(Command.Wait(20), Command.Glide(14), Command.Flap, Command.Press, Command.Wait(4), Command.Release, Command.Flap)
            .forEach(run::perform)
        val copy = AgentRun.replay(run.setup, run.inputs, run.tick)
        assertEquals(run.tick, copy.tick)
        assertEquals(run.core.world.moth.y, copy.core.world.moth.y)
        assertEquals(run.core.world.moth.vy, copy.core.world.moth.vy)
        assertEquals(
            run.core.world.walls
                .map { it.toString() },
            copy.core.world.walls
                .map { it.toString() },
        )
        assertEquals(run.core.world.moth.shotCooldown, copy.core.world.moth.shotCooldown)
        assertEquals(run.holding, copy.holding)
    }

    @Test fun aReplayRejectsALogThatCouldNotHaveBeenRecorded() {
        val setup = RunSetup("1-1")
        assertFailsWith<IllegalArgumentException> { AgentRun.replay(setup, listOf(Input(5, false)), 10) }
        assertFailsWith<IllegalArgumentException> { AgentRun.replay(setup, listOf(Input(5, true), Input(3, false)), 10) }
        assertFailsWith<IllegalArgumentException> { AgentRun.replay(setup, listOf(Input(5, true)), 2) }
    }

    @Test fun aFinishedFlightRefusesMoreCommands() {
        val run = AgentRun(RunSetup("1-1"))
        run.perform(Command.Wait(600))
        assertEquals(GamePhase.OVER, run.core.world.phase)
        assertTrue(GameEvent.HIT in run.lastMoveEvents)
        assertFailsWith<IllegalStateException> { run.perform(Command.Flap) }
    }

    @Test fun aCrashDuringTheTurnOrAGlideLeavesNoDanglingInput() {
        val slow = AgentRun(RunSetup("1-1", turnTicks = 600))
        slow.perform(Command.Flap)
        assertEquals(GamePhase.OVER, slow.core.world.phase)
        assertTrue(slow.inputs.isEmpty())

        val long = AgentRun(RunSetup("1-1", turnTicks = 0))
        long.perform(Command.Glide(600))
        assertEquals(GamePhase.OVER, long.core.world.phase)
        assertEquals(listOf(Input(0, true)), long.inputs)
    }

    @Test fun everyModeReadsBackFromItsFlightName() {
        val preview = checkNotNull(Campaign.flight("4-1"))
        val modes = (Campaign.levels + preview).map { GameMode.Level(it) } + GameMode.Endless() + GameMode.BossRush
        modes.forEach { assertEquals(it, FlightNames.mode(FlightNames.of(it))) }
        assertEquals(null, FlightNames.mode("4-2"))
    }

    @Test fun unknownFlightsAreRejected() {
        assertFailsWith<IllegalArgumentException> { RunSetup("4-2") }
        assertFailsWith<IllegalArgumentException> { RunSetup("1-1", turnTicks = -1) }
    }

    /** A simple scripted pilot proves the timed interface carries enough to finish a level. */
    @Test fun aScriptedPilotClearsTheFirstLevelInTimedMode() {
        val run = AgentRun(RunSetup("1-1"))
        var commands = 0
        while (!run.finished && commands < 2000) {
            run.perform(pilot(run))
            commands++
        }
        assertEquals(GamePhase.WON, run.core.world.phase)
        val restored = decodeSession(encodeSession(run))
        assertTrue(GameEvent.WIN in restored.lastMoveEvents)
        val summary = JSON.parse<dynamic>(summarize(restored, compact = false))
        assertEquals("won", summary.outcome)
        assertEquals(commands, summary.commands)
    }

    private fun pilot(run: AgentRun): Command {
        val core = run.core
        val turn = run.setup.turnTicks * AgentRun.STEP
        // Where the moth will be when this command's input lands, ignoring drafts.
        val landing = core.world.moth.y + core.world.moth.vy * turn + GameCore.GRAVITY * turn * turn / 2f
        val wall = core.world.walls.firstOrNull { it.x + GameCore.WALL_WIDTH > GameCore.BIRD_X - GameCore.BIRD_RADIUS }
        val goal = wall?.gapCenter ?: wall?.weakCenter ?: 350f
        if (wall != null && wall.gapCenter == null && core.world.canFire() && abs(landing - goal) < wall.weakHalfHeight / 2f) {
            return Command.Glide(12)
        }
        return if (landing > goal + 10f) Command.Flap else Command.Wait(2)
    }
}
