package com.skywright.game

/**
 * What is being flown. Clients choose a mode and [GameCore] plays it; how a
 * client names or stores a mode is up to that client.
 * Branch on it with an exhaustive `when` wherever modes behave differently,
 * so adding a mode makes the compiler list every place that must handle it.
 */
sealed interface GameMode {
    /** One authored campaign level, ending in its boss if it has one. */
    data class Level(
        val level: FlightLevel,
    ) : GameMode

    /**
     * The seeded, ever-harder flight to sunrise, with bosses along the way. It
     * can start [sunrise] percent of the way to dawn, or with an [opener] bird
     * already flying in.
     */
    data class Endless(
        val sunrise: Int = 0,
        val opener: OpeningBoss? = null,
    ) : GameMode {
        init {
            require(sunrise in 0..100) { "Sunrise must be a whole percentage from 0 to 100." }
        }
    }

    /** Every bird in order on one life, with no walls. */
    data object BossRush : GameMode
}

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
