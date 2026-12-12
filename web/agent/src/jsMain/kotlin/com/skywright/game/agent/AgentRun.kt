package com.skywright.game.agent

import com.skywright.game.BossKind
import com.skywright.game.CalmBoss
import com.skywright.game.Campaign
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameEvent
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import kotlin.math.roundToInt
import kotlin.random.Random

/** A press ([down]) or release, applied after [tick] simulation steps. */
data class Input(
    val tick: Int,
    val down: Boolean,
)

/**
 * The names the CLI accepts and session files record: a level code such as
 * "1-3", "endless", or "rush" for each mode, and a name such as "NIGHT_RAVEN"
 * for each boss.
 */
internal object FlightNames {
    const val ENDLESS = "endless"
    const val RUSH = "rush"

    fun of(mode: GameMode): String =
        when (mode) {
            is GameMode.Level -> mode.level.code
            is GameMode.Endless -> ENDLESS
            GameMode.BossRush -> RUSH
        }

    fun of(kind: BossKind): String =
        when (kind) {
            is CalmBoss -> kind.name
            is EnrageableBoss -> kind.name
        }

    /** The boss with this name, or null if there is none. */
    fun boss(name: String): BossKind? = BossKind.entries.firstOrNull { of(it) == name }

    /** The mode with this name, or null if there is none. Endless starts plain. */
    fun mode(name: String): GameMode? =
        when (name) {
            ENDLESS -> GameMode.Endless()
            RUSH -> GameMode.BossRush
            else -> Campaign.level(name)?.let(GameMode::Level)
        }
}

/**
 * The flight an agent plays, with its seed. Every command first lets
 * [turnTicks] steps pass, so the world keeps moving while the agent decides.
 * Free mode sets it to zero.
 */
data class RunSetup(
    val mode: GameMode,
    val seed: Int = DEFAULT_SEED,
    val turnTicks: Int = DEFAULT_TURN_TICKS,
) {
    /** Reads the flight from its code, as in `new 1-3`, `new endless`, or `new rush`. */
    constructor(
        flight: String,
        seed: Int = DEFAULT_SEED,
        turnTicks: Int = DEFAULT_TURN_TICKS,
    ) : this(
        FlightNames.mode(flight)
            ?: throw IllegalArgumentException("Unknown flight \"$flight\". Use a level code from 1-1 to 3-5, \"endless\", or \"rush\"."),
        seed,
        turnTicks,
    )

    companion object {
        /** The browser's seed, so a level plays out the same way in both. */
        const val DEFAULT_SEED = 19

        /** 150 ms: about the time a person needs to react to what they see. */
        const val DEFAULT_TURN_TICKS = 9
    }

    init {
        require(turnTicks >= 0) { "The turn cost can't be negative." }
    }

    /** The flight's code, as written in session files. */
    val flight: String get() = FlightNames.of(mode)

    /** The Endless mode, only when it starts differently from a plain Endless flight. */
    val customStart: GameMode.Endless? get() = (mode as? GameMode.Endless)?.takeUnless { it == GameMode.Endless() }

    val free: Boolean get() = turnTicks == 0
}

sealed interface Command {
    data object Flap : Command

    /** Press, hold for [ticks] steps, and release: a glide that fires on release. */
    data class Glide(
        val ticks: Int,
    ) : Command

    data class Wait(
        val ticks: Int,
    ) : Command

    data object Press : Command

    data object Release : Command
}

/**
 * Where the latest move began: the tick, and how many inputs came before it.
 * The tick alone is not enough, because in free mode the previous move's last
 * input and this move's first can share a tick.
 */
data class MoveStart(
    val tick: Int,
    val inputs: Int,
)

/**
 * Drives a [GameCore] one command at a time at the browser's fixed 60 Hz step.
 * The recorded [inputs] and [tick] fully describe a run, because the
 * simulation is deterministic: [replay] rebuilds the same state from them.
 */
