package com.skywright.game.web

import com.skywright.game.BossKind
import com.skywright.game.Campaign
import com.skywright.game.EndlessStart
import com.skywright.game.GameCore
import com.skywright.game.GamePhase
import kotlin.random.Random

private const val SESSION_FORMAT = 1
private const val CORRUPT_LOG = "The session's input log is corrupt."

internal data class ReplayInput(
    val tick: Int,
    val down: Boolean,
)

internal class ReplaySession(
    private val flight: String,
    private val seed: Int,
    private val endlessStart: EndlessStart?,
    val endTick: Int,
    val inputs: List<ReplayInput>,
) {
    fun start(): GameCore =
        GameCore(Random(seed), level = Campaign.level(flight), bossRush = flight == "rush", endlessStart = endlessStart).apply { start() }
}

/** Reads the session format written by the agent CLI. */
internal fun parseReplay(text: String): ReplaySession {
    val data =
        try {
            JSON.parse<dynamic>(text)
        } catch (_: Throwable) {
            throw IllegalArgumentException("The session file isn't valid JSON.")
        }
    require(data != null && jsTypeOf(data.skywright) == "number" && data.skywright == SESSION_FORMAT) {
        "The session file isn't a supported Skywright session."
    }
    val flight = data.flight as? String
    require(flight != null && (flight == "endless" || flight == "rush" || Campaign.level(flight) != null)) {
        "The session file has an unknown flight."
    }
    val endlessStart =
        if (data.sunrise != null || data.boss != null || data.enraged != null) {
            require(flight == "endless") { "Start options are only available for Endless." }
            EndlessStart(
                sunrise = if (data.sunrise == null) 0 else wholeNumber(data.sunrise),
                boss = (data.boss as? String)?.let(BossKind::valueOf),
                enraged = data.enraged == true,
            )
        } else {
            null
        }
    val seed = wholeNumber(data.seed)
    require(wholeNumber(data.turnTicks) >= 0) { "The session's turn cost is invalid." }
    val endTick = wholeNumber(data.tick)
    require(endTick >= 0) { "The session's final tick is invalid." }
    val entries = data.inputs as? Array<dynamic> ?: throw IllegalArgumentException(CORRUPT_LOG)
    var previousTick = 0
    var holding = false
    val inputs =
        entries.map { entry ->
            val pair = entry as? Array<dynamic> ?: throw IllegalArgumentException(CORRUPT_LOG)
            require(pair.size == 2) { CORRUPT_LOG }
            val tick = wholeNumber(pair[0])
            val direction = wholeNumber(pair[1])
            require(tick in previousTick..endTick && direction == (if (holding) 0 else 1)) { CORRUPT_LOG }
            previousTick = tick
            holding = !holding
            ReplayInput(tick, holding)
        }
    return ReplaySession(flight, seed, endlessStart, endTick, inputs)
}

private fun wholeNumber(value: dynamic): Int {
    val number = value as? Number
    require(number != null && number.toDouble() == number.toInt().toDouble()) { "The session file is corrupt." }
    return number.toInt()
}

/** Like the CLI, applies inputs after their recorded number of 60 Hz steps. */
internal class ReplayPlayback(
    private val session: ReplaySession,
) {
    val core = session.start()
    var tick = 0
        private set
    val complete: Boolean get() = tick == session.endTick
    private var nextInput = 0
    private var heldSince = 0

    init {
        applyInputs()
    }

    fun step() {
        core.events.clear()
        core.update(TIME_STEP.toFloat())
        tick++
        if (core.phase != GamePhase.PLAYING) {
            require(complete && nextInput == session.inputs.size) { CORRUPT_LOG }
        }
        applyInputs()
    }

    private fun applyInputs() {
        while (nextInput < session.inputs.size && session.inputs[nextInput].tick == tick) {
            val input = session.inputs[nextInput++]
            if (input.down) {
                heldSince = tick
                core.beginPress()
            } else {
                core.endPress((tick - heldSince) * TIME_STEP.toFloat())
            }
        }
    }
}
