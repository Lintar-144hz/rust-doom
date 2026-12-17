package com.example.doomport

import com.example.doomport.engine.DoomRng
import com.example.doomport.engine.FixedMath
import com.example.doomport.game.CardColor
import com.example.doomport.game.DoomEngine
import com.example.doomport.game.SkillLevel
import com.example.doomport.game.TicCmd
import com.example.doomport.game.WeaponType
import com.example.doomport.render.SoftwareDoomRenderer
import com.example.doomport.wad.SyntheticIwadBuilder
import com.example.doomport.wad.WadArchive
import com.example.doomport.wad.WadParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSimulationTest {

    private fun createEngine(): DoomEngine {
        val wad = WadParser.parse(SyntheticIwadBuilder.buildDemoIwadBytes(), "demo.wad")
        val archive = WadArchive(wad)
        return DoomEngine(archive).apply {
            startNewGame("E1M1", SkillLevel.MEDIUM)
        }
    }

    @Test
    fun fixedMathAndRng_matchOriginalDoom() {
        val a = FixedMath.fromInt(4)
        val b = FixedMath.fromDouble(2.5)
        assertEquals(10.0, FixedMath.toDouble(FixedMath.mul(a, b)), 0.001)
        assertEquals(5, FixedMath.toInt(FixedMath.div(FixedMath.fromInt(15), FixedMath.fromInt(3))))

        val rng = DoomRng()
        assertEquals(8, rng.pRandom())
        assertEquals(109, rng.pRandom())
        assertEquals(220, rng.pRandom())
    }

    @Test
    fun playerMovement_collidesWithOuterWallAndMovesForward() {
        val engine = createEngine()
        val startY = engine.player.y
        repeat(15) {
            engine.tick(TicCmd(forwardMove = 1.0f))
        }
        assertTrue("Player should advance north", engine.player.y > startY)

        // Move straight backward into south wall (y = 0) and confirm bounded inside room
        repeat(80) {
            engine.tick(TicCmd(forwardMove = -1.0f))
        }
        assertTrue("Player should stay inside room (> 0)", engine.player.y > FixedMath.fromInt(8))
    }

    @Test
    fun weaponFiring_consumesAmmoAndTracksKills() {
        val engine = createEngine()
        val initialClips = engine.ammo[com.example.doomport.game.AmmoType.CLIP] ?: 0
        engine.tick(TicCmd(fire = true))
        val afterClips = engine.ammo[com.example.doomport.game.AmmoType.CLIP] ?: 0
        assertEquals(initialClips - 1, afterClips)
        assertTrue(engine.playerAlerted)

        engine.cycleWeapon(1)
        assertEquals(WeaponType.FIST, engine.currentWeapon)
    }

    @Test
    fun demoRecordingAndSnapshotRoundTrip_isDeterministic() {
        val engine = createEngine()
        engine.recordingDemo = true
        val script = List(20) { TicCmd(forwardMove = 0.8f, turnDelta = 0.1f, fire = it == 5) }
        for (cmd in script) engine.tick(cmd)

        val endX = engine.player.x
        val endY = engine.player.y
        val snap = engine.captureSnapshot()

        // Replay same demo from fresh start
        val engine2 = createEngine()
        engine2.startDemoPlayback(engine.recordedTics)
        repeat(20) { engine2.tick(TicCmd()) }
        assertEquals(endX, engine2.player.x)
        assertEquals(endY, engine2.player.y)

        // Restore snapshot into fresh engine
        val engine3 = createEngine()
        engine3.restoreSnapshot(snap)
        assertEquals(snap.playerX, engine3.player.x)
        assertEquals(snap.playerY, engine3.player.y)
        assertEquals(snap.clips, engine3.ammo[com.example.doomport.game.AmmoType.CLIP])
    }

    @Test
    fun keyDoor_requiresBlueKeyBeforeOpening() {
        val engine = createEngine()
        // Position player directly south of blue door (192..288, y=832) facing north
        engine.player.x = FixedMath.fromInt(240)
        engine.player.y = FixedMath.fromInt(800)
        engine.player.angleBam = com.example.doomport.engine.AngleTables.ANG90.toUInt()

        engine.tick(TicCmd(use = true))
        assertTrue(engine.hudMessage.contains("BLUE KEY"))
        assertEquals(0, engine.map.activeDoors.size)

        // Grant blue key and try again
        engine.tick(TicCmd(use = false))
        engine.keys.add(CardColor.BLUE)
        engine.tick(TicCmd(use = true))
        assertTrue(engine.map.activeDoors.isNotEmpty())
    }

    @Test
    fun softwareRenderer_producesValidNonBlankFramebuffer() {
        val engine = createEngine()
        val renderer = SoftwareDoomRenderer()
        renderer.render(engine)

        val distinctColors = renderer.framebuffer.toSet()
        assertTrue("Rendered frame should contain textured scene colors", distinctColors.size > 10)
        assertNotEquals(0, renderer.framebuffer[0])

        engine.showAutomap = true
        renderer.render(engine)
        assertFalse(renderer.framebuffer.all { it == 0 })
    }
}
