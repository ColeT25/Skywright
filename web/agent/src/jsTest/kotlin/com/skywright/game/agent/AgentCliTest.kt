package com.skywright.game.agent

import com.skywright.game.BossState
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.OpeningBoss
import com.skywright.game.SweepPass
import com.skywright.game.WallOpening
import com.skywright.game.WallView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        store.run("wait", "200").state()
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
        assertEquals(before, store.run("state").output)
        assertEquals(saved, store.files[DEFAULT_SESSION])
    }

    @Test fun laterEndlessStartsAreSeededAndRetryAtTheSameDawnProgress() {
        val store = MemoryStore()
        val default = store.run("new", "endless").output
        assertEquals(default, store.run("new", "endless", "--sunrise", "0").output)
        val args = arrayOf("new", "endless", "--sunrise", "60", "--seed", "-2147483648")
        val start = store.run(*args)
        assertEquals("60%", start.state().sunrise)
        assertEquals(170, start.state().sky.scroll)
        assertEquals(0, start.state().timeMs)
        assertEquals(-2147483648, store.run("summary").state().seed)
        assertEquals(60, store.run("summary").state().sunrise)
        val firstMove = store.run("wait", "100ms").output
        assertEquals(firstMove, store.run("state").output)
        assertEquals(start.output, store.run("retry").output)
        assertEquals(0, store.run("summary").state().commands)
        assertEquals(firstMove, store.run("wait", "100ms").output)
        assertEquals("100%", store.run("new", "endless", "--sunrise", "100").state().sunrise)
    }

    @Test fun directBossStartsPersistTheirKindAndEnragedHealth() {
        val store = MemoryStore()
        assertEquals(
            "Grey Owl",
            store
                .run("new", "endless", "--boss", "owl")
                .state()
                .boss.name,
        )
        val raven = store.run("new", "endless", "--boss", "RAVEN").state().boss
        assertEquals("5/5", raven.health)
        assertEquals(false, raven.enraged)
        val kestrel = store.run("new", "endless", "--boss", "kestrel", "--enraged").state().boss
        assertEquals("1/4", kestrel.health)
        assertEquals(true, kestrel.enraged)
        val args = arrayOf("new", "endless", "--boss", "raven", "--enraged", "--sunrise", "60")
        val start = store.run(*args)
        val moved = store.run("flap")
        val state = store.run("state")
        assertEquals(moved.output, state.output)
        assertEquals("60%", state.state().sunrise)
        assertEquals("2/5", state.state().boss.health)
        assertEquals(true, state.state().boss.enraged)
        assertEquals(start.output, store.run("retry").output)
        val summary = store.run("summary").state()
        assertEquals("Night Raven", summary.boss)
        assertEquals(true, summary.enraged)
    }

    @Test fun summaryCountsMovesWithoutSpendingTimeOrChangingTheSession() {
        val store = MemoryStore()
        store.run("new", "endless", "--turn-ms", "20", "--seed", "42")
        store.run("flap")
        val waited = store.run("wait", "0ms").state()
        assertEquals(0, (waited.events as Array<String>).size)
        assertEquals(0, (store.run("state").state().events as Array<String>).size)
        assertEquals(1, store.run("release").exitCode)
        val saved = store.files[DEFAULT_SESSION]
        val summary = store.run("summary").state()
        assertEquals("endless", summary.flight)
        assertEquals("playing", summary.outcome)
        assertEquals(2, summary.commands)
        assertEquals(waited.timeMs, summary.timeMs)
        assertEquals(33, summary.timeMs)
        assertEquals(42, summary.seed)
        assertEquals(1, summary.turnTicks)
        assertEquals(16.7, summary.turnMs)
        assertEquals(saved, store.files[DEFAULT_SESSION])
    }

    @Test fun aMoveOnTheSameTickAsThePreviousOneReportsOnlyItsOwnEvents() {
        val store = MemoryStore()
        store.run("new", "1-1", "--free")
        assertEquals("flap", (store.run("press").state().events as Array<String>).single())
        // In free mode no time passes between commands, so the release lands on the press's tick.
        val released = store.run("release").state()
        assertEquals(0, (released.events as Array<String>).size)
        assertEquals(0, (store.run("state").state().events as Array<String>).size)
        val saved = assertNotNull(store.files[DEFAULT_SESSION])
        assertTrue(saved.contains("\"lastMove\":[0,1]"), saved)
    }

    @Test fun legacySessionsKeepTheirUnknownCountAndRecordNewEvents() {
        val store = MemoryStore()
        store.files[DEFAULT_SESSION] =
            """{"skywright":1,"flight":"1-1","seed":19,"turnTicks":9,"tick":9,"inputs":[[9,1],[9,0]]}"""
        assertEquals(0, (store.run("state").state().events as Array<String>).size)
        assertEquals(null, store.run("summary").state().commands)
        store.run("wait", "10s")
        assertEquals("hit", (store.run("state").state().events as Array<String>).last())
        assertEquals(null, store.run("summary").state().commands)
        store.run("retry")
        assertEquals(0, store.run("summary").state().commands)
    }

    @Test fun compactOutputIsSingleLineAndOmitsOnlyEmptySections() {
        val store = MemoryStore()
        val regular = store.run("new", "endless", "--boss", "raven")
        val compact = store.run("state", "--compact")
        val state = compact.state()
        assertEquals(1, compact.output.lines().size)
        assertTrue(compact.output.length < regular.output.length)
        assertEquals(null, state.events)
        assertEquals(null, state.walls)
        assertEquals(null, state.drafts)
        assertEquals(null, state.boss.shots)
        assertEquals("Night Raven", state.boss.name)
        val move = store.run("flap", "--compact")
        assertEquals("flap", (move.state().events as Array<String>).single())
        assertEquals(move.output, store.run("state", "--compact").output)
        assertEquals(
            1,
            store
                .run("summary", "--compact")
                .output
                .lines()
                .size,
        )

        val wall = store.run("new", "endless", "--compact")
        assertEquals(1, (wall.state().walls as Array<dynamic>).size)
        assertEquals(null, wall.state().boss)
        assertEquals(0, (store.run("state").state().drafts as Array<dynamic>).size)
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
        val crash = store.run("wait", "10s")
        assertEquals("crashed", crash.state().phase)
        assertEquals(crash.output, store.run("state").output)
        assertEquals("hit", (crash.state().events as Array<String>).last())
        assertTrue(store.run("flap").output.contains("This flight is over"))
        val summary = store.run("summary").state()
        assertEquals("crashed", summary.outcome)
        assertEquals(1, summary.commands)
        assertEquals(crash.state().timeMs, summary.timeMs)
        assertEquals(150, summary.turnMs)
        assertEquals("playing", store.run("retry").state().phase)
    }

    @Test fun pressAndReleaseWorkAcrossInvocations() {
        val store = MemoryStore()
        store.run("new", "1-1", "--free")
        assertEquals(
            true,
            store
                .run("press")
                .state()
                .moth.held,
        )
        val gliding = store.run("wait", "250").state()
        assertEquals(true, gliding.moth.gliding)
        assertEquals("wall", gliding.aim.target)
        assertEquals(true, gliding.aim.aligned)
        val released = store.run("release").state()
        assertEquals("fire", (released.events as Array<String>).single())
        assertEquals(null, released.aim)
    }

    @Test fun helpIsAvailableAsACommandOrAnOption() {
        val store = MemoryStore()
        assertTrue(store.run("help").output.contains("THE STATE"))
        assertTrue(store.run("new", "--help").output.contains("TIMING"))
        assertTrue(store.files.isEmpty())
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
            arrayOf("summary", "now") to "takes no arguments",
            arrayOf("retry", "--sunrise", "60") to "only available",
            arrayOf("new", "rush", "--boss", "owl") to "only available",
            arrayOf("new", "endless", "--boss") to "needs a value",
            arrayOf("new", "endless", "--boss", "eagle") to "Choose --boss",
            arrayOf("new", "endless", "--enraged") to "requires --boss",
            arrayOf("new", "endless", "--boss", "owl", "--enraged") to "requires --boss",
            arrayOf("new", "endless", "--sunrise", "60.5") to "whole percentage",
            arrayOf("new", "endless", "--sunrise", "101") to "whole percentage",
            arrayOf("new", "endless", "--sunrise", "-1") to "whole percentage",
        ).forEach { (args, message) ->
            val result = store.run(*args)
            assertEquals(1, result.exitCode, args.joinToString(" "))
            assertTrue(result.output.contains(message), "${args.joinToString(" ")}: ${result.output}")
        }
    }

    @Test fun corruptSessionsAreRejected() {
        val store = MemoryStore()
        val base = """{"skywright":1,"flight":"1-1","seed":19,"turnTicks":9,"tick":0,"inputs":[]"""
        listOf(
            "$base,\"commands\":-1}" to "command count is invalid",
            "$base,\"lastMove\":42}" to "last move is corrupt",
            "$base,\"lastMove\":[5,0]}" to "last move is corrupt",
            "$base,\"lastMove\":[0,1]}" to "last move is corrupt",
            "$base,\"sunrise\":60}" to "only available for Endless",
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

    @Test fun draftsDriftingBandsAndOpeningsAppearInTheState() {
        val windy = AgentRun(RunSetup("1-3", turnTicks = 0), invincible = true)
        var sawDraft = false
        while (!sawDraft && windy.tick < 1200) {
            windy.perform(Command.Wait(10))
            sawDraft = JSON.parse<dynamic>(observe(windy)).drafts.length as Int > 0
        }
        assertTrue(sawDraft)

        val drifting = AgentRun(RunSetup("3-1", turnTicks = 0), invincible = true)
        var bandVy: Any? = null
        while (bandVy == null && drifting.tick < 1200) {
            drifting.perform(Command.Wait(10))
            val walls = JSON.parse<dynamic>(observe(drifting)).walls as Array<dynamic>
            bandVy = walls.firstOrNull { it.bandVy != null }?.bandVy
        }
        assertTrue(bandVy is Number)

        val opened = AgentRun(RunSetup("1-1", turnTicks = 0))
        opened.perform(Command.Glide(12))
        opened.perform(Command.Wait(30))
        val wall = (JSON.parse<dynamic>(observe(opened)).walls as Array<dynamic>).first()
        assertTrue(wall.opening != null && wall.band == null)
    }

    @Test fun aClosingWallShowsHowItClosesBeforeAndAfterTheCut() {
        fun view(
            opening: WallOpening?,
            shrinking: Boolean,
            closingRate: Float? = 30f,
        ) = WallView(
            x = 200f,
            weakCenter = 350f,
            weakHalfHeight = 98f,
            opening = opening,
            driftAmplitude = 0f,
            driftVelocity = 0f,
            openingVelocity = null,
            openAge = 0f,
            missAge = 0f,
            closingRate = closingRate,
            closingFloor = closingRate?.let { 140f },
            shrinking = shrinking,
        )

        assertEquals(linkedMapOf<String, Any?>("rate" to 30f, "min" to 140f), wallFields(view(null, shrinking = false))["closing"])
        assertEquals(
            linkedMapOf<String, Any?>("rate" to 30f, "min" to 140f),
            wallFields(view(WallOpening(260f, 440f), shrinking = true))["closing"],
        )
        assertEquals(
            linkedMapOf<String, Any?>("rate" to 0f, "min" to 140f),
            wallFields(view(WallOpening(280f, 420f), shrinking = false))["closing"],
        )
        assertFalse("closing" in wallFields(view(null, shrinking = false, closingRate = null)))
        assertEquals(
            "{\"x\":200,\"width\":52,\"opening\":{\"top\":260,\"bottom\":440},\"closing\":{\"rate\":30,\"min\":140}}",
            jsonValue(wallFields(view(WallOpening(260f, 440f), shrinking = true))),
        )
    }

    @Test fun aSweepShowsItsBandAndHowCloseItIs() {
        val bird = checkNotNull(GameCore(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.NIGHTJAR))).frame().boss)
        val band = SweepPass(200f, 460f, 1.1f)

        val warning = describeBoss(bird.copy(state = BossState.SWEEP_WARNING, sweep = band, stateTime = 0.55f), compact = false)
        assertEquals("sweep warning", warning["state"])
        assertEquals(linkedMapOf<String, Any?>("top" to 200f, "bottom" to 460f, "progress" to "50%"), warning["sweep"])

        val passing = describeBoss(bird.copy(state = BossState.SWEEP, sweep = band), compact = false)
        assertEquals("sweeping", passing["state"])
        assertEquals("100%", (passing["sweep"] as Map<*, *>)["progress"])

        assertFalse("sweep" in describeBoss(bird, compact = false))
    }

    @Test fun volleyWarningsShowTheOpeningAndLanes() {
        val setup = RunSetup(GameMode.Endless(opener = OpeningBoss.Calm(EnrageableBoss.NIGHT_RAVEN)), turnTicks = 0)
        val run = AgentRun(setup, invincible = true)
        var volley: dynamic = null
        while (volley == null && run.tick < 3600) {
            run.perform(Command.Wait(5))
            val charging = JSON.parse<dynamic>(observe(run)).boss?.charging
            if (charging?.attack == "volley") volley = charging
        }
        assertNotNull(volley)
        assertTrue((volley.lanes as Array<Number>).isNotEmpty())
        assertTrue(volley.opening is Number)
    }

    @Test fun bossWarningsAppearInTheState() {
        val run = AgentRun(RunSetup("rush", turnTicks = 0), invincible = true)
        var sawDiveLane = false
        var sawCharge = false
        // Twenty seconds covers the owl's arrival, a dive, and a blast.
        repeat(400) {
            if (run.core
                    .frame()
                    .moth.y > 360f
            ) {
                run.perform(Command.Flap)
            }
            run.perform(Command.Wait(3))
            val state = JSON.parse<dynamic>(observe(run))
            if (state.boss?.diveLane != null) sawDiveLane = true
            if (state.boss?.charging != null) sawCharge = true
        }
        assertTrue(sawDiveLane)
        assertTrue(sawCharge)
    }
}
