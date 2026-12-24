package com.skywright.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A scripted one-thumb player for long simulation tests: quick flaps for
 * height, a real 0.2 s hold to aim, and dodging for boss attacks. It reads
 * only what the screen shows, and predicts its own hold with the game's
 * physics so shots land by design rather than by luck of the seed.
 */
internal class TestPilot {
    /** The height of the last doorway the pilot saw open, to hold while no wall is in view. */
    private var lastDoorway = 350f

    /**
     * Plays one frame. [heldFrames] is the value returned by the previous call:
     * 0 when nothing is held, otherwise how long the current hold has lasted.
     */
    fun guide(
        game: GameCore,
        frame: Int,
        heldFrames: Int,
    ): Int {
        if (heldFrames > 0) {
            if (heldFrames >= HOLD_FRAMES) {
                game.endPress(heldFrames * STEP)
                return 0
            }
            return heldFrames + 1
        }
        game.world.walls
            .lastOrNull { it.gapCenter != null }
            ?.gapCenter
            ?.let { lastDoorway = it }
        val wall =
            game.world.walls.firstOrNull {
                it.x + GameCore.WALL_WIDTH >= GameCore.BIRD_X - GameCore.BIRD_RADIUS && it.x <= GameCore.WIDTH
            }
        val boss = game.world.boss
        if (wall == null && boss != null && !boss.defeated && !boss.inIntermission) return fightBoss(game, boss, frame)
        val target = game.world.targetWall()
        if (target != null && readyToFire(game) && shotLandsOn(game, target)) {
            game.beginPress()
            return 1
        }
        // Sit below the band by the height a hold climbs, so a shot can start from the approach.
        // With no wall in view, hold the last doorway's height: the next band is usually near it.
        val desiredY =
            wall?.gapCenter
                ?: target?.let { it.weakCenterIn(HOLD_TIME + pulseTravel(game, it.x)) + holdClimb(game) }
                ?: lastDoorway
        if (frame > 0) flapToward(game, desiredY)
        return 0
    }

    /** Where the moth will be after [seconds] without flapping. */
    private fun coastY(
        game: GameCore,
        seconds: Float,
    ): Float = game.world.moth.y + fallSpeed(game) * seconds + GameCore.GRAVITY * seconds * seconds / 2f

    /** The vertical speed the moth is really moving at, including any draft. */
    private fun fallSpeed(game: GameCore): Float = game.world.moth.vy + windPush(game) * GameCore.GUST_DRIFT

    private fun windPush(
        game: GameCore,
        x: Float = GameCore.BIRD_X,
    ): Float =
        game.world.gusts
            .fold(0f) { push, gust -> push + gust.pushAt(x) }
            .coerceIn(-1f, 1f)

    /**
     * The most upward draft speed (negative is up) the moth will meet within
     * [seconds], read from the drafts drifting in on screen.
     */
    private fun updraftAhead(
        game: GameCore,
        seconds: Float,
    ): Float =
        (0..4).minOf { step ->
            windPush(game, GameCore.BIRD_X + game.wallSpeed() * seconds * step / 4f)
        } * GameCore.GUST_DRIFT

    /**
     * Flaps when the moth is below [desiredY] and not already climbing hard enough.
     * An updraft stretches each flap's climb, so the moth flaps lower to keep its
     * bounce centered, and never flaps when the climb would reach the ceiling.
     */
    private fun flapToward(
        game: GameCore,
        desiredY: Float,
    ) {
        // A flap's climb lasts about 0.4 s, so plan it for the strongest updraft arriving by then.
        val rise = flapRise(min(0f, updraftAhead(game, 0.4f)))
        if (game.world.moth.y - rise - GameCore.BIRD_RADIUS < GameCore.TOP + 6f) return
        val calmRise = flapRise(0f)
        val threshold = desiredY + 8f + max(0f, rise - calmRise) / 2f
        val falling = fallSpeed(game)
        // Far below the target, flap again before the last flap has peaked.
        val climbing = falling > 0f || (game.world.moth.y > desiredY + 80f && falling > -120f)
        if (game.world.moth.y > threshold && climbing) game.flap()
    }

