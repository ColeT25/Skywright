package com.skywright.game

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class GamePhase { READY, PLAYING, PAUSED, OVER, WON }

enum class GameEvent {
    FLAP,
    FIRE,
    OPEN,
    MISS,
    SCORE,
    HIT,
    WIN,
    BOSS_CRY,
    BOSS_HIT,
    BOSS_DOWN,
    BOSS_CHARGE,
    BOSS_FIRE,
    BOSS_ENRAGE,
    BOSS_PULSE,
}

data class WallOpening(
    val top: Float,
    val bottom: Float,
)

/** Checks the moth circle against the solid part of a wall at its current position. */
internal fun hitsWall(
    mothY: Float,
    wallX: Float,
    opening: WallOpening?,
): Boolean {
    val right = wallX + GameCore.WALL_WIDTH
    return if (opening == null) {
        circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, GameCore.TOP, right, GameCore.BOTTOM)
    } else {
        circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, GameCore.TOP, right, opening.top) ||
            circleRect(GameCore.BIRD_X, mothY, GameCore.BIRD_RADIUS, wallX, opening.bottom, right, GameCore.BOTTOM)
    }
}

private fun circleRect(
    cx: Float,
    cy: Float,
    radius: Float,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
): Boolean {
    val dx = cx - cx.coerceIn(left, right)
    val dy = cy - cy.coerceIn(top, bottom)
    return dx * dx + dy * dy < radius * radius
}

/**
 * A paper wall. Clients read walls; only the core moves, opens and scores them,
 * so the changing properties can be set only from inside the core.
 */
internal class Wall(
    val id: Int,
    x: Float,
    gapCenter: Float? = null,
    pulsePending: Boolean = false,
    scored: Boolean = false,
    openAge: Float = 0f,
    val baseCenter: Float = 350f,
    val weakHalfHeight: Float = 80f,
    val openingHeight: Float = 164f,
    missAge: Float = 0f,
    private val movement: WallMovement = WallMovement.Stationary,
    driftPhase: Float = 0f,
) {
    var x = x
        internal set
    private var cutCenter = gapCenter

    /** The current center of the doorway, if cut. */
    val gapCenter: Float? get() = cutCenter?.let { if (movement is WallMovement.DriftThroughCut) weakCenter else it }

    val opening: WallOpening?
        get() =
            gapCenter?.let { center ->
                val half = openingHeight / 2f
                WallOpening(center - half, center + half)
            }
    var pulsePending = pulsePending
        internal set
    var scored = scored
        internal set
    var openAge = openAge
        internal set
    var missAge = missAge
        internal set
    var driftPhase = driftPhase
        internal set

    val driftAmplitude: Float =
        when (movement) {
            WallMovement.Stationary -> 0f
            is WallMovement.DriftUntilCut -> movement.amplitude
            is WallMovement.DriftThroughCut -> movement.amplitude
        }

    /** Downward speed of an opening that continues to drift after the cut. */
    val openingVelocity: Float?
        get() = if (cutCenter != null && movement is WallMovement.DriftThroughCut) driftVelocity else null

    val driftVelocity: Float get() = driftAmplitude * GameCore.DRIFT_RATE * cos(driftPhase)

    internal fun advance(
        scroll: Float,
        dt: Float,
    ) {
        x -= scroll
        if (cutCenter != null) openAge += dt
        if (cutCenter == null || movement is WallMovement.DriftThroughCut) driftPhase += GameCore.DRIFT_RATE * dt
        missAge = max(0f, missAge - dt)
    }

    internal fun cut(center: Float) {
        cutCenter = center
        openAge = 0f
    }

    /** The center of the target band, which sways when the wall drifts. */
    val weakCenter: Float get() = weakCenterIn(0f)

    fun weakCenterIn(seconds: Float): Float =
        if (driftAmplitude == 0f) {
            baseCenter
        } else {
            baseCenter + driftAmplitude * sin(driftPhase + GameCore.DRIFT_RATE * seconds)
        }

    override fun toString(): String =
        "Wall(id=$id, x=$x, gapCenter=$gapCenter, pulsePending=$pulsePending, scored=$scored, openAge=$openAge, " +
            "baseCenter=$baseCenter, weakHalfHeight=$weakHalfHeight, openingHeight=$openingHeight, missAge=$missAge, " +
            "driftAmplitude=$driftAmplitude, driftPhase=$driftPhase)"
}

