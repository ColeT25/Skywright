package com.skywright.game

/** Flight coordinates shared by the simulation and its clients. */
public object Playfield {
    public const val WIDTH: Float = 360f
    public const val HEIGHT: Float = 720f

    /** Vertical limits of the flyable sky within the viewport. */
    public const val TOP: Float = 58f
    public const val BOTTOM: Float = 660f
}

/** A view of a flight at the time [GameCore.frame] was called. Reads do not drain events. */
public data class FlightFrame(
    val mode: GameMode,
    val phase: GamePhase,
    val score: Int,
    val bossesDefeated: Int,
    val flightTime: Float,
    val distanceTravelled: Float,
    val wallSpeed: Float,
    val progress: Float,
    /** Campaign walls cleared plus fractional progress to the next wall. Other modes report the score. */
    val campaignWallProgress: Float,
    val secondsToDawn: Int,
    val moth: MothView,
    val aim: AimState,
    val shotGuide: ShotGuide?,
    val walls: List<WallView>,
    val gusts: List<GustView>,
    val boss: BossView?,
    val sparks: List<SparkView>,
)

public data class MothView(
    val y: Float,
    val vy: Float,
    val gliding: Boolean,
) {
    val x: Float get() = Moth.X
    val radius: Float get() = Moth.RADIUS
}

public enum class AimTargetKind { WALL, BOSS }

public data class AimTarget(
    val kind: AimTargetKind,
    val x: Float,
    val aligned: Boolean,
)

public enum class ShotStatus { READY, RECHARGING, IN_FLIGHT }

public data class AimState(
    val target: AimTarget?,
    val canFire: Boolean,
    val status: ShotStatus,
    val charge: Float,
    val pulse: PulseView?,
)

public data class PulseView(
    val x: Float,
    val y: Float,
)

public data class ShotGuide(
    val y: Float,
    val life: Float,
)

public data class WallView(
    val x: Float,
    val weakCenter: Float,
    val weakHalfHeight: Float,
    val opening: WallOpening?,
    val driftAmplitude: Float,
    val driftVelocity: Float,
    val openingVelocity: Float?,
    val openAge: Float,
    val missAge: Float,
    /** How fast the doorway closes once cut, in units of height per second, or null if it never closes. */
    val closingRate: Float? = null,
    /** The height a closing doorway stops at, or null if it never closes. */
    val closingFloor: Float? = null,
    /** True while a cut doorway is still closing toward [closingFloor]. */
    val shrinking: Boolean = false,
) {
    val width: Float get() = Wall.WIDTH
}

public data class GustView(
    val x: Float,
    val width: Float,
    val direction: Int,
    val strength: Float,
)

public data class SparkView(
    val x: Float,
    val y: Float,
    val life: Float,
    val warm: Boolean,
)

public data class BossView(
    val kind: BossKind,
    val state: BossState,
    val x: Float,
    val y: Float,
    val radius: Float,
    val health: Int,
    val targetY: Float,
    val hitFlash: Float,
    val spin: Float,
    val enraged: Boolean,
    val fury: Float,
    val inIntermission: Boolean,
    val charging: BossMove?,
    val chargeProgress: Float,
    val volleyGap: Float,
    val volleyHeights: List<Float>,
    val shots: List<BossShotView>,
    /** How many of its later phases the bird has reached, from 0. */
    val phase: Int = 0,
    /** Seconds in the current state, on the bird's own clock. */
    val stateTime: Float = 0f,
    /** The band of the sweep being warned of or flown, if any. */
    val sweep: SweepPass? = null,
) {
    /** 0 when a sweep's warning starts, 1 when the bird tears across. */
    val sweepWarning: Float
        get() =
            when (state) {
                BossState.SWEEP_WARNING -> (stateTime / checkNotNull(sweep).warningSeconds).coerceIn(0f, 1f)
                BossState.SWEEP -> 1f
                else -> 0f
            }

    val damage: Int get() = kind.health - health
    val defeated: Boolean get() = state == BossState.DEFEATED

    public companion object {
        // Local coordinates for the charge effect on the boss sprite.
        public const val BEAK_X: Float = BossFight.BEAK_X
        public const val BEAK_Y: Float = BossFight.BEAK_Y
        public const val HEARTBEAT_SECONDS: Float = BossFight.HEARTBEAT_SECONDS

        /** How far a sweep's wake trails behind the bird. */
        public const val SWEEP_WAKE: Float = BossFight.SWEEP_WAKE
    }
}

public data class BossShotView(
    val x: Float,
    val y: Float,
    /** Horizontal velocity per game second. */
    val vx: Float,
    /** Vertical velocity per game second. */
    val vy: Float,
    val radius: Float,
    val laneY: Float?,
)
