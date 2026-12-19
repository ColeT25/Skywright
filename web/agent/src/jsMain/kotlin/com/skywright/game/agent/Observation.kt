package com.skywright.game.agent

import com.skywright.game.BossFight
import com.skywright.game.BossKind
import com.skywright.game.BossMove
import com.skywright.game.BossState
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.OpeningBoss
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
    val core = run.core
    val setup = run.setup
    val mode = setup.mode
    val fields = linkedMapOf<String, Any?>()
    fields["flight"] =
        when (mode) {
            is GameMode.Level -> "${mode.level.code} ${mode.level.title}"
            GameMode.BossRush -> "Boss rush"
            is GameMode.Endless -> "Endless (seed ${setup.seed})"
        }
    fields["mode"] = if (setup.free) "free" else "timed, ${setup.turnTicks * 1000 / AgentRun.TICKS_PER_SECOND} ms per command"
    fields["phase"] = outcome(core.world.phase)
    fields["timeMs"] = flightTimeMs(run)
    fields["events"] = run.lastMoveEvents.map { it.name.lowercase() }
    fields["score"] =
        when (mode) {
            GameMode.BossRush -> "${core.world.bossesDefeated}/${BossKind.entries.size} bosses"
            is GameMode.Level -> "${core.world.score}/${mode.level.wallCount} walls"
            is GameMode.Endless -> "${core.world.score}"
        }
    if (mode is GameMode.Endless) fields["sunrise"] = percent(core.progress())
    fields["moth"] =
        linkedMapOf(
            "x" to GameCore.BIRD_X,
            "y" to core.world.moth.y,
            "vy" to core.world.moth.vy,
            "radius" to GameCore.BIRD_RADIUS,
            "held" to run.holding,
            "gliding" to core.world.moth.gliding,
        )
    fields["gust"] =
        when {
            core.world.pulses.isNotEmpty() ->
                core.world.pulses.first().let {
                    linkedMapOf(
                        "status" to "in flight",
                        "x" to it.x,
                        "y" to it.y,
                    )
                }
            core.world.moth.shotCooldown > 0f ->
                linkedMapOf("status" to "recharging", "charged" to percent(1f - core.world.moth.shotCooldown / GameCore.SHOT_COOLDOWN))
            else -> linkedMapOf("status" to "ready")
        }
    // The aiming line only appears while gliding.
    if (core.world.moth.gliding && core.world.phase == GamePhase.PLAYING) {
        fields["aim"] =
            linkedMapOf(
                "target" to (
                    if (core.world.targetWall() != null) {
                        "wall"
                    } else if (core.world.bossTarget() != null) {
                        "boss"
                    } else {
                        "none"
                    }
                ),
                "aligned" to (core.world.canFire() && core.world.aimAligned()),
            )
    }
    fields["sky"] = linkedMapOf("top" to GameCore.TOP, "bottom" to GameCore.BOTTOM, "width" to GameCore.WIDTH, "scroll" to core.wallSpeed())
    fields["walls"] =
        core.world.walls.filter { it.x < GameCore.WIDTH && it.x + GameCore.WALL_WIDTH > 0f }.map { wall ->
            val entry = linkedMapOf<String, Any?>("x" to wall.x, "width" to GameCore.WALL_WIDTH)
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
            entry
        }
    fields["drafts"] =
        core.world.gusts.filter { it.x < GameCore.WIDTH && it.x + it.width > 0f }.map {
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
    fields["boss"] = core.world.boss?.let { describeBoss(it, compact) }
    if (compact) {
        for (key in listOf("events", "walls", "drafts")) {
            if ((fields[key] as List<*>).isEmpty()) fields.remove(key)
        }
        if (fields["boss"] == null) fields.remove("boss")
    }
    return toJson(fields, compact)
}

internal fun summarize(
    run: AgentRun,
    compact: Boolean,
): String {
    val setup = run.setup
    val fields =
        linkedMapOf<String, Any?>(
            "flight" to setup.flight,
            "outcome" to outcome(run.core.world.phase),
            "timeMs" to flightTimeMs(run),
            "commands" to run.commandCount,
            "seed" to setup.seed,
            "turnTicks" to setup.turnTicks,
            "turnMs" to (setup.turnTicks * 1000.0 / AgentRun.TICKS_PER_SECOND),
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

private fun flightTimeMs(run: AgentRun): Int = (run.tick.toLong() * 1000 / AgentRun.TICKS_PER_SECOND).toInt()

private fun describeBoss(
    boss: BossFight,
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
                    else -> boss.state.name.lowercase()
                },
        )
    if (boss.x - boss.radius < GameCore.WIDTH) {
        entry["x"] = boss.x
        entry["y"] = boss.y
        entry["radius"] = boss.radius
    }
    if (boss.state == BossState.TELEGRAPH) {
        entry["diveLane"] = linkedMapOf("top" to boss.targetY - boss.radius, "bottom" to boss.targetY + boss.radius)
    }
    when (boss.charging) {
        BossMove.BLAST -> entry["charging"] = linkedMapOf("attack" to "blast", "progress" to percent(boss.chargeProgress))
        BossMove.VOLLEY ->
            entry["charging"] =
                linkedMapOf(
                    "attack" to "volley",
                    "progress" to percent(boss.chargeProgress),
                    "opening" to boss.volleyGap,
                    "lanes" to boss.volleyHeights(),
                )
        else -> Unit
    }
    // Shots advance on the boss clock except during its roar and after defeat.
    // Report velocity per game second so it matches timeMs and position deltas.
    val shotTimeScale = if (boss.state == BossState.ENRAGE || boss.defeated) 1f else boss.tempo
    val shots =
        boss.shots.filter { it.x - it.radius < GameCore.WIDTH }.map { shot ->
            linkedMapOf<String, Any?>(
                "x" to shot.x,
                "y" to shot.y,
                "vx" to (shot.vx * shotTimeScale),
                "vy" to (shot.vy * shotTimeScale),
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
