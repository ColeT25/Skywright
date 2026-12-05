package com.skywright.game

/**
 * One authored wall. [wind] places a draft before it (-1 up, 1 down) and
 * [drift] makes its target band sway up and down by that many pixels.
 */
internal data class LevelWall(
    val x: Float,
    val center: Float,
    val wind: Int = 0,
    val drift: Float = 0f,
)

class FlightLevel internal constructor(
    val chapter: Int,
    val number: Int,
    val title: String,
    internal val speed: Float,
    internal val openingHeight: Float,
    internal val walls: List<LevelWall>,
    /** Boss levels end with this bird after the last wall. */
    val boss: BossKind? = null,
) {
    val code: String get() = "$chapter-$number"
    val wallCount: Int get() = walls.size
    val index: Int get() = Campaign.levels.indexOf(this)
    val next: FlightLevel? get() = Campaign.levels.getOrNull(index + 1)

    override fun toString(): String = "$code $title"
}
