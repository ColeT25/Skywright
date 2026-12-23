package com.skywright.game

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FlightFrameTest {
    @Test fun aFrameKeepsTheAimAndSceneFromTheMomentItWasRead() {
        val game = GameCore(GameMode.Practice(listOf(PracticeWall(160f, 350f, 164f))))
        val ready = game.frame()
        assertEquals(GamePhase.READY, ready.phase)
        assertEquals(AimTarget(AimTargetKind.WALL, 160f, aligned = true), ready.aim.target)
        assertFalse(ready.aim.canFire)
        assertEquals(ShotStatus.READY, ready.aim.status)
        assertEquals(1f, ready.aim.charge)

        game.beginPress()
        assertTrue(game.aimState().canFire)
        game.endPress(GameCore.HOLD_SECONDS)
        val fired = game.frame()
        assertEquals(ShotStatus.IN_FLIGHT, fired.aim.status)
        assertEquals(PulseView(110f, 350f), fired.aim.pulse)
        assertEquals(0f, fired.aim.charge)

        game.update(0.1f)
        val opened = game.frame()
        assertNotNull(opened.walls.single().opening)
        assertEquals(ShotStatus.RECHARGING, opened.aim.status)
        assertTrue(opened.aim.charge > 0f && opened.aim.charge < 1f)
        assertNull(opened.aim.pulse)
        assertNull(opened.aim.target)
        assertEquals(160f, fired.walls.single().x)
        assertNull(fired.walls.single().opening)
        assertEquals(PulseView(110f, 350f), fired.aim.pulse)
        assertEquals(listOf(GameEvent.FLAP, GameEvent.FIRE, GameEvent.OPEN), game.takeEvents())
    }

    @Test fun aimIdentifiesABossOnceItIsInRange() {
        val game = GameCore(GameMode.Endless(opener = OpeningBoss.Calm(CalmBoss.GREY_OWL)))
        game.start()
        assertNull(game.aimState().target)

        game.update(0.6f)

        val frame = game.frame()
        val boss = assertNotNull(frame.boss)
        val target = assertNotNull(frame.aim.target)
        assertEquals(AimTargetKind.BOSS, target.kind)
        assertEquals(boss.x - boss.radius, target.x)
        assertTrue(frame.aim.canFire)
    }
}
