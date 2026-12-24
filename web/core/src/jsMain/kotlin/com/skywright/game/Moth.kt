package com.skywright.game

import kotlin.math.max
import kotlin.math.min

/** Input held for this many seconds counts as a glide. */
public const val GLIDE_HOLD_SECONDS: Float = 0.18f

/** The moth: where it is, how it moves, and what the player's input is doing to it. */
internal class Moth {
    companion object {
        const val X = 96f
        const val RADIUS = 12f
        const val GRAVITY = 850f
        const val FLAP_SPEED = -280f
        const val SHOT_COOLDOWN = 0.9f
        const val GLIDE_GRAVITY = 365f
        const val GLIDE_FALL_LIMIT = 195f
        const val GLIDE_BOOST_MAX = 40f
        const val GLIDE_BOOST_ACCEL = 30f
        const val GLIDE_BOOST_DECEL = 100f
    }

    var y = 350f
        private set
    var vy = 0f
        private set
    var gliding = false
        private set
    var shotCooldown = 0f
        private set
    var glideBoost = 0f
        private set
    var pressed = false
        private set
    var pressTime = 0f
        private set

    val shotCharge: Float get() = (1f - shotCooldown / SHOT_COOLDOWN).coerceIn(0f, 1f)

    /** Starts the recharge after a shot. */
    fun startRecharge() {
        shotCooldown = SHOT_COOLDOWN
    }

    fun moveBy(distance: Float) {
        y += distance
    }

    fun keepWithin(
        top: Float,
        bottom: Float,
    ) {
        y = y.coerceIn(top, bottom)
    }

    /** Sends the moth upward, as a tap or the start of a hold does. */
    fun flap() {
        vy = FLAP_SPEED
    }

    /** Starts counting a press, which becomes a glide once it's held long enough. */
    fun beginHold() {
        pressed = true
        pressTime = 0f
        gliding = false
    }

    /** Runs the recharge and advances the hold and velocity. Moving the moth is up to the world, which knows the wind. */
    fun advance(dt: Float) {
        shotCooldown = max(0f, shotCooldown - dt)
        val motion = advanceMothMotion(pressed, pressTime, gliding, glideBoost, vy, dt)
        pressTime = motion.pressTime
        gliding = motion.gliding
        glideBoost = motion.glideBoost
        vy = motion.vy
    }

    /** Lets go of any hold in progress without firing. */
    fun cancelHold() {
        pressed = false
        pressTime = 0f
        gliding = false
    }
}

internal data class MothMotion(
    val pressTime: Float,
    val gliding: Boolean,
    val glideBoost: Float,
    val vy: Float,
)

/** Advances the hold and flight velocity before this tick samples wind and moves the moth. */
internal fun advanceMothMotion(
    pressed: Boolean,
    pressTime: Float,
    gliding: Boolean,
    glideBoost: Float,
    vy: Float,
    dt: Float,
): MothMotion {
    val nextPressTime = if (pressed && !gliding) pressTime + dt else pressTime
    val startsGliding = pressed && !gliding && nextPressTime >= GLIDE_HOLD_SECONDS
    val nextGliding = gliding || startsGliding
    val initialVy = if (startsGliding) max(vy, -105f) else vy
    val nextBoost =
        if (nextGliding) {
            min(Moth.GLIDE_BOOST_MAX, glideBoost + Moth.GLIDE_BOOST_ACCEL * dt)
        } else {
            max(0f, glideBoost - Moth.GLIDE_BOOST_DECEL * dt)
        }
    val gravity = if (nextGliding) Moth.GLIDE_GRAVITY else Moth.GRAVITY
    val fallLimit = if (nextGliding) Moth.GLIDE_FALL_LIMIT else 430f
    return MothMotion(nextPressTime, nextGliding, nextBoost, min(fallLimit, initialVy + gravity * dt))
}
