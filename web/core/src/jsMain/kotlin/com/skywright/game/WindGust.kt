package com.skywright.game

import kotlin.math.max
import kotlin.math.min

private const val GUST_EDGE_WIDTH = 20f

/** A draft lane that pushes the moth up or down while it flies through. */
internal class WindGust(
    x: Float,
    val width: Float,
    val direction: Int,
) {
    companion object {
        const val DEFAULT_WIDTH = 112f
        const val FULL_PUSH_SPEED = 205f
        const val DISPERSE_SECONDS = 0.5f
    }

    var x = x
        private set

    /** Falls from 1 to 0 as an enraged boss's roar blows the draft away. */
    var strength = 1f
        private set
    var dispersing = false
        private set

    init {
        require(width > 0f && direction in -1..1 && direction != 0)
    }

    /** Starts the draft fading away. */
    fun disperse() {
        dispersing = true
    }

    /** Scrolls the draft, which fades once an enraged bird's roar has started blowing it away. */
    fun advance(
        scroll: Float,
        dt: Float,
    ) {
        x -= scroll
        if (dispersing) strength = max(0f, strength - dt / DISPERSE_SECONDS)
    }

    /** Signed fraction of the full wind speed at this horizontal position. */
    fun pushAt(worldX: Float): Float {
        val distanceFromEdge = min(worldX - x, x + width - worldX)
        val edgeWidth = min(GUST_EDGE_WIDTH, width / 2f)
        val edge = (distanceFromEdge / edgeWidth).coerceIn(0f, 1f)
        // Smoothstep keeps the push and its slope continuous at the edges and at full strength.
        return direction * strength * edge * edge * (3f - 2f * edge)
    }

    override fun toString(): String = "WindGust(x=$x, width=$width, direction=$direction, strength=$strength, dispersing=$dispersing)"
}

/** Opposing drafts cancel before the combined push is limited to full wind strength. */
internal fun windPushAt(
    gusts: List<WindGust>,
    x: Float,
): Float = gusts.fold(0f) { push, gust -> push + gust.pushAt(x) }.coerceIn(-1f, 1f)
