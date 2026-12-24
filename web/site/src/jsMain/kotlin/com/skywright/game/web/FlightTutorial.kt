package com.skywright.game.web

import com.skywright.game.FlightFrame
import com.skywright.game.GLIDE_HOLD_SECONDS
import com.skywright.game.GameCore
import com.skywright.game.GameMode
import com.skywright.game.GamePhase
import com.skywright.game.PracticeWall

internal enum class TutorialCue(
    val heading: String,
    val instruction: String,
) {
    FLAP("Flap", "Tap or click the sky, or tap Space, to lift the moth."),
    GLIDE("Hold to glide", "Hold your finger, mouse button, or Space until the aiming line appears."),
    RELEASE("Release to fire", "Let go while the line is cyan to open the glowing band."),
    SHOT("Air burst", "The burst travels straight from where you released."),
    RETRY_SHOT("Try the shot again", "Hold to aim, then let go when the line turns cyan."),
    CLEAR("Fly through", "Tap or press Space to continue. Flap when the moth drops toward the bottom of the gap."),
    RETRY_CLEAR("Try the gap again", "Stay inside the opening. Flap as the moth approaches the lower edge."),
    COMPLETE("Tutorial complete", "Clear the last wall to finish a level. In Endless, every wall earns a point."),
}

/**
 * Guides the player through the lessons. It holds no game of its own: the
 * browser flies one game at a time, and the tutorial reads that game and hands
 * back a fresh practice flight whenever a lesson starts or an attempt crashes.
 */
internal class FlightTutorial {
    private enum class Lesson { FLAP, AIM, CLEAR, COMPLETE }

    private var lesson = Lesson.FLAP
    private var retry = false
    private var nextLessonAt: Float? = null

    val complete: Boolean get() = lesson == Lesson.COMPLETE

    /** The practice flight for the first lesson. */
    fun start(): GameCore = attempt()

    /** What to tell the player about the current flight. */
    fun cue(frame: FlightFrame): TutorialCue =
        when (lesson) {
            Lesson.FLAP -> TutorialCue.FLAP
            Lesson.AIM -> {
                when {
                    frame.moth.gliding -> TutorialCue.RELEASE
                    frame.aim.pulse != null -> TutorialCue.SHOT
                    retry || frame.walls.first().missAge > 0f -> TutorialCue.RETRY_SHOT
                    else -> TutorialCue.GLIDE
                }
            }
            Lesson.CLEAR -> if (retry) TutorialCue.RETRY_CLEAR else TutorialCue.CLEAR
            Lesson.COMPLETE -> TutorialCue.COMPLETE
        }

    fun endPress(
        game: GameCore,
        heldSeconds: Float,
    ) {
        if (lesson == Lesson.FLAP && nextLessonAt == null && !game.frame().moth.gliding && heldSeconds < GLIDE_HOLD_SECONDS) {
            // Let the player see the flap before setting up the next exercise.
            nextLessonAt = game.flightTime + 0.25f
        }
        game.endPress(heldSeconds)
    }

    /**
     * Moves the lesson on after a frame of [game]. Returns the game to fly next when
     * held input must be cleared: [game] itself, paused between steps, or a fresh
     * attempt. Returns null when nothing changed.
     */
    fun advance(
        game: GameCore,
        frame: FlightFrame,
    ): GameCore? =
        when {
            lesson == Lesson.COMPLETE -> null
            lesson == Lesson.CLEAR && frame.score > 0 -> {
                lesson = Lesson.COMPLETE
                game.apply { pause() }
            }
            frame.phase == GamePhase.OVER -> {
                retry = true
                attempt()
            }
            lesson == Lesson.FLAP && nextLessonAt?.let { frame.flightTime >= it } == true -> {
                lesson = Lesson.AIM
                retry = false
                attempt()
            }
            lesson == Lesson.AIM && frame.walls.first().opening != null -> {
                lesson = Lesson.CLEAR
                retry = false
                game.apply { pause() }
            }
            else -> null
        }

    private fun attempt(): GameCore {
        nextLessonAt = null
        return GameCore(practiceFor(lesson))
    }

    private companion object {
        /** The wall the aiming lessons use: close by, with a wide doorway behind its band. */
        val LESSON_WALL = PracticeWall(x = 260f, center = 350f, openingHeight = 246f)

        /** Open sky to learn the flap; one wall to aim at; then the same wall already open to fly through. */
        fun practiceFor(lesson: Lesson): GameMode.Practice =
            when (lesson) {
                Lesson.FLAP -> GameMode.Practice(emptyList())
                Lesson.AIM, Lesson.COMPLETE -> GameMode.Practice(listOf(LESSON_WALL))
                Lesson.CLEAR -> GameMode.Practice(listOf(LESSON_WALL.copy(opened = true)))
            }
    }
}
