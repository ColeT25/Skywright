package com.skywright.game

import kotlin.math.abs
import kotlin.random.Random

/** The sky at the start of a flight, before any input or simulation steps. */
internal data class WorldLayout(
    val walls: List<WallPlacement> = emptyList(),
    val boss: OpeningBoss? = null,
)

internal data class WallPlacement(
    val x: Float,
    val center: Float,
    val weakHalfHeight: Float = 80f,
    val openingHeight: Float = 164f,
    val opened: Boolean = false,
    val movement: WallMovement = WallMovement.Stationary,
    val driftPhase: Float = 0f,
    val gust: GustPlacement? = null,
) {
    companion object {
        fun authored(
            wall: LevelWall,
            openingHeight: Float,
        ): WallPlacement =
            WallPlacement(
                wall.x,
                wall.center,
                weakHalfHeight = openingHeight / 2f - 2f,
                openingHeight = openingHeight,
                movement = wall.movement,
                gust =
                    if (wall.wind == 0) {
                        null
                    } else {
                        GustPlacement(wall.x - GameCore.GUST_RECOVERY_DISTANCE - GameCore.GUST_WIDTH, wall.wind)
                    },
            )
    }
}

internal data class GustPlacement(
    val x: Float,
    val direction: Int,
)

/**
 * The shared simulation state for one flight. The engine and mode rules drive
 * the flight, and the world keeps the relationships between its entities intact.
 */
class World internal constructor(
    layout: WorldLayout = WorldLayout(),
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

    var distanceTravelled = 0f
        internal set
    var boss: BossFight? = null
        internal set

    private val wallList = mutableListOf<Wall>()
    private val gustList = mutableListOf<WindGust>()
    private val pulseList = mutableListOf<Pulse>()
    private val sparkList = mutableListOf<Spark>()

    // Clients read these lists; only the core adds to or removes from them.
    val walls: List<Wall> get() = wallList
    val gusts: List<WindGust> get() = gustList
    val pulses: List<Pulse> get() = pulseList
    val sparks: List<Spark> get() = sparkList

    private val events = mutableListOf<GameEvent>()
    private var nextWallId = 0

    // Visual-only state, kept here until it moves out of the simulation: the aim
    // guide's line and fade, and the random source sparks draw from so tuning
    // them never changes the gameplay stream.
    var guideY = 350f
        internal set
    var guideLife = 0f
        internal set
    internal val effectsRandom = Random(EFFECTS_SEED)

    init {
        layout.walls.forEach(::addWall)
        layout.boss?.let { opener ->
            spawnBoss(opener.kind)
            if (opener is OpeningBoss.Enraged) checkNotNull(boss).provoke()
        }
    }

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
        recordEvent(GameEvent.WIN)
    }

    internal fun takeEvents(): List<GameEvent> = events.toList().also { events.clear() }

    internal fun recordEvent(event: GameEvent) {
        events += event
    }

    /** Brings a [kind] of bird into the sky, reporting what it does to this run's events. */
    internal fun spawnBoss(kind: BossKind) {
        boss = BossFight(kind, ::recordEvent)
    }

    /** Adds a wall and links its optional preceding draft to the same wall ID. */
    internal fun addWall(placement: WallPlacement) {
        val id = nextWallId
        val gust = placement.gust?.let { WindGust(it.x, GameCore.GUST_WIDTH, it.direction, id) }
        wallList +=
            Wall(
                id,
                placement.x,
                gapCenter = if (placement.opened) placement.center else null,
                baseCenter = placement.center,
                weakHalfHeight = placement.weakHalfHeight,
                openingHeight = placement.openingHeight,
                movement = placement.movement,
                driftPhase = placement.driftPhase,
            )
        if (gust != null) addGust(gust)
        nextWallId++
    }

    internal fun addBossGust(
        x: Float,
        direction: Int,
    ) {
        addGust(WindGust(x, GameCore.GUST_WIDTH, direction, nextWallId))
    }

    internal fun addPulse(
        target: Wall?,
        x: Float,
        y: Float,
    ) {
        check(pulseList.isEmpty())
        check(target == null || target in wallList)
        target?.pulsePending = true
        pulseList += Pulse(target?.id ?: GameCore.BOSS_TARGET, x, y)
    }

    internal fun removePulse(pulse: Pulse) {
        check(pulseList.remove(pulse))
        if (pulse.targetId != GameCore.BOSS_TARGET) {
            wallList.first { it.id == pulse.targetId }.pulsePending = false
        }
    }

    internal fun addSpark(spark: Spark) {
        sparkList += spark
    }

    internal fun removeExpiredSparks() {
        sparkList.removeAll { it.life <= 0f }
    }

    internal fun removeSpentObstacles(offscreenX: Float) {
        wallList.removeAll { !it.pulsePending && it.x + GameCore.WALL_WIDTH < offscreenX }
        gustList.removeAll { it.x + it.width < offscreenX || it.strength <= 0f }
    }

    /** Clears the obstacles and the in-flight shot before an immediate boss summon. */
    internal fun clearSky() {
        pulseList.firstOrNull()?.let(::removePulse)
        wallList.clear()
        gustList.clear()
    }

    /** Test setup: replaces the walls in the sky with [replacements]. */
    internal fun replaceWalls(vararg replacements: Wall) {
        pulseList.firstOrNull { it.targetId != GameCore.BOSS_TARGET }?.let(::removePulse)
        wallList.clear()
        wallList += replacements
    }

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
