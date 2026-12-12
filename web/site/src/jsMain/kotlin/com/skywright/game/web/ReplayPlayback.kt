package com.skywright.game.web

import com.skywright.game.BossKind
import com.skywright.game.CalmBoss
import com.skywright.game.Campaign
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
import kotlin.random.Random

private const val SESSION_FORMAT = 1
private const val CORRUPT_LOG = "The session's input log is corrupt."

internal data class ReplayInput(
    val tick: Int,
    val down: Boolean,
)

internal class ReplaySession(
    private val mode: GameMode,
    private val seed: Int,
    val endTick: Int,
    val inputs: List<ReplayInput>,
) {
    fun start(): GameCore = GameCore(mode, Random(seed)).apply { start() }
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
    val mode = sessionMode(data)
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
    return ReplaySession(mode, seed, endTick, inputs)
}

/** The mode a session file's flight name stands for: a level code, "endless", or "rush". */
private fun flightMode(name: String): GameMode? =
    when (name) {
        "endless" -> GameMode.Endless()
        "rush" -> GameMode.BossRush
        else -> Campaign.level(name)?.let(GameMode::Level)
    }

/** The flight a session file names, with any Endless start options it records. */
private fun sessionMode(data: dynamic): GameMode {
    val mode = (data.flight as? String)?.let(::flightMode) ?: throw IllegalArgumentException("The session file has an unknown flight.")
    if (data.sunrise == null && data.boss == null && data.enraged == null) return mode
    require(mode is GameMode.Endless) { "Start options are only available for Endless." }
    val boss =
        (data.boss as? String)?.let { name ->
            BossKind.entries.firstOrNull { sessionName(it) == name }
                ?: throw IllegalArgumentException("The session file names an unknown boss.")
        }
    val opener =
        when {
            data.enraged != true -> boss?.let { OpeningBoss.Calm(it) }
            boss is EnrageableBoss -> OpeningBoss.Enraged(boss)
            else -> throw IllegalArgumentException("The session file's opening boss can't be enraged.")
        }
    return GameMode.Endless(sunrise = if (data.sunrise == null) 0 else wholeNumber(data.sunrise), opener = opener)
}

/** How session files, and the `?boss=` shortcut, name a boss: "GREY_OWL", "KESTREL", "NIGHT_RAVEN". */
internal fun sessionName(kind: BossKind): String =
    when (kind) {
        is CalmBoss -> kind.name
        is EnrageableBoss -> kind.name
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
