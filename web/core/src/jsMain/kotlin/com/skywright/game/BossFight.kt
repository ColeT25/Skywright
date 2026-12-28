package com.skywright.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The attacks a boss performs after each hover. */
public enum class BossMove { SWOOP, BLAST, VOLLEY }

/**
 * How a bird fights. [hitTightness] scales the hitbox relative to the body.
 * Each entry in [combos] is performed back to back before the bird hovers again.
 */
internal class BossTuning(
    val hoverSeconds: Float,
    val telegraphSeconds: Float,
    val swoopSpeed: Float,
    val swoopsPerCycle: Int,
    val bobAmplitude: Float,
    val combos: List<List<BossMove>>,
    val hitTightness: Float = 1f,
    /** The Night Raven stirs up a draft each time it settles. */
    val raisesWind: Boolean = false,
    /** The opening a volley leaves, and the narrower one an enraged bird leaves. */
    val volleyGap: Float = BossFight.VOLLEY_GAP,
    val enragedVolleyGap: Float = BossFight.ENRAGED_VOLLEY_GAP,
) {
    init {
        require(enragedVolleyGap <= volleyGap && enragedVolleyGap >= BossFight.MIN_VOLLEY_GAP) {
            "Volley gaps of $volleyGap and $enragedVolleyGap must narrow when enraged and stay at least ${BossFight.MIN_VOLLEY_GAP}."
        }
    }
}

/**
 * A bird leaving the sky mid-fight. Its [walls] fly in while it is away, each
 * doorway [openingHeight] tall unless the wall sets its own, and the sky scrolls
 * no faster than [maxBaseSpeed] before a glide's boost.
 */
internal class Retreat(
    val walls: List<LevelWall>,
    val openingHeight: Float = BossFight.GAUNTLET_OPENING_HEIGHT,
    val maxBaseSpeed: Float = BossFight.GAUNTLET_MAX_BASE_SPEED,
    /** Passes the bird tears across the sky on its way back, one after another, before it settles again. */
    val sweeps: List<SweepPass> = emptyList(),
) {
    init {
        require(walls.isNotEmpty()) { "A retreat needs walls to clear while the bird is away." }
    }
}

/**
 * One pass of a sweep. After [warningSeconds] of warning, the bird tears across
 * the sky from the right, and its wake hits anything between [top] and [bottom].
 */
public data class SweepPass(
    val top: Float,
    val bottom: Float,
    val warningSeconds: Float,
) {
    init {
        require(Playfield.TOP <= top && top < bottom && bottom <= Playfield.BOTTOM) { "A sweep must cross the sky: $top to $bottom" }
        require(warningSeconds >= BossFight.MIN_WARNING) { "A sweep needs at least ${BossFight.MIN_WARNING} s of warning" }
    }
}

/**
 * Once a bird's health falls to [health], it fights with [tuning], first leaving
 * on its [retreat] if it has one. A retreat at the bird's enrage health follows
 * its roar; any other retreat starts with a cry.
 */
internal class BossPhase(
    val health: Int,
    val tuning: BossTuning,
    val retreat: Retreat? = null,
)

/**
 * A boss bird. Each chapter ends with one, and boss rush and Endless fight
 * them in [rank] order. A bird is a [CalmBoss] or an [EnrageableBoss]; only
 * enrageable birds have an enraged phase, so only they can start enraged.
 * Add a bird as an entry of whichever enum fits; [entries] picks it up.
 */
public sealed interface BossKind {
    /**
     * The bird's stable identifier, such as "raven". Clients use it in flags,
     * saved files and URLs, so changing it breaks those. Display text is [title].
     */
    public val id: String

    /** The bird's place in the escalation order, from 0. */
    public val rank: Int
    public val title: String
    public val health: Int
    public val scale: Float

    public companion object {
        /** Every bird, in escalation order. */
        public val entries: List<BossKind> = (CalmBoss.entries + EnrageableBoss.entries).sortedBy { it.rank }

        /** The bird with this [id], or null if there is none. */
        public fun withId(id: String): BossKind? = entries.firstOrNull { it.id == id }
    }
}

/** Birds that fight at one pace until they fall. */
public enum class CalmBoss(
    override val id: String,
    override val rank: Int,
    override val title: String,
    override val health: Int,
    override val scale: Float,
    internal val tuning: BossTuning,
) : BossKind {
    GREY_OWL(
        id = "owl",
        rank = 0,
        title = "Grey Owl",
        health = 3,
        scale = 1.4f,
        tuning =
            BossTuning(
                2.8f,
                1.1f,
                420f,
                1,
                60f,
                listOf(listOf(BossMove.SWOOP), listOf(BossMove.BLAST)),
            ),
    ),
}

