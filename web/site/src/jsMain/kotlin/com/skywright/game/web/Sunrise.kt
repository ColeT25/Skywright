package com.skywright.game.web

import com.skywright.game.FlightFrame
import com.skywright.game.GameMode
import kotlin.math.sin

/**
 * How far the sky has brightened toward dawn, and where that puts the sun.
 * Kept apart from the canvas so the sunrise can be tested without a browser.
 */
internal object Sunrise {
    /** 0 at the start of a flight, 1 when it is won or Endless reaches dawn. */
    fun progress(frame: FlightFrame): Float {
        val level = (frame.mode as? GameMode.Level)?.level ?: return frame.progress
        val milestones = level.wallCount + (level.boss?.health ?: 0)
        if (frame.score < level.wallCount) return frame.campaignWallProgress / milestones

        val boss = frame.boss ?: return frame.progress
        if (boss.damage == 0) return frame.progress
        // The hit flash ticks with the fight, including during the defeated bird's fall.
        val t = 1f - boss.hitFlash
        val easedHit = t * t * (3f - 2f * t)
        return (frame.score + boss.damage - 1 + easedHit) / milestones
    }

    fun sunX(progress: Float): Float = 286f - 30f * sin(progress * 1.570796f)

    /** The sun rises from below the horizon to high in the sky. */
    fun sunY(progress: Float): Float = 690f - 510f * progress
}
