package com.skywright.game

import kotlin.math.min

internal sealed interface CompletionDecision {
    data object KeepFlying : CompletionDecision

    data class SpawnBoss(
        val kind: BossKind,
        val clearSky: Boolean = false,
    ) : CompletionDecision

    data object Win : CompletionDecision
}

internal sealed interface ModeOpening {
    data class Layout(
        val layout: WorldLayout,
    ) : ModeOpening

    data class GenerateWalls(
        val rules: EndlessRules,
    ) : ModeOpening
}

internal data class FlightProgress(
    val score: Int,
    val bossesDefeated: Int,
    val bossDamage: Int = 0,
    val bossHealth: Int? = null,
)

internal data class StepFacts(
    val score: Int,
    val bossPresent: Boolean,
    val bossesDefeated: Int,
    val allWallsScored: Boolean,
    val lastWall: WallAnchor?,
)

internal sealed interface BossReward {
    val score: Int

    data class Apply(
        override val score: Int,
        val rules: ModeRules,
    ) : BossReward

    data class Reschedule(
        override val score: Int,
        val rules: EndlessRules,
    ) : BossReward
}

internal sealed interface ModeStep {
    data class Apply(
        val rules: ModeRules,
        val decision: CompletionDecision = CompletionDecision.KeepFlying,
    ) : ModeStep

    data class FillSky(
        val rules: EndlessRules,
        val lastWall: WallAnchor?,
    ) : ModeStep
}

/**
 * How one mode plays: the strategy [GameCore] consults wherever modes differ.
 * Rules are immutable. The core supplies flight facts and applies returned
 * decisions, including replacing the rules when mode-specific state advances.
 */
internal sealed class ModeRules {
    /** The starting layout, or a request for the core to generate it. */
    open val opening: ModeOpening get() = ModeOpening.Layout(WorldLayout())

    /** How far through the flight the run is, from 0 to 1. */
    abstract fun progress(flight: FlightProgress): Float

    /** How fast the walls scroll, before an enraged bird or a glide adds to it. */
    abstract fun baseSpeed(flight: FlightProgress): Float

    /** Walls cleared plus the fraction of the way to the next authored wall; levels only. */
    open fun wallProgress(
        score: Int,
        distanceTravelled: Float,
    ): Float = score.toFloat()

    /** Seconds left until dawn; Endless only. */
    open fun secondsToDawn(): Int = 0

    /** Runs at the start of every step, before anything moves. */
    open fun beforeStep(
        bossPresent: Boolean,
        dt: Float,
    ): ModeRules = this

    /** Runs when a defeated bird has tumbled out of view. */
    open fun afterBossDefeated(
        score: Int,
        bossesDefeated: Int,
    ): BossReward = BossReward.Apply(score, this)

    /** Advances ongoing mode behavior at the end of a step that survived. */
    open fun afterStep(
        facts: StepFacts,
        dt: Float,
    ): ModeStep = ModeStep.Apply(this, completionAfterStep(facts.score, facts.bossPresent, facts.bossesDefeated))

    /** Decides what completion requires after wall scoring and boss removal. */
    open fun completionAfterStep(
        score: Int,
        bossPresent: Boolean,
        bossesDefeated: Int,
    ): CompletionDecision = CompletionDecision.KeepFlying

    companion object {
        fun of(
            mode: GameMode,
            dawnSeconds: Float,
            firstBossRoll: Float,
        ): ModeRules =
            when (mode) {
                is GameMode.Level -> LevelRules(mode.level)
                is GameMode.Endless -> EndlessRules.start(mode, dawnSeconds, firstBossRoll)
                GameMode.BossRush -> RushRules()
                is GameMode.Practice -> PracticeRules(mode)
            }
    }
}

