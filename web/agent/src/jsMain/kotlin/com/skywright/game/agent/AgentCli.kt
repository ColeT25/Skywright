package com.skywright.game.agent

import com.skywright.game.BossKind
import com.skywright.game.EnrageableBoss
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.OpeningBoss

/** Reads and writes session files; the Node entry point backs it with the file system. */
interface SessionStore {
    fun load(path: String): String?

    fun save(
        path: String,
        text: String,
    )
}

class CliResult(
    val output: String,
    val exitCode: Int,
)

const val DEFAULT_SESSION = "skywright-session.json"
private const val SESSION_FORMAT = 1
private const val MAX_TURN_MS = 2000.0
private const val MAX_GLIDE_MS = 10_000.0
private const val MAX_WAIT_MS = 60_000.0

/** Runs one CLI command, loading the session before and saving it after. */
fun runCommand(
    args: List<String>,
    store: SessionStore,
): CliResult =
    try {
        CliResult(dispatch(ParsedArgs(args), store), 0)
    } catch (error: IllegalArgumentException) {
        CliResult("error: ${error.message}", 1)
    } catch (error: IllegalStateException) {
        CliResult("error: ${error.message}", 1)
    }

private fun dispatch(
    args: ParsedArgs,
    store: SessionStore,
): String {
    val name = args.positional.firstOrNull() ?: return help()
    val path = args.options["session"] ?: DEFAULT_SESSION
    if (name == "help") return help()
    val compact = "compact" in args.flags
    if (name == "new") {
        val setup = newSetup(args)
        return save(AgentRun(setup), store, path, compact)
    }
    require(!args.hasStartOptions) { "--sunrise, --boss, and --enraged are only available with `new endless`." }
    val saved = store.load(path) ?: throw IllegalStateException("No session at $path. Start one with `new 1-1`.")
    val run = decodeSession(saved)
    val command =
        when (name) {
            "state" -> {
                args.expectArguments(0)
                return observe(run, compact)
            }
            "summary" -> {
                args.expectArguments(0)
                return summarize(run, compact)
            }
            "retry" -> {
                args.expectArguments(0)
                return save(AgentRun(run.setup), store, path, compact)
            }
            "flap" -> Command.Flap.also { args.expectArguments(0) }
            "press" -> Command.Press.also { args.expectArguments(0) }
            "release" -> Command.Release.also { args.expectArguments(0) }
            "glide" -> Command.Glide(GameCore.ticksForMilliseconds(args.duration(MAX_GLIDE_MS)))
            "wait" -> Command.Wait(GameCore.ticksForMilliseconds(args.duration(MAX_WAIT_MS)))
            else -> throw IllegalArgumentException("Unknown command \"$name\". Run `help` to see the commands.")
        }
    run.perform(command)
    return save(run, store, path, compact)
}

private fun newSetup(args: ParsedArgs): RunSetup {
    args.expectArguments(1, "Name a flight, as in `new 1-1`, `new endless`, or `new rush`.")
    val turnMs = args.options["turn-ms"]?.let { parseMilliseconds(it, MAX_TURN_MS) }
    require(!(args.flags.contains("free") && turnMs != null)) { "Use either --free or --turn-ms, not both." }
    val seed = args.options["seed"]?.let { it.toIntOrNull() ?: throw IllegalArgumentException("The seed must be a whole number.") }
    val flight = args.positional[1].lowercase()
    require(!args.hasStartOptions || flight == FlightNames.ENDLESS) { "Start options are only available with `new endless`." }
    val turnTicks =
        when {
            args.flags.contains("free") -> 0
            turnMs != null -> GameCore.ticksForMilliseconds(turnMs)
            else -> RunSetup.DEFAULT_TURN_TICKS
        }
    return if (args.hasStartOptions) {
        RunSetup(parseEndlessStart(args), seed ?: RunSetup.DEFAULT_SEED, turnTicks)
    } else {
        RunSetup(flight, seed ?: RunSetup.DEFAULT_SEED, turnTicks)
    }
}

