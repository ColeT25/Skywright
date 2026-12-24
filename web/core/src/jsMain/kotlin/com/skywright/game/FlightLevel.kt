package com.skywright.game

internal sealed interface WallMovement {
    data object Stationary : WallMovement

    data class DriftUntilCut(
        val amplitude: Float,
    ) : WallMovement {
        init {
            require(amplitude.isFinite() && amplitude > 0f)
        }
    }

    data class DriftThroughCut(
        val amplitude: Float,
    ) : WallMovement {
        init {
            require(amplitude.isFinite() && amplitude > 0f)
        }
    }
}

/** One authored wall. [wind] places a draft before it (-1 up, 1 down). */
internal data class LevelWall(
    val x: Float,
    val center: Float,
    val wind: Int = 0,
    val movement: WallMovement = WallMovement.Stationary,
)

public class FlightLevel internal constructor(
    public val chapter: Int,
    public val number: Int,
    public val title: String,
    internal val speed: Float,
    internal val openingHeight: Float,
    internal val walls: List<LevelWall>,
    /** Boss levels end with this bird after the last wall. */
    public val boss: BossKind? = null,
) {
    public val code: String get() = "$chapter-$number"
    public val wallCount: Int get() = walls.size
    public val index: Int get() = Campaign.levels.indexOf(this)
    public val next: FlightLevel? get() = index.takeIf { it >= 0 }?.let { Campaign.levels.getOrNull(it + 1) }

    override fun toString(): String = "$code $title"
}