class AgentRun(
    val setup: RunSetup,
) {
    companion object {
        const val TICKS_PER_SECOND = 60
        const val STEP = 1f / TICKS_PER_SECOND

        fun ticksFor(milliseconds: Double): Int = (milliseconds * TICKS_PER_SECOND / 1000.0).roundToInt()

        fun replay(
            setup: RunSetup,
            inputs: List<Input>,
            tick: Int,
            commandCount: Int? = null,
            lastMove: MoveStart? = null,
        ): AgentRun =
            AgentRun(setup).apply {
                // With no move recorded, there are no events to show: the whole log comes first.
                val moveStart = lastMove ?: MoveStart(tick, inputs.size)
                require(moveStart.inputs in 0..inputs.size && moveStart.tick in 0..tick) { "The session's last move is corrupt." }
                inputs.forEachIndexed { index, input ->
                    if (index == moveStart.inputs) reachMoveStart(moveStart.tick)
                    require(input.tick >= this.tick && input.down != holding && !finished) { "The session's input log is corrupt." }
                    advance(input.tick - this.tick)
                    apply(input.down)
                }
                if (moveStart.inputs == inputs.size) reachMoveStart(moveStart.tick)
                require(tick >= this.tick) { "The session's input log is corrupt." }
                advance(tick - this.tick)
                // The simulation is deterministic, so these are the events the move produced when it was played.
                this.lastMove = lastMove
                lastMoveEvents = core.takeEvents()
                this.commandCount = commandCount
            }
    }

    // Starting flaps once; that is part of the start, not a move.
    val core: GameCore = GameCore(setup.mode, Random(setup.seed)).apply { start() }.also { it.takeEvents() }

    var tick = 0
        private set

    // Legacy sessions recorded inputs but no commands. Waits are absent from the log.
    var commandCount: Int? = 0
        private set
    private val recorded = mutableListOf<Input>()
    val inputs: List<Input> get() = recorded
    private var heldSince: Int? = null
    val holding: Boolean get() = heldSince != null
    val finished: Boolean get() = core.phase == GamePhase.OVER || core.phase == GamePhase.WON

    /** Where the latest move began, or null before the first move. */
    var lastMove: MoveStart? = null
        private set

    /** What happened during the latest move, including its turn cost, oldest first. */
    var lastMoveEvents: List<GameEvent> = emptyList()
        private set

    /** Runs [command] after the turn cost, and keeps what happened as [lastMoveEvents]. */
    fun perform(command: Command) {
        check(!finished) { "This flight is over. Use `retry` or `new` to fly again." }
        when (command) {
            Command.Flap, is Command.Glide, Command.Press -> check(!holding) { "The moth is still held. Use `release` first." }
            Command.Release -> check(holding) { "Nothing is held. Use `press` first." }
            is Command.Wait -> Unit
        }
        commandCount = commandCount?.plus(1)
        lastMove = MoveStart(tick, recorded.size)
        play(command)
        lastMoveEvents = core.takeEvents()
    }

    private fun play(command: Command) {
        advance(setup.turnTicks)
        if (finished) return
        when (command) {
            Command.Flap -> {
                apply(true)
                apply(false)
            }
            is Command.Glide -> {
                apply(true)
                advance(command.ticks)
                if (!finished) apply(false)
            }
            is Command.Wait -> advance(command.ticks)
            Command.Press -> apply(true)
            Command.Release -> apply(false)
        }
    }

    /** Catches up to where the recorded last move began, dropping the events before it. */
    private fun reachMoveStart(moveTick: Int) {
        require(moveTick >= tick) { "The session's last move is corrupt." }
        advance(moveTick - tick)
        core.takeEvents()
    }

    /** Steps the simulation up to [count] times, stopping when the flight ends. */
    private fun advance(count: Int) {
        repeat(count) {
            if (finished) return
            core.update(STEP)
            tick++
        }
    }

    private fun apply(down: Boolean) {
        val since = heldSince
        if (down) {
            core.beginPress()
            heldSince = tick
        } else if (since != null) {
            core.endPress((tick - since) * STEP)
            heldSince = null
        }
        recorded += Input(tick, down)
    }
}
