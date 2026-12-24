package com.skywright.game

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkyEffectsTest {
    @Test fun aNewSkyShowsNothing() {
        val effects = SkyEffects()

        assertNull(effects.guide)
        assertTrue(effects.sparks.isEmpty())
    }

    @Test fun aBurstThrowsAnEvenRingOfSparksFromItsPoint() {
        checkProperty(seed = 11, cases = 100, generate = ::randomBurst) { (x, y, warm) ->
            val effects = SkyEffects()

            effects.burst(x, y, warm)

            assertEquals(SkyEffects.BURST_SPARKS, effects.sparks.size)
            effects.sparks.forEachIndexed { index, spark ->
                assertEquals(x, spark.x)
                assertEquals(y, spark.y)
                assertEquals(warm, spark.warm)
                assertTrue(spark.life >= 0.4f && spark.life <= 0.85f, "life ${spark.life}")
                val speed = hypot(spark.vx, spark.vy)
                assertTrue(speed >= 54.9f && speed <= 160.1f, "speed $speed")
                val heading = (atan2(spark.vy, spark.vx) + 2f * PI.toFloat()) % (2f * PI.toFloat())
                assertEquals(index * 2f * PI.toFloat() / SkyEffects.BURST_SPARKS, heading, 0.001f)
            }
        }
    }

    @Test fun everySkyDrawsTheSameSparksAndABurstAddsToThoseFlying() {
        checkProperty(seed = 17, cases = 50, generate = ::randomBurst) { (x, y, warm) ->
            val first = SkyEffects()
            val second = SkyEffects()
            first.burst(x, y, warm)
            second.burst(x, y, warm)
            assertEquals(first.sparks, second.sparks)

            val flying = first.sparks
            first.burst(y, x, !warm)

            assertEquals(2 * SkyEffects.BURST_SPARKS, first.sparks.size)
            assertEquals(flying, first.sparks.take(SkyEffects.BURST_SPARKS))
        }
    }

    @Test fun sparksFlyOnTheirVelocityAndFallUnderGravity() {
        checkProperty(seed = 29, cases = 100, generate = { it.nextInt(1, 11) / 100f }) { dt ->
            val effects = SkyEffects()
            effects.burst(180f, 350f)
            val before = effects.sparks

            effects.advance(dt)

            before.zip(effects.sparks).forEach { (was, spark) ->
                assertEquals(was.x + was.vx * dt, spark.x)
                assertEquals(was.y + was.vy * dt, spark.y)
                assertEquals(was.vx, spark.vx)
                assertEquals(was.vy + SkyEffects.SPARK_GRAVITY * dt, spark.vy)
                assertEquals(was.life - dt, spark.life)
                assertEquals(was.warm, spark.warm)
            }
        }
    }

    @Test fun aSparkLeavesTheMomentItsLifeRunsOutAndTheRestKeepTheirOrder() {
        checkProperty(seed = 37, cases = 100, generate = { it.nextInt(SkyEffects.BURST_SPARKS) }) { chosen ->
            val effects = SkyEffects()
            effects.burst(180f, 350f)
            val before = effects.sparks
            val dt = before[chosen].life

            effects.advance(dt)

            assertEquals(before.filter { it.life > dt }.map { it.life - dt }, effects.sparks.map { it.life })
        }
    }

    @Test fun theGuideFadesAwayAndANewShotRestartsIt() {
        checkProperty(
            seed = 43,
            cases = 100,
            generate = { random -> random.nextInt(70, 651).toFloat() to random.nextInt(1, 79) / 100f },
        ) { (y, dt) ->
            val effects = SkyEffects()

            effects.showGuide(y)
            assertEquals(ShotGuide(y, SkyEffects.GUIDE_SECONDS), effects.guide)

            effects.advance(dt)
            assertEquals(ShotGuide(y, SkyEffects.GUIDE_SECONDS - dt), assertNotNull(effects.guide))

            effects.showGuide(y + 1f)
            assertEquals(ShotGuide(y + 1f, SkyEffects.GUIDE_SECONDS), effects.guide)

            effects.advance(SkyEffects.GUIDE_SECONDS)
            assertNull(effects.guide, "The guide is gone the moment its life runs out")
        }
    }

    private fun randomBurst(random: Random) =
        Burst(random.nextInt(0, 361).toFloat(), random.nextInt(58, 661).toFloat(), random.nextBoolean())

    private data class Burst(
        val x: Float,
        val y: Float,
        val warm: Boolean,
    )
}
