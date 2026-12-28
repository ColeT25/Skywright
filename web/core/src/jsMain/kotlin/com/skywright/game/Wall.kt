package com.skywright.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

public data class WallOpening(
    val top: Float,
    val bottom: Float,
)

/** Checks the moth circle against the solid part of a wall at its current position. */
internal fun hitsWall(
    mothY: Float,
    wallX: Float,
    opening: WallOpening?,
): Boolean {
    val right = wallX + Wall.WIDTH
    return if (opening == null) {
        circleRect(Moth.X, mothY, Moth.RADIUS, wallX, Playfield.TOP, right, Playfield.BOTTOM)
    } else {
        circleRect(Moth.X, mothY, Moth.RADIUS, wallX, Playfield.TOP, right, opening.top) ||
            circleRect(Moth.X, mothY, Moth.RADIUS, wallX, opening.bottom, right, Playfield.BOTTOM)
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
    /** Makes the doorway shrink from [openingHeight] once cut. */
    val closing: WallClosing? = null,
) : PulseTarget {
    companion object {
        const val WIDTH = 52f

        /** The smallest doorway an authored wall may have: the moth is 24 across. */
        const val MIN_OPENING_HEIGHT = 120f
        const val DRIFT_RATE = 1.7f
    }

    init {
        require(closing == null || closing.floor < openingHeight) {
            "A doorway $openingHeight tall can't close to ${closing?.floor}."
        }
    }

    var x = x
        private set
    private var cutCenter = gapCenter

    /** The current center of the doorway, if cut. */
    val gapCenter: Float? get() = cutCenter?.let { if (movement is WallMovement.DriftThroughCut) weakCenter else it }

    val opening: WallOpening?
        get() =
            gapCenter?.let { center ->
                val half = doorwayHeight / 2f
                WallOpening(center - half, center + half)
            }

    /** How tall the doorway is now: [openingHeight] when cut, shrinking from then on if the wall closes. */
    val doorwayHeight: Float
        get() = closing?.let { max(it.floor, openingHeight - it.rate * openAge) } ?: openingHeight

    /** True while a cut doorway is still closing toward its floor. */
    val shrinking: Boolean get() = closing != null && cutCenter != null && doorwayHeight > closing.floor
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

    val driftVelocity: Float get() = driftAmplitude * DRIFT_RATE * cos(driftPhase)

    fun advance(
        scroll: Float,
        dt: Float,
    ) {
        x -= scroll
        if (cutCenter != null) openAge += dt
        if (cutCenter == null || movement is WallMovement.DriftThroughCut) driftPhase += DRIFT_RATE * dt
        missAge = max(0f, missAge - dt)
    }

    /** Scores this wall if the moth has just cleared its back edge. Returns whether it did. */
    fun scoreIfCleared(): Boolean {
        val cleared = x + WIDTH < Moth.X - Moth.RADIUS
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
            baseCenter + driftAmplitude * sin(driftPhase + DRIFT_RATE * seconds)
        }

    override fun toString(): String =
        "Wall(x=$x, gapCenter=$gapCenter, scored=$scored, openAge=$openAge, " +
            "baseCenter=$baseCenter, weakHalfHeight=$weakHalfHeight, openingHeight=$openingHeight, missAge=$missAge, " +
            "driftAmplitude=$driftAmplitude, driftPhase=$driftPhase, closing=$closing)"
}
