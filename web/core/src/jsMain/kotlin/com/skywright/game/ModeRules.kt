package com.skywright.game

import kotlin.math.min

/**
 * How one mode plays: the strategy [GameCore] consults wherever modes differ.
 * A rules object holds only its mode's settings; everything a run changes,
 * including the state only this mode keeps, lives in the [World]. The core
 * plays what every mode shares (input, flight, bursts, collisions, scoring a
 * wall) and asks the rules about the rest.
 */
internal sealed class ModeRules {
    /** Makes the state only this mode keeps during a run. */
    abstract fun newState(): ModeState

    /** Lays out how a run begins: its first walls, drafts, birds or breather. */
    abstract fun setUp(world: World)

    /** How far through the flight the run is, from 0 to 1. */
    abstract fun progress(world: World): Float

    /** How fast the walls scroll, before an enraged bird or a glide adds to it. */
    abstract fun baseSpeed(world: World): Float

    /** Walls cleared plus the fraction of the way to the next authored wall; levels only. */
    open fun wallProgress(world: World): Float = world.score.toFloat()

    /** Seconds left until dawn; Endless only. */
    open fun secondsToDawn(world: World): Int = 0

    /** Runs at the start of every step, before anything moves. */
    open fun beforeStep(
        world: World,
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
        ): ModeRules =
            when (mode) {
                is GameMode.Level -> LevelRules(mode.level)
                is GameMode.Endless -> EndlessRules(mode, dawnSeconds)
                GameMode.BossRush -> RushRules
                is GameMode.Practice -> PracticeRules(mode)
            }
    }
}

/** An authored level: its walls and drafts, then its bird if it has one. */
internal class LevelRules(
    private val level: FlightLevel,
) : ModeRules() {
    override fun newState(): ModeState = ModeState.None

    override fun setUp(world: World) {
        level.walls.forEach { wall ->
            val id = world.nextWallId++
            world.wallList +=
                Wall(
                    id,
                    wall.x,
                    baseCenter = wall.center,
                    weakHalfHeight = level.openingHeight / 2f - 2f,
                    openingHeight = level.openingHeight,
                    movement = wall.movement,
                )
            if (wall.wind != 0) {
                world.gustList +=
                    WindGust(wall.x - GameCore.GUST_RECOVERY_DISTANCE - GameCore.GUST_WIDTH, GameCore.GUST_WIDTH, wall.wind, id)
            }
        }
    }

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
    ) {
        if (world.score != level.wallCount || world.boss != null) return
        val kind = level.boss
        if (kind != null && world.bossesDefeated == 0) world.spawnBoss(kind) else world.win()
    }
}

/**
 * The seeded flight to sunrise: walls generated ever harder, drafts and
 * drifting bands, and a bird every few minutes. It never ends in a win.
 */
