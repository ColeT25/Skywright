package com.skywright.game

import kotlin.math.abs
import kotlin.random.Random

/**
 * Everything about one run that changes as it plays: the moth, the sky, the
 * score and the clock. [GameCore] is the engine that plays the run; the world
 * is its state, made with it and gone with it. Clients read the world; only
 * the core changes it.
 */
class World internal constructor(
    /** The run's gameplay random source, made from its seed. */
    internal val random: Random,
    /** The state only this run's mode keeps, such as Endless's boss timer. */
    internal val modeState: ModeState,
) {
    var phase = GamePhase.READY
        internal set
    val moth = Moth()
    var score = 0
        internal set
    var bossesDefeated = 0
        internal set
    internal var flightSeconds = 0.0

    /** Seconds this run has flown. It stops only while the run is paused. */
    val flightTime: Float get() = flightSeconds.toFloat()

    /** Endless only: seconds flown toward dawn, which wait while a boss is in the sky; 0 in other modes. */
    internal val dawnClock: Float get() = (modeState as? ModeState.Endless)?.dawnClock?.toFloat() ?: 0f
    var distanceTravelled = 0f
        internal set
    var boss: BossFight? = null
        internal set

    internal val wallList = mutableListOf<Wall>()
    internal val gustList = mutableListOf<WindGust>()
    internal val pulseList = mutableListOf<Pulse>()
    internal val sparkList = mutableListOf<Spark>()

    // Clients read these lists; only the core adds to or removes from them.
    val walls: List<Wall> get() = wallList
    val gusts: List<WindGust> get() = gustList
    val pulses: List<Pulse> get() = pulseList
    val sparks: List<Spark> get() = sparkList

    /** What has happened since a client last took events; only the core and its boss add to it. */
    internal val events = mutableListOf<GameEvent>()
    internal var nextWallId = 0

    /** Endless only: dawn-clock time at which the next boss is due; 0 in other modes. */
    internal val nextBossAt: Float get() = (modeState as? ModeState.Endless)?.nextBossAt ?: 0f

    // Visual-only state, kept here until it moves out of the simulation: the aim
    // guide's line and fade, and the random source sparks draw from so tuning
    // them never changes the gameplay stream in [random].
    var guideY = 350f
        internal set
    var guideLife = 0f
        internal set
    internal val effectsRandom = Random(EFFECTS_SEED)

    /** The earliest visible wall still closed, which a burst would aim for. */
    fun targetWall(): Wall? =
        wallList.firstOrNull {
            it.x > GameCore.BIRD_X + GameCore.BIRD_RADIUS && it.x <= GameCore.WIDTH && it.gapCenter == null
        }

    /** Walls come first; the boss is the target once no closed wall is in view. */
    fun bossTarget(): BossFight? = boss?.takeIf { targetWall() == null && it.hittable() }

    fun canFire(): Boolean =
        phase == GamePhase.PLAYING && moth.shotCooldown <= 0f && pulseList.isEmpty() &&
            (targetWall()?.let { !it.pulsePending } ?: (bossTarget() != null))

    /** Where the aim line ends, or null when nothing can be targeted. */
    fun aimX(): Float? = targetWall()?.x ?: bossTarget()?.let { it.x - it.radius }

    fun aimAligned(): Boolean =
        targetWall()?.let { abs(moth.y - it.weakCenter) <= it.weakHalfHeight }
            ?: bossTarget()?.aligned(moth.y)
            ?: false

    fun activeGust(): WindGust? = gustList.firstOrNull { GameCore.BIRD_X >= it.x && GameCore.BIRD_X <= it.x + it.width }

    /** Ends the run in a win. */
    internal fun win() {
        moth.cancelHold()
        phase = GamePhase.WON
        events += GameEvent.WIN
    }

    /** Brings a [kind] of bird into the sky, reporting what it does to this run's events. */
    internal fun spawnBoss(kind: BossKind) {
        boss = BossFight(kind, events::add)
    }

    /** Adds a wall from a level or boss gauntlet, with its optional preceding draft. */
    internal fun addAuthoredWall(
        wall: LevelWall,
        openingHeight: Float,
    ) {
        val id = nextWallId++
        wallList +=
            Wall(
                id,
                wall.x,
                baseCenter = wall.center,
                weakHalfHeight = openingHeight / 2f - 2f,
                openingHeight = openingHeight,
                movement = wall.movement,
            )
        if (wall.wind != 0) {
            val x = wall.x - GameCore.GUST_RECOVERY_DISTANCE - GameCore.GUST_WIDTH
            gustList += WindGust(x, GameCore.GUST_WIDTH, wall.wind, id)
        }
    }

    /** Test setup: replaces the walls in the sky with [replacements]. */
    internal fun replaceWalls(vararg replacements: Wall) {
        wallList.clear()
        wallList += replacements
    }

    /** Test setup: adds a draft to the sky. */
    internal fun addGust(gust: WindGust) {
        gustList += gust
    }

    private companion object {
        const val EFFECTS_SEED = 7
    }
}

/** The moth: where it is, how it moves, and what the player's input is doing to it. */
class Moth internal constructor() {
    var y = 350f
        internal set
    var vy = 0f
        internal set
    var gliding = false
        internal set
    var shotCooldown = 0f
        internal set
    var glideBoost = 0f
        internal set
    internal var pressed = false
    internal var pressTime = 0f

    /** Lets go of any hold in progress without firing. */
    internal fun cancelHold() {
        pressed = false
        pressTime = 0f
        gliding = false
    }
}

/** The state only one mode keeps during a run. */
internal sealed class ModeState {
    class Endless : ModeState() {
        /** Seconds flown toward dawn. It starts at the chosen sunrise and waits while a boss is in the sky. */
        var dawnClock = 0.0

        /** Dawn-clock time at which the next boss is due. */
        var nextBossAt = 0f

        /** A boss is due and waits for the walls in the sky to clear. */
        var bossPending = false

        /** Drafts never come two gaps in a row. */
        var lastGapHadGust = false
    }

    class Rush : ModeState() {
        /** The pause before the next bird. */
        var breather = 0f
    }

    data object None : ModeState()
}
