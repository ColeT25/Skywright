package com.skywright.game.web

import com.skywright.game.BossState
import com.skywright.game.BossView
import com.skywright.game.EnrageableBoss
import com.skywright.game.FlightFrame
import com.skywright.game.GameEvent
import com.skywright.game.GamePhase
import kotlin.math.max
import kotlin.random.Random

/**
 * The storm that rolls in once the Nightjar's moon is gone: rain until dawn,
 * and lightning now and then and with every sweep. It only dresses the sky;
 * the flight never reads it. A [gentle] storm glows instead of flashing.
 */
internal class Storm(
    private val gentle: Boolean = false,
    private val random: Random = Random.Default,
) {
    /** How bright the current flash is, from 1 as it strikes to 0 once it has faded. */
    var flash = 0f
        private set

    /** Where the last bolt came down, across the sky. */
    var boltX = 0f
        private set

    /** How strongly the flash lights the sky, from 0 to its peak. */
    val flashAlpha: Float get() = flash * if (gentle) GENTLE_PEAK else PEAK

    private var untilNext = FIRST_STRIKE_SECONDS
    private var sinceStrike = MIN_GAP_SECONDS

    /**
     * Lets [seconds] of real time pass with [frame] on screen and [events] just
     * played. Returns true when lightning strikes, so the client can follow it
     * with thunder.
     */
    fun advance(
        seconds: Float,
        frame: FlightFrame,
        events: List<GameEvent>,
    ): Boolean {
        flash = max(0f, flash - seconds / if (gentle) GENTLE_FADE_SECONDS else FADE_SECONDS)
        sinceStrike += seconds
        if (frame.phase != GamePhase.PLAYING || rain(frame) <= 0f) {
            untilNext = FIRST_STRIKE_SECONDS
            return false
        }
        untilNext -= seconds
        val due = GameEvent.BOSS_SWEEP in events || untilNext <= 0f
        // A flash must never wash out a warning, and never comes too soon after the last.
        if (!due || warningShowing(frame.boss) || sinceStrike < MIN_GAP_SECONDS) return false
        flash = 1f
        boltX = BOLT_LEFT + random.nextFloat() * (BOLT_RIGHT - BOLT_LEFT)
        sinceStrike = 0f
        untilNext = MIN_INTERVAL_SECONDS + random.nextFloat() * (MAX_INTERVAL_SECONDS - MIN_INTERVAL_SECONDS)
        return true
    }

    companion object {
        const val PEAK = 0.25f
        const val GENTLE_PEAK = 0.08f
        const val FADE_SECONDS = 0.15f
        const val GENTLE_FADE_SECONDS = 0.6f
        const val MIN_GAP_SECONDS = 1f
        const val FIRST_STRIKE_SECONDS = 2f
        const val MIN_INTERVAL_SECONDS = 4f
        const val MAX_INTERVAL_SECONDS = 7f
        private const val BOLT_LEFT = 40f
        private const val BOLT_RIGHT = 320f

        /**
         * How hard it rains, from 0 to 1: lightly once the Nightjar's moon is gone,
         * hard from its roar on, and easing off as dawn breaks.
         */
        fun rain(frame: FlightFrame): Float {
            val boss = frame.boss ?: return 0f
            if (boss.kind != EnrageableBoss.NIGHTJAR || boss.phase < 1) return 0f
            return (if (boss.phase >= 2) 1f else 0.5f) * (1f - Sunrise.progress(frame))
        }

        /** True while a dive lane, a charge or a sweep's band is warning the player. */
        fun warningShowing(boss: BossView?): Boolean =
            boss != null && (boss.state == BossState.TELEGRAPH || boss.charging != null || boss.state == BossState.SWEEP_WARNING)
    }
}
