package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WallCollisionTest {
    @Test fun aWallOpeningClearsTheMothsCircleUpToEitherEdge() {
        checkProperty(
            seed = 35,
            cases = 100,
            generate = { random ->
                val center = random.nextInt(200, 521).toFloat()
                val halfHeight = random.nextInt(28, 96).toFloat()
                WallOpening(center - halfHeight, center + halfHeight)
            },
        ) { opening ->
            val wallX = Moth.X - 24f
            val radius = Moth.RADIUS
            val center = (opening.top + opening.bottom) / 2f

            assertTrue(hitsWall(center, wallX, null))
            assertFalse(hitsWall(center, wallX, opening))
            assertFalse(hitsWall(opening.top + radius, wallX, opening))
            assertFalse(hitsWall(opening.bottom - radius, wallX, opening))
            assertTrue(hitsWall(opening.top + radius - 0.25f, wallX, opening))
            assertTrue(hitsWall(opening.bottom - radius + 0.25f, wallX, opening))
        }
    }

    @Test fun aSolidWallHitsOnlyOnceItsFaceOverlapsTheCircle() {
        val leading = Moth.X + Moth.RADIUS
        val trailing = Moth.X - Moth.RADIUS - Wall.WIDTH

        assertFalse(hitsWall(350f, leading, null))
        assertTrue(hitsWall(350f, leading - 0.25f, null))
        assertTrue(hitsWall(350f, trailing + 0.25f, null))
        assertFalse(hitsWall(350f, trailing, null))
    }

    @Test fun theMothCanClearTheCornerEvenWhenItsBoundingBoxOverlaps() {
        val wallX = Moth.X + 8f
        val opening = WallOpening(300f, 400f)

        assertFalse(hitsWall(310f, wallX, opening))
        assertTrue(hitsWall(308f, wallX, opening))
    }
}
