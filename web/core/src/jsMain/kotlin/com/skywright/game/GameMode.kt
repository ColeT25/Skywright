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
sealed interface GameMode {
    /** The flights a player flies for real. */
    sealed interface Standard : GameMode

    /** One authored campaign level, ending in its boss if it has one. */
    data class Level(
        val level: FlightLevel,
    ) : Standard

    /**
     * The seeded, ever-harder flight to sunrise, with bosses along the way. It
     * can start [sunrise] percent of the way to dawn, or with an [opener] bird
     * already flying in.
     */
    data class Endless(
        val sunrise: Int = 0,
        val opener: OpeningBoss? = null,
    ) : Standard {
        init {
            require(sunrise in 0..100) { "Sunrise must be a whole percentage from 0 to 100." }
        }
    }

    /** Every bird in order on one life, including Storm Crow's gauntlet. */
    data object BossRush : Standard

    /**
     * A fixed layout for teaching: the given [walls] in flight order at a steady
     * [speed], with no spawning, drafts, bosses, sunrise or win. It ends only in a crash.
     */
    data class Practice(
        val walls: List<PracticeWall>,
        val speed: Float = 110f,
    ) : GameMode {
        init {
            require(walls.zipWithNext().all { (nearer, farther) -> nearer.x <= farther.x }) {
                "Practice walls must be listed in flight order, nearest first."
            }
        }
    }
}

/** One wall of a [GameMode.Practice] layout, closed unless [opened]. Its band is centered on [center]. */
data class PracticeWall(
    val x: Float,
    val center: Float,
    val openingHeight: Float,
    val opened: Boolean = false,
)

/** The bird an Endless flight opens with. Only an [EnrageableBoss] can open already enraged. */
sealed interface OpeningBoss {
    val kind: BossKind

    data class Calm(
        override val kind: BossKind,
    ) : OpeningBoss

    data class Enraged(
        override val kind: EnrageableBoss,
    ) : OpeningBoss
}
