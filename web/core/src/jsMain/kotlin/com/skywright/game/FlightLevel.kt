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

/** A doorway that shrinks by [rate] units of height per second from the moment it is cut, until it is [floor] tall. */
internal data class WallClosing(
    val rate: Float = 25f,
    val floor: Float = 140f,
) {
    init {
        require(rate.isFinite() && rate > 0f) { "A doorway must close at a positive rate, not $rate." }
        require(floor.isFinite() && floor >= Wall.MIN_OPENING_HEIGHT) {
            "A closing doorway must stop at least ${Wall.MIN_OPENING_HEIGHT} tall, not $floor."
        }
    }
}

/**
 * One authored wall. [wind] places a draft before it (-1 up, 1 down) that ends
 * [windRecovery] short of the wall. [openingHeight], if set, replaces the level's
 * doorway size for this wall, and [closing] makes the doorway shrink once cut.
 */
internal data class LevelWall(
    val x: Float,
    val center: Float,
    val wind: Int = 0,
    val movement: WallMovement = WallMovement.Stationary,
    val openingHeight: Float? = null,
    val closing: WallClosing? = null,
    val windRecovery: Float = WallPlacement.GUST_RECOVERY_DISTANCE,
) {
    init {
        require(openingHeight == null || (openingHeight.isFinite() && openingHeight >= Wall.MIN_OPENING_HEIGHT)) {
            "An authored opening must be at least ${Wall.MIN_OPENING_HEIGHT} tall, not $openingHeight."
        }
        require(windRecovery.isFinite() && windRecovery >= WallPlacement.MIN_GUST_RECOVERY_DISTANCE) {
            "A draft must end at least ${WallPlacement.MIN_GUST_RECOVERY_DISTANCE} before its wall, not $windRecovery."
        }
    }
}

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
