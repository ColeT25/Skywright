package com.skywright.game.agent

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AgentCliTest {
    private class MemoryStore : SessionStore {
        val files = mutableMapOf<String, String>()

        override fun load(path: String): String? = files[path]

        override fun save(
            path: String,
            text: String,
        ) {
            files[path] = text
        }
    }

    private fun MemoryStore.run(vararg args: String): CliResult = runCommand(args.toList(), this)

    private fun CliResult.state(): dynamic {
        assertEquals(0, exitCode, output)
        return JSON.parse(output)
    }

    @Test fun aSessionCarriesAFlightAcrossCommands() {
        val store = MemoryStore()
        assertEquals("1-1 First Flight", store.run("new", "1-1").state().flight)
        store.run("wait", "0.2s").state()
        val state = store.run("flap").state()
        assertEquals(500, state.timeMs)
        assertEquals("flap", (state.events as Array<String>).single())
        val saved = assertNotNull(store.files[DEFAULT_SESSION])
        assertTrue(saved.contains("\"inputs\":[[30,1],[30,0]]"), saved)
    }

    @Test fun stateShowsTheSameFlightWithoutSpendingTime() {
        val store = MemoryStore()
        store.run("new", "2-1")
        val before = store.run("glide", "400ms").output
        val saved = store.files[DEFAULT_SESSION]
        val again = store.run("state").state()
        assertEquals(saved, store.files[DEFAULT_SESSION])
        assertEquals(JSON.parse<dynamic>(before).moth.y, again.moth.y)
        assertEquals(0, (again.events as Array<String>).size)
    }

    @Test fun freeModeAndCustomTurnCostsAreSaved() {
        val store = MemoryStore()
        assertEquals("free", store.run("new", "rush", "--free").state().mode)
        assertEquals("timed, 250 ms per command", store.run("new", "endless", "--turn-ms", "250", "--seed", "4").state().mode)
        assertEquals(250, store.run("flap").state().timeMs)
        assertEquals("Endless (seed 4)", store.run("retry").state().flight)
    }

    @Test fun separateSessionFilesKeepFlightsApart() {
        val store = MemoryStore()
        store.run("new", "1-1", "--session", "a.json")
        store.run("new", "3-5", "--session", "b.json")
        assertEquals("1-1 First Flight", store.run("state", "--session", "a.json").state().flight)
        assertEquals("3-5 Night Raven", store.run("state", "--session", "b.json").state().flight)
    }

    @Test fun aCrashEndsTheFlightUntilRetry() {
        val store = MemoryStore()
        store.run("new", "1-1")
        assertEquals("crashed", store.run("wait", "10s").state().phase)
        assertTrue(store.run("flap").output.contains("This flight is over"))
        assertEquals("playing", store.run("retry").state().phase)
    }

    @Test fun mistakesExplainThemselves() {
        val store = MemoryStore()
        assertTrue(store.run().output.contains("COMMANDS"))
        assertTrue(store.run("flap").output.startsWith("error: No session"))
        store.run("new", "1-1")
        listOf(
            arrayOf("new") to "Name a flight",
            arrayOf("new", "9-9") to "Unknown flight",
            arrayOf("new", "1-1", "--free", "--turn-ms", "100") to "either --free or --turn-ms",
            arrayOf("new", "1-1", "--seed", "x") to "whole number",
            arrayOf("glide") to "needs a duration",
            arrayOf("wait", "-3") to "isn't a duration",
            arrayOf("wait", "soon") to "isn't a duration",
            arrayOf("flap", "now") to "takes no arguments",
            arrayOf("jump") to "Unknown command",
            arrayOf("state", "--loud") to "Unknown option",
            arrayOf("state", "--session") to "needs a value",
        ).forEach { (args, message) ->
            val result = store.run(*args)
            assertEquals(1, result.exitCode, args.joinToString(" "))
            assertTrue(result.output.contains(message), "${args.joinToString(" ")}: ${result.output}")
        }
    }

    @Test fun corruptSessionsAreRejected() {
        val store = MemoryStore()
        listOf(
            "not json" to "isn't valid JSON",
            "{\"skywright\":2}" to "isn't a Skywright session",
            "{\"skywright\":1,\"flight\":\"1-1\",\"seed\":19,\"turnTicks\":9,\"tick\":1.5,\"inputs\":[]}" to "corrupt",
            "{\"skywright\":1,\"flight\":\"1-1\",\"seed\":19,\"turnTicks\":9,\"tick\":9,\"inputs\":[[3]]}" to "corrupt",
        ).forEach { (text, message) ->
            store.files[DEFAULT_SESSION] = text
            val result = store.run("state")
            assertEquals(1, result.exitCode)
            assertTrue(result.output.contains(message), result.output)
        }
    }

    @Test fun bossWarningsAppearInTheState() {
        val run = AgentRun(RunSetup("rush", turnTicks = 0))
        run.core.invincible = true
        var sawDiveLane = false
        var sawCharge = false
        // Twenty seconds covers the owl's arrival, a dive, and a blast.
        repeat(400) {
            if (run.core.birdY > 360f) run.perform(Command.Flap)
            run.perform(Command.Wait(3))
            val state = JSON.parse<dynamic>(observe(run))
            if (state.boss?.diveLane != null) sawDiveLane = true
            if (state.boss?.charging != null) sawCharge = true
        }
        assertTrue(sawDiveLane)
        assertTrue(sawCharge)
    }
}
