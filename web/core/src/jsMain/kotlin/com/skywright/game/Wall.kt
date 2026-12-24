package com.skywright.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

data class WallOpening(
    val top: Float,
    val bottom: Float,
)

/** Checks the moth circle against the solid part of a wall at its current position. */
internal fun hitsWall(
    mothY: Float,
    wallX: Float,
    opening: WallOpening?,
): Boolean {
    val right = wallX + GameCore.WALL_WIDTH
    return if (opening == null) {
        circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, GameCore.TOP, right, GameCore.BOTTOM)
    } else {
        circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, GameCore.TOP, right, opening.top) ||
            circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, opening.bottom, right, GameCore.BOTTOM)
    }
}

private fun circleRect(
    cx: Float,
    cy: Float,
    radius: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): Boolean {
    val dx = cx - cx.coerceIn(left, right)
    val dy = cy - cy.coerceIn(top, bottom)
    return dx * dx + dy * dy < radius * radius
}

private const val MISS_FLASH_SECONDS = 0.42f

/** A paper wall, which scrolls, drifts and can be cut open or scored. */
internal class Wall(
    x: Float,
    gapCenter: Float? = null,
    val baseCenter: Float = 350f,
    val weakHalfHeight: Float = 80f,
    val openingHeight: Float = 164f,
    private val movement: WallMovement = WallMovement.Stationary,
    driftPhase: Float = 0f,
) : PulseTarget {
    var x = x
        private set
    private var cutCenter = gapCenter

    /** The current center of the doorway, if cut. */
    val gapCenter: Float? get() = cutCenter?.let { if (movement is WallMovement.DriftThroughCut) weakCenter else it }

    val opening: WallOpening?
        get() =
            gapCenter?.let { center ->
                val half = openingHeight / 2f
                WallOpening(center - half, center + half)
            }
    var scored = false
        private set
    var openAge = 0f
        private set
    var missAge = 0f
        private set
    var driftPhase = driftPhase
        private set

    val driftAmplitude: Float =
        when (movement) {
            WallMovement.Stationary -> 0f
            is WallMovement.DriftUntilCut -> movement.amplitude
            is WallMovement.DriftThroughCut -> movement.amplitude
        }

    /** Downward speed of an opening that continues to drift after the cut. */
    val openingVelocity: Float?
        get() = if (cutCenter != null && movement is WallMovement.DriftThroughCut) driftVelocity else null

    val driftVelocity: Float get() = driftAmplitude * GameCore.DRIFT_RATE * cos(driftPhase)

    fun advance(
        scroll: Float,
        dt: Float,
    ) {
        x -= scroll
        if (cutCenter != null) openAge += dt
        if (cutCenter == null || movement is WallMovement.DriftThroughCut) driftPhase += GameCore.DRIFT_RATE * dt
        missAge = max(0f, missAge - dt)
    }

    /** Scores this wall if the moth has just cleared its back edge. Returns whether it did. */
    fun scoreIfCleared(): Boolean {
        val cleared = x + GameCore.WALL_WIDTH < GameCore.BIRD_X - GameCore.BIRD_RADIUS
        if (scored || !cleared) return false
        scored = true
        return true
    }

    fun cut(center: Float) {
        cutCenter = center
        openAge = 0f
    }

    override fun aimFrom(mothY: Float): AimTarget = AimTarget(AimTargetKind.WALL, x, abs(mothY - weakCenter) <= weakHalfHeight)

    override fun receivePulse(
        pulseX: Float,
        pulseY: Float,
    ): PulseResult {
        val result = resolveWallPulse(pulseX, pulseY, x, gapCenter != null, weakCenter, weakHalfHeight)
        when (result) {
            is PulseResult.Hit -> cut(result.y)
            is PulseResult.Miss -> missAge = MISS_FLASH_SECONDS
            PulseResult.InFlight, PulseResult.Spent -> Unit
        }
        return result
    }

    /** The center of the target band, which sways when the wall drifts. */
    val weakCenter: Float get() = weakCenterIn(0f)

    fun weakCenterIn(seconds: Float): Float =
        if (driftAmplitude == 0f) {
            baseCenter
        } else {
            baseCenter + driftAmplitude * sin(driftPhase + GameCore.DRIFT_RATE * seconds)
        }

    override fun toString(): String =
        "Wall(x=$x, gapCenter=$gapCenter, scored=$scored, openAge=$openAge, " +
            "baseCenter=$baseCenter, weakHalfHeight=$weakHalfHeight, openingHeight=$openingHeight, missAge=$missAge, " +
            "driftAmplitude=$driftAmplitude, driftPhase=$driftPhase)"
}