    /** How far one flap lifts the moth in a draft moving it at [wind] units/s (positive is down). */
    private fun flapRise(wind: Float): Float {
        val lift = -GameCore.FLAP_SPEED - wind
        return if (lift <= 0f) 0f else lift * lift / (2f * GameCore.GRAVITY)
    }

    /** True when a shot pressed now can be released and fired at the end of the hold. */
    private fun readyToFire(game: GameCore): Boolean = game.world.pulse == null && game.world.moth.shotCooldown <= HOLD_TIME

    /** Where the moth will be when a hold pressed now is released, using the game's own physics. */
    private fun releaseY(game: GameCore): Float {
        val wind = windPush(game) * GameCore.GUST_DRIFT
        var y = game.world.moth.y
        var vy = GameCore.FLAP_SPEED
        var pressTime = 0f
        var gliding = false
        repeat(HOLD_FRAMES) {
            if (!gliding) {
                pressTime += STEP
                if (pressTime >= GameCore.HOLD_SECONDS) {
                    gliding = true
                    vy = max(vy, -105f)
                }
            }
            vy =
                min(
                    if (gliding) GameCore.GLIDE_FALL_LIMIT else 430f,
                    vy + (if (gliding) GameCore.GLIDE_GRAVITY else GameCore.GRAVITY) * STEP,
                )
            y += (vy + wind) * STEP
        }
        return y
    }

    /** How far below its release height the moth should be when it presses. */
    private fun holdClimb(game: GameCore): Float = game.world.moth.y - releaseY(game)

    /** Seconds a burst released after the hold takes to reach something now at [targetX]. */
    private fun pulseTravel(
        game: GameCore,
        targetX: Float,
    ): Float {
        val speed = game.wallSpeed()
        val atRelease = targetX - speed * HOLD_TIME
        return max(0f, atRelease - (GameCore.BIRD_X + 14f)) / (GameCore.PULSE_SPEED + speed)
    }

    private fun shotLandsOn(
        game: GameCore,
        wall: Wall,
    ): Boolean {
        val travel = pulseTravel(game, wall.x)
        val arrivalX = wall.x - game.wallSpeed() * (HOLD_TIME + travel)
        // The burst has to reach the wall before the wall reaches the moth.
        if (arrivalX <= GameCore.BIRD_X + GameCore.BIRD_RADIUS + 12f) return false
        val release = releaseY(game)
        if (release - GameCore.BIRD_RADIUS < GameCore.TOP + 8f) return false
        return abs(release - wall.weakCenterIn(HOLD_TIME + travel)) <= wall.weakHalfHeight - 6f
    }

    /** The middle of the widest space between blasts already in flight. */
    private fun openingIn(heights: List<Float>): Float {
        val edges = listOf(GameCore.TOP) + heights.sorted() + listOf(GameCore.BOTTOM)
        val (above, below) = edges.zipWithNext().maxBy { (a, b) -> b - a }
        return (above + below) / 2f
    }

    /**
     * Where to wait out a dive. Once clearly on one side of the lane, the moth
     * stays there, so a draft arriving mid-dodge can't turn it back through the lane.
     */
    private fun diveRefuge(
        game: GameCore,
        boss: BossFight,
    ): Float {
        val lane = boss.targetY
        val clearance = boss.radius - 4f + GameCore.BIRD_RADIUS
        val margin = clearance + 70f
        val up = (lane - margin).coerceAtLeast(GameCore.TOP + 40f)
        val down = (lane + margin).coerceAtMost(GameCore.BOTTOM - 40f)
        val upClear = lane - up >= clearance + 15f
        val downClear = down - lane >= clearance + 15f
        val push = gustAtMoth(game)?.direction ?: 0
        return when {
            !upClear -> down
            !downClear -> up
            game.world.moth.y < lane - clearance / 2f -> up
            game.world.moth.y > lane + clearance / 2f -> down
            // Still in the lane: leave the way a draft is already pushing, or toward the roomier side.
            push > 0 -> down
            push < 0 -> up
            lane > (GameCore.TOP + GameCore.BOTTOM) / 2f -> up
            else -> down
        }
    }

