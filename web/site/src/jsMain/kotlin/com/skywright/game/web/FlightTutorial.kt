package com.skywright.game.web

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

/** Runs practice attempts with the same inputs, physics, and scoring as a regular flight. */
internal class FlightTutorial {
    private enum class Lesson { FLAP, AIM, CLEAR, COMPLETE }

    /** The current attempt. Each attempt is a fresh practice flight laid out for its lesson. */
    var core = GameCore(practiceFor(Lesson.FLAP))
        private set
    private var lesson = Lesson.FLAP
    private var retry = false
    private var nextLessonAt: Float? = null

    val cue: TutorialCue
        get() =
            when (lesson) {
                Lesson.FLAP -> TutorialCue.FLAP
                Lesson.AIM ->
                    when {
                        core.gliding -> TutorialCue.RELEASE
                        core.pulses.isNotEmpty() -> TutorialCue.SHOT
                        retry || core.walls.first().missAge > 0f -> TutorialCue.RETRY_SHOT
                        else -> TutorialCue.GLIDE
                    }
                Lesson.CLEAR -> if (retry) TutorialCue.RETRY_CLEAR else TutorialCue.CLEAR
                Lesson.COMPLETE -> TutorialCue.COMPLETE
            }

    fun endPress(heldSeconds: Float) {
        if (lesson == Lesson.FLAP && nextLessonAt == null && !core.gliding && heldSeconds < GameCore.HOLD_SECONDS) {
            // Let the player see the flap before setting up the next exercise.
            nextLessonAt = core.elapsed + 0.25f
        }
        core.endPress(heldSeconds)
    }

    /** Returns true when the browser needs to clear held input for a new attempt or lesson. */
    fun advance(): Boolean =
        when {
            lesson == Lesson.COMPLETE -> false
            lesson == Lesson.CLEAR && core.score > 0 -> {
                lesson = Lesson.COMPLETE
                core.pause()
                true
            }
            core.phase == GamePhase.OVER -> {
                retry = true
                resetAttempt()
                true
            }
            lesson == Lesson.FLAP && nextLessonAt?.let { core.elapsed >= it } == true -> {
                lesson = Lesson.AIM
                retry = false
                resetAttempt()
                true
            }
            lesson == Lesson.AIM && core.walls.first().gapCenter != null -> {
                lesson = Lesson.CLEAR
                retry = false
                core.pause()
                true
            }
            else -> false
        }

    private fun resetAttempt() {
        nextLessonAt = null
        core = GameCore(practiceFor(lesson))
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
