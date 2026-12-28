package com.skywright.game.web

import com.skywright.game.EnrageableBoss
import com.skywright.game.FlightFrame
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import kotlin.math.sin

/**
 * How far the sky has brightened toward dawn, and where that puts the sun.
 * Kept apart from the canvas so the sunrise can be tested without a browser.
 */
internal object Sunrise {
    /** 0 at the start of a flight, 1 when it is won or Endless reaches dawn. */
    fun progress(frame: FlightFrame): Float {
        val level = (frame.mode as? GameMode.Level)?.level ?: return frame.progress
        if (level.next == null && level.boss != null) return finaleProgress(frame)
        val milestones = level.wallCount + (level.boss?.health ?: 0)
        if (frame.score < level.wallCount) return frame.campaignWallProgress / milestones

        val boss = frame.boss ?: return frame.progress
        if (boss.damage == 0) return frame.progress
        // The hit flash ticks with the fight, including during the defeated bird's fall.
        val t = 1f - boss.hitFlash
        val easedHit = t * t * (3f - 2f * t)
        return (frame.score + boss.damage - 1 + easedHit) / milestones
    }

    /**
     * The campaign's last flight holds the night until its bird falls, then dawn
     * breaks over [FINALE_DAWN_SECONDS] as the bird tumbles away.
     */
    private fun finaleProgress(frame: FlightFrame): Float {
        if (frame.phase == GamePhase.WON) return 1f
        val boss = frame.boss ?: return 0f
        if (!boss.defeated) return 0f
        val t = (boss.stateTime / FINALE_DAWN_SECONDS).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * How much deeper than usual the night is, from 0 to 1. The Nightjar darkens
     * the sky while it hunts, more so once the moon is gone, and the gloom lifts
     * as the sky brightens.
     */
    fun gloom(frame: FlightFrame): Float {
        val boss = frame.boss ?: return 0f
        if (boss.kind != EnrageableBoss.NIGHTJAR) return 0f
        val depth = if (boss.phase >= 1) 0.75f else 0.45f
        return depth * (1f - progress(frame))
    }

    const val FINALE_DAWN_SECONDS = 1.2f

    fun sunX(progress: Float): Float = 286f - 30f * sin(progress * 1.570796f)

    /** The sun rises from below the horizon to high in the sky. */
    fun sunY(progress: Float): Float = 690f - 510f * progress
}
