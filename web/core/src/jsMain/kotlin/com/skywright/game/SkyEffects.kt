package com.skywright.game

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** A cosmetic spark from a burst. */
internal data class Spark(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val life: Float,
    val warm: Boolean = false,
) {
    fun advanced(dt: Float): Spark = copy(x = x + vx * dt, y = y + vy * dt, vy = vy + SkyEffects.SPARK_GRAVITY * dt, life = life - dt)
}

/**
 * What a flight shows but never plays: burst sparks and the fading line of the
 * last shot. Nothing in the simulation reads this, and it keeps its own random
 * source, so tuning an effect can't change how a flight plays out.
 */
internal class SkyEffects {
    private val random = Random(RANDOM_SEED)

    var sparks: List<Spark> = emptyList()
        private set

    /** The line of the last shot, until it has faded. */
    var guide: ShotGuide? = null
        private set

    fun showGuide(y: Float) {
        guide = ShotGuide(y, GUIDE_SECONDS)
    }

    /** Throws a ring of sparks out from ([x], [y]). [warm] sparks mark a miss. */
    fun burst(
        x: Float,
        y: Float,
        warm: Boolean = false,
    ) {
        sparks +=
            List(BURST_SPARKS) { index ->
                val angle = index * FULL_TURN / BURST_SPARKS
                val force = 55f + random.nextFloat() * 105f
                Spark(x, y, cos(angle) * force, sin(angle) * force, 0.4f + random.nextFloat() * 0.45f, warm)
            }
    }

    fun advance(dt: Float) {
        guide = guide?.let { it.copy(life = it.life - dt) }?.takeIf { it.life > 0f }
        sparks = sparks.map { it.advanced(dt) }.filter { it.life > 0f }
    }

    companion object {
        const val BURST_SPARKS = 14
        const val GUIDE_SECONDS = 0.8f
        const val SPARK_GRAVITY = 130f
        private const val FULL_TURN = 6.283185f
        private const val RANDOM_SEED = 7
    }
}