private val STORM_CROW_TUNING =
    BossTuning(
        2.1f,
        0.8f,
        640f,
        2,
        105f,
        listOf(
            listOf(BossMove.SWOOP),
            listOf(BossMove.BLAST),
            listOf(BossMove.VOLLEY),
        ),
        hitTightness = 0.8f,
    )

private val STORM_CROW_GAUNTLET =
    listOf(
        LevelWall(320f, 350f),
        LevelWall(650f, 340f, movement = WallMovement.DriftThroughCut(20f)),
        LevelWall(980f, 365f, movement = WallMovement.DriftThroughCut(22f)),
    )

private val NIGHTJAR_HUNT =
    BossTuning(
        1.6f,
        0.75f,
        660f,
        2,
        90f,
        listOf(
            listOf(BossMove.SWOOP, BossMove.BLAST),
            listOf(BossMove.BLAST, BossMove.VOLLEY),
            listOf(BossMove.SWOOP, BossMove.VOLLEY),
        ),
        hitTightness = 0.65f,
        raisesWind = true,
        volleyGap = 140f,
    )

private val NIGHTJAR_MOONLESS =
    BossTuning(
        1.2f,
        0.75f,
        700f,
        3,
        110f,
        listOf(
            listOf(BossMove.SWOOP, BossMove.BLAST, BossMove.BLAST),
            listOf(BossMove.BLAST, BossMove.VOLLEY),
            listOf(BossMove.SWOOP, BossMove.BLAST, BossMove.VOLLEY),
        ),
        // The moonless night is still: no drafts, only the bird.
        hitTightness = 0.65f,
        volleyGap = 136f,
    )

private val NIGHTJAR_ENRAGED =
    BossTuning(
        1.2f,
        0.75f,
        700f,
        3,
        110f,
        // Each threat follows the last instead of stacking on it: a dive never follows shots within a
        // combo, and a volley never charges while its own combo's blasts are still flying.
        listOf(
            listOf(BossMove.SWOOP, BossMove.VOLLEY),
            listOf(BossMove.SWOOP, BossMove.BLAST),
            listOf(BossMove.VOLLEY, BossMove.BLAST),
        ),
        hitTightness = 0.65f,
        volleyGap = 136f,
    )

/** The Nightjar's first retreat: a draft into closing doorways, then a draft into a smaller one. */
private val MOONLESS_STAIR =
    Retreat(
        listOf(
            LevelWall(440f, 300f, wind = -1, closing = WallClosing(), windRecovery = 200f),
            LevelWall(760f, 400f, movement = WallMovement.DriftThroughCut(28f), closing = WallClosing()),
            LevelWall(1080f, 330f, closing = WallClosing(rate = 30f)),
            LevelWall(1640f, 360f, wind = 1, openingHeight = 170f, windRecovery = 250f),
        ),
        openingHeight = 200f,
        maxBaseSpeed = 145f,
    )

/** The Nightjar's second retreat: moving, closing and drifting doorways, ending on a wide one. */
private val EYE_OF_THE_NIGHT =
    Retreat(
        listOf(
            LevelWall(320f, 350f, movement = WallMovement.DriftThroughCut(30f), closing = WallClosing()),
            LevelWall(640f, 300f, closing = WallClosing(floor = 130f)),
            LevelWall(960f, 400f, movement = WallMovement.DriftUntilCut(50f), closing = WallClosing(rate = 35f)),
            LevelWall(1280f, 330f, movement = WallMovement.DriftThroughCut(30f), openingHeight = 160f),
            LevelWall(1600f, 360f, openingHeight = 210f),
        ),
        openingHeight = 190f,
        maxBaseSpeed = 150f,
        // Any spot in one pass's clear sky can reach the next in its warning; the climbs get the longest.
        sweeps =
            listOf(
                SweepPass(58f, 400f, 1.1f),
                SweepPass(460f, 660f, 1.25f),
                SweepPass(200f, 460f, 1.1f),
                SweepPass(440f, 660f, 1.4f),
                SweepPass(258f, 660f, 1.4f),
            ),
    )

