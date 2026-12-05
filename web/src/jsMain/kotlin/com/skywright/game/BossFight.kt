package com.skywright.game

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** Each chapter ends with a bird that grows faster and tougher. */
enum class BossKind(
    val title: String,
    val health: Int,
    internal val hoverSeconds: Float,
    internal val telegraphSeconds: Float,
    internal val swoopSpeed: Float,
    internal val swoopsPerCycle: Int,
    internal val bobAmplitude: Float,
    /** The Night Raven stirs up a draft each time it settles to hover. */
    internal val raisesWind: Boolean = false,
) {
    GREY_OWL("Grey Owl", 3, 2.6f, 0.95f, 520f, 1, 70f),
    KESTREL("Kestrel", 4, 2.2f, 0.8f, 620f, 2, 110f),
    NIGHT_RAVEN("Night Raven", 5, 2.0f, 0.68f, 700f, 2, 130f, raisesWind = true),
}

enum class BossState { ENTER, HOVER, TELEGRAPH, SWOOP, RETURN, DEFEATED }

/**
 * A bird that hovers at the right edge, then dives along the moth's height.
 * It can be hit with an air burst whenever it is on screen and not diving.
 */
class BossFight(
    val kind: BossKind,
) {
    companion object {
        const val HOME_X = 288f
        const val HOME_Y = 360f
        const val RADIUS = 22f
        const val HIT_RADIUS = 32f
        const val ENTER_SPEED = 260f
        const val RETURN_SPEED = 430f
        const val OFFSCREEN_X = GameCore.WIDTH + 70f
        const val HIT_FLASH = 0.3f
    }

    var x = OFFSCREEN_X
        private set
    var y = HOME_Y
        private set
    var state = BossState.ENTER
        private set
    var stateTime = 0f
        private set
    var health = kind.health
        private set
    var targetY = HOME_Y
        private set
    var hitFlash = 0f
        private set
    var spin = 0f
        private set
    private var swoopsLeft = kind.swoopsPerCycle
    private var bobPhase = 0f
    private var fallSpeed = 0f

    /** Set when the boss settles into a hover and wants the core to add a draft. */
    var windRequested = false

    val defeated: Boolean get() = state == BossState.DEFEATED

    /** True once the defeated bird has tumbled out of view. */
    val gone: Boolean get() = defeated && y > GameCore.BOTTOM + 80f

    val damage: Int get() = kind.health - health

    fun hittable(): Boolean = state != BossState.SWOOP && state != BossState.DEFEATED && x <= GameCore.WIDTH - 12f

    fun aligned(pulseY: Float): Boolean = abs(pulseY - y) <= HIT_RADIUS

    /** Returns true when the burst lands. */
    fun strike(
        pulseY: Float,
        events: MutableList<GameEvent>,
    ): Boolean {
        if (!hittable() || !aligned(pulseY)) return false
        health--
        hitFlash = HIT_FLASH
        if (health <= 0) {
            enter(BossState.DEFEATED)
            fallSpeed = -140f
            events += GameEvent.BOSS_DOWN
        } else {
            events += GameEvent.BOSS_HIT
        }
        return true
    }

    fun touches(
        mothX: Float,
        mothY: Float,
        mothRadius: Float,
    ): Boolean {
        if (defeated) return false
        val reach = RADIUS + mothRadius - 4f
        val dx = x - mothX
        val dy = y - mothY
        return dx * dx + dy * dy < reach * reach
    }

    fun update(
        dt: Float,
        mothY: Float,
        events: MutableList<GameEvent>,
    ) {
        stateTime += dt
        hitFlash = (hitFlash - dt).coerceAtLeast(0f)
        bobPhase += dt * 1.7f
        when (state) {
            BossState.ENTER -> {
                x = (x - ENTER_SPEED * dt).coerceAtLeast(HOME_X)
                ease(bobY(), dt, 4f)
                if (x <= HOME_X) settle()
            }
            BossState.HOVER -> {
                ease(bobY(), dt, 4f)
                if (stateTime >= kind.hoverSeconds) telegraph(mothY, events)
            }
            BossState.TELEGRAPH -> {
                ease(targetY, dt, 9f)
                if (stateTime >= kind.telegraphSeconds) enter(BossState.SWOOP)
            }
            BossState.SWOOP -> {
                y = targetY
                x -= kind.swoopSpeed * dt
                if (x < -70f) {
                    swoopsLeft--
                    x = OFFSCREEN_X
                    enter(BossState.RETURN)
                }
            }
            BossState.RETURN -> {
                x = (x - RETURN_SPEED * dt).coerceAtLeast(HOME_X)
                if (swoopsLeft > 0) {
                    ease(mothY, dt, 3f)
                    if (x <= HOME_X) telegraph(mothY, events)
                } else {
                    ease(bobY(), dt, 4f)
                    if (x <= HOME_X) settle()
                }
            }
            BossState.DEFEATED -> {
                fallSpeed += 620f * dt
                y += fallSpeed * dt
                x += 40f * dt
                spin += dt * 7f
            }
        }
    }

    /** Where a hovering boss will be after [seconds], ignoring easing. */
    fun hoverYIn(seconds: Float): Float = HOME_Y + kind.bobAmplitude * sin(bobPhase + 1.7f * seconds)

    private fun bobY(): Float = hoverYIn(0f)

    private fun ease(
        goal: Float,
        dt: Float,
        rate: Float,
    ) {
        y += (goal - y) * min(1f, dt * rate)
    }

    private fun settle() {
        swoopsLeft = kind.swoopsPerCycle
        if (kind.raisesWind) windRequested = true
        enter(BossState.HOVER)
    }

    private fun telegraph(
        mothY: Float,
        events: MutableList<GameEvent>,
    ) {
        targetY = mothY.coerceIn(GameCore.TOP + RADIUS, GameCore.BOTTOM - RADIUS)
        events += GameEvent.BOSS_CRY
        enter(BossState.TELEGRAPH)
    }

    private fun enter(next: BossState) {
        state = next
        stateTime = 0f
    }
}