/** The moth's air burst, flying toward the wall or bird it [targetId]s. */
internal class Pulse(
    val targetId: Int,
    x: Float,
    val y: Float,
) {
    var x = x
        internal set

    override fun toString(): String = "Pulse(targetId=$targetId, x=$x, y=$y)"
}

/** A cosmetic spark from a burst. */
internal class Spark(
    x: Float,
    y: Float,
    vx: Float,
    vy: Float,
    life: Float,
    val warm: Boolean = false,
) {
    var x = x
        internal set
    var y = y
        internal set
    var vx = vx
        internal set
    var vy = vy
        internal set
    var life = life
        internal set

    override fun toString(): String = "Spark(x=$x, y=$y, vx=$vx, vy=$vy, life=$life, warm=$warm)"
}

private const val GUST_EDGE_WIDTH = 20f

/** A draft lane that pushes the moth up or down while it flies through. */
internal class WindGust(
    x: Float,
    val width: Float,
    val direction: Int,
    val nextWallId: Int,
    strength: Float = 1f,
    dispersing: Boolean = false,
) {
    var x = x
        internal set

    /** Falls from 1 to 0 as an enraged boss's roar blows the draft away. */
    var strength = strength
        internal set
    var dispersing = dispersing
        internal set

    init {
        require(width > 0f && direction in -1..1 && direction != 0)
    }

    /** Signed fraction of the full wind speed at this horizontal position. */
    internal fun pushAt(worldX: Float): Float {
        val distanceFromEdge = min(worldX - x, x + width - worldX)
        val edgeWidth = min(GUST_EDGE_WIDTH, width / 2f)
        val edge = (distanceFromEdge / edgeWidth).coerceIn(0f, 1f)
        // Smoothstep keeps the push and its slope continuous at the edges and at full strength.
        return direction * strength * edge * edge * (3f - 2f * edge)
    }

    override fun toString(): String =
        "WindGust(x=$x, width=$width, direction=$direction, nextWallId=$nextWallId, strength=$strength, dispersing=$dispersing)"
}

/** Opposing drafts cancel before the combined push is limited to full wind strength. */
internal fun windPushAt(
    gusts: List<WindGust>,
    x: Float,
): Float = gusts.fold(0f) { push, gust -> push + gust.pushAt(x) }.coerceIn(-1f, 1f)

internal data class MothMotion(
    val pressTime: Float,
    val gliding: Boolean,
    val glideBoost: Float,
    val vy: Float,
)

/** Advances the hold and flight velocity before this tick samples wind and moves the moth. */
internal fun advanceMothMotion(
    pressed: Boolean,
    pressTime: Float,
    gliding: Boolean,
    glideBoost: Float,
    vy: Float,
    dt: Float,
): MothMotion {
    val nextPressTime = if (pressed && !gliding) pressTime + dt else pressTime
    val startsGliding = pressed && !gliding && nextPressTime >= GameCore.HOLD_SECONDS
    val nextGliding = gliding || startsGliding
    val initialVy = if (startsGliding) max(vy, -105f) else vy
    val nextBoost =
        if (nextGliding) {
            min(GameCore.GLIDE_BOOST_MAX, glideBoost + GameCore.GLIDE_BOOST_ACCEL * dt)
        } else {
            max(0f, glideBoost - GameCore.GLIDE_BOOST_DECEL * dt)
        }
    val gravity = if (nextGliding) GameCore.GLIDE_GRAVITY else GameCore.GRAVITY
    val fallLimit = if (nextGliding) GameCore.GLIDE_FALL_LIMIT else 430f
    return MothMotion(nextPressTime, nextGliding, nextBoost, min(fallLimit, initialVy + gravity * dt))
}

/**
 * Fixed-step simulation of one run of [mode], driven by the browser game loop
 * or the agent CLI. A game is one run: a new run is a new GameCore, so nothing
 * can carry over from the last one. The run draws its randomness from [seed],
 * so the same configuration, seed and inputs always play out the same way.
 */