/** Birds that become enraged when their health falls to [enrageAt]. */
public enum class EnrageableBoss(
    override val id: String,
    override val rank: Int,
    override val title: String,
    override val health: Int,
    override val scale: Float,
    internal val enrageAt: Int,
    internal val tuning: BossTuning,
    /** What changes as the bird's health falls, from its highest threshold down. */
    internal val phases: List<BossPhase> = emptyList(),
) : BossKind {
    KESTREL(
        id = "kestrel",
        rank = 1,
        title = "Kestrel",
        health = 4,
        scale = 0.85f,
        enrageAt = 1,
        tuning =
            BossTuning(
                2.2f,
                0.8f,
                620f,
                2,
                110f,
                listOf(listOf(BossMove.SWOOP), listOf(BossMove.BLAST)),
            ),
    ),
    NIGHT_RAVEN(
        id = "raven",
        rank = 2,
        title = "Night Raven",
        health = 5,
        scale = 1.15f,
        enrageAt = 2,
        tuning =
            BossTuning(
                1.5f,
                0.7f,
                680f,
                2,
                120f,
                // A dive never follows a volley: the moth would still be pinned in the opening.
                listOf(
                    listOf(BossMove.SWOOP, BossMove.BLAST),
                    listOf(BossMove.SWOOP, BossMove.VOLLEY),
                    listOf(BossMove.BLAST, BossMove.VOLLEY),
                ),
                hitTightness = 0.75f,
                raisesWind = true,
            ),
    ),
    STORM_CROW(
        id = "crow",
        rank = 3,
        title = "Storm Crow",
        health = 7,
        scale = 1.15f,
        enrageAt = 4,
        tuning = STORM_CROW_TUNING,
        phases = listOf(BossPhase(4, STORM_CROW_TUNING, Retreat(STORM_CROW_GAUNTLET))),
    ),

    /** Small and quick, with the tightest hitbox for how far it bobs: shoot as its bob turns. */
    SHRIKE(
        id = "shrike",
        rank = 4,
        title = "Shrike",
        health = 6,
        scale = 0.8f,
        enrageAt = 2,
        tuning =
            BossTuning(
                1.8f,
                0.7f,
                720f,
                3,
                120f,
                // A dive never follows a volley, and a lone blast greets a moth coming out of the dives.
                listOf(
                    listOf(BossMove.SWOOP),
                    listOf(BossMove.BLAST, BossMove.BLAST),
                    listOf(BossMove.VOLLEY),
                    listOf(BossMove.SWOOP, BossMove.BLAST),
                ),
                hitTightness = 0.8f,
                volleyGap = 128f,
                enragedVolleyGap = 110f,
            ),
    ),

    /**
     * The last bird of the night, and the biggest. It hunts calmly and stirs up
     * drafts, retreats at 7 HP and returns with longer combos, then roars at 4 HP,
     * retreats again and returns enraged.
     */
    NIGHTJAR(
        id = "nightjar",
        rank = 5,
        title = "Nightjar",
        health = 10,
        scale = 1.5f,
        enrageAt = 4,
        tuning = NIGHTJAR_HUNT,
        phases =
            listOf(
                BossPhase(7, NIGHTJAR_MOONLESS, MOONLESS_STAIR),
                BossPhase(4, NIGHTJAR_ENRAGED, EYE_OF_THE_NIGHT),
            ),
    ),
    ;

    /** The health at which each of the bird's later phases begins, highest first. */
    public val phaseHealths: List<Int> get() = phases.map { it.health }

    /** Every retreat the bird makes, in the order it makes them. */
    internal val retreats: List<Retreat> get() = phases.mapNotNull { it.retreat }

    public companion object {
        /** The enrageable bird with this [id], or null if no bird with that id can be enraged. */
        public fun withId(id: String): EnrageableBoss? = entries.firstOrNull { it.id == id }
    }
}

public enum class BossState {
    ENTER,
    HOVER,
    TELEGRAPH,
    SWOOP,
    RETURN,
    CHARGE,
    ENRAGE,
    DEFEATED,
    RETREAT,
    GAUNTLET,
    RECOVER,

    /** A sweep's band is showing where the bird is about to tear across. */
    SWEEP_WARNING,

    /** The bird is tearing across the sky, and its wake fills the band. */
    SWEEP,
}

/** What a bird did during one [BossFight.update], for the core to act on. */
internal data class BossStep(
    val events: List<GameEvent> = emptyList(),
    /** The bird settled and wants a draft in the sky. */
    val raisesDraft: Boolean = false,
    /** The bird has left the sky, and its gauntlet's walls should fly in. */
    val opensGauntlet: Boolean = false,
)