private fun parseEndlessStart(args: ParsedArgs): GameMode.Endless {
    val sunrise =
        args.options["sunrise"]?.let {
            it.toIntOrNull() ?: throw IllegalArgumentException("Sunrise must be a whole percentage from 0 to 100.")
        }
    val bossId = args.options["boss"]?.lowercase()
    val chooseBoss = "Choose --boss ${oneOf(BossKind.entries.map { it.id })}."
    val enragedNeedsBoss = "--enraged requires ${EnrageableBoss.entries.joinToString(" or ") { "--boss ${it.id}" }}."
    // Parse straight into the type the opener needs, so an impossible start never gets past the flags.
    val opener =
        when {
            bossId == null -> {
                require("enraged" !in args.flags) { enragedNeedsBoss }
                null
            }
            "enraged" in args.flags ->
                OpeningBoss.Enraged(
                    EnrageableBoss.withId(bossId)
                        ?: throw IllegalArgumentException(if (BossKind.withId(bossId) == null) chooseBoss else enragedNeedsBoss),
                )
            else -> OpeningBoss.Calm(BossKind.withId(bossId) ?: throw IllegalArgumentException(chooseBoss))
        }
    return GameMode.Endless(sunrise ?: 0, opener)
}

/** "a", "a or b", or "a, b, or c". */
private fun oneOf(items: List<String>): String =
    if (items.size < 3) items.joinToString(" or ") else items.dropLast(1).joinToString(", ") + ", or " + items.last()

private fun save(
    run: AgentRun,
    store: SessionStore,
    path: String,
    compact: Boolean,
): String {
    store.save(path, encodeSession(run))
    return observe(run, compact)
}

private class ParsedArgs(
    raw: List<String>,
) {
    val positional = mutableListOf<String>()
    val options = mutableMapOf<String, String>()
    val flags = mutableSetOf<String>()
    val hasStartOptions: Boolean get() = "sunrise" in options || "boss" in options || "enraged" in flags

    init {
        val tokens = raw.iterator()
        while (tokens.hasNext()) {
            val token = tokens.next()
            if (!token.startsWith("--")) {
                positional += token
                continue
            }
            when (val name = token.removePrefix("--")) {
                "help" -> positional.add(0, "help")
                "free", "enraged", "compact" -> flags += name
                "session", "seed", "turn-ms", "sunrise", "boss" -> {
                    require(tokens.hasNext()) { "--$name needs a value." }
                    options[name] = tokens.next()
                }
                else -> throw IllegalArgumentException("Unknown option --$name. Run `help` to see the options.")
            }
        }
    }

    fun expectArguments(
        count: Int,
        message: String = "`${positional.first()}` takes ${if (count == 0) "no arguments" else "$count argument"}.",
    ) = require(positional.size == count + 1) { message }

    fun duration(limit: Double): Double {
        expectArguments(1, "`${positional.first()}` needs a duration, such as 400ms or 0.4s.")
        return parseMilliseconds(positional[1], limit)
    }
}

/** Accepts 400, 400ms, or 0.4s. */
private fun parseMilliseconds(
    text: String,
    limit: Double,
): Double {
    val value =
        when {
            text.endsWith("ms") -> text.removeSuffix("ms").toDoubleOrNull()
            text.endsWith("s") -> text.removeSuffix("s").toDoubleOrNull()?.times(1000)
            else -> text.toDoubleOrNull()
        }
    require(value != null && value >= 0.0 && value <= limit) {
        "\"$text\" isn't a duration from 0 to ${limit.toInt()} ms. Write it as 400, 400ms, or 0.4s."
    }
    return value
}

internal fun encodeSession(run: AgentRun): String =
    buildString {
        append("{\"skywright\":$SESSION_FORMAT")
        append(",\"flight\":${JSON.stringify(run.setup.flight)}")
        append(",\"seed\":${run.setup.seed}")
        append(",\"turnTicks\":${run.setup.turnTicks}")
        run.setup.customStart?.let { start ->
            append(",\"sunrise\":${start.sunrise}")
            start.opener?.let { append(",\"boss\":${JSON.stringify(it.kind.id)}") }
            append(",\"enraged\":${start.opener is OpeningBoss.Enraged}")
        }
        append(",\"tick\":${run.tick}")
        append(",\"commands\":${run.commandCount}")
        // Where the last move began, so the next command can rebuild what it produced.
        run.lastMove?.let { append(",\"lastMove\":[${it.tick},${it.inputs}]") }
        append(",\"inputs\":")
        append(run.inputs.joinToString(",", "[", "]") { "[${it.tick},${if (it.down) 1 else 0}]" })
        append("}\n")
    }

