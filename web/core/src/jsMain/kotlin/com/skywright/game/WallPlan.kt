package com.skywright.game

internal data class WallAnchor(
    val x: Float,
    val center: Float,
)

/** Inputs and odds for the next procedural wall. The core supplies the sampled choices. */
internal data class WallPlan(
    val previous: WallAnchor,
    val difficulty: Float,
    val gustChance: Float,
    val driftChance: Float,
) {
    fun place(
        spacingChoice: Int,
        centerOffset: Int,
        gustDirection: Int?,
        driftPhaseRoll: Float?,
    ): WallPlacement {
        val minimumSpacing =
            if (gustDirection == null) {
                390f
            } else {
                GameCore.WALL_WIDTH + GUST_LEAD + GameCore.GUST_WIDTH + GameCore.GUST_RECOVERY_DISTANCE + 4f
            }
        val spacing = minimumSpacing + spacingChoice * 18f
        val amplitude = if (driftPhaseRoll == null) 0f else 28f + 30f * difficulty
        val center = (previous.center + centerOffset).coerceIn(GameCore.TOP + 120f + amplitude, GameCore.BOTTOM - 120f - amplitude)
        return WallPlacement(
            previous.x + spacing,
            center,
            weakHalfHeight = 80f - 44f * difficulty,
            openingHeight = 164f - 32f * difficulty,
            movement = if (driftPhaseRoll == null) WallMovement.Stationary else WallMovement.DriftUntilCut(amplitude),
            driftPhase = (driftPhaseRoll ?: 0f) * 6.283185f,
            gust = gustDirection?.let { GustPlacement(previous.x + GameCore.WALL_WIDTH + GUST_LEAD, it) },
        )
    }

    private companion object {
        const val GUST_LEAD = 82f
    }
}
