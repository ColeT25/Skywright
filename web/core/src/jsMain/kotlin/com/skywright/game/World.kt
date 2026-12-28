package com.skywright.game

import kotlin.math.min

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
    val closing: WallClosing? = null,
) {
    companion object {
        /** Room to recover between the end of a draft and the next wall. */
        const val GUST_RECOVERY_DISTANCE = 350f

        /** The least recovery room an authored wall may ask for. */
        const val MIN_GUST_RECOVERY_DISTANCE = 150f

        /** Places an authored [wall], whose doorway is [defaultOpeningHeight] tall unless the wall sets its own. */
        fun authored(
            wall: LevelWall,
            defaultOpeningHeight: Float,
        ): WallPlacement {
            val openingHeight = wall.openingHeight ?: defaultOpeningHeight
            return WallPlacement(
                wall.x,
                wall.center,
                weakHalfHeight = openingHeight / 2f - 2f,
                openingHeight = openingHeight,
                movement = wall.movement,
                gust =
                    if (wall.wind == 0) {
                        null
                    } else {
                        GustPlacement(wall.x - wall.windRecovery - WindGust.DEFAULT_WIDTH, wall.wind)
                    },
                closing = wall.closing,
            )
        }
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
internal class World(
    layout: WorldLayout = WorldLayout(),
) {
    var phase = GamePhase.READY
        private set
    val moth = Moth()
    var score = 0
        private set
    var bossesDefeated = 0
        private set
    private var flightSeconds = 0.0

    /** Seconds this run has flown. It stops only while the run is paused. */
    val flightTime: Float get() = flightSeconds.toFloat()

    var distanceTravelled = 0f
        private set
    var boss: BossFight? = null
        private set

    private val wallList = mutableListOf<Wall>()
    private val gustList = mutableListOf<WindGust>()

    val walls: List<Wall> get() = wallList
    val gusts: List<WindGust> get() = gustList

    /** The burst in flight; only one flies at a time. */
    var pulse: Pulse? = null
        private set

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
            it.x > Moth.X + Moth.RADIUS && it.x <= Playfield.WIDTH && it.gapCenter == null
        }

    /** Walls come first; the boss is the target once no closed wall is in view. */
    private fun shotTarget(): PulseTarget? = targetWall() ?: boss?.takeIf { it.hittable() }

    fun canFire(): Boolean = phase == GamePhase.PLAYING && moth.shotCooldown <= 0f && pulse == null && shotTarget() != null

    fun aimTarget(): AimTarget? = shotTarget()?.aimFrom(moth.y)

    /** True while the burst in flight is aimed at [wall], which keeps the wall in the sky until it lands. */
    fun isPulseTarget(wall: Wall): Boolean = pulse?.target === wall

    /** Launches a burst from the moth at the current target. Returns false if the moth can't fire. */
    fun fire(): Boolean {
        if (!canFire()) return false
        pulse = Pulse(checkNotNull(shotTarget()), Moth.X + 14f, moth.y)
        moth.startRecharge()
        return true
    }

    fun endPulse() {
        pulse = null
    }

    /** Current aim and shot state, independent of whether the client is showing the aim guide. */
    fun aimState(): AimState {
        val flying = pulse?.let { PulseView(it.x, it.y) }
        val cooldown = moth.shotCooldown
        val status =
            when {
                flying != null -> ShotStatus.IN_FLIGHT
                cooldown > 0f -> ShotStatus.RECHARGING
                else -> ShotStatus.READY
            }
        return AimState(aimTarget(), canFire(), status, moth.shotCharge, flying)
    }

    /**
     * How fast the sky scrolls from this mode's [baseSpeed]. An enraged bird whips it
     * past faster, carrying its drafts with it; a bird's intermission holds it to a
     * pace its gauntlet can be flown at; and gliding adds the moth's boost on top.
     */
    fun scrollSpeed(baseSpeed: Float): Float {
        val bird = boss
        val paced =
            if (bird?.inIntermission == true) {
                min(baseSpeed, bird.retreat?.maxBaseSpeed ?: BossFight.GAUNTLET_MAX_BASE_SPEED)
            } else {
                baseSpeed * (1f + ENRAGED_SCROLL * (bird?.fury ?: 0f))
            }
        return paced + moth.glideBoost
    }

    fun allWallsScored(): Boolean = wallList.all { it.scored }

    /** Where the next generated wall continues from. */
    fun lastWallAnchor(): WallAnchor? = wallList.lastOrNull()?.let { WallAnchor(it.x, it.baseCenter) }

    /** True when the moth has left the sky or touched a wall, a bird or a blast. */
    fun mothCrashed(): Boolean {
        val y = moth.y
        val radius = Moth.RADIUS
        val x = Moth.X
        return y - radius < Playfield.TOP || y + radius > Playfield.BOTTOM ||
            wallList.any { hitsWall(y, it.x, it.opening) } ||
            boss?.let { it.touches(x, y, radius) || it.shotHits(x, y, radius) } == true
    }

    /** Runs the flight clock and the moth's recharge, hold and velocity for this step. */
    fun advanceClocks(dt: Float) {
        flightSeconds += dt
        moth.advance(dt)
    }

    /**
     * Moves the moth on its velocity and the wind, returning that wind. It samples
     * halfway through the [scroll], so the boss feels the same wind this step.
     */
    fun moveMoth(
        scroll: Float,
        dt: Float,
    ): Float {
        val wind = windPushAt(gustList, Moth.X + scroll / 2f)
        moth.moveBy((moth.vy + wind * WindGust.FULL_PUSH_SPEED) * dt)
        return wind
    }

    fun scrollSky(
        scroll: Float,
        dt: Float,
    ) {
        distanceTravelled += scroll
        wallList.forEach { it.advance(scroll, dt) }
        gustList.forEach { it.advance(scroll, dt) }
    }

    /**
     * Flies the bird for this step, in the [wind] the moth feels, and returns what
     * it did, or null if there's no bird. A furious bird's roar blows drafts away,
     * and a bird leaving for its gauntlet sends the gauntlet's walls in.
     */
    fun stepBoss(
        dt: Float,
        wind: Float,
    ): BossStep? {
        val bird = boss ?: return null
        if (bird.enraged && !bird.inIntermission) gustList.forEach { it.disperse() }
        val step = bird.update(dt, moth.y, wind.compareTo(0f))
        val retreat = bird.retreat
        if (step.opensGauntlet && retreat != null) retreat.walls.forEach { addWall(WallPlacement.authored(it, retreat.openingHeight)) }
        return step
    }

    /**
     * Flies the burst on and lets its target receive it, returning what happened,
     * or null if no burst is flying. Anything but [PulseResult.InFlight] ends it.
     */
    fun advancePulse(dt: Float): PulseResult? {
        val flying = pulse ?: return null
        flying.advance(dt)
        val result = flying.target.receivePulse(flying.x, flying.y)
        if (result != PulseResult.InFlight) endPulse()
        return result
    }

    /** Holds the moth inside the sky, for a flight that can't crash. */
    fun keepMothInSky() {
        moth.keepWithin(Playfield.TOP + Moth.RADIUS, Playfield.BOTTOM - Moth.RADIUS)
    }

    /**
     * Scores every wall the moth has just cleared, returning the points earned. A
     * gauntlet's walls earn nothing, but clearing the last one ends the gauntlet.
     */
    fun scoreClearedWalls(): Int {
        val gauntlet = boss?.takeIf { it.state == BossState.GAUNTLET }
        val cleared = wallList.count { it.scoreIfCleared() }
        val points = if (gauntlet == null) cleared else 0
        score += points
        if (gauntlet != null && allWallsScored()) gauntlet.finishGauntlet()
        return points
    }

    /** Settles the score on the [total] a mode's rules award, which can only raise it. */
    fun awardScore(total: Int) {
        check(total >= score) { "The score can't fall from $score to $total" }
        score = total
    }

    /** Takes a defeated bird out of the sky once it has tumbled out of view. Returns whether it did. */
    fun retireBossIfGone(): Boolean {
        if (boss?.gone != true) return false
        boss = null
        bossesDefeated++
        return true
    }

    /** Starts the flight. Returns false if it has already started; clients may ask at any time. */
    fun begin(): Boolean {
        if (phase != GamePhase.READY) return false
        phase = GamePhase.PLAYING
        return true
    }

    /** Pauses the flight and lets go of any hold. Returns false if it isn't flying; clients may ask at any time. */
    fun pause(): Boolean {
        if (phase != GamePhase.PLAYING) return false
        moth.cancelHold()
        phase = GamePhase.PAUSED
        return true
    }

    /** Carries on after a pause. Returns false if the flight isn't paused; clients may ask at any time. */
    fun resume(): Boolean {
        if (phase != GamePhase.PAUSED) return false
        phase = GamePhase.PLAYING
        return true
    }

    /** Starts counting a press, which becomes a glide once it's held long enough. */
    fun beginHold() {
        moth.beginHold()
    }

    /** Lets go of any hold in progress without firing. */
    fun releaseHold() {
        moth.cancelHold()
    }

    /** Flaps the moth. Returns false if the flight isn't underway. */
    fun flap(): Boolean {
        if (phase != GamePhase.PLAYING) return false
        moth.flap()
        return true
    }

    /** Ends the run in a win. Only a flight underway can end, so anything else is a bug in the engine. */
    fun win() {
        check(phase == GamePhase.PLAYING) { "Can't win a flight that is $phase" }
        moth.cancelHold()
        phase = GamePhase.WON
    }

    /** Ends the run in a crash. Only a flight underway can end, so anything else is a bug in the engine. */
    fun crash() {
        check(phase == GamePhase.PLAYING) { "Can't crash a flight that is $phase" }
        moth.cancelHold()
        phase = GamePhase.OVER
    }

    /** Brings a [kind] of bird into the sky, which must have no bird in it. */
    fun spawnBoss(kind: BossKind) {
        check(boss == null) { "Can't bring in ${kind.id} while ${boss?.kind?.id} is flying" }
        boss = BossFight(kind)
    }

    /** Adds a wall and its optional preceding draft. Walls stay in flight order, nearest first. */
    fun addWall(placement: WallPlacement) {
        val last = wallList.lastOrNull()
        check(last == null || last.x <= placement.x) { "A wall at ${placement.x} can't follow one at ${last?.x}" }
        wallList +=
            Wall(
                placement.x,
                gapCenter = if (placement.opened) placement.center else null,
                baseCenter = placement.center,
                weakHalfHeight = placement.weakHalfHeight,
                openingHeight = placement.openingHeight,
                movement = placement.movement,
                driftPhase = placement.driftPhase,
                closing = placement.closing,
            )
        placement.gust?.let { addGust(WindGust(it.x, WindGust.DEFAULT_WIDTH, it.direction)) }
    }

    /** Raises a draft just past the edge of the sky, blowing the way the core chose. */
    fun addBossGust(direction: Int) {
        addGust(WindGust(Playfield.WIDTH + 20f, WindGust.DEFAULT_WIDTH, direction))
    }

    /** Removes faded drafts, and walls and drafts past [OFFSCREEN_X]. A burst's target stays until it lands. */
    fun removeSpentObstacles() {
        wallList.removeAll { !isPulseTarget(it) && it.x + Wall.WIDTH < OFFSCREEN_X }
        gustList.removeAll { it.x + it.width < OFFSCREEN_X || it.strength <= 0f }
    }

    /** Clears the obstacles and the in-flight shot before an immediate boss summon. */
    fun clearSky() {
        endPulse()
        wallList.clear()
        gustList.clear()
    }

    fun addGust(gust: WindGust) {
        gustList += gust
    }

    companion object {
        /** Walls and drafts wholly left of this are gone for good. */
        const val OFFSCREEN_X = -40f
        const val ENRAGED_SCROLL = 0.6f
    }
}