/** An authored level: its walls and drafts, then its bird if it has one. */
internal class LevelRules(
    private val level: FlightLevel,
) : ModeRules() {
    override val opening = ModeOpening.Layout(WorldLayout(level.walls.map { WallPlacement.authored(it, level.openingHeight) }))

    override fun progress(flight: FlightProgress): Float {
        val bossHealth = level.boss?.health ?: 0
        val bossDamage = if (flight.bossesDefeated > 0) bossHealth else flight.bossDamage
        return (flight.score + bossDamage).toFloat() / (level.wallCount + bossHealth)
    }

    override fun baseSpeed(flight: FlightProgress): Float = level.speed

    override fun wallProgress(
        score: Int,
        distanceTravelled: Float,
    ): Float {
        val plannedWalls = level.walls
        val nextWall = plannedWalls.getOrNull(score) ?: return score.toFloat()
        val clearOffset = Wall.WIDTH + Moth.RADIUS - Moth.X
        val start = plannedWalls.getOrNull(score - 1)?.let { it.x + clearOffset } ?: 0f
        val end = nextWall.x + clearOffset
        return score + ((distanceTravelled - start) / (end - start)).coerceIn(0f, 1f)
    }

    override fun completionAfterStep(
        score: Int,
        bossPresent: Boolean,
        bossesDefeated: Int,
    ): CompletionDecision {
        if (score != level.wallCount || bossPresent) return CompletionDecision.KeepFlying
        val kind = level.boss
        return if (kind != null && bossesDefeated == 0) CompletionDecision.SpawnBoss(kind) else CompletionDecision.Win
    }
}

/**
 * The seeded flight to sunrise: walls generated ever harder, drafts and
 * drifting bands, and a bird every few minutes. It never ends in a win.
 */
internal data class EndlessRules(
    private val start: GameMode.Endless,
    private val dawnSeconds: Float,
    private val elapsedDawn: Double,
    val nextBossAt: Float,
    private val bossPending: Boolean = false,
    private val lastGapHadGust: Boolean = false,
) : ModeRules() {
    init {
        require(dawnSeconds > 0f)
    }

    val dawnClock: Float get() = elapsedDawn.toFloat()

    override val opening: ModeOpening
        get() =
            when {
                start.opener != null -> ModeOpening.Layout(WorldLayout(boss = start.opener))
                start.sunrise > 0 -> ModeOpening.GenerateWalls(this)
                else -> ModeOpening.Layout(WorldLayout(introWalls()))
            }

    override fun progress(flight: FlightProgress): Float = daylightProgress()

    private fun daylightProgress(): Float = (dawnClock / dawnSeconds).coerceIn(0f, 1f)

    override fun baseSpeed(flight: FlightProgress): Float = 110f + 100f * daylightProgress()

    override fun secondsToDawn(): Int = kotlin.math.ceil((dawnSeconds - dawnClock).coerceAtLeast(0f)).toInt()

    override fun beforeStep(
        bossPresent: Boolean,
        dt: Float,
    ): EndlessRules = if (bossPresent) this else copy(elapsedDawn = elapsedDawn + dt)

    override fun afterBossDefeated(
        score: Int,
        bossesDefeated: Int,
    ): BossReward = BossReward.Reschedule(score + BOSS_BONUS, this)

    fun scheduleBoss(roll: Float): EndlessRules = copy(nextBossAt = dawnClock + bossInterval(roll))

    override fun afterStep(
        facts: StepFacts,
        dt: Float,
    ): ModeStep {
        if (facts.bossPresent) return ModeStep.Apply(this)
        if (bossPending || dawnClock >= nextBossAt) {
            return if (facts.allWallsScored) {
                summon(false, facts.bossesDefeated, clearSky = false)
            } else {
                ModeStep.Apply(if (bossPending) this else copy(bossPending = true))
            }
        }
        return if (needsWall(facts.lastWall)) ModeStep.FillSky(this, facts.lastWall) else ModeStep.Apply(this)
    }

    fun gustChance(): Float = if (dawnClock < 25f) 0f else 0.06f + 0.10f * daylightProgress()

    private fun driftChance(): Float = if (dawnClock < 60f) 0f else 0.12f + 0.23f * daylightProgress()

    /** Decides which bird enters the sky. Immediate summons also clear the obstacles and pulses. */
    fun summon(
        bossPresent: Boolean,
        bossesDefeated: Int,
        kind: BossKind? = null,
        clearSky: Boolean = true,
    ): ModeStep.Apply {
        if (bossPresent) return ModeStep.Apply(this)
        val nextBoss = kind ?: BossKind.entries[min(bossesDefeated, BossKind.entries.lastIndex)]
        return ModeStep.Apply(copy(bossPending = false), CompletionDecision.SpawnBoss(nextBoss, clearSky))
    }

    private fun introWalls(): List<WallPlacement> =
        listOf(350f, 392f, 328f).mapIndexed { index, center -> WallPlacement(340f + index * 400f, center) }

    fun nextWall(lastWall: WallAnchor?): WallPlan? {
        if (!needsWall(lastWall)) return null
        return WallPlan(
            lastWall ?: WallAnchor(Playfield.WIDTH - 230f, 350f),
            daylightProgress(),
            gustChance = if (lastGapHadGust) 0f else gustChance(),
            driftChance = driftChance(),
        )
    }

    fun withWallPlaced(placement: WallPlacement): EndlessRules = copy(lastGapHadGust = placement.gust != null)

    private fun needsWall(lastWall: WallAnchor?): Boolean = lastWall == null || lastWall.x < Playfield.WIDTH + 560f

    companion object {
        const val DEFAULT_DAWN_SECONDS = 300f
        const val BOSS_BONUS = 5
        const val BOSS_MIN_INTERVAL = 120f
        const val BOSS_MAX_INTERVAL = 180f

        fun start(
            mode: GameMode.Endless,
            dawnSeconds: Float,
            firstBossRoll: Float,
        ): EndlessRules {
            // Keep the accumulated clock in double precision and sample difficulty from its float view.
            val elapsedDawn = mode.sunrise * dawnSeconds.toDouble() / 100
            return EndlessRules(mode, dawnSeconds, elapsedDawn, elapsedDawn.toFloat() + bossInterval(firstBossRoll))
        }

        private fun bossInterval(roll: Float): Float = BOSS_MIN_INTERVAL + roll * (BOSS_MAX_INTERVAL - BOSS_MIN_INTERVAL)
    }
}

