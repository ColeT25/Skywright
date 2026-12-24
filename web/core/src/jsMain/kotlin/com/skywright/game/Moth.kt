package com.skywright.game

import kotlin.math.max
import kotlin.math.min

/** The moth: where it is, how it moves, and what the player's input is doing to it. */
internal class Moth {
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

    /** Starts the recharge after a shot. */
    fun startRecharge() {
        shotCooldown = GameCore.SHOT_COOLDOWN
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
        vy = GameCore.FLAP_SPEED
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
    val startsGliding = pressed && !gliding && nextPressTime >= GameCore.HOLD_SECONDS
    val nextGliding = gliding || startsGliding
    val initialVy = if (startsGliding) max(vy, -105f) else vy
    val nextBoost =
        if (nextGliding) {
            min(GameCore.GLIDE_BOOST_MAX, glideBoost + GameCore.GLIDE_BOOST_ACCEL * dt)
        } else {
            max(0f, glideBoost - GameCore.GLIDE_BOOST_DECEL * dt)
        }
    val gravity = if (nextGliding) GameCore.GLIDE_GRAVITY else GameCore.GRAVITY
    val fallLimit = if (nextGliding) GameCore.GLIDE_FALL_LIMIT else 430f
    return MothMotion(nextPressTime, nextGliding, nextBoost, min(fallLimit, initialVy + gravity * dt))
}