/**
 * Where a volley opens for a moth at [mothY], [distance] away. Inside a draft
 * ([draft]: -1 up, 1 down) it opens the way the draft pushes; otherwise it opens
 * toward the middle of the sky, so the moth has to move.
 */
internal fun volleyGapFor(
    mothY: Float,
    draft: Int,
    distance: Float,
): Float {
    val upward =
        when {
            draft < 0 -> true
            draft > 0 -> false
            else -> mothY > BossFight.HOME_Y
        }
    val gap = if (upward) mothY - distance else mothY + distance
    return gap.coerceIn(Playfield.TOP + 100f, Playfield.BOTTOM - 100f)
}

/** A lone blast's velocity from its start toward the moth's height, kept to where a blast can fly. */
internal fun blastVelocity(
    fromX: Float,
    fromY: Float,
    mothY: Float,
): BlastVelocity {
    val dx = Moth.X - fromX
    val dy = mothY.coerceIn(Playfield.TOP + BossFight.SHOT_RADIUS, Playfield.BOTTOM - BossFight.SHOT_RADIUS) - fromY
    val length = sqrt(dx * dx + dy * dy)
    return BlastVelocity(dx / length * BossFight.BLAST_SPEED, dy / length * BossFight.BLAST_SPEED)
}

internal data class BlastVelocity(
    val vx: Float,
    val vy: Float,
)

/**
 * An air blast fired from a boss's beak. A lone blast flies in a straight line
 * toward where the moth was when it fired. Volley blasts fan out from the beak
 * and level off at [laneY].
 */
internal class BossShot(
    x: Float,
    y: Float,
    val vx: Float,
    vy: Float,
    val laneY: Float? = null,
    val radius: Float = BossFight.SHOT_RADIUS,
) {
    var x = x
        private set
    var y = y
        private set
    var vy = vy
        private set

    fun advance(dt: Float) {
        x += vx * dt
        y += vy * dt
        val lane = laneY ?: return
        if ((vy > 0f && y >= lane) || (vy < 0f && y <= lane)) {
            y = lane
            vy = 0f
        }
    }

    /** The height at which this blast will cross [atX]. */
    fun heightAt(atX: Float): Float = laneY ?: if (vx == 0f) y else y + vy * (atX - x) / vx

    override fun toString(): String = "BossShot(x=$x, y=$y, vx=$vx, vy=$vy, laneY=$laneY, radius=$radius)"
}

/**
 * A bird that hovers at the right edge, then dives along the moth's height or
 * charges air blasts. It can be hit whenever it is on screen and not diving;
 * a hit while a calm bird charges cancels the attack.
 *
 * Once enraged, everything the bird does runs at [ENRAGED_TEMPO] speed, but
 * each warning still lasts at least [MIN_WARNING] seconds.
 *
 * Only [GameCore] creates and drives a fight. The bird returns what it did from
 * [update] and [strike], and the core decides what to do about it.
 */
