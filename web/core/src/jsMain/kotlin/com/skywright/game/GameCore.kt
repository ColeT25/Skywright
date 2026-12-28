package com.skywright.game

import kotlin.math.roundToInt
import kotlin.random.Random

public enum class GamePhase { READY, PLAYING, PAUSED, OVER, WON }

public enum class GameEvent {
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

    /** A bird has roared and begun a sweep across the sky. */
    BOSS_SWEEP,
}

/** Whole simulation ticks and the time left after those ticks are accounted for. */
public data class ElapsedTicks(
    val ticks: Int,
    val remainingSeconds: Double,
)

/**
 * Fixed-step simulation of one run of [mode], driven by the browser game loop
 * or the agent CLI. A game is one run: a new run is a new GameCore, so nothing
 * can carry over from the last one. The run draws its randomness from [seed],
 * so the same configuration, seed and inputs always play out the same way.
 */
public class GameCore internal constructor(
    public val mode: GameMode,
    seed: Int,
    dawnSeconds: Float,
    private val invincible: Boolean = false,
    /** Makes a run's random source from its seed. Tests can supply a scripted one. */
    newRandom: (seed: Int) -> Random,
) {
    /** Set [invincible] to ignore collisions for play-testing. */
    public constructor(
        mode: GameMode = GameMode.Endless(),
        seed: Int = DEFAULT_SEED,
        invincible: Boolean = false,
    ) : this(mode, seed, EndlessRules.DEFAULT_DAWN_SECONDS, invincible, { Random(it) })

    /** The seed this run draws its randomness from. */
    public val seed: Int = seed

    public companion object {
        /** The seed a flight uses when none is chosen. */
        public const val DEFAULT_SEED: Int = 19

        private const val TICKS_PER_SECOND = 60
        private const val TICK_SECONDS = 1.0 / TICKS_PER_SECOND

        /** Splits accumulated time into whole ticks and time to carry into the next call. */
        public fun ticksForElapsedTime(accumulatedSeconds: Double): ElapsedTicks {
            if (!accumulatedSeconds.isFinite() || accumulatedSeconds <= 0.0) return ElapsedTicks(0, 0.0)
            val ticks = (accumulatedSeconds / TICK_SECONDS).toInt()
            val remainingSeconds = (accumulatedSeconds - ticks * TICK_SECONDS).coerceAtLeast(0.0)
            return ElapsedTicks(ticks, remainingSeconds)
        }

        /** Converts a requested duration to the nearest whole simulation tick. */
        public fun ticksForMilliseconds(milliseconds: Double): Int = (milliseconds * TICKS_PER_SECOND / 1000.0).roundToInt()

        /** The simulated duration of [ticks] in milliseconds. */
        public fun millisecondsForTicks(ticks: Int): Double = ticks * 1000.0 / TICKS_PER_SECOND
    }

    private val random = newRandom(seed)

    /** How this run's mode plays, consulted wherever modes differ. */
    internal var rules = ModeRules.of(mode, dawnSeconds, firstBossRoll = if (mode is GameMode.Endless) random.nextFloat() else 0f)
        private set

    /** The shared simulation state, initialized with this mode's opening layout. */
    internal val world = World(openingLayout())

    /** What this flight shows but never plays. */
    internal val effects = SkyEffects()

    private val events = mutableListOf<GameEvent>()

    public val phase: GamePhase get() = world.phase
    public val score: Int get() = world.score
    public val bossesDefeated: Int get() = world.bossesDefeated
    public val flightTime: Float get() = world.flightTime

    /** Current aim and shot state, independent of whether the client is showing the aim guide. */
    public fun aimState(): AimState = world.aimState()

    /** Captures the information a client needs to present the current flight. */
    public fun frame(): FlightFrame =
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
            shotGuide = effects.guide,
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
                        closingRate = it.closing?.rate,
                        closingFloor = it.closing?.floor,
                        shrinking = it.shrinking,
                    )
                },
            gusts = world.gusts.map { GustView(it.x, it.width, it.direction, it.strength) },
            boss = world.boss?.view(),
            sparks = effects.sparks.map { SparkView(it.x, it.y, it.life, it.warm) },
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
            phase = phase,
            stateTime = stateTime,
            sweep = sweep,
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
    public fun takeEvents(): List<GameEvent> = events.toList().also { events.clear() }

    private fun record(event: GameEvent) {
        events += event
    }

    /** How far through the flight the run is, from 0 to 1: toward dawn, through a level, or through the birds. */
    internal fun progress(): Float = rules.progress(flightProgress())

    internal fun wallSpeed(): Float = world.scrollSpeed(rules.baseSpeed(flightProgress()))

    /** Endless only: seconds left until dawn. */
    internal fun secondsToDawn(): Int = rules.secondsToDawn()

    private fun flightProgress(): FlightProgress {
        val boss = world.boss
        return FlightProgress(world.score, world.bossesDefeated, boss?.damage ?: 0, boss?.kind?.health)
    }

    public fun start() {
        if (world.begin()) flap()
    }

    public fun pause() {
        world.pause()
    }

    public fun resume() {
        world.resume()
    }

    /** A touch starts with a flap; after the hold threshold it becomes a glide. */
    public fun beginPress() {
        if (world.moth.pressed) return
        when (world.phase) {
            GamePhase.READY -> start()
            GamePhase.PLAYING -> flap()
            // A finished flight takes no more input; starting the next one is the client's choice.
            GamePhase.PAUSED, GamePhase.OVER, GamePhase.WON -> return
        }
        world.beginHold()
    }

    /** Input timestamps keep dropped frames from misclassifying a hold. */
    public fun endPress(heldSeconds: Float) {
        if (!world.moth.pressed) return
        val wasGlide = world.moth.gliding || heldSeconds >= GLIDE_HOLD_SECONDS
        cancelPress()
        if (wasGlide) fire()
    }

    public fun cancelPress() {
        world.releaseHold()
    }

    /** Quick taps and the start of holds move the moth without spending a shot. */
    public fun flap() {
        if (world.flap()) record(GameEvent.FLAP)
    }

    private fun fire() {
        if (!world.fire()) return
        effects.showGuide(world.moth.y)
        record(GameEvent.FIRE)
    }

    /** Advances a playing flight by one fixed simulation tick. */
    public fun step() {
        update(TICK_SECONDS.toFloat())
    }

    /** Advances the simulation with an explicit time step for core tests. */
    internal fun update(dt: Float) {
        if (world.phase != GamePhase.PLAYING || !dt.isFinite() || dt <= 0f) return
        rules = rules.beforeStep(world.boss != null, dt)
        world.advanceClocks(dt)
        val scroll = wallSpeed() * dt
        val wind = world.moveMoth(scroll, dt)
        world.scrollSky(scroll, dt)

        world.stepBoss(dt, wind)?.let(::applyBossStep)
        world.advancePulse(dt)?.let(::applyPulseResult)
        effects.advance(dt)

        if (invincible) {
            world.keepMothInSky()
        } else if (world.mothCrashed()) {
            world.crash()
            record(GameEvent.HIT)
            return
        }

        repeat(world.scoreClearedWalls()) { record(GameEvent.SCORE) }
        world.removeSpentObstacles()
        if (world.retireBossIfGone()) applyBossReward()
        val facts = StepFacts(world.score, world.boss != null, world.bossesDefeated, world.allWallsScored(), world.lastWallAnchor())
        applyModeStep(rules.afterStep(facts, dt))
    }

    private fun applyBossStep(step: BossStep) {
        step.events.forEach(::record)
        if (step.raisesDraft) world.addBossGust(if (random.nextBoolean()) -1 else 1)
    }

    private fun applyPulseResult(result: PulseResult) {
        when (result) {
            PulseResult.InFlight, PulseResult.Spent -> Unit
            is PulseResult.Hit -> {
                record(result.event)
                effects.burst(result.x, result.y)
            }
            is PulseResult.Miss -> {
                record(GameEvent.MISS)
                effects.burst(result.x, result.y, warm = true)
            }
        }
    }

    private fun applyBossReward() {
        val reward = rules.afterBossDefeated(world.score, world.bossesDefeated)
        world.awardScore(reward.score)
        rules =
            when (reward) {
                is BossReward.Apply -> reward.rules
                is BossReward.Reschedule -> reward.rules.scheduleBoss(random.nextFloat())
            }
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
                    CompletionDecision.Win -> {
                        world.win()
                        record(GameEvent.WIN)
                    }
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
}
