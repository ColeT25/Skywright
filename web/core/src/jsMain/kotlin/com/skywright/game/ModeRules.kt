package com.skywright.game

import kotlin.math.min
import kotlin.random.Random

/**
 * How one mode plays: the strategy [GameCore] consults wherever modes differ.
 * Each flight gets its own rules and mode-specific state. The core handles
 * shared mechanics and asks the rules about mode-specific decisions.
 */
internal sealed class ModeRules {
    /** The walls, drafts and bird in the sky when the world is created. */
    open val initialLayout: WorldLayout get() = WorldLayout()

    /** How far through the flight the run is, from 0 to 1. */
    abstract fun progress(world: World): Float

    /** How fast the walls scroll, before an enraged bird or a glide adds to it. */
    abstract fun baseSpeed(world: World): Float

    /** Walls cleared plus the fraction of the way to the next authored wall; levels only. */
    open fun wallProgress(world: World): Float = world.score.toFloat()

    /** Seconds left until dawn; Endless only. */
    open fun secondsToDawn(): Int = 0

    /** Runs at the start of every step, before anything moves. */
    open fun beforeStep(
        bossPresent: Boolean,
        dt: Float,
    ) {}

    /** Runs when a defeated bird has tumbled out of view. */
    open fun afterBossDefeated(world: World) {}

    /** Runs at the end of every step that did not end in a crash: what comes next, and whether the run is won. */
    abstract fun afterStep(
        world: World,
        dt: Float,
    )

    companion object {
        fun of(
            mode: GameMode,
            dawnSeconds: Float,
            random: Random,
        ): ModeRules =
            when (mode) {
                is GameMode.Level -> LevelRules(mode.level)
                is GameMode.Endless -> EndlessRules(mode, dawnSeconds, random)
                GameMode.BossRush -> RushRules()
                is GameMode.Practice -> PracticeRules(mode)
            }
    }
}

/** An authored level: its walls and drafts, then its bird if it has one. */
internal class LevelRules(
    private val level: FlightLevel,
) : ModeRules() {
    override val initialLayout = WorldLayout(level.walls.map { WallPlacement.authored(it, level.openingHeight) })

    override fun progress(world: World): Float {
        val bossHealth = level.boss?.health ?: 0
        val bossDamage = if (world.bossesDefeated > 0) bossHealth else world.boss?.damage ?: 0
        return (world.score + bossDamage).toFloat() / (level.wallCount + bossHealth)
    }

    override fun baseSpeed(world: World): Float = level.speed

    override fun wallProgress(world: World): Float {
        val plannedWalls = level.walls
        val nextWall = plannedWalls.getOrNull(world.score) ?: return world.score.toFloat()
        val clearOffset = GameCore.WALL_WIDTH + GameCore.BIRD_RADIUS - GameCore.BIRD_X
        val start = plannedWalls.getOrNull(world.score - 1)?.let { it.x + clearOffset } ?: 0f
        val end = nextWall.x + clearOffset
        return world.score + ((world.distanceTravelled - start) / (end - start)).coerceIn(0f, 1f)
    }

    override fun afterStep(
        world: World,
        dt: Float,
    ) = afterStep(world.score, world.boss != null, world.bossesDefeated, world::spawnBoss, world::win)

    fun afterStep(
        score: Int,
        bossPresent: Boolean,
        bossesDefeated: Int,
        spawnBoss: (BossKind) -> Unit,
        win: () -> Unit,
    ) {
        if (score != level.wallCount || bossPresent) return
        val kind = level.boss
        if (kind != null && bossesDefeated == 0) spawnBoss(kind) else win()
    }
}

/**
 * The seeded flight to sunrise: walls generated ever harder, drafts and
 * drifting bands, and a bird every few minutes. It never ends in a win.
 */