internal class EndlessRules(
    private val start: GameMode.Endless,
    private val dawnSeconds: Float,
) : ModeRules() {
    init {
        require(dawnSeconds > 0f)
    }

    private val World.endless: ModeState.Endless get() = modeState as ModeState.Endless

    override fun newState(): ModeState = ModeState.Endless()

    override fun setUp(world: World) {
        world.endless.dawnClock = start.sunrise * dawnSeconds.toDouble() / 100
        world.endless.nextBossAt = world.dawnClock + bossInterval(world)
        val opener = start.opener
        if (opener != null) {
            summon(world, opener.kind)
            if (opener is OpeningBoss.Enraged) world.boss?.provoke()
        } else if (world.endless.dawnClock > 0.0) {
            // Use the regular generator at the chosen difficulty, without the tutorial walls.
            spawnWalls(world)
        } else {
            addIntroWalls(world)
        }
    }

    override fun progress(world: World): Float = (world.dawnClock / dawnSeconds).coerceIn(0f, 1f)

    override fun baseSpeed(world: World): Float = 110f + 100f * progress(world)

    override fun secondsToDawn(world: World): Int = kotlin.math.ceil((dawnSeconds - world.dawnClock).coerceAtLeast(0f)).toInt()

    override fun beforeStep(
        world: World,
        dt: Float,
    ) {
        // The dawn clock waits while a boss is in the sky.
        if (world.boss == null) world.endless.dawnClock += dt
    }

    override fun afterBossDefeated(world: World) {
        world.score += GameCore.BOSS_BONUS
        world.endless.nextBossAt = world.dawnClock + bossInterval(world)
    }

    override fun afterStep(
        world: World,
        dt: Float,
    ) {
        if (world.boss != null) return
        val state = world.endless
        if (!state.bossPending && world.dawnClock >= state.nextBossAt) state.bossPending = true
        if (state.bossPending) {
            // Walls already in the sky clear out before the boss arrives.
            if (world.wallList.all { it.scored }) spawnBoss(world)
            return
        }
        spawnWalls(world)
    }

    fun gustChance(world: World): Float = if (world.dawnClock < 25f) 0f else 0.06f + 0.10f * progress(world)

    fun driftChance(world: World): Float = if (world.dawnClock < 60f) 0f else 0.12f + 0.23f * progress(world)

    /** Clears the sky and brings a boss in right away. */
    fun summon(
        world: World,
        kind: BossKind = nextBossKind(world),
    ) {
        if (world.boss != null) return
        world.wallList.clear()
        world.gustList.clear()
        world.pulseList.clear()
        spawnBoss(world, kind)
    }

    private fun spawnBoss(
        world: World,
        kind: BossKind = nextBossKind(world),
    ) {
        world.endless.bossPending = false
        world.spawnBoss(kind)
    }

    /** Endless bosses escalate from the owl to the raven, then stay at the raven. */
    private fun nextBossKind(world: World): BossKind = BossKind.entries[min(world.bossesDefeated, BossKind.entries.lastIndex)]

    private fun bossInterval(world: World): Float =
        GameCore.BOSS_MIN_INTERVAL + world.random.nextFloat() * (GameCore.BOSS_MAX_INTERVAL - GameCore.BOSS_MIN_INTERVAL)

    private fun addIntroWalls(world: World) {
        val introCenters = floatArrayOf(350f, 392f, 328f)
        repeat(3) { index ->
            world.wallList += Wall(world.nextWallId++, 340f + index * 400f, baseCenter = introCenters[index])
        }
    }

    private fun spawnWalls(world: World) {
        val state = world.endless
        while ((world.wallList.lastOrNull()?.x ?: 0f) < GameCore.WIDTH + 560f) {
            val progress = progress(world)
            val chance = gustChance(world)
            val gustBeforeWall = chance > 0f && !state.lastGapHadGust && world.random.nextFloat() < chance
            val minSpacing =
                if (gustBeforeWall) {
                    GameCore.WALL_WIDTH + GUST_LEAD + GameCore.GUST_WIDTH + GameCore.GUST_RECOVERY_DISTANCE + 4f
                } else {
                    390f
                }
            val spacing = minSpacing + world.random.nextInt(0, 3) * 18f
            val previousWall = world.wallList.lastOrNull()
            // After a boss the sky is empty, so the next wall starts just off screen.
            val previousX = previousWall?.x ?: (GameCore.WIDTH - 230f)
            val nextX = previousX + spacing
            val previousCenter = previousWall?.baseCenter ?: 350f
            val drifting = driftChance(world).let { it > 0f && world.random.nextFloat() < it }
            val amplitude = if (drifting) 28f + 30f * progress else 0f
            val center =
                (previousCenter + world.random.nextInt(-68, 69))
                    .coerceIn(GameCore.TOP + 120f + amplitude, GameCore.BOTTOM - 120f - amplitude)
            if (gustBeforeWall) {
                world.gustList +=
                    WindGust(
                        previousX + GameCore.WALL_WIDTH + GUST_LEAD,
                        GameCore.GUST_WIDTH,
                        if (world.random.nextBoolean()) -1 else 1,
                        world.nextWallId,
                    )
            }
            world.wallList +=
                Wall(
                    world.nextWallId++,
                    nextX,
                    baseCenter = center,
                    weakHalfHeight = 80f - 44f * progress,
                    openingHeight = 164f - 32f * progress,
                    movement = if (drifting) WallMovement.DriftUntilCut(amplitude) else WallMovement.Stationary,
                    driftPhase = if (drifting) world.random.nextFloat() * 6.283185f else 0f,
                )
            state.lastGapHadGust = gustBeforeWall
        }
    }

    private companion object {
        const val GUST_LEAD = 82f
    }
}

/** Every bird in order on one life, with no walls; won when the last bird falls. */
internal data object RushRules : ModeRules() {
    private val World.rush: ModeState.Rush get() = modeState as ModeState.Rush

    override fun newState(): ModeState = ModeState.Rush()

    override fun setUp(world: World) {
        world.rush.breather = GameCore.RUSH_OPENING
    }

    override fun progress(world: World): Float {
        val partial = world.boss?.let { it.damage.toFloat() / it.kind.health } ?: 0f
        return (world.bossesDefeated + partial) / BossKind.entries.size
    }

    override fun baseSpeed(world: World): Float = 110f + 100f * progress(world)

    override fun afterBossDefeated(world: World) {
        world.score = world.bossesDefeated
        world.rush.breather = GameCore.RUSH_BREATHER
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
        world.rush.breather -= dt
        if (world.rush.breather <= 0f) world.spawnBoss(BossKind.entries[world.bossesDefeated])
    }
}

/** A fixed practice layout: laid out once, never spawning or winning. */
internal class PracticeRules(
    private val practice: GameMode.Practice,
) : ModeRules() {
    override fun newState(): ModeState = ModeState.None

    override fun setUp(world: World) {
        practice.walls.forEach { wall ->
            world.wallList +=
                Wall(
                    world.nextWallId++,
                    wall.x,
                    gapCenter = if (wall.opened) wall.center else null,
                    baseCenter = wall.center,
                    openingHeight = wall.openingHeight,
                )
        }
    }

    // Practice stays at dusk: it has no sunrise and nothing to clear.
    override fun progress(world: World): Float = 0f

    override fun baseSpeed(world: World): Float = practice.speed

    override fun afterStep(
        world: World,
        dt: Float,
    ) {}
}
