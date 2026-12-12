package com.skywright.game

import kotlin.math.abs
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

/**
 * A paper wall. Clients read walls; only the core moves, opens and scores them,
 * so the changing properties can be set only from inside the core.
 */
class Wall internal constructor(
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
    val driftAmplitude: Float = 0f,
    driftPhase: Float = 0f,
) {
    var x = x
        internal set
    var gapCenter = gapCenter
        internal set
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
class Pulse internal constructor(
    val targetId: Int,
    x: Float,
    val y: Float,
) {
    var x = x
        internal set

    override fun toString(): String = "Pulse(targetId=$targetId, x=$x, y=$y)"
}

/** A cosmetic spark from a burst. */
class Spark internal constructor(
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
class WindGust internal constructor(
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

/**
 * Fixed-step simulation of one run of [mode], driven by the browser game loop
 * or the agent CLI. A game is one run: a new run is a new GameCore, so nothing
 * can carry over from the last one. The run draws its randomness from [seed],
 * so the same mode, seed and inputs always play out the same way.
 */
class GameCore internal constructor(
    val mode: GameMode,
    seed: Int,
    private val dawnSeconds: Float,
    /** Makes a run's random source from its seed. Tests can supply a scripted one. */
    private val newRandom: (seed: Int) -> Random,
) {
    constructor(
        mode: GameMode = GameMode.Endless(),
        seed: Int = DEFAULT_SEED,
    ) : this(mode, seed, DAWN_SECONDS, { Random(it) })

    /** The seed this run draws its randomness from. */
    val seed = seed

    // The mode-specific rules below still read these; they move into per-mode rules next.
    private val level = (mode as? GameMode.Level)?.level
    private val bossRush = mode == GameMode.BossRush
    private val endless = mode as? GameMode.Endless
    private val practice = mode as? GameMode.Practice

    companion object {
        const val WIDTH = 360f
        const val HEIGHT = 720f
        const val TOP = 58f
        const val BOTTOM = 660f
        const val BIRD_X = 96f
        const val BIRD_RADIUS = 12f
        const val WALL_WIDTH = 52f
        const val PULSE_SPEED = 520f
        const val GRAVITY = 850f
        const val FLAP_SPEED = -280f
        const val HOLD_SECONDS = 0.18f
        const val SHOT_COOLDOWN = 0.9f
        const val GLIDE_GRAVITY = 365f
        const val GLIDE_FALL_LIMIT = 195f
        const val GLIDE_BOOST_MAX = 40f
        const val GLIDE_BOOST_ACCEL = 30f
        const val GLIDE_BOOST_DECEL = 100f
        const val GUST_WIDTH = 112f
        const val GUST_DRIFT = 205f
        const val GUST_RECOVERY_DISTANCE = 350f
        const val DRIFT_RATE = 1.7f
        const val BOSS_BONUS = 5
        const val BOSS_TARGET = -1
        const val BOSS_MIN_INTERVAL = 120f
        const val BOSS_MAX_INTERVAL = 180f
        const val RUSH_OPENING = 1f
        const val ENRAGED_SCROLL = 0.6f
        const val GUST_DISPERSE_SECONDS = 0.5f
        const val RUSH_BREATHER = 2.5f
        private const val GUST_LEAD = 82f
        private const val DAWN_SECONDS = 300f

        /** The seed a flight uses when none is chosen. */
        const val DEFAULT_SEED = 19
    }

    init {
        require(dawnSeconds > 0f)
    }

    /** Play-testing aid: collisions are ignored so every attack can be watched. */
    var invincible = false

    /** This run's state: everything that changes as it plays. */
    val world = World(newRandom(seed), ModeState.of(mode))

    // Each mode's own run state, or null in the other modes; per-mode rules take these over next.
    private val endlessRun = world.modeState as? ModeState.Endless
    private val rushRun = world.modeState as? ModeState.Rush

    init {
        setUpOpening()
    }

    /**
     * Everything that has happened since the last call, oldest first, for the
     * client to react to. Taking them empties the record, so one client reads them.
     */
    fun takeEvents(): List<GameEvent> = world.events.toList().also { world.events.clear() }

    fun dawnProgress(): Float {
        if (bossRush) {
            val partial = world.boss?.let { it.damage.toFloat() / it.kind.health } ?: 0f
            return (world.bossesDefeated + partial) / BossKind.entries.size
        }
        // Practice stays at dusk: it has no sunrise and nothing to clear.
        if (practice != null) return 0f
        val level = level ?: return (world.dawnClock / dawnSeconds).coerceIn(0f, 1f)
        val bossHealth = level.boss?.health ?: 0
        val bossDamage = if (world.bossesDefeated > 0) bossHealth else world.boss?.damage ?: 0
        return (world.score + bossDamage).toFloat() / (level.wallCount + bossHealth)
    }

    /** Walls cleared plus the fraction of the flight to the next campaign wall. */
    fun campaignWallProgress(): Float {
        val plannedWalls = level?.walls ?: return world.score.toFloat()
        val nextWall = plannedWalls.getOrNull(world.score) ?: return world.score.toFloat()
        val clearOffset = WALL_WIDTH + BIRD_RADIUS - BIRD_X
        val start = plannedWalls.getOrNull(world.score - 1)?.let { it.x + clearOffset } ?: 0f
        val end = nextWall.x + clearOffset
        return world.score + ((world.distanceTravelled - start) / (end - start)).coerceIn(0f, 1f)
    }

    fun gustChance(): Float = if (world.dawnClock < 25f) 0f else 0.06f + 0.10f * dawnProgress()

    fun driftChance(): Float = if (world.dawnClock < 60f) 0f else 0.12f + 0.23f * dawnProgress()

    /** An enraged boss whips the sky past faster, carrying its drafts with it. */
    fun baseWallSpeed(): Float =
        (level?.speed ?: practice?.speed ?: (110f + 100f * dawnProgress())) * (1f + ENRAGED_SCROLL * (world.boss?.fury ?: 0f))

    fun wallSpeed(): Float = baseWallSpeed() + world.moth.glideBoost

    fun secondsToDawn(): Int = kotlin.math.ceil((dawnSeconds - world.dawnClock).coerceAtLeast(0f)).toInt()

    /** Lays out how this run begins: its clock, and its first walls, birds or breather. */
    private fun setUpOpening() {
        endlessRun?.dawnClock = (endless?.sunrise ?: 0) * dawnSeconds.toDouble() / 100
        if (bossRush) {
            checkNotNull(rushRun).breather = RUSH_OPENING
        } else if (practice != null) {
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
        } else if (level == null) {
            checkNotNull(endlessRun).nextBossAt = world.dawnClock + bossInterval()
            val opener = endless?.opener
            if (opener != null) {
                summonBoss(opener.kind)
                if (opener is OpeningBoss.Enraged) world.boss?.provoke()
            } else if (checkNotNull(endlessRun).dawnClock > 0.0) {
                // Use the regular generator at the chosen difficulty, without the tutorial walls.
                spawnWalls()
            } else {
                addIntroWalls()
            }
        } else {
            level.walls.forEach { wall ->
                val id = world.nextWallId++
                world.wallList +=
                    Wall(
                        id,
                        wall.x,
                        baseCenter = wall.center,
                        weakHalfHeight = level.openingHeight / 2f - 2f,
                        openingHeight = level.openingHeight,
                        driftAmplitude = wall.drift,
                    )
                if (wall.wind != 0) {
                    world.gustList += WindGust(wall.x - GUST_RECOVERY_DISTANCE - GUST_WIDTH, GUST_WIDTH, wall.wind, id)
                }
            }
        }
    }

    private fun addIntroWalls() {
        val introCenters = floatArrayOf(350f, 392f, 328f)
        repeat(3) { index ->
            world.wallList += Wall(world.nextWallId++, 340f + index * 400f, baseCenter = introCenters[index])
        }
    }

    private fun bossInterval(): Float = BOSS_MIN_INTERVAL + world.random.nextFloat() * (BOSS_MAX_INTERVAL - BOSS_MIN_INTERVAL)

    /** Endless only: clears the sky and brings a boss in right away. */
    internal fun summonBoss(kind: BossKind = nextBossKind()) {
        if (endless == null || world.boss != null) return
        world.wallList.clear()
        world.gustList.clear()
        world.pulseList.clear()
        spawnBoss(kind)
    }

    /** Endless bosses escalate from the owl to the raven, then stay at the raven. */
    private fun nextBossKind(): BossKind = BossKind.entries[min(world.bossesDefeated, BossKind.entries.lastIndex)]

    private fun spawnBoss(kind: BossKind = nextBossKind()) {
        endlessRun?.bossPending = false
        world.boss = BossFight(kind, world.events::add)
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
        world.moth.pressed = false
        world.moth.pressTime = 0f
        world.moth.gliding = false
    }

    /** Quick taps and the start of holds move the moth without spending a shot. */
    fun flap() {
        if (world.phase != GamePhase.PLAYING) return
        world.moth.vy = FLAP_SPEED
        world.events += GameEvent.FLAP
    }

    private fun fire() {
        if (!world.canFire()) return
        val target = world.targetWall()
        if (target != null) {
            target.pulsePending = true
            world.pulseList += Pulse(target.id, BIRD_X + 14f, world.moth.y)
        } else {
            world.pulseList += Pulse(BOSS_TARGET, BIRD_X + 14f, world.moth.y)
        }
        world.guideY = world.moth.y
        world.guideLife = 0.8f
        world.moth.shotCooldown = SHOT_COOLDOWN
        world.events += GameEvent.FIRE
    }

    fun update(dt: Float) {
        if (world.phase != GamePhase.PLAYING || dt <= 0f) return
        // The dawn clock and the next boss timer wait while a boss is in the sky.
        // Boss rush is timed, so its clock never stops.
        world.flightSeconds += dt
        // Endless's dawn clock waits while a boss is in the sky.
        if (world.boss == null) endlessRun?.let { it.dawnClock += dt }
        world.guideLife = max(0f, world.guideLife - dt)
        world.moth.shotCooldown = max(0f, world.moth.shotCooldown - dt)
        if (world.moth.pressed && !world.moth.gliding) {
            world.moth.pressTime += dt
            if (world.moth.pressTime >= HOLD_SECONDS) {
                world.moth.gliding = true
                world.moth.vy = max(world.moth.vy, -105f)
            }
        }
        world.moth.glideBoost =
            if (world.moth.gliding) {
                min(GLIDE_BOOST_MAX, world.moth.glideBoost + GLIDE_BOOST_ACCEL * dt)
            } else {
                max(0f, world.moth.glideBoost - GLIDE_BOOST_DECEL * dt)
            }
        world.moth.vy =
            min(
                if (world.moth.gliding) GLIDE_FALL_LIMIT else 430f,
                world.moth.vy + (if (world.moth.gliding) GLIDE_GRAVITY else GRAVITY) * dt,
            )
        val speed = wallSpeed()
        val scroll = speed * dt
        // Sample halfway through the scroll so movement and the boss use the same wind for this tick.
        val sampleX = BIRD_X + scroll / 2f
        val wind = world.gustList.fold(0f) { push, gust -> push + gust.pushAt(sampleX) }.coerceIn(-1f, 1f)
        world.moth.y += (world.moth.vy + wind * GUST_DRIFT) * dt

        world.distanceTravelled += scroll
        world.wallList.forEach { wall ->
            wall.x -= scroll
            if (wall.gapCenter != null) wall.openAge += dt else wall.driftPhase += DRIFT_RATE * dt
            wall.missAge = max(0f, wall.missAge - dt)
        }
        world.gustList.forEach {
            it.x -= scroll
            if (it.dispersing) it.strength = max(0f, it.strength - dt / GUST_DISPERSE_SECONDS)
        }

        world.boss?.let { foe ->
            if (foe.enraged) world.gustList.forEach { it.dispersing = true }
            val draft = wind.compareTo(0f)
            foe.update(dt, world.moth.y, draft)
            if (foe.windRequested) {
                foe.windRequested = false
                world.gustList += WindGust(WIDTH + 20f, GUST_WIDTH, if (world.random.nextBoolean()) -1 else 1, world.nextWallId)
            }
        }

        val pulseIterator = world.pulseList.iterator()
        while (pulseIterator.hasNext()) {
            val pulse = pulseIterator.next()
            pulse.x += PULSE_SPEED * dt
            if (pulse.targetId == BOSS_TARGET) {
                val foe = world.boss
                if (foe != null && pulse.x < foe.x - foe.radius) continue
                if (foe?.strike(pulse.y) == true) {
                    burst(foe.x, pulse.y)
                } else {
                    burst(min(foe?.x ?: WIDTH, WIDTH), pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                    world.events += GameEvent.MISS
                }
                pulseIterator.remove()
                continue
            }
            // Pulses reach their targets before walls can leave the screen.
            val wall = world.wallList.first { it.id == pulse.targetId }
            if (pulse.x >= wall.x) {
                if (wall.x > BIRD_X + BIRD_RADIUS && wall.gapCenter == null) {
                    val center = wall.weakCenter
                    if (abs(pulse.y - center) <= wall.weakHalfHeight) {
                        wall.gapCenter = center
                        wall.openAge = 0f
                        burst(wall.x, center)
                        world.events += GameEvent.OPEN
                    } else {
                        wall.missAge = 0.42f
                        burst(wall.x, pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                        world.events += GameEvent.MISS
                    }
                }
                wall.pulsePending = false
                pulseIterator.remove()
            }
        }

        world.sparkList.forEach {
            it.x += it.vx * dt
            it.y += it.vy * dt
            it.vy += 130f * dt
            it.life -= dt
        }
        world.sparkList.removeAll { it.life <= 0f }

        if (invincible) {
            world.moth.y = world.moth.y.coerceIn(TOP + BIRD_RADIUS, BOTTOM - BIRD_RADIUS)
        } else if (world.moth.y - BIRD_RADIUS < TOP || world.moth.y + BIRD_RADIUS > BOTTOM || world.wallList.any(::hitsWall) ||
            world.boss?.let { it.touches(BIRD_X, world.moth.y, BIRD_RADIUS) || it.shotHits(BIRD_X, world.moth.y, BIRD_RADIUS) } == true
        ) {
            cancelPress()
            world.phase = GamePhase.OVER
            world.events += GameEvent.HIT
            return
        }

        world.wallList.forEach { wall ->
            if (!wall.scored && wall.x + WALL_WIDTH < BIRD_X - BIRD_RADIUS) {
                wall.scored = true
                world.score++
                world.events += GameEvent.SCORE
            }
        }
        world.wallList.removeAll { it.x + WALL_WIDTH < -40f }
        world.gustList.removeAll { it.x + it.width < -40f || it.strength <= 0f }

        if (world.boss?.gone == true) {
            world.boss = null
            world.bossesDefeated++
            if (bossRush) {
                world.score = world.bossesDefeated
                checkNotNull(rushRun).breather = RUSH_BREATHER
            } else if (endless != null) {
                world.score += BOSS_BONUS
                checkNotNull(endlessRun).nextBossAt = world.dawnClock + bossInterval()
            }
        }

        if (bossRush) {
            if (world.boss == null) {
                if (world.bossesDefeated == BossKind.entries.size) {
                    cancelPress()
                    world.phase = GamePhase.WON
                    world.events += GameEvent.WIN
                } else {
                    val rush = checkNotNull(rushRun)
                    rush.breather -= dt
                    if (rush.breather <= 0f) spawnBoss(BossKind.entries[world.bossesDefeated])
                }
            }
            return
        }
        if (level != null) {
            if (world.score == level.wallCount && world.boss == null) {
                val kind = level.boss
                if (kind != null && world.bossesDefeated == 0) {
                    world.boss = BossFight(kind, world.events::add)
                } else {
                    cancelPress()
                    world.phase = GamePhase.WON
                    world.events += GameEvent.WIN
                }
            }
            return
        }
        // Practice lays out its walls once and never spawns or wins.
        if (practice != null) return
        if (world.boss != null) return
        val state = checkNotNull(endlessRun)
        if (!state.bossPending && world.dawnClock >= state.nextBossAt) state.bossPending = true
        if (state.bossPending) {
            // Walls already in the sky clear out before the boss arrives.
            if (world.wallList.all { it.scored }) spawnBoss()
            return
        }
        spawnWalls()
    }

    private fun spawnWalls() {
        val state = checkNotNull(endlessRun)
        while ((world.wallList.lastOrNull()?.x ?: 0f) < WIDTH + 560f) {
            val progress = dawnProgress()
            val chance = gustChance()
            val gustBeforeWall = chance > 0f && !state.lastGapHadGust && world.random.nextFloat() < chance
            val minSpacing =
                if (gustBeforeWall) {
                    WALL_WIDTH + GUST_LEAD + GUST_WIDTH + GUST_RECOVERY_DISTANCE + 4f
                } else {
                    390f
                }
            val spacing = minSpacing + world.random.nextInt(0, 3) * 18f
            val previousWall = world.wallList.lastOrNull()
            // After a boss the sky is empty, so the next wall starts just off screen.
            val previousX = previousWall?.x ?: (WIDTH - 230f)
            val nextX = previousX + spacing
            val previousCenter = previousWall?.baseCenter ?: 350f
            val drifting = driftChance().let { it > 0f && world.random.nextFloat() < it }
            val amplitude = if (drifting) 28f + 30f * progress else 0f
            val center =
                (previousCenter + world.random.nextInt(-68, 69))
                    .coerceIn(TOP + 120f + amplitude, BOTTOM - 120f - amplitude)
            if (gustBeforeWall) {
                world.gustList +=
                    WindGust(
                        previousX + WALL_WIDTH + GUST_LEAD,
                        GUST_WIDTH,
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
                    driftAmplitude = amplitude,
                    driftPhase = if (drifting) world.random.nextFloat() * 6.283185f else 0f,
                )
            state.lastGapHadGust = gustBeforeWall
        }
    }

    fun gapHeight(wall: Wall): Float = wall.openingHeight

    private fun hitsWall(wall: Wall): Boolean {
        val left = wall.x
        val right = wall.x + WALL_WIDTH
        val gap = wall.gapCenter
        return if (gap == null) {
            circleRect(BIRD_X, world.moth.y, BIRD_RADIUS, left, TOP, right, BOTTOM)
        } else {
            val half = gapHeight(wall) / 2f
            circleRect(BIRD_X, world.moth.y, BIRD_RADIUS, left, TOP, right, gap - half) ||
                circleRect(BIRD_X, world.moth.y, BIRD_RADIUS, left, gap + half, right, BOTTOM)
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

    private fun burst(
        x: Float,
        y: Float,
        warm: Boolean = false,
    ) {
        repeat(14) { index ->
            val angle = index * 6.283185f / 14f
            val force = 55f + world.effectsRandom.nextFloat() * 105f
            world.sparkList +=
                Spark(
                    x,
                    y,
                    kotlin.math.cos(angle) * force,
                    kotlin.math.sin(angle) * force,
                    0.4f + world.effectsRandom.nextFloat() * 0.45f,
                    warm,
                )
        }
    }
}
