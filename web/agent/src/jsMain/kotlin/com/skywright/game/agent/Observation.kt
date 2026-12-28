package com.skywright.game.agent

import com.skywright.game.BossKind
import com.skywright.game.BossMove
import com.skywright.game.BossState
import com.skywright.game.BossView
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
import com.skywright.game.Playfield
import com.skywright.game.ShotStatus
import com.skywright.game.WallView
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Describes in numbers what a player could see on screen right now. Only
 * on-screen objects are listed, and nothing the renderer doesn't show, such as
 * time until impact, is worked out for the agent. Positions use the game's
 * 360 x 720 coordinates, with y growing downward.
 */
fun observe(
    run: AgentRun,
    compact: Boolean = false,
): String {
    val frame = run.core.frame()
    val aim = frame.aim
    val setup = run.setup
    val mode = setup.mode
    val fields = linkedMapOf<String, Any?>()
    fields["flight"] =
        when (mode) {
            is GameMode.Level -> "${mode.level.code} ${mode.level.title}"
            GameMode.BossRush -> "Boss rush"
            is GameMode.Endless -> "Endless (seed ${setup.seed})"
        }
    fields["mode"] = if (setup.free) "free" else "timed, ${GameCore.millisecondsForTicks(setup.turnTicks).toInt()} ms per command"
    fields["phase"] = outcome(frame.phase)
    fields["timeMs"] = flightTimeMs(run)
    fields["events"] = run.lastMoveEvents.map { it.name.lowercase() }
    fields["score"] =
        when (mode) {
            GameMode.BossRush -> "${frame.bossesDefeated}/${BossKind.entries.size} bosses"
            is GameMode.Level -> "${frame.score}/${mode.level.wallCount} walls"
            is GameMode.Endless -> "${frame.score}"
        }
    if (mode is GameMode.Endless) fields["sunrise"] = percent(frame.progress)
    fields["moth"] =
        linkedMapOf(
            "x" to frame.moth.x,
            "y" to frame.moth.y,
            "vy" to frame.moth.vy,
            "radius" to frame.moth.radius,
            "held" to run.holding,
            "gliding" to frame.moth.gliding,
        )
    fields["gust"] =
        when (aim.status) {
            ShotStatus.IN_FLIGHT ->
                checkNotNull(aim.pulse).let {
                    linkedMapOf(
                        "status" to "in flight",
                        "x" to it.x,
                        "y" to it.y,
                    )
                }
            ShotStatus.RECHARGING -> linkedMapOf("status" to "recharging", "charged" to percent(aim.charge))
            ShotStatus.READY -> linkedMapOf("status" to "ready")
        }
    // The aiming line only appears while gliding.
    if (frame.moth.gliding && frame.phase == GamePhase.PLAYING) {
        fields["aim"] =
            linkedMapOf(
                "target" to (
                    aim.target
                        ?.kind
                        ?.name
                        ?.lowercase() ?: "none"
                ),
                "aligned" to (aim.canFire && aim.target?.aligned == true),
            )
    }
    fields["sky"] =
        linkedMapOf("top" to Playfield.TOP, "bottom" to Playfield.BOTTOM, "width" to Playfield.WIDTH, "scroll" to frame.wallSpeed)
    fields["walls"] =
        frame.walls.filter { it.x < Playfield.WIDTH && it.x + it.width > 0f }.map(::wallFields)
    fields["drafts"] =
        frame.gusts.filter { it.x < Playfield.WIDTH && it.x + it.width > 0f }.map {
            linkedMapOf(
                "x" to it.x,
                "width" to it.width,
                "push" to (
                    if (it.direction <
                        0
                    ) {
                        "up"
                    } else {
                        "down"
                    }
                ),
                "strength" to percent(it.strength),
            )
        }
    fields["boss"] = frame.boss?.let { describeBoss(it, compact) }
    if (compact) {
        for (key in listOf("events", "walls", "drafts")) {
            if ((fields[key] as List<*>).isEmpty()) fields.remove(key)
        }
        if (fields["boss"] == null) fields.remove("boss")
    }
    return toJson(fields, compact)
}

/**
 * What a player can see of one wall. A closing wall reports its "closing" rate
 * and "min" height: before the cut, how it will close; after, the rate it is
 * closing at now, which is 0 once it has stopped.
 */
internal fun wallFields(wall: WallView): LinkedHashMap<String, Any?> {
    val entry = linkedMapOf<String, Any?>("x" to wall.x, "width" to wall.width)
    val opening = wall.opening
    if (opening == null) {
        entry["band"] =
            linkedMapOf("top" to wall.weakCenter - wall.weakHalfHeight, "bottom" to wall.weakCenter + wall.weakHalfHeight)
        if (wall.driftAmplitude != 0f) {
            entry["drift"] = wall.driftAmplitude
            entry["bandVy"] = wall.driftVelocity
        }
    } else {
        entry["opening"] = linkedMapOf("top" to opening.top, "bottom" to opening.bottom)
        wall.openingVelocity?.let { entry["openingVy"] = it }
    }
    val rate = wall.closingRate
    val floor = wall.closingFloor
    if (rate != null && floor != null) {
        entry["closing"] = linkedMapOf("rate" to if (opening == null || wall.shrinking) rate else 0f, "min" to floor)
    }
    return entry
}