/** The flight a session file names, with any Endless start options it records. */
private fun sessionMode(
    data: dynamic,
    flight: String,
): GameMode.Standard {
    val mode = FlightNames.mode(flight) ?: throw IllegalArgumentException("The session file has an unknown flight.")
    if (data.sunrise == null && data.boss == null && data.enraged == null) return mode
    require(mode is GameMode.Endless) { "Start options are only available for Endless." }
    val bossId = data.boss as? String
    val unknownBoss = "The session file names an unknown boss."
    val cannotEnrage = "The session file's opening boss can't be enraged."
    val opener =
        when {
            bossId == null -> {
                require(data.enraged != true) { cannotEnrage }
                null
            }
            data.enraged == true ->
                OpeningBoss.Enraged(
                    EnrageableBoss.withId(bossId)
                        ?: throw IllegalArgumentException(if (BossKind.withId(bossId) == null) unknownBoss else cannotEnrage),
                )
            else -> OpeningBoss.Calm(BossKind.withId(bossId) ?: throw IllegalArgumentException(unknownBoss))
        }
    return GameMode.Endless(sunrise = if (data.sunrise == null) 0 else wholeNumber(data.sunrise), opener = opener)
}

internal fun decodeSession(text: String): AgentRun {
    val data: dynamic =
        try {
            JSON.parse<dynamic>(text)
        } catch (_: Throwable) {
            throw IllegalArgumentException("The session file isn't valid JSON.")
        }
    require(data != null && data.skywright == SESSION_FORMAT) { "The session file isn't a Skywright session." }
    val flight = data.flight as? String ?: throw IllegalArgumentException("The session file has no flight.")
    val inputs = data.inputs as? Array<dynamic> ?: throw IllegalArgumentException("The session file has no input log.")
    val mode = sessionMode(data, flight)
    val commandCount = if (data.commands == null) null else wholeNumber(data.commands)
    require(commandCount == null || commandCount >= 0) { "The session's command count is invalid." }
    // Older sessions saved the move's events instead; without a start, the last move shows none.
    val lastMove =
        if (data.lastMove == null) {
            null
        } else {
            val pair = data.lastMove as? Array<dynamic> ?: throw IllegalArgumentException("The session's last move is corrupt.")
            require(pair.size == 2) { "The session's last move is corrupt." }
            MoveStart(wholeNumber(pair[0]), wholeNumber(pair[1]))
        }
    return AgentRun.replay(
        RunSetup(mode, wholeNumber(data.seed), wholeNumber(data.turnTicks)),
        inputs.map { pair ->
            val entry = pair as? Array<dynamic> ?: throw IllegalArgumentException("The session's input log is corrupt.")
            require(entry.size == 2) { "The session's input log is corrupt." }
            Input(wholeNumber(entry[0]), wholeNumber(entry[1]) == 1)
        },
        wholeNumber(data.tick),
        commandCount,
        lastMove,
    )
}

private fun wholeNumber(value: dynamic): Int {
    val number = value as? Number
    require(number != null && number.toDouble() == number.toInt().toDouble()) { "The session file is corrupt." }
    return number.toInt()
}