internal class EndlessRules(
    start: GameMode.Endless,
    private val dawnSeconds: Float,
    private val random: Random,
) : ModeRules() {
    init {
        require(dawnSeconds > 0f)
    }

    // Accumulate in double precision and expose the same float clock the simulation uses for difficulty.
    private var elapsedDawn = start.sunrise * dawnSeconds.toDouble() / 100
    val dawnClock: Float get() = elapsedDawn.toFloat()
    var nextBossAt = dawnClock + bossInterval()
        private set
    private var bossPending = false
    private var lastGapHadGust = false

    override val initialLayout =
        when {
            start.opener != null -> WorldLayout(boss = start.opener)
            elapsedDawn > 0.0 -> WorldLayout(buildList { fillSky(null) { add(it) } })
            else -> WorldLayout(introWalls())
        }

    override fun progress(world: World): Float = daylightProgress()

    private fun daylightProgress(): Float = (dawnClock / dawnSeconds).coerceIn(0f, 1f)

    override fun baseSpeed(world: World): Float = baseSpeed()

    fun baseSpeed(): Float = 110f + 100f * daylightProgress()

    override fun secondsToDawn(): Int = kotlin.math.ceil((dawnSeconds - dawnClock).coerceAtLeast(0f)).toInt()

    override fun beforeStep(
        bossPresent: Boolean,
        dt: Float,
    ) {
        // The dawn clock waits while a boss is in the sky.
        if (!bossPresent) elapsedDawn += dt
    }

    override fun afterBossDefeated(world: World) {
        world.score += GameCore.BOSS_BONUS
        nextBossAt = dawnClock + bossInterval()
    }

    override fun afterStep(
        world: World,
        dt: Float,
    ) {
        if (world.boss != null) return
        if (!bossPending && dawnClock >= nextBossAt) bossPending = true
        if (bossPending) {
            // Walls already in the sky clear out before the boss arrives.
            if (world.walls.all { it.scored }) spawnBoss(world)
            return
        }
        fillSky(world.walls.lastOrNull(), world::addWall)
    }

    fun gustChance(): Float = if (dawnClock < 25f) 0f else 0.06f + 0.10f * daylightProgress()

    private fun driftChance(): Float = if (dawnClock < 60f) 0f else 0.12f + 0.23f * daylightProgress()

    /** Clears the sky and brings a boss in right away. */
    fun summon(
        world: World,
        kind: BossKind = nextBossKind(world),
    ) {
        if (world.boss != null) return
        world.clearSky()
        spawnBoss(world, kind)
    }

    private fun spawnBoss(
        world: World,
        kind: BossKind = nextBossKind(world),
    ) {
        bossPending = false
        world.spawnBoss(kind)
    }

    /** Endless bosses escalate from the owl to the raven, then stay at the raven. */
    private fun nextBossKind(world: World): BossKind = BossKind.entries[min(world.bossesDefeated, BossKind.entries.lastIndex)]

    private fun bossInterval(): Float =
        GameCore.BOSS_MIN_INTERVAL + random.nextFloat() * (GameCore.BOSS_MAX_INTERVAL - GameCore.BOSS_MIN_INTERVAL)

    private fun introWalls(): List<WallPlacement> =
        listOf(350f, 392f, 328f).mapIndexed { index, center -> WallPlacement(340f + index * 400f, center) }

    private fun fillSky(
        lastWall: Wall?,
        addWall: (WallPlacement) -> Unit,
    ) {
        // After a boss the sky is empty, so the next wall starts just off screen.
        var previousX = lastWall?.x ?: (GameCore.WIDTH - 230f)
        var previousCenter = lastWall?.baseCenter ?: 350f
        while (previousX < GameCore.WIDTH + 560f) {
            val progress = daylightProgress()
            val chance = gustChance()
            val gustBeforeWall = chance > 0f && !lastGapHadGust && random.nextFloat() < chance
            val minSpacing =
                if (gustBeforeWall) {
                    GameCore.WALL_WIDTH + GUST_LEAD + GameCore.GUST_WIDTH + GameCore.GUST_RECOVERY_DISTANCE + 4f
                } else {
                    390f
                }
            val spacing = minSpacing + random.nextInt(0, 3) * 18f
            val nextX = previousX + spacing
            val drifting = driftChance().let { it > 0f && random.nextFloat() < it }
            val amplitude = if (drifting) 28f + 30f * progress else 0f
            val center =
                (previousCenter + random.nextInt(-68, 69))
                    .coerceIn(GameCore.TOP + 120f + amplitude, GameCore.BOTTOM - 120f - amplitude)
            val gust =
                if (gustBeforeWall) {
                    GustPlacement(previousX + GameCore.WALL_WIDTH + GUST_LEAD, if (random.nextBoolean()) -1 else 1)
                } else {
                    null
                }
            addWall(
                WallPlacement(
                    nextX,
                    center,
                    weakHalfHeight = 80f - 44f * progress,
                    openingHeight = 164f - 32f * progress,
                    movement = if (drifting) WallMovement.DriftUntilCut(amplitude) else WallMovement.Stationary,
                    driftPhase = if (drifting) random.nextFloat() * 6.283185f else 0f,
                    gust = gust,
                ),
            )
            lastGapHadGust = gustBeforeWall
            previousX = nextX
            previousCenter = center
        }
    }

    private companion object {
        const val GUST_LEAD = 82f
    }
}

/** Every bird in order on one life, with only the walls introduced by the birds. */
internal class RushRules : ModeRules() {
    private var breather = GameCore.RUSH_OPENING

    override fun progress(world: World): Float = birdsCleared(world) / BossKind.entries.size

    // Keep the original pace through the first three birds and hold it for Storm Crow.
    override fun baseSpeed(world: World): Float = 110f + 100f * (birdsCleared(world) / BossKind.entries.lastIndex).coerceAtMost(1f)

    private fun birdsCleared(world: World): Float {
        val partial = world.boss?.let { it.damage.toFloat() / it.kind.health } ?: 0f
        return world.bossesDefeated + partial
    }

    override fun afterBossDefeated(world: World) {
        world.score = world.bossesDefeated
        breather = GameCore.RUSH_BREATHER
    }

    override fun afterStep(
        world: World,
        dt: Float,
    ) {
        if (world.boss != null) return
        if (world.bossesDefeated == BossKind.entries.size) {
            world.win()
            return
        }
        breather -= dt
        if (breather <= 0f) world.spawnBoss(BossKind.entries[world.bossesDefeated])
    }
}

/** A fixed practice layout: laid out once, never spawning or winning. */
internal class PracticeRules(
    private val practice: GameMode.Practice,
) : ModeRules() {
    override val initialLayout =
        WorldLayout(practice.walls.map { WallPlacement(it.x, it.center, openingHeight = it.openingHeight, opened = it.opened) })

    // Practice stays at dusk: it has no sunrise and nothing to clear.
    override fun progress(world: World): Float = 0f

    override fun baseSpeed(world: World): Float = practice.speed

    override fun afterStep(
        world: World,
        dt: Float,
    ) {}
}
