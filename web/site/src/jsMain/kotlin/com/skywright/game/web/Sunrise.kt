package com.skywright.game.web

import com.skywright.game.BossFight
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import kotlin.math.sin

/**
 * How far the sky has brightened toward dawn, and where that puts the sun.
 * Kept apart from the canvas so the sunrise can be tested without a browser.
 */
internal object Sunrise {
    /** 0 at the start of a flight, 1 when it is won or Endless reaches dawn. */
    fun progress(core: GameCore): Float {
        val level = (core.mode as? GameMode.Level)?.level ?: return core.dawnProgress()
        val milestones = level.wallCount + (level.boss?.health ?: 0)
        if (core.world.score < level.wallCount) return core.campaignWallProgress() / milestones

        val boss = core.world.boss ?: return core.dawnProgress()
        if (boss.damage == 0) return core.dawnProgress()
        // The hit flash ticks with the fight, including during the defeated bird's fall.
        val t = 1f - boss.hitFlash / BossFight.HIT_FLASH
        val easedHit = t * t * (3f - 2f * t)
        return (core.world.score + boss.damage - 1 + easedHit) / milestones
    }

    fun sunX(progress: Float): Float = 286f - 30f * sin(progress * 1.570796f)

    /** The sun rises from below the horizon to high in the sky. */
    fun sunY(progress: Float): Float = 690f - 510f * progress
}
