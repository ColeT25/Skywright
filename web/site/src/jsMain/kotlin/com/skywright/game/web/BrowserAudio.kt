package com.skywright.game.web

import com.skywright.game.GameEvent
import kotlinx.browser.window

/** The events a boss makes, which a deep-voiced bird plays lower. */
internal val BOSS_SOUNDS =
    setOf(
        GameEvent.BOSS_CRY,
        GameEvent.BOSS_CHARGE,
        GameEvent.BOSS_FIRE,
        GameEvent.BOSS_ENRAGE,
        GameEvent.BOSS_PULSE,
        GameEvent.BOSS_HIT,
        GameEvent.BOSS_DOWN,
        GameEvent.BOSS_SWEEP,
    )

/** How much lower a deep-voiced bird sounds: about a fifth down. */
private const val DEEP_PITCH = 0.8

internal class BrowserAudio {
    private var context: dynamic = null

    fun unlock() {
        try {
            if (context == null) {
                val constructor = window.asDynamic().AudioContext ?: window.asDynamic().webkitAudioContext ?: return
                val construct = js("Reflect.construct")
                context = construct(constructor, emptyArray<Any>())
            }
            if (context.state == "suspended") context.resume().catch { _: dynamic -> Unit }
        } catch (_: Throwable) {
            // Some browsers or user settings block Web Audio.
        }
    }

    /** Plays [event]; a [deep] bird plays it lower, and its heartbeat rattles like a churr. */
    fun play(
        event: GameEvent,
        deep: Boolean = false,
    ) {
        val audio = context ?: return
        if (audio.state != "running") return
        if (deep && event == GameEvent.BOSS_PULSE) {
            val now = audio.currentTime as Double
            repeat(4) { beat -> sound(audio, (90 * DEEP_PITCH).toInt(), 0, 0.035, now + beat * 0.045) }
            return
        }
        val (low, high, duration) =
            when (event) {
                GameEvent.FLAP -> Triple(697, 1336, 0.045)
                GameEvent.FIRE -> Triple(770, 1336, 0.065)
                GameEvent.OPEN -> Triple(770, 1477, 0.080)
                GameEvent.MISS -> Triple(400, 0, 0.070)
                GameEvent.SCORE -> Triple(852, 1336, 0.110)
                GameEvent.HIT -> Triple(400, 0, 0.180)
                GameEvent.WIN -> Triple(852, 1477, 0.260)
                GameEvent.BOSS_CRY -> Triple(320, 941, 0.220)
                GameEvent.BOSS_HIT -> Triple(560, 1209, 0.120)
                GameEvent.BOSS_DOWN -> Triple(440, 1633, 0.380)
                GameEvent.BOSS_CHARGE -> Triple(240, 480, 0.300)
                GameEvent.BOSS_FIRE -> Triple(300, 620, 0.140)
                GameEvent.BOSS_ENRAGE -> Triple(180, 697, 0.500)
                GameEvent.BOSS_PULSE -> Triple(90, 0, 0.160)
                GameEvent.BOSS_SWEEP -> Triple(140, 523, 0.450)
            }
        val pitch = if (deep) DEEP_PITCH else 1.0
        sound(audio, (low * pitch).toInt(), (high * pitch).toInt(), duration, audio.currentTime as Double)
    }

    /** A low rumble a moment after a lightning flash. */
    fun thunder() {
        val audio = context ?: return
        if (audio.state != "running") return
        val now = audio.currentTime as Double
        sound(audio, 55, 82, 0.9, now + 0.25)
    }

    private fun sound(
        audio: dynamic,
        low: Int,
        high: Int,
        duration: Double,
        now: Double,
    ) {
        val gain = audio.createGain()
        gain.connect(audio.destination)
        gain.gain.setValueAtTime(0.0, now)
        gain.gain.linearRampToValueAtTime(0.055, now + 0.006)
        gain.gain.linearRampToValueAtTime(0.0, now + duration)
        val root = tone(audio, gain, low, now, duration)
        if (high > 0) tone(audio, gain, high, now, duration)
        root.onended = { gain.disconnect() }
    }

    private fun tone(
        audio: dynamic,
        gain: dynamic,
        pitch: Int,
        start: Double,
        duration: Double,
    ): dynamic {
        val oscillator = audio.createOscillator()
        oscillator.frequency.setValueAtTime(pitch, start)
        oscillator.connect(gain)
        oscillator.start(start)
        oscillator.stop(start + duration)
        return oscillator
    }
}
