package com.skywright.game

import kotlin.math.abs

/** Something the moth's air burst can be aimed at and can land on. */
internal interface PulseTarget {
    /** What the aim guide shows a moth at [mothY]: where a burst arrives, and whether it would land from there. */
    fun aimFrom(mothY: Float): AimTarget

    /**
     * Resolves a burst now at ([pulseX], [pulseY]), changing the target if it lands
     * or misses. The target reports what happened; the core acts on it.
     */
    fun receivePulse(
        pulseX: Float,
        pulseY: Float,
    ): PulseResult
}

/** What a burst did when a [PulseTarget] received it, with any effect centered on ([x], [y]). */
internal sealed interface PulseResult {
    /** The burst hasn't arrived, and nothing has changed. */
    data object InFlight : PulseResult

    /** The burst arrived too late to do anything, and is used up. */
    data object Spent : PulseResult

    data class Hit(
        val x: Float,
        val y: Float,
        val event: GameEvent,
    ) : PulseResult

    data class Miss(
        val x: Float,
        val y: Float,
    ) : PulseResult
}

/** What a burst at ([pulseX], [pulseY]) does to a wall, from the wall's position and weak band this tick. */
internal fun resolveWallPulse(
    pulseX: Float,
    pulseY: Float,
    wallX: Float,
    wallIsOpen: Boolean,
    weakCenter: Float,
    weakHalfHeight: Float,
): PulseResult {
    val reachedWall = pulseX >= wallX
    val canCut = wallX > Moth.X + Moth.RADIUS && !wallIsOpen
    return when {
        !reachedWall -> PulseResult.InFlight
        !canCut -> PulseResult.Spent
        abs(pulseY - weakCenter) <= weakHalfHeight -> PulseResult.Hit(wallX, weakCenter, GameEvent.OPEN)
        else -> PulseResult.Miss(wallX, pulseY.coerceIn(Playfield.TOP, Playfield.BOTTOM))
    }
}

/** The moth's air burst, flying toward its [target]. */
internal class Pulse(
    val target: PulseTarget,
    x: Float,
    val y: Float,
) {
    companion object {
        const val SPEED = 520f
    }

    var x = x
        private set

    fun advance(dt: Float) {
        x += SPEED * dt
    }

    override fun toString(): String = "Pulse(target=$target, x=$x, y=$y)"
}