/** Every bird in order on one life, with only the walls introduced by the birds. */
internal data class RushRules(
    val breather: Float = OPENING_SECONDS,
) : ModeRules() {
    override fun progress(flight: FlightProgress): Float = birdsCleared(flight) / BossKind.entries.size

    // Keep the original pace through the first three birds and hold it from Storm Crow on.
    override fun baseSpeed(flight: FlightProgress): Float =
        110f + 100f * (birdsCleared(flight) / EnrageableBoss.STORM_CROW.rank).coerceAtMost(1f)

    private fun birdsCleared(flight: FlightProgress): Float {
        val partial = flight.bossHealth?.let { flight.bossDamage.toFloat() / it } ?: 0f
        return flight.bossesDefeated + partial
    }

    override fun afterBossDefeated(
        score: Int,
        bossesDefeated: Int,
    ): BossReward = BossReward.Apply(bossesDefeated, copy(breather = BREATHER_SECONDS))

    override fun afterStep(
        facts: StepFacts,
        dt: Float,
    ): ModeStep {
        if (facts.bossPresent) return ModeStep.Apply(this)
        if (facts.bossesDefeated == BossKind.entries.size) return ModeStep.Apply(this, CompletionDecision.Win)
        val next = copy(breather = breather - dt)
        val decision =
            if (next.breather <= 0f) CompletionDecision.SpawnBoss(BossKind.entries[facts.bossesDefeated]) else CompletionDecision.KeepFlying
        return ModeStep.Apply(next, decision)
    }

    companion object {
        const val OPENING_SECONDS = 1f
        const val BREATHER_SECONDS = 2.5f
    }
}

/** A fixed practice layout: laid out once, never spawning or winning. */
internal class PracticeRules(
    private val practice: GameMode.Practice,
) : ModeRules() {
    override val opening =
        ModeOpening.Layout(
            WorldLayout(
                practice.walls
                    .sortedBy { it.x }
                    .map { WallPlacement(it.x, it.center, openingHeight = it.openingHeight, opened = it.opened) },
            ),
        )

    // Practice stays at dusk: it has no sunrise and nothing to clear.
    override fun progress(flight: FlightProgress): Float = 0f

    override fun baseSpeed(flight: FlightProgress): Float = practice.speed
}
