package com.skywright.game

/**
 * What is being flown. Clients choose a mode and [GameCore] plays it; how a
 * client names or stores a mode is up to that client.
 *
 * The [Standard] modes are the flights a player flies for real: they score,
 * end, and can be saved or shown. Every client handles those. Other modes,
 * such as [Practice], exist for clients that want them; a client that works
 * only with [Standard] never has to consider them.
 *
 * Branch on a mode with an exhaustive `when` wherever modes behave
 * differently, so adding a mode makes the compiler list every place that
 * must handle it.
 */
public sealed interface GameMode {
    /** The flights a player flies for real. */
    public sealed interface Standard : GameMode

    /** One authored campaign level, ending in its boss if it has one. */
    public data class Level(
        val level: FlightLevel,
    ) : Standard

    /**
     * The seeded, ever-harder flight to sunrise, with bosses along the way. It
     * can start [sunrise] percent of the way to dawn, or with an [opener] bird
     * already flying in.
     */
    public data class Endless(
        val sunrise: Int = 0,
        val opener: OpeningBoss? = null,
    ) : Standard {
        init {
            require(sunrise in 0..100) { "Sunrise must be a whole percentage from 0 to 100." }
        }
    }

    /** Every bird in order on one life, including the walls each bird's retreats send in. */
    public data object BossRush : Standard

    /**
     * A fixed layout for teaching. It lays out [walls] in order of increasing x
     * and scrolls at a steady [speed]. The flight stays at dusk and ends in a crash.
     */
    public data class Practice(
        val walls: List<PracticeWall>,
        val speed: Float = 110f,
    ) : GameMode {
        init {
            require(speed.isFinite()) { "Practice speed must be finite." }
        }
    }
}

/**
 * One wall of a [GameMode.Practice] layout, closed unless [opened]. The opening
 * is centered on [center] and must fit inside the sky.
 */
public data class PracticeWall(
    val x: Float,
    val center: Float,
    val openingHeight: Float,
    val opened: Boolean = false,
) {
    init {
        require(x.isFinite()) { "Practice wall x must be finite." }
        val top = center - openingHeight / 2f
        val bottom = center + openingHeight / 2f
        require(Playfield.TOP <= top && top < bottom && bottom <= Playfield.BOTTOM) {
            "A practice wall opening must have positive height and fit inside the sky."
        }
    }
}

/** The bird an Endless flight opens with. Only an [EnrageableBoss] can open already enraged. */
public sealed interface OpeningBoss {
    public val kind: BossKind

    public data class Calm(
        override val kind: BossKind,
    ) : OpeningBoss

    public data class Enraged(
        override val kind: EnrageableBoss,
    ) : OpeningBoss
}
