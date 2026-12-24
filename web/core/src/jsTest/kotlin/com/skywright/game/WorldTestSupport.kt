package com.skywright.game

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What must hold between a world's entities after any operation or tick. State
 * only relationships here; exact rules, such as where cleanup draws its line,
 * belong in focused tests. World sequences and golden flights both check these.
 */
internal fun World.assertInvariants(step: String) {
    assertEquals(walls.map { it.x }.sorted(), walls.map { it.x }, "Walls stay in flight order $step")

    (pulse?.target as? Wall)?.let { assertTrue(it in walls, "The pulse's target wall stays in the sky $step") }
    if (pulse != null) assertFalse(canFire(), "A pulse in flight blocks another shot $step")
}

/** Takes a new world to [target] the way a flight gets there. */
internal fun World.flyTo(target: GamePhase) {
    if (target == GamePhase.READY) return
    check(begin())
    when (target) {
        GamePhase.READY, GamePhase.PLAYING -> Unit
        GamePhase.PAUSED -> check(pause())
        GamePhase.OVER -> crash()
        GamePhase.WON -> win()
    }
}

/** Moves the moth to [y], for tests that only care where it is. */
internal fun Moth.placeAt(y: Float) {
    moveBy(y - this.y)
}

/** Lets any recharge in progress finish. */
internal fun World.recharge() {
    advanceClocks(moth.shotCooldown)
}

/** Fades this draft to [strength], as a bird's roar would. */
internal fun WindGust.fadedTo(strength: Float): WindGust =
    apply {
        disperse()
        advance(0f, (1f - strength) * GameCore.GUST_DISPERSE_SECONDS)
    }