// A function rather than a val: the generated getter of a top-level val never runs,
// and its source map spans the whole text, which coverage then counts as unrun.
private fun help(): String =
    """
    Skywright agent CLI: play Skywright one command at a time.

    THE GAME
      You fly a moth that stays at x = 96 while paper walls scroll toward it
      from the right. The sky is 360 wide; y grows downward, from the top edge
      at 58 to the bottom edge at 660. Touching an edge, a wall, a boss, or a
      boss's shot ends the flight.

      Gravity pulls the moth down. A flap sets it moving upward.
      Each closed wall has a glowing target band. Glide, then release while the
      moth is level with the band: an air burst flies to the nearest closed
      wall on screen and cuts an opening centered on the band, wherever inside
      the band you fired from. Fly through the opening to score. A burst fired
      outside the band misses.

      Every hold starts with a flap. Holding for 180 ms or more turns it into
      a glide: the moth falls more slowly and the walls speed up a little.
      Releasing a glide fires, using the moth's height at release. Only one
      burst flies at a time, and the gust takes 0.9 s to recharge. A hold
      shorter than 180 ms is just a flap.

      A burst flies straight right at 520 pixels per second and is judged
      when it arrives, not when you release. A drifting band or a moving bird
      can move into or out of its path while it flies, so aim for where the
      target will be.

      Some bands drift up and down. In World 4, some openings keep
      drifting after the cut. Their openingVy is negative when rising.
      Some openings close after the cut: they shrink evenly by closing.rate
      pixels of height per second until they are closing.min tall, so a
      later cut leaves a taller opening to fly through.
      Drafts push the moth while it is inside them.
      Boss levels end with a bird after the last wall. Hit it with
      bursts (glide and release at its height) when no closed wall is on screen
      and it isn't diving.
        dive warning  a lane flashes at your height; leave it before the dive.
        blast         a shot flies toward where you are when it fires.
        volley        a wall of shots with one opening; be at "opening".
        enraged       at low health the bird gets faster and fires twice.
        gauntlet      Storm Crow retreats once and the Nightjar twice. Clear
                      the walls while the bird is away; it returns after a
                      short recovery, enraged if it roared as it left.
        sweep         Back from its second retreat, the Nightjar tears across
                      the sky five times from the right. "sweep" is the band
                      its wake will fill; be outside it when progress is 100%.

    TIMING
      Timed mode (the default): every move first lets 150 ms of game time
      pass, then your input lands. The world keeps moving while you decide,
      like a player's reaction time. Change the cost with --turn-ms.
      Free mode (new ... --free): time stands still between commands.

    COMMANDS
      new <flight> [--free] [--turn-ms N] [--seed N]
                      Start ${FlightNames.levelRange}, endless, or rush.
      new endless --sunrise N
                      Start at N percent of the way to dawn (0–100).
      new endless --boss ${BossKind.entries.joinToString("|") { it.id }} [--enraged]
                      Start in the chosen boss fight. Only ${oneOf(EnrageableBoss.entries.map { it.id })}
                      can start enraged. Can be combined with --sunrise.
      flap            Flap once.
      glide <time>    Flap, hold for <time>, then release. 180 ms or more
                      glides and fires.
      wait <time>     Let time pass without input.
      press           Start holding (a flap, then a glide after 180 ms).
      release         Let go; fires if the hold has become a glide.
      state           Show the current state and last move's events again.
      summary         Show outcome, game time, command count, seed and turn
                      cost as JSON. State and summary cost no time.
      retry           Restart the same flight.
      help            Show this help.

      Times are written 400, 400ms, or 0.4s. Flight commands print the state
      afterward, including "events" such as flap, fire, open, miss, score,
      hit, or win. Only successful move commands count toward the summary.
      Older sessions may show null for the command count.
      Add --compact for single-line JSON that omits empty events, walls,
      drafts and boss shots, and omits boss when no bird is present.
      Add --session <file> to any command to keep several flights apart. The
      default is $DEFAULT_SESSION in the current directory.

    THE STATE
      timeMs game time since the flight began.
      moth   y, vy (pixels per second; negative is upward), held, gliding.
      gust   ready, recharging, or in flight.
      aim    only while gliding: what a release would target, and whether
             the moth is aligned with it right now.
      sky    the edges, and "scroll": how fast walls approach, in pixels per
             second.
      walls  walls on screen: "x" is the left edge; "band" is the target of a
             closed wall; "opening" is the gap in an opened one; "bandVy" is
             how fast a drifting band is moving; "closing" is how an opening
             shrinks after the cut (its rate is 0 once it stops).
      drafts on screen: where they are and which way they push.
      boss   the bird's state, position, and any warning or shots in flight.
    """.trimIndent()