internal fun summarize(
    run: AgentRun,
    compact: Boolean,
): String {
    val setup = run.setup
    val fields =
        linkedMapOf<String, Any?>(
            "flight" to setup.flight,
            "outcome" to outcome(run.core.phase),
            "timeMs" to flightTimeMs(run),
            "commands" to run.commandCount,
            "seed" to setup.seed,
            "turnTicks" to setup.turnTicks,
            "turnMs" to GameCore.millisecondsForTicks(setup.turnTicks),
        )
    setup.customStart?.let { start ->
        fields["sunrise"] = start.sunrise
        start.opener?.let {
            fields["boss"] = it.kind.title
            fields["enraged"] = it is OpeningBoss.Enraged
        }
    }
    return toJson(fields, compact)
}

private fun outcome(phase: GamePhase): String =
    when (phase) {
        GamePhase.PLAYING -> "playing"
        GamePhase.OVER -> "crashed"
        GamePhase.WON -> "won"
        else -> phase.name.lowercase()
    }

private fun flightTimeMs(run: AgentRun): Int = GameCore.millisecondsForTicks(run.tick).toLong().toInt()

internal fun describeBoss(
    boss: BossView,
    compact: Boolean,
): Map<String, Any?> {
    val entry =
        linkedMapOf<String, Any?>(
            "name" to boss.kind.title,
            "health" to "${boss.health}/${boss.kind.health}",
            "enraged" to boss.enraged,
            "state" to
                when (boss.state) {
                    BossState.TELEGRAPH -> "dive warning"
                    BossState.SWOOP -> "diving"
                    BossState.CHARGE -> "charging"
                    BossState.ENRAGE -> if (boss.inIntermission) "retreat warning" else "enrage"
                    BossState.RETREAT -> "retreating"
                    BossState.GAUNTLET -> "gauntlet"
                    BossState.RECOVER -> "recovering"
                    BossState.SWEEP_WARNING -> "sweep warning"
                    BossState.SWEEP -> "sweeping"
                    else -> boss.state.name.lowercase()
                },
        )
    if (boss.x - boss.radius < Playfield.WIDTH) {
        entry["x"] = boss.x
        entry["y"] = boss.y
        entry["radius"] = boss.radius
    }
    if (boss.state == BossState.TELEGRAPH) {
        entry["diveLane"] = linkedMapOf("top" to boss.targetY - boss.radius, "bottom" to boss.targetY + boss.radius)
    }
    boss.sweep?.let { band ->
        entry["sweep"] = linkedMapOf("top" to band.top, "bottom" to band.bottom, "progress" to percent(boss.sweepWarning))
    }
    when (boss.charging) {
        BossMove.BLAST -> entry["charging"] = linkedMapOf("attack" to "blast", "progress" to percent(boss.chargeProgress))
        BossMove.VOLLEY ->
            entry["charging"] =
                linkedMapOf(
                    "attack" to "volley",
                    "progress" to percent(boss.chargeProgress),
                    "opening" to boss.volleyGap,
                    "lanes" to boss.volleyHeights,
                )
        else -> Unit
    }
    val shots =
        boss.shots.filter { it.x - it.radius < Playfield.WIDTH }.map { shot ->
            linkedMapOf<String, Any?>(
                "x" to shot.x,
                "y" to shot.y,
                "vx" to shot.vx,
                "vy" to shot.vy,
                "radius" to shot.radius,
            ).apply {
                shot.laneY?.let { put("lane", it) }
            }
        }
    if (!compact || shots.isNotEmpty()) entry["shots"] = shots
    return entry
}

private fun percent(fraction: Float): String = "${(fraction * 100).roundToInt()}%"

/** One top-level field per line keeps the output easy to skim in a terminal. */
internal fun toJson(
    fields: Map<String, Any?>,
    compact: Boolean,
): String =
    if (compact) {
        jsonValue(fields)
    } else {
        fields.entries.joinToString(",\n", "{\n", "\n}") { (key, value) -> "${jsonValue(key)}: ${jsonValue(value)}" }
    }

internal fun jsonValue(value: Any?): String =
    when (value) {
        null -> "null"
        is Boolean -> value.toString()
        // Tenths of a pixel are finer than anything the game can tell apart.
        is Number -> (floor(value.toDouble() * 10 + 0.5) / 10.0).toString()
        is String -> JSON.stringify(value)
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (key, item) -> "${jsonValue(key.toString())}:${jsonValue(item)}" }
        is Iterable<*> -> value.joinToString(",", "[", "]") { jsonValue(it) }
        else -> JSON.stringify(value.toString())
    }
