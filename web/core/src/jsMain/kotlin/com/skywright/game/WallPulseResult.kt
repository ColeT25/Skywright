package com.skywright.game

import kotlin.math.abs

internal sealed interface WallPulseResult {
    data object InFlight : WallPulseResult

    data class Cut(
        val center: Float,
    ) : WallPulseResult

    data object Miss : WallPulseResult

    /** Consumes the shot without opening the wall or reporting a miss. */
    data object Spent : WallPulseResult
}

/** Resolves a shot against the wall's position and weak band for this tick. */
internal fun resolveWallPulse(
    pulseX: Float,
    pulseY: Float,
    wallX: Float,
    wallIsOpen: Boolean,
    weakCenter: Float,
    weakHalfHeight: Float,
): WallPulseResult {
    val reachedWall = pulseX >= wallX
    val canCut = wallX > GameCore.BIRD_X + GameCore.BIRD_RADIUS && !wallIsOpen
    return when {
        !reachedWall -> WallPulseResult.InFlight
        !canCut -> WallPulseResult.Spent
        abs(pulseY - weakCenter) <= weakHalfHeight -> WallPulseResult.Cut(weakCenter)
        else -> WallPulseResult.Miss
    }
}