    /** The first draft whose span contains the moth, edges included. */
    private fun gustAtMoth(game: GameCore): WindGust? =
        game.world.gusts.firstOrNull { GameCore.BIRD_X >= it.x && GameCore.BIRD_X <= it.x + it.width }

    /** Dodges dives and blasts, flies to volley openings, and otherwise lines up a burst. */
    private fun fightBoss(
        game: GameCore,
        boss: BossFight,
        frame: Int,
    ): Int {
        val incoming = boss.shots.filter { it.x + it.radius > GameCore.BIRD_X - GameCore.BIRD_RADIUS }
        // Give blasts in flight a wide berth rather than steering back toward the bird.
        val danger =
            incoming
                .minByOrNull { abs(it.heightAt(GameCore.BIRD_X) - game.world.moth.y) }
                ?.takeIf { abs(it.heightAt(GameCore.BIRD_X) - game.world.moth.y) < it.radius + GameCore.BIRD_RADIUS + 70f }
        if (danger != null && incoming.size <= 2) {
            // A blast is aimed where the moth was, so pick the side deliberately: toward a coming
            // volley's opening if there is one, as long as the moth can get clear in time.
            val crossing = danger.heightAt(GameCore.BIRD_X)
            val clear = danger.radius + GameCore.BIRD_RADIUS + 25f
            val arrival = max(0f, danger.x - danger.radius - GameCore.BIRD_X - GameCore.BIRD_RADIUS) / max(1f, -danger.vx)
            val reach = danger.radius + GameCore.BIRD_RADIUS + 6f
            val canDown = crossing + clear < GameCore.BOTTOM - 40f && coastY(game, arrival) >= crossing + reach
            val canUp = crossing - clear > GameCore.TOP + 40f && game.world.moth.y - CLIMB_RATE * arrival <= crossing - reach
            val volley = boss.charging == BossMove.VOLLEY
            val preferDown = if (volley) boss.volleyGap > crossing else game.world.moth.y >= crossing
            val goDown =
                when {
                    preferDown && canDown -> true
                    !preferDown && canUp -> false
                    canDown -> true
                    canUp -> false
                    else -> preferDown
                }
            if (goDown) {
                // Drop only far enough to clear it, unless the volley opening is further down.
                val refuge = crossing + clear + 20f
                if (frame > 0) flapToward(game, if (volley) max(refuge, boss.volleyGap) else refuge)
            } else if (game.world.moth.y > crossing - 60f && fallSpeed(game) > -60f) {
                game.flap()
            }
            return 0
        }
        val desiredY =
            when {
                incoming.size > 2 -> openingIn(incoming.map { it.heightAt(GameCore.BIRD_X) })
                boss.charging == BossMove.VOLLEY -> boss.volleyGap
                boss.state == BossState.TELEGRAPH || boss.state == BossState.SWOOP -> diveRefuge(game, boss)
                else -> {
                    val lead = HOLD_TIME + (boss.x - boss.radius - GameCore.BIRD_X) / GameCore.PULSE_SPEED
                    val aimY = boss.hoverYIn(lead)
                    val window =
                        when (boss.state) {
                            BossState.HOVER -> boss.hoverSeconds
                            BossState.CHARGE -> boss.chargeSeconds
                            else -> 0f
                        }
                    val aim = (boss.hitRadius - 6f).coerceAtMost(24f)
                    if (readyToFire(game) && incoming.isEmpty() && boss.stateTime < window - lead &&
                        abs(releaseY(game) - aimY) <= aim
                    ) {
                        game.beginPress()
                        return 1
                    }
                    aimY + holdClimb(game)
                }
            }
        if (frame > 0) flapToward(game, desiredY)
        return 0
    }

    private companion object {
        /** Every aimed shot is a hold of this many frames, released on the next. */
        const val HOLD_FRAMES = 12
        const val STEP = 1f / 60f
        const val HOLD_TIME = HOLD_FRAMES * STEP

        /** A climb speed the pilot can sustain with repeated flaps, kept conservative. */
        const val CLIMB_RATE = 180f
    }
}
