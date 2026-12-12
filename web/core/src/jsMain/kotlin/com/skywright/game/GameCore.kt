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
 * A paper wall. Clients read wallList; only the core moves, opens and scores them,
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

    /** The run's gameplay random source. */
    private val random = newRandom(seed)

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
        private const val EFFECTS_SEED = 7
        private const val DAWN_SECONDS = 300f

        /** The seed a flight uses when none is chosen. */
        const val DEFAULT_SEED = 19
    }

    init {
        require(dawnSeconds > 0f)
    }

    var phase = GamePhase.READY
        private set
    var birdY = 350f
        private set
    var birdVy = 0f
        private set
    var score = 0
        private set
    private var elapsedSeconds = 0.0
    val elapsed: Float get() = elapsedSeconds.toFloat()
    var distanceTravelled = 0f
        private set
    var guideY = 350f
        private set
    var guideLife = 0f
        private set
    var gliding = false
        private set
    var shotCooldown = 0f
        private set
    var glideBoost = 0f
        private set
    var boss: BossFight? = null
        private set
    var bossesDefeated = 0
        private set

    /** Play-testing aid: collisions are ignored so every attack can be watched. */
    var invincible = false

    /** Endless only: active flight time at which the next boss is due. */
    var nextBossAt = 0f
        private set
    private var bossPending = false
    private var rushBreather = 0f
    private var pressed = false
    private var pressTime = 0f

    private val wallList = mutableListOf<Wall>()
    private val gustList = mutableListOf<WindGust>()
    private val pulseList = mutableListOf<Pulse>()
    private val sparkList = mutableListOf<Spark>()

    // Clients read these lists; only the core adds to or removes from them.
    val walls: List<Wall> get() = wallList
    val gusts: List<WindGust> get() = gustList
    val pulses: List<Pulse> get() = pulseList
    val sparks: List<Spark> get() = sparkList

    /** Test setup: replaces the walls in the sky with [replacements]. */
    internal fun replaceWalls(vararg replacements: Wall) {
        wallList.clear()
        wallList += replacements
    }

    /** Test setup: adds a draft to the sky. */
    internal fun addGust(gust: WindGust) {
        gustList += gust
    }

    /** What has happened since a client last took events; only the core and its boss add to it. */
    private val events = mutableListOf<GameEvent>()
    private var nextWallId = 0
    private var lastGapHadGust = false

    /**
     * Cosmetic effects draw from their own source so that tuning them never
     * changes the gameplay stream in [random], which seeds and replays depend on.
     */
    private val effectsRandom = Random(EFFECTS_SEED)

    init {
        setUpOpening()
    }

    /**
     * Everything that has happened since the last call, oldest first, for the
     * client to react to. Taking them empties the record, so one client reads them.
     */
    fun takeEvents(): List<GameEvent> = events.toList().also { events.clear() }

    fun dawnProgress(): Float {
        if (bossRush) {
            val partial = boss?.let { it.damage.toFloat() / it.kind.health } ?: 0f
            return (bossesDefeated + partial) / BossKind.entries.size
        }
        // Practice stays at dusk: it has no sunrise and nothing to clear.
        if (practice != null) return 0f
        val level = level ?: return (elapsed / dawnSeconds).coerceIn(0f, 1f)
        val bossHealth = level.boss?.health ?: 0
        val bossDamage = if (bossesDefeated > 0) bossHealth else boss?.damage ?: 0
        return (score + bossDamage).toFloat() / (level.wallCount + bossHealth)
    }

    /** Walls cleared plus the fraction of the flight to the next campaign wall. */
    fun campaignWallProgress(): Float {
        val plannedWalls = level?.walls ?: return score.toFloat()
        val nextWall = plannedWalls.getOrNull(score) ?: return score.toFloat()
        val clearOffset = WALL_WIDTH + BIRD_RADIUS - BIRD_X
        val start = plannedWalls.getOrNull(score - 1)?.let { it.x + clearOffset } ?: 0f
        val end = nextWall.x + clearOffset
        return score + ((distanceTravelled - start) / (end - start)).coerceIn(0f, 1f)
    }

    fun gustChance(): Float = if (elapsed < 25f) 0f else 0.06f + 0.10f * dawnProgress()

    fun driftChance(): Float = if (elapsed < 60f) 0f else 0.12f + 0.23f * dawnProgress()

    /** An enraged boss whips the sky past faster, carrying its drafts with it. */
    fun baseWallSpeed(): Float =
        (level?.speed ?: practice?.speed ?: (110f + 100f * dawnProgress())) * (1f + ENRAGED_SCROLL * (boss?.fury ?: 0f))

    fun wallSpeed(): Float = baseWallSpeed() + glideBoost

    fun secondsToDawn(): Int = kotlin.math.ceil((dawnSeconds - elapsed).coerceAtLeast(0f)).toInt()

    /** Lays out how this run begins: its clock, and its first wallList, birds or breather. */
    private fun setUpOpening() {
        elapsedSeconds = (endless?.sunrise ?: 0) * dawnSeconds.toDouble() / 100
        if (bossRush) {
            rushBreather = RUSH_OPENING
        } else if (practice != null) {
            practice.walls.forEach { wall ->
                wallList +=
                    Wall(
                        nextWallId++,
                        wall.x,
                        gapCenter = if (wall.opened) wall.center else null,
                        baseCenter = wall.center,
                        openingHeight = wall.openingHeight,
                    )
            }
        } else if (level == null) {
            nextBossAt = elapsed + bossInterval()
            val opener = endless?.opener
            if (opener != null) {
                summonBoss(opener.kind)
                if (opener is OpeningBoss.Enraged) boss?.provoke()
            } else if (elapsedSeconds > 0.0) {
                // Use the regular generator at the chosen difficulty, without the tutorial wallList.
                spawnWalls()
            } else {
                addIntroWalls()
            }
        } else {
            level.walls.forEach { wall ->
                val id = nextWallId++
                wallList +=
                    Wall(
                        id,
                        wall.x,
                        baseCenter = wall.center,
                        weakHalfHeight = level.openingHeight / 2f - 2f,
                        openingHeight = level.openingHeight,
                        driftAmplitude = wall.drift,
                    )
                if (wall.wind != 0) {
                    gustList += WindGust(wall.x - GUST_RECOVERY_DISTANCE - GUST_WIDTH, GUST_WIDTH, wall.wind, id)
                }
            }
        }
    }

    private fun addIntroWalls() {
        val introCenters = floatArrayOf(350f, 392f, 328f)
        repeat(3) { index ->
            wallList += Wall(nextWallId++, 340f + index * 400f, baseCenter = introCenters[index])
        }
    }

    private fun bossInterval(): Float = BOSS_MIN_INTERVAL + random.nextFloat() * (BOSS_MAX_INTERVAL - BOSS_MIN_INTERVAL)

    /** Endless only: clears the sky and brings a boss in right away. */
    internal fun summonBoss(kind: BossKind = nextBossKind()) {
        if (endless == null || boss != null) return
        wallList.clear()
        gustList.clear()
        pulseList.clear()
        spawnBoss(kind)
    }

    /** Endless bosses escalate from the owl to the raven, then stay at the raven. */
    private fun nextBossKind(): BossKind = BossKind.entries[min(bossesDefeated, BossKind.entries.lastIndex)]

    private fun spawnBoss(kind: BossKind = nextBossKind()) {
        bossPending = false
        boss = BossFight(kind, events::add)
    }

    fun start() {
        if (phase != GamePhase.READY) return
        phase = GamePhase.PLAYING
        flap()
    }

    fun pause() {
        if (phase == GamePhase.PLAYING) {
            cancelPress()
            phase = GamePhase.PAUSED
        }
    }

    fun resume() {
        if (phase == GamePhase.PAUSED) phase = GamePhase.PLAYING
    }

    /** A touch starts with a flap; after the hold threshold it becomes a glide. */
    fun beginPress() {
        if (pressed || phase == GamePhase.PAUSED) return
        when (phase) {
            GamePhase.READY -> start()
            GamePhase.PLAYING -> flap()
            // A finished flight takes no more input; starting the next one is the client's choice.
            GamePhase.PAUSED, GamePhase.OVER, GamePhase.WON -> return
        }
        pressed = true
        pressTime = 0f
        gliding = false
    }

    /** Input timestamps keep dropped frames from misclassifying a hold. */
    fun endPress(heldSeconds: Float) {
        if (!pressed) return
        val wasGlide = phase == GamePhase.PLAYING && (gliding || heldSeconds >= HOLD_SECONDS)
        cancelPress()
        if (wasGlide) fire()
    }

    fun cancelPress() {
        pressed = false
        pressTime = 0f
        gliding = false
    }

    /** Quick taps and the start of holds move the moth without spending a shot. */
    fun flap() {
        if (phase != GamePhase.PLAYING) return
        birdVy = FLAP_SPEED
        events += GameEvent.FLAP
    }

    fun targetWall(): Wall? =
        wallList.firstOrNull {
            it.x > BIRD_X + BIRD_RADIUS && it.x <= WIDTH && it.gapCenter == null
        }

    /** Walls come first; the boss is the target once no closed wall is in view. */
    fun bossTarget(): BossFight? = boss?.takeIf { targetWall() == null && it.hittable() }

    fun canFire(): Boolean =
        phase == GamePhase.PLAYING && shotCooldown <= 0f && pulseList.isEmpty() &&
            (targetWall()?.let { !it.pulsePending } ?: (bossTarget() != null))

    /** Where the aim line ends, or null when nothing can be targeted. */
    fun aimX(): Float? = targetWall()?.x ?: bossTarget()?.let { it.x - it.radius }

    fun aimAligned(): Boolean =
        targetWall()?.let { abs(birdY - it.weakCenter) <= it.weakHalfHeight }
            ?: bossTarget()?.aligned(birdY)
            ?: false

    fun activeGust(): WindGust? = gustList.firstOrNull { BIRD_X >= it.x && BIRD_X <= it.x + it.width }

    private fun fire() {
        if (!canFire()) return
        val target = targetWall()
        if (target != null) {
            target.pulsePending = true
            pulseList += Pulse(target.id, BIRD_X + 14f, birdY)
        } else {
            pulseList += Pulse(BOSS_TARGET, BIRD_X + 14f, birdY)
        }
        guideY = birdY
        guideLife = 0.8f
        shotCooldown = SHOT_COOLDOWN
        events += GameEvent.FIRE
    }

    fun update(dt: Float) {
        if (phase != GamePhase.PLAYING || dt <= 0f) return
        // The dawn clock and the next boss timer wait while a boss is in the sky.
        // Boss rush is timed, so its clock never stops.
        if (boss == null || bossRush) elapsedSeconds += dt
        guideLife = max(0f, guideLife - dt)
        shotCooldown = max(0f, shotCooldown - dt)
        if (pressed && !gliding) {
            pressTime += dt
            if (pressTime >= HOLD_SECONDS) {
                gliding = true
                birdVy = max(birdVy, -105f)
            }
        }
        glideBoost =
            if (gliding) {
                min(GLIDE_BOOST_MAX, glideBoost + GLIDE_BOOST_ACCEL * dt)
            } else {
                max(0f, glideBoost - GLIDE_BOOST_DECEL * dt)
            }
        birdVy =
            min(
                if (gliding) GLIDE_FALL_LIMIT else 430f,
                birdVy + (if (gliding) GLIDE_GRAVITY else GRAVITY) * dt,
            )
        val speed = wallSpeed()
        val scroll = speed * dt
        // Sample halfway through the scroll so movement and the boss use the same wind for this tick.
        val sampleX = BIRD_X + scroll / 2f
        val wind = gustList.fold(0f) { push, gust -> push + gust.pushAt(sampleX) }.coerceIn(-1f, 1f)
        birdY += (birdVy + wind * GUST_DRIFT) * dt

        distanceTravelled += scroll
        wallList.forEach { wall ->
            wall.x -= scroll
            if (wall.gapCenter != null) wall.openAge += dt else wall.driftPhase += DRIFT_RATE * dt
            wall.missAge = max(0f, wall.missAge - dt)
        }
        gustList.forEach {
            it.x -= scroll
            if (it.dispersing) it.strength = max(0f, it.strength - dt / GUST_DISPERSE_SECONDS)
        }

        boss?.let { foe ->
            if (foe.enraged) gustList.forEach { it.dispersing = true }
            val draft = wind.compareTo(0f)
            foe.update(dt, birdY, draft)
            if (foe.windRequested) {
                foe.windRequested = false
                gustList += WindGust(WIDTH + 20f, GUST_WIDTH, if (random.nextBoolean()) -1 else 1, nextWallId)
            }
        }

        val pulseIterator = pulseList.iterator()
        while (pulseIterator.hasNext()) {
            val pulse = pulseIterator.next()
            pulse.x += PULSE_SPEED * dt
            if (pulse.targetId == BOSS_TARGET) {
                val foe = boss
                if (foe != null && pulse.x < foe.x - foe.radius) continue
                if (foe?.strike(pulse.y) == true) {
                    burst(foe.x, pulse.y)
                } else {
                    burst(min(foe?.x ?: WIDTH, WIDTH), pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                    events += GameEvent.MISS
                }
                pulseIterator.remove()
                continue
            }
            // Pulses reach their targets before wallList can leave the screen.
            val wall = wallList.first { it.id == pulse.targetId }
            if (pulse.x >= wall.x) {
                if (wall.x > BIRD_X + BIRD_RADIUS && wall.gapCenter == null) {
                    val center = wall.weakCenter
                    if (abs(pulse.y - center) <= wall.weakHalfHeight) {
                        wall.gapCenter = center
                        wall.openAge = 0f
                        burst(wall.x, center)
                        events += GameEvent.OPEN
                    } else {
                        wall.missAge = 0.42f
                        burst(wall.x, pulse.y.coerceIn(TOP, BOTTOM), warm = true)
                        events += GameEvent.MISS
                    }
                }
                wall.pulsePending = false
                pulseIterator.remove()
            }
        }

        sparkList.forEach {
            it.x += it.vx * dt
            it.y += it.vy * dt
            it.vy += 130f * dt
            it.life -= dt
        }
        sparkList.removeAll { it.life <= 0f }

        if (invincible) {
            birdY = birdY.coerceIn(TOP + BIRD_RADIUS, BOTTOM - BIRD_RADIUS)
        } else if (birdY - BIRD_RADIUS < TOP || birdY + BIRD_RADIUS > BOTTOM || wallList.any(::hitsWall) ||
            boss?.let { it.touches(BIRD_X, birdY, BIRD_RADIUS) || it.shotHits(BIRD_X, birdY, BIRD_RADIUS) } == true
        ) {
            cancelPress()
            phase = GamePhase.OVER
            events += GameEvent.HIT
            return
        }

        wallList.forEach { wall ->
            if (!wall.scored && wall.x + WALL_WIDTH < BIRD_X - BIRD_RADIUS) {
                wall.scored = true
                score++
                events += GameEvent.SCORE
            }
        }
        wallList.removeAll { it.x + WALL_WIDTH < -40f }
        gustList.removeAll { it.x + it.width < -40f || it.strength <= 0f }

        if (boss?.gone == true) {
            boss = null
            bossesDefeated++
            if (bossRush) {
                score = bossesDefeated
                rushBreather = RUSH_BREATHER
            } else if (endless != null) {
                score += BOSS_BONUS
                nextBossAt = elapsed + bossInterval()
            }
        }

        if (bossRush) {
            if (boss == null) {
                if (bossesDefeated == BossKind.entries.size) {
                    cancelPress()
                    phase = GamePhase.WON
                    events += GameEvent.WIN
                } else {
                    rushBreather -= dt
                    if (rushBreather <= 0f) spawnBoss(BossKind.entries[bossesDefeated])
                }
            }
            return
        }
        if (level != null) {
            if (score == level.wallCount && boss == null) {
                val kind = level.boss
                if (kind != null && bossesDefeated == 0) {
                    boss = BossFight(kind, events::add)
                } else {
                    cancelPress()
                    phase = GamePhase.WON
                    events += GameEvent.WIN
                }
            }
            return
        }
        // Practice lays out its wallList once and never spawns or wins.
        if (practice != null) return
        if (boss != null) return
        if (!bossPending && elapsed >= nextBossAt) bossPending = true
        if (bossPending) {
            // Walls already in the sky clear out before the boss arrives.
            if (wallList.all { it.scored }) spawnBoss()
            return
        }
        spawnWalls()
    }

    private fun spawnWalls() {
        while ((wallList.lastOrNull()?.x ?: 0f) < WIDTH + 560f) {
            val progress = dawnProgress()
            val chance = gustChance()
            val gustBeforeWall = chance > 0f && !lastGapHadGust && random.nextFloat() < chance
            val minSpacing =
                if (gustBeforeWall) {
                    WALL_WIDTH + GUST_LEAD + GUST_WIDTH + GUST_RECOVERY_DISTANCE + 4f
                } else {
                    390f
                }
            val spacing = minSpacing + random.nextInt(0, 3) * 18f
            val previousWall = wallList.lastOrNull()
            // After a boss the sky is empty, so the next wall starts just off screen.
            val previousX = previousWall?.x ?: (WIDTH - 230f)
            val nextX = previousX + spacing
            val previousCenter = previousWall?.baseCenter ?: 350f
            val drifting = driftChance().let { it > 0f && random.nextFloat() < it }
            val amplitude = if (drifting) 28f + 30f * progress else 0f
            val center =
                (previousCenter + random.nextInt(-68, 69))
                    .coerceIn(TOP + 120f + amplitude, BOTTOM - 120f - amplitude)
            if (gustBeforeWall) {
                gustList +=
                    WindGust(
                        previousX + WALL_WIDTH + GUST_LEAD,
                        GUST_WIDTH,
                        if (random.nextBoolean()) -1 else 1,
                        nextWallId,
                    )
            }
            wallList +=
                Wall(
                    nextWallId++,
                    nextX,
                    baseCenter = center,
                    weakHalfHeight = 80f - 44f * progress,
                    openingHeight = 164f - 32f * progress,
                    driftAmplitude = amplitude,
                    driftPhase = if (drifting) random.nextFloat() * 6.283185f else 0f,
                )
            lastGapHadGust = gustBeforeWall
        }
    }

    fun gapHeight(wall: Wall): Float = wall.openingHeight

    private fun hitsWall(wall: Wall): Boolean {
        val left = wall.x
        val right = wall.x + WALL_WIDTH
        val gap = wall.gapCenter
        return if (gap == null) {
            circleRect(BIRD_X, birdY, BIRD_RADIUS, left, TOP, right, BOTTOM)
        } else {
            val half = gapHeight(wall) / 2f
            circleRect(BIRD_X, birdY, BIRD_RADIUS, left, TOP, right, gap - half) ||
                circleRect(BIRD_X, birdY, BIRD_RADIUS, left, gap + half, right, BOTTOM)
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
            val force = 55f + effectsRandom.nextFloat() * 105f
            sparkList +=
                Spark(
                    x,
                    y,
                    kotlin.math.cos(angle) * force,
                    kotlin.math.sin(angle) * force,
                    0.4f + effectsRandom.nextFloat() * 0.45f,
                    warm,
                )
        }
    }
}