internal class BossFight(
    val kind: BossKind,
) : PulseTarget {
    companion object {
        const val HOME_X = 288f
        const val HOME_Y = 360f
        const val BASE_RADIUS = 22f
        const val BASE_HIT_RADIUS = 32f
        const val ENTER_SPEED = 260f
        const val RETURN_SPEED = 430f
        const val OFFSCREEN_X = Playfield.WIDTH + 70f
        const val HIT_FLASH = 0.3f
        const val SHOT_RADIUS = 13f
        const val BLAST_SPEED = 280f
        const val VOLLEY_SPEED = 230f
        const val BLAST_CHARGE = 0.85f
        const val VOLLEY_CHARGE = 1.25f
        const val FOLLOW_UP_CHARGE = 0.4f
        const val VOLLEY_SPACING = 46f
        const val VOLLEY_SHIFT = 180f
        const val FOLLOW_UP_VOLLEY_SHIFT = 120f
        const val VOLLEY_GAP = 150f
        const val ENRAGED_VOLLEY_GAP = 126f

        /** The narrowest volley opening a bird may leave: about four moths tall. */
        const val MIN_VOLLEY_GAP = 96f
        const val ENRAGE_SECONDS = 1.2f
        const val GAUNTLET_MAX_BASE_SPEED = 135f
        const val GAUNTLET_OPENING_HEIGHT = 232f
        const val GAUNTLET_RECOVERY_SECONDS = 1f
        const val ENRAGED_TEMPO = 1.3f
        const val MIN_WARNING = 0.6f
        const val HEARTBEAT_SECONDS = 0.7f
        const val VOLLEY_FAN_SECONDS = 0.25f
        const val SWEEP_SPEED = 950f

        /** How far the wake of a sweep trails behind the bird. */
        const val SWEEP_WAKE = 150f

        /** The beak's position relative to the bird's center, before scaling. */
        const val BEAK_X = -42f
        const val BEAK_Y = -3f
    }

    private val startingTuning =
        when (kind) {
            is CalmBoss -> kind.tuning
            is EnrageableBoss -> kind.tuning
        }

    /** How the bird fights now; a new phase can change it. */
    private var tuning = startingTuning

    /** The health at which this bird becomes enraged, or null if it never does. */
    private val enrageAt = (kind as? EnrageableBoss)?.enrageAt
    private val phases = (kind as? EnrageableBoss)?.phases.orEmpty()

    init {
        val thresholds = phases.map { it.health }
        require(thresholds.zipWithNext().all { (a, b) -> a > b } && thresholds.all { it in 1 until kind.health }) {
            "${kind.id}'s phases must start below its full health, from the highest threshold down: $thresholds"
        }
    }

    /** How many of its phases the bird has reached, from 0 for its opening one. */
    var phase = 0
        private set

    /** The retreat the bird is making, from its warning until it flies back in. */
    var retreat: Retreat? = null
        private set

    /** The pass being warned of or flown, while the bird sweeps on its way back from a retreat. */
    var sweep: SweepPass? = null
        private set
    private var sweepsLeft = ArrayDeque<SweepPass>()

    /** True while the bird warns of or tears through its sweeps. */
    val sweeping: Boolean get() = state == BossState.SWEEP_WARNING || state == BossState.SWEEP

    /** The retreat warning, wall run and recovery all use the moth's clock. */
    val inIntermission: Boolean
        get() =
            state == BossState.RETREAT || state == BossState.GAUNTLET || state == BossState.RECOVER ||
                (state == BossState.ENRAGE && retreat != null)

    fun finishGauntlet() {
        check(state == BossState.GAUNTLET)
        enter(BossState.RECOVER)
    }

    val radius: Float = BASE_RADIUS * kind.scale
    val hitRadius: Float = BASE_HIT_RADIUS * kind.scale * startingTuning.hitTightness

    var x = OFFSCREEN_X
        private set
    var y = HOME_Y
        private set
    var state = BossState.ENTER
        private set

    /** Time in the current state, on the bird's own (possibly enraged) clock. */
    var stateTime = 0f
        private set
    var health = kind.health
        private set
    var targetY = HOME_Y
        private set
    var hitFlash = 0f
        private set
    var spin = 0f
        private set
    var enraged = false
        private set

    /** Rises from 0 to 1 during the enraged roar and fades after defeat. */
    var fury = 0f
        private set

    /** The attack being charged, or null outside [BossState.CHARGE]. */
    var charging: BossMove? = null
        private set
    var chargeSeconds = 0f
        private set

    /** The opening a charged volley will leave. */
    var volleyGap = HOME_Y
        private set
    private val shotList = mutableListOf<BossShot>()

    /** The air blasts in flight. */
    val shots: List<BossShot> get() = shotList
    private val queued = ArrayDeque<BossMove>()
    private var swoopsLeft = tuning.swoopsPerCycle
    private var followUps = 0
    private var comboIndex = 0
    private var bobPhase = 0f
    private var fallSpeed = 0f
    private var heartbeat = 0f
    private val stepEvents = mutableListOf<GameEvent>()
    private var draftRaised = false

    val defeated: Boolean get() = state == BossState.DEFEATED

    /** True once the defeated bird has tumbled out of view. */
    val gone: Boolean get() = defeated && y > Playfield.BOTTOM + 80f * kind.scale

    val damage: Int get() = kind.health - health

    /** How fast the bird's clock runs compared with the moth's. */
    val tempo: Float get() = if (enraged) ENRAGED_TEMPO else 1f

    /** Hover length on the bird's clock; enraged birds also run that clock faster. */
    val hoverSeconds: Float get() = tuning.hoverSeconds

    /** 0 when a charge starts, 1 when the attack fires. */
    val chargeProgress: Float get() = if (state == BossState.CHARGE) (stateTime / chargeSeconds).coerceIn(0f, 1f) else 0f

    fun hittable(): Boolean =
        state != BossState.SWOOP && !defeated && state != BossState.ENRAGE && !inIntermission && !sweeping &&
            x <= Playfield.WIDTH - 12f

    fun aligned(pulseY: Float): Boolean = abs(pulseY - y) <= hitRadius

    /** What a burst at [pulseY] did to the bird, or null if it missed, which changes nothing. */
    fun strike(pulseY: Float): GameEvent? {
        if (!hittable() || !aligned(pulseY)) return null
        health--
        hitFlash = HIT_FLASH
        if (health <= 0) {
            enter(BossState.DEFEATED)
            fallSpeed = -140f
            charging = null
            shotList.clear()
            return GameEvent.BOSS_DOWN
        }
        val reached = phases.getOrNull(phase)?.takeIf { health <= it.health }
        if (reached != null) beginPhase(reached)
        return when {
            !enraged && enrageAt != null && health <= enrageAt -> {
                enraged = true
                charging = null
                queued.clear()
                if (retreat != null) shotList.clear()
                enter(BossState.ENRAGE)
                GameEvent.BOSS_ENRAGE
            }
            reached?.retreat != null -> {
                // A calm bird cries and leaves at once, taking its attacks with it.
                charging = null
                queued.clear()
                shotList.clear()
                stepEvents += GameEvent.BOSS_CRY
                enter(BossState.RETREAT)
                GameEvent.BOSS_HIT
            }
            else -> {
                // A hit while charging knocks the attack, and the rest of the combo, out of a calm
                // bird. Enraged birds take the damage but keep charging.
                if (state == BossState.CHARGE && !enraged) {
                    charging = null
                    queued.clear()
                    enter(BossState.HOVER)
                }
                GameEvent.BOSS_HIT
            }
        }
    }

    override fun aimFrom(mothY: Float): AimTarget = AimTarget(AimTargetKind.BOSS, x - radius, aligned(mothY))

    override fun receivePulse(
        pulseX: Float,
        pulseY: Float,
    ): PulseResult {
        if (pulseX < x - radius) return PulseResult.InFlight
        val event = strike(pulseY) ?: return PulseResult.Miss(min(x, Playfield.WIDTH), pulseY.coerceIn(Playfield.TOP, Playfield.BOTTOM))
        return PulseResult.Hit(x, pulseY, event)
    }

    /** Play-testing aid: starts the fight already enraged, at the health where enrage begins, skipping any retreats. */
    fun provoke() {
        if (enrageAt == null || defeated) return
        health = enrageAt
        enraged = true
        while (phase < phases.size && phases[phase].health >= health) {
            val skipped = phases[phase++]
            if (skipped.tuning !== tuning) useTuning(skipped.tuning)
        }
    }

    private fun beginPhase(next: BossPhase) {
        phase++
        retreat = next.retreat
        if (next.tuning !== tuning) useTuning(next.tuning)
    }

    private fun useTuning(next: BossTuning) {
        tuning = next
        comboIndex = 0
        swoopsLeft = next.swoopsPerCycle
    }

    fun touches(
        mothX: Float,
        mothY: Float,
        mothRadius: Float,
    ): Boolean {
        if (defeated) return false
        if (state == BossState.SWEEP) {
            // The wake trails behind the bird across the whole band.
            val band = checkNotNull(sweep)
            val reached = mothX + mothRadius > x - radius && mothX - mothRadius < x + SWEEP_WAKE
            return reached && mothY + mothRadius > band.top && mothY - mothRadius < band.bottom
        }
        return overlaps(x, y, radius - 4f, mothX, mothY, mothRadius)
    }

    fun shotHits(
        mothX: Float,
        mothY: Float,
        mothRadius: Float,
    ): Boolean = shotList.any { overlaps(it.x, it.y, it.radius - 2f, mothX, mothY, mothRadius) }

    /** The heights of a volley's air blasts, leaving one opening around [gap]. */
    fun volleyHeights(gap: Float = volleyGap): List<Float> {
        val half = (if (enraged) tuning.enragedVolleyGap else tuning.volleyGap) / 2f
        val heights = mutableListOf<Float>()
        var height = Playfield.TOP + SHOT_RADIUS
        while (height <= Playfield.BOTTOM - SHOT_RADIUS) {
            if (abs(height - gap) > half + SHOT_RADIUS) heights += height
            height += VOLLEY_SPACING
        }
        return heights
    }

    /**
     * Advances the fight. [draft] is the direction of any draft pushing the moth
     * (-1 up, 1 down), so volleys never open against it. Returns what the bird did.
     */
    fun update(
        dt: Float,
        mothY: Float,
        draft: Int = 0,
    ): BossStep {
        val wasRetreating = state == BossState.RETREAT
        hitFlash = (hitFlash - dt).coerceAtLeast(0f)
        fury =
            if (enraged && !defeated && !inIntermission) {
                min(1f, fury + dt / ENRAGE_SECONDS)
            } else {
                max(0f, fury - dt)
            }
        if (enraged && !defeated && state != BossState.ENRAGE && !inIntermission) {
            heartbeat -= dt
            if (heartbeat <= 0f) {
                heartbeat = HEARTBEAT_SECONDS
                stepEvents += GameEvent.BOSS_PULSE
            }
        }
        // The roar and the fall play out in real time; everything else follows the bird's tempo.
        val step = if (state == BossState.ENRAGE || defeated || inIntermission || sweeping) dt else dt * tempo
        stateTime += step
        bobPhase += step * 1.7f
        shotList.forEach { it.advance(step) }
        shotList.removeAll { it.x < -it.radius - 10f || it.y < Playfield.TOP - 60f || it.y > Playfield.BOTTOM + 60f }
        when (state) {
            BossState.ENTER -> {
                x = (x - ENTER_SPEED * step).coerceAtLeast(HOME_X)
                ease(bobY(), step, 4f)
                if (x <= HOME_X) settle(HOME_Y, draft, continueCombo = false)
            }
            BossState.HOVER -> {
                ease(bobY(), step, 4f)
                if (stateTime >= hoverSeconds) startCombo(mothY, draft)
            }
            BossState.TELEGRAPH -> {
                ease(targetY, step, 9f)
                if (stateTime >= warning(tuning.telegraphSeconds)) enter(BossState.SWOOP)
            }
            BossState.SWOOP -> {
                y = targetY
                x -= tuning.swoopSpeed * step
                if (x < -70f) {
                    swoopsLeft--
                    x = OFFSCREEN_X
                    enter(BossState.RETURN)
                }
            }
            BossState.RETURN -> {
                x = (x - RETURN_SPEED * step).coerceAtLeast(HOME_X)
                if (swoopsLeft > 0) {
                    ease(mothY, step, 3f)
                    if (x <= HOME_X) telegraph(mothY)
                } else {
                    ease(bobY(), step, 4f)
                    if (x <= HOME_X) settle(mothY, draft, continueCombo = true)
                }
            }
            BossState.CHARGE -> {
                ease(bobY(), step, 4f)
                if (stateTime >= chargeSeconds) release(mothY, draft)
            }
            BossState.ENRAGE -> {
                ease(HOME_Y, step, 3f)
                if (stateTime >= ENRAGE_SECONDS) {
                    enter(if (retreat == null) BossState.HOVER else BossState.RETREAT)
                }
            }
            BossState.RETREAT -> {
                x = (x + ENTER_SPEED * step).coerceAtMost(OFFSCREEN_X)
                ease(HOME_Y - 85f, step, 3f)
                if (x >= OFFSCREEN_X) enter(BossState.GAUNTLET)
            }
            BossState.GAUNTLET -> Unit
            BossState.RECOVER -> {
                if (stateTime >= GAUNTLET_RECOVERY_SECONDS) {
                    sweepsLeft = ArrayDeque(checkNotNull(retreat).sweeps)
                    retreat = null
                    nextSweep()
                }
            }
            BossState.SWEEP_WARNING -> {
                val band = checkNotNull(sweep)
                y = (band.top + band.bottom) / 2f
                if (stateTime >= band.warningSeconds) {
                    stepEvents += GameEvent.BOSS_SWEEP
                    enter(BossState.SWEEP)
                }
            }
            BossState.SWEEP -> {
                x -= SWEEP_SPEED * step
                if (x + SWEEP_WAKE < -radius) {
                    x = OFFSCREEN_X
                    nextSweep()
                }
            }
            BossState.DEFEATED -> {
                fallSpeed += 620f * step
                y += fallSpeed * step
                x += 40f * step
                spin += step * 7f
            }
        }
        return BossStep(stepEvents.toList(), draftRaised, wasRetreating && state == BossState.GAUNTLET).also {
            stepEvents.clear()
            draftRaised = false
        }
    }

    /** Where a hovering boss will be after [seconds] of real time, ignoring easing. */
    fun hoverYIn(seconds: Float): Float = HOME_Y + tuning.bobAmplitude * sin(bobPhase + 1.7f * tempo * seconds)

    private fun bobY(): Float = hoverYIn(0f)

    /** A warning lasts its usual length, but never less than [MIN_WARNING] real seconds. */
    private fun warning(seconds: Float): Float = max(seconds, MIN_WARNING * tempo)

    private fun ease(
        goal: Float,
        dt: Float,
        rate: Float,
    ) {
        y += (goal - y) * min(1f, dt * rate)
    }

    /**
     * Back home. A bird that has just flown in hovers; one back from a dive
     * carries on with the rest of its combo, if [continueCombo].
     */
    private fun settle(
        mothY: Float,
        draft: Int,
        continueCombo: Boolean,
    ) {
        swoopsLeft = tuning.swoopsPerCycle
        // Drafts belong to the calm phase; an enraged bird's pace is hazard enough.
        if (tuning.raisesWind && !enraged) draftRaised = true
        if (continueCombo) nextMove(mothY, draft) else enter(BossState.HOVER)
    }

    private fun startCombo(
        mothY: Float,
        draft: Int,
    ) {
        queued.addAll(tuning.combos[comboIndex++ % tuning.combos.size])
        nextMove(mothY, draft)
    }

    private fun nextMove(
        mothY: Float,
        draft: Int,
    ) {
        val move = queued.removeFirstOrNull()
        if (move == null) {
            enter(BossState.HOVER)
            return
        }
        when (move) {
            BossMove.SWOOP -> {
                swoopsLeft = tuning.swoopsPerCycle
                telegraph(mothY)
            }
            BossMove.BLAST -> charge(move, warning(BLAST_CHARGE))
            BossMove.VOLLEY -> {
                volleyGap = volleyGapFor(mothY, draft, VOLLEY_SHIFT)
                charge(move, warning(VOLLEY_CHARGE))
            }
        }
        // Enraged birds follow a blast or volley with a second one.
        followUps = if (enraged && move != BossMove.SWOOP) 1 else 0
    }

    private fun charge(
        move: BossMove,
        seconds: Float,
    ) {
        charging = move
        chargeSeconds = seconds
        stepEvents += GameEvent.BOSS_CHARGE
        enter(BossState.CHARGE)
    }

    private fun release(
        mothY: Float,
        draft: Int,
    ) {
        val move = checkNotNull(charging)
        val beakX = x + BEAK_X * kind.scale
        val beakY = y + BEAK_Y * kind.scale
        if (move == BossMove.BLAST) {
            // Aim from the beak at where the moth is right now, so the whole path is visible.
            val velocity = blastVelocity(beakX, beakY, mothY)
            shotList += BossShot(beakX, beakY, velocity.vx, velocity.vy)
        } else {
            volleyHeights().forEach { lane ->
                shotList += BossShot(beakX, beakY, -VOLLEY_SPEED, (lane - beakY) / VOLLEY_FAN_SECONDS, laneY = lane)
            }
        }
        stepEvents += GameEvent.BOSS_FIRE
        charging = null
        if (followUps > 0) {
            followUps--
            if (move == BossMove.VOLLEY) volleyGap = volleyGapFor(mothY, draft, FOLLOW_UP_VOLLEY_SHIFT)
            charge(move, if (move == BossMove.VOLLEY) VOLLEY_CHARGE else FOLLOW_UP_CHARGE)
        } else {
            nextMove(mothY, draft)
        }
    }

    /** Warns of the next sweep, or flies the bird back in once the last has passed. */
    private fun nextSweep() {
        sweep = sweepsLeft.removeFirstOrNull()
        if (sweep == null) {
            enter(BossState.ENTER)
        } else {
            stepEvents += GameEvent.BOSS_CRY
            enter(BossState.SWEEP_WARNING)
        }
    }

    private fun telegraph(mothY: Float) {
        targetY = mothY.coerceIn(Playfield.TOP + radius, Playfield.BOTTOM - radius)
        stepEvents += GameEvent.BOSS_CRY
        enter(BossState.TELEGRAPH)
    }

    private fun enter(next: BossState) {
        state = next
        stateTime = 0f
    }

    override fun toString(): String = "BossFight(kind=${kind.id}, state=$state, health=$health)"

    private fun overlaps(
        ax: Float,
        ay: Float,
        aRadius: Float,
        bx: Float,
        by: Float,
        bRadius: Float,
    ): Boolean {
        val reach = aRadius + bRadius
        val dx = ax - bx
        val dy = ay - by
        return dx * dx + dy * dy < reach * reach
    }
}