class GameCore internal constructor(
    val mode: GameMode,
    seed: Int,
    dawnSeconds: Float,
    private val invincible: Boolean = false,
    /** Makes a run's random source from its seed. Tests can supply a scripted one. */
    newRandom: (seed: Int) -> Random,
) {
    /** Set [invincible] to ignore collisions for play-testing. */
    constructor(
        mode: GameMode = GameMode.Endless(),
        seed: Int = DEFAULT_SEED,
        invincible: Boolean = false,
    ) : this(mode, seed, DAWN_SECONDS, invincible, { Random(it) })

    /** The seed this run draws its randomness from. */
    val seed = seed

    companion object {
        const val WIDTH = 360f
        const val HEIGHT = 720f
        const val TOP = 58f
        const val BOTTOM = 660f
        const val BIRD_X = 96f
        const val BIRD_RADIUS = 12f
        const val WALL_WIDTH = 52f
        const val GRAVITY = 850f
        const val FLAP_SPEED = -280f
        const val HOLD_SECONDS = 0.18f

        /** The seed a flight uses when none is chosen. */
        const val DEFAULT_SEED = 19

        internal const val PULSE_SPEED = 520f
        internal const val SHOT_COOLDOWN = 0.9f
        internal const val GLIDE_GRAVITY = 365f
        internal const val GLIDE_FALL_LIMIT = 195f
        internal const val GLIDE_BOOST_MAX = 40f
        internal const val GLIDE_BOOST_ACCEL = 30f
        internal const val GLIDE_BOOST_DECEL = 100f
        internal const val GUST_WIDTH = 112f
        internal const val GUST_DRIFT = 205f
        internal const val GUST_RECOVERY_DISTANCE = 350f
        internal const val DRIFT_RATE = 1.7f
        internal const val BOSS_BONUS = 5
        internal const val BOSS_TARGET = -1
        internal const val BOSS_MIN_INTERVAL = 120f
        internal const val BOSS_MAX_INTERVAL = 180f
        internal const val RUSH_OPENING = 1f
        internal const val ENRAGED_SCROLL = 0.6f
        internal const val GUST_DISPERSE_SECONDS = 0.5f
        internal const val RUSH_BREATHER = 2.5f
        private const val DAWN_SECONDS = 300f
    }

    private val random = newRandom(seed)

    /** How this run's mode plays, consulted wherever modes differ. */
    internal var rules = ModeRules.of(mode, dawnSeconds, firstBossRoll = if (mode is GameMode.Endless) random.nextFloat() else 0f)
        private set

    /** The shared simulation state, initialized with this mode's opening layout. */
    internal val world = World(openingLayout())

    val phase: GamePhase get() = world.phase
    val score: Int get() = world.score
    val bossesDefeated: Int get() = world.bossesDefeated
    val flightTime: Float get() = world.flightTime

    /** Current aim and shot state, independent of whether the client is showing the aim guide. */
    fun aimState(): AimState {
        val pulse = world.pulses.firstOrNull()?.let { PulseView(it.x, it.y) }
        val cooldown = world.moth.shotCooldown
        val status =
            when {
                pulse != null -> ShotStatus.IN_FLIGHT
                cooldown > 0f -> ShotStatus.RECHARGING
                else -> ShotStatus.READY
            }
        return AimState(world.aimTarget(), world.canFire(), status, (1f - cooldown / SHOT_COOLDOWN).coerceIn(0f, 1f), pulse)
    }

    /** Captures the information a client needs to present the current flight. */
    fun frame(): FlightFrame =
        FlightFrame(
            mode = mode,
            phase = phase,
            score = score,
            bossesDefeated = bossesDefeated,
            flightTime = flightTime,
            distanceTravelled = world.distanceTravelled,
            wallSpeed = wallSpeed(),
            progress = progress(),
            campaignWallProgress = rules.wallProgress(score, world.distanceTravelled),
            secondsToDawn = secondsToDawn(),
            moth = MothView(world.moth.y, world.moth.vy, world.moth.gliding),
            aim = aimState(),
            shotGuide = if (world.guideLife > 0f) ShotGuide(world.guideY, world.guideLife) else null,
            walls =
                world.walls.map {
                    WallView(
                        x = it.x,
                        weakCenter = it.weakCenter,
                        weakHalfHeight = it.weakHalfHeight,
                        opening = it.opening,
                        driftAmplitude = it.driftAmplitude,
                        driftVelocity = it.driftVelocity,
                        openingVelocity = it.openingVelocity,
                        openAge = it.openAge,
                        missAge = it.missAge,
                    )
                },
            gusts = world.gusts.map { GustView(it.x, it.width, it.direction, it.strength) },
            boss = world.boss?.view(),
            sparks = world.sparks.map { SparkView(it.x, it.y, it.life, it.warm) },
        )

    private fun BossFight.view(): BossView {
        val shotTimeScale = if (state == BossState.ENRAGE || defeated || inIntermission) 1f else tempo
        return BossView(
            kind = kind,
            state = state,
            x = x,
            y = y,
            radius = radius,
            health = health,
            targetY = targetY,
            hitFlash = hitFlash / BossFight.HIT_FLASH,
            spin = spin,
            enraged = enraged,
            fury = fury,
            inIntermission = inIntermission,
            charging = charging,
            chargeProgress = chargeProgress,
            volleyGap = volleyGap,
            volleyHeights = if (charging == BossMove.VOLLEY) volleyHeights() else emptyList(),
            shots = shots.map { BossShotView(it.x, it.y, it.vx * shotTimeScale, it.vy * shotTimeScale, it.radius, it.laneY) },
        )
    }

    private fun openingLayout(): WorldLayout =
        when (val opening = rules.opening) {
            is ModeOpening.Layout -> opening.layout
            is ModeOpening.GenerateWalls -> WorldLayout(buildList { rules = fillSky(opening.rules, null) { add(it) } })
        }

    /**
     * Everything that has happened since the last call, oldest first, for the
     * client to react to. Taking them empties the record, so one client reads them.
     */
    fun takeEvents(): List<GameEvent> = world.takeEvents()

    /** How far through the flight the run is, from 0 to 1: toward dawn, through a level, or through the birds. */
    internal fun progress(): Float = rules.progress(flightProgress())

    /** An enraged boss whips the sky past faster, carrying its drafts with it. */
    internal fun baseWallSpeed(): Float {
        val speed = rules.baseSpeed(flightProgress())
        val boss = world.boss
        if (boss?.inIntermission == true) return min(speed, BossFight.GAUNTLET_MAX_BASE_SPEED)
        return speed * (1f + ENRAGED_SCROLL * (boss?.fury ?: 0f))
    }

    internal fun wallSpeed(): Float = baseWallSpeed() + world.moth.glideBoost

    /** Endless only: seconds left until dawn. */
    internal fun secondsToDawn(): Int = rules.secondsToDawn()

    private fun flightProgress(): FlightProgress {
        val boss = world.boss
        return FlightProgress(world.score, world.bossesDefeated, boss?.damage ?: 0, boss?.kind?.health)
    }

    fun start() {
        if (world.phase != GamePhase.READY) return
        world.phase = GamePhase.PLAYING
        flap()
    }

    fun pause() {
        if (world.phase == GamePhase.PLAYING) {
            cancelPress()
            world.phase = GamePhase.PAUSED
        }
    }

    fun resume() {
        if (world.phase == GamePhase.PAUSED) world.phase = GamePhase.PLAYING
    }

    /** A touch starts with a flap; after the hold threshold it becomes a glide. */
    fun beginPress() {
        if (world.moth.pressed || world.phase == GamePhase.PAUSED) return
        when (world.phase) {
            GamePhase.READY -> start()
            GamePhase.PLAYING -> flap()
            // A finished flight takes no more input; starting the next one is the client's choice.
            GamePhase.PAUSED, GamePhase.OVER, GamePhase.WON -> return
        }
        world.moth.pressed = true
        world.moth.pressTime = 0f
        world.moth.gliding = false
    }

    /** Input timestamps keep dropped frames from misclassifying a hold. */
    fun endPress(heldSeconds: Float) {
        if (!world.moth.pressed) return
        val wasGlide = world.phase == GamePhase.PLAYING && (world.moth.gliding || heldSeconds >= HOLD_SECONDS)
        cancelPress()
        if (wasGlide) fire()
    }

    fun cancelPress() {
        world.moth.cancelHold()
    }

    /** Quick taps and the start of holds move the moth without spending a shot. */
    fun flap() {
        if (world.phase != GamePhase.PLAYING) return
        world.moth.vy = FLAP_SPEED
        world.recordEvent(GameEvent.FLAP)
    }

    private fun fire() {
        if (!world.canFire()) return
        world.addPulse(world.targetWall(), BIRD_X + 14f, world.moth.y)
        world.guideY = world.moth.y
        world.guideLife = 0.8f
        world.moth.shotCooldown = SHOT_COOLDOWN
        world.recordEvent(GameEvent.FIRE)
    }

    fun update(dt: Float) {
        if (world.phase != GamePhase.PLAYING || dt <= 0f) return
        world.flightSeconds += dt
        rules = rules.beforeStep(world.boss != null, dt)
        world.guideLife = max(0f, world.guideLife - dt)
        world.moth.shotCooldown = max(0f, world.moth.shotCooldown - dt)
        val moth = world.moth
        val motion = advanceMothMotion(moth.pressed, moth.pressTime, moth.gliding, moth.glideBoost, moth.vy, dt)
        moth.pressTime = motion.pressTime
        moth.gliding = motion.gliding
        moth.glideBoost = motion.glideBoost
        moth.vy = motion.vy
        val speed = wallSpeed()
        val scroll = speed * dt
        // Sample halfway through the scroll so movement and the boss use the same wind for this tick.
        val sampleX = BIRD_X + scroll / 2f
        val wind = windPushAt(world.gusts, sampleX)
        world.moth.y += (world.moth.vy + wind * GUST_DRIFT) * dt

        world.distanceTravelled += scroll
        world.walls.forEach { it.advance(scroll, dt) }
        world.gusts.forEach {
            it.x -= scroll
            if (it.dispersing) it.strength = max(0f, it.strength - dt / GUST_DISPERSE_SECONDS)
        }

        world.boss?.let { foe ->
            if (foe.enraged && !foe.inIntermission) world.gusts.forEach { it.dispersing = true }
            val draft = wind.compareTo(0f)
            val wasRetreating = foe.state == BossState.RETREAT
            foe.update(dt, world.moth.y, draft)
            if (wasRetreating && foe.state == BossState.GAUNTLET) {
                foe.gauntlet.forEach { world.addWall(WallPlacement.authored(it, BossFight.GAUNTLET_OPENING_HEIGHT)) }
            }
            if (foe.windRequested) {
                foe.windRequested = false
                world.addBossGust(WIDTH + 20f, if (random.nextBoolean()) -1 else 1)
            }
        }

        advancePulse(dt)

        world.sparks.forEach {
            it.x += it.vx * dt
            it.y += it.vy * dt
            it.vy += 130f * dt
            it.life -= dt
        }
        world.removeExpiredSparks()

        if (invincible) {
            world.moth.y = world.moth.y.coerceIn(TOP + BIRD_RADIUS, BOTTOM - BIRD_RADIUS)
        } else if (moth.y - BIRD_RADIUS < TOP || moth.y + BIRD_RADIUS > BOTTOM ||
            world.walls.any { hitsWall(moth.y, it.x, it.opening) } ||
            world.boss?.let { it.touches(BIRD_X, world.moth.y, BIRD_RADIUS) || it.shotHits(BIRD_X, world.moth.y, BIRD_RADIUS) } == true
        ) {
            cancelPress()
            world.phase = GamePhase.OVER
            world.recordEvent(GameEvent.HIT)
            return
        }

        val gauntlet = world.boss?.takeIf { it.state == BossState.GAUNTLET }
        world.walls.forEach { wall ->
            if (!wall.scored && wall.x + WALL_WIDTH < BIRD_X - BIRD_RADIUS) {
                wall.scored = true
                if (gauntlet == null) {
                    world.score++
                    world.recordEvent(GameEvent.SCORE)
                }
            }
        }
        if (gauntlet != null && world.walls.all { it.scored }) gauntlet.finishGauntlet()
        world.removeSpentObstacles(-40f)

        if (world.boss?.gone == true) {
            world.boss = null
            world.bossesDefeated++
            val reward = rules.afterBossDefeated(world.score, world.bossesDefeated)
            world.score = reward.score
            rules =
                when (reward) {
                    is BossReward.Apply -> reward.rules
                    is BossReward.Reschedule -> reward.rules.scheduleBoss(random.nextFloat())
                }
        }
        val facts =
            StepFacts(
                world.score,
                world.boss != null,
                world.bossesDefeated,
                world.walls.all { it.scored },
                world.walls.lastOrNull()?.let { WallAnchor(it.x, it.baseCenter) },
            )
        applyModeStep(rules.afterStep(facts, dt))
    }

    /** Immediately brings a bird into an Endless flight for play-testing. */
    internal fun summonEndlessBoss(kind: BossKind? = null) {
        val endless = rules as? EndlessRules ?: return
        applyModeStep(endless.summon(world.boss != null, world.bossesDefeated, kind))
    }

    private fun applyModeStep(step: ModeStep) {
        when (step) {
            is ModeStep.Apply -> {
                rules = step.rules
                when (val decision = step.decision) {
                    CompletionDecision.KeepFlying -> Unit
                    is CompletionDecision.SpawnBoss -> {
                        if (decision.clearSky) world.clearSky()
                        world.spawnBoss(decision.kind)
                    }
                    CompletionDecision.Win -> world.win()
                }
            }
            is ModeStep.FillSky -> rules = fillSky(step.rules, step.lastWall, world::addWall)
        }
    }

    private fun fillSky(
        startingRules: EndlessRules,
        lastWall: WallAnchor?,
        addWall: (WallPlacement) -> Unit,
    ): EndlessRules {
        var rules = startingRules
        var anchor = lastWall
        while (true) {
            val plan = rules.nextWall(anchor) ?: return rules
            // Sample the requested variations in order from the flight's gameplay stream.
            val hasGust = plan.gustChance > 0f && random.nextFloat() < plan.gustChance
            val spacingChoice = random.nextInt(0, 3)
            val drifts = plan.driftChance > 0f && random.nextFloat() < plan.driftChance
            val centerOffset = random.nextInt(-68, 69)
            val gustDirection = if (hasGust) (if (random.nextBoolean()) -1 else 1) else null
            val driftPhaseRoll = if (drifts) random.nextFloat() else null
            val placement = plan.place(spacingChoice, centerOffset, gustDirection, driftPhaseRoll)
            addWall(placement)
            anchor = WallAnchor(placement.x, placement.center)
            rules = rules.withWallPlaced(placement)
        }
    }

    private fun advancePulse(dt: Float) {
        val pulse = world.pulses.firstOrNull() ?: return
        pulse.x += PULSE_SPEED * dt
        if (pulse.targetId == BOSS_TARGET) {
            val foe = world.boss
            if (foe != null && pulse.x < foe.x - foe.radius) return
            if (foe?.strike(pulse.y) == true) {
                burst(foe.x, pulse.y)
            } else {
                burst(min(foe?.x ?: WIDTH, WIDTH), pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                world.recordEvent(GameEvent.MISS)
            }
            world.removePulse(pulse)
            return
        }
        // Pulses reach their targets before walls can leave the screen.
        val wall = world.walls.first { it.id == pulse.targetId }
        val result = resolveWallPulse(pulse.x, pulse.y, wall.x, wall.gapCenter != null, wall.weakCenter, wall.weakHalfHeight)
        when (result) {
            WallPulseResult.InFlight -> return
            is WallPulseResult.Cut -> {
                wall.cut(result.center)
                burst(wall.x, result.center)
                world.recordEvent(GameEvent.OPEN)
            }
            WallPulseResult.Miss -> {
                wall.missAge = 0.42f
                burst(wall.x, pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                world.recordEvent(GameEvent.MISS)
            }
            WallPulseResult.Spent -> Unit
        }
        world.removePulse(pulse)
    }

    private fun burst(
        x: Float,
        y: Float,
        warm: Boolean = false,
    ) {
        repeat(14) { index ->
            val angle = index * 6.283185f / 14f
            val force = 55f + world.effectsRandom.nextFloat() * 105f
            world.addSpark(
                Spark(
                    x,
                    y,
                    kotlin.math.cos(angle) * force,
                    kotlin.math.sin(angle) * force,
                    0.4f + world.effectsRandom.nextFloat() * 0.45f,
                    warm,
                ),
            )
        }
    }
}
