package com.example.doomport

import com.example.doomport.engine.FixedMath
import com.example.doomport.wad.SyntheticIwadBuilder
import com.example.doomport.wad.WadArchive
import com.example.doomport.wad.WadFile
import com.example.doomport.wad.WadLump
import com.example.doomport.wad.WadParser
import com.example.doomport.wad.WadType
import com.example.doomport.world.LevelMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WadAndBspTest {

    @Test
    fun syntheticIwad_parsesCleanlyWithAllRequiredLumps() {
        val bytes = SyntheticIwadBuilder.buildDemoIwadBytes()
        val wad = WadParser.parse(bytes, "demo.wad")
        assertEquals(WadType.IWAD, wad.type)

        val archive = WadArchive(wad)
        assertTrue(archive.mapNames.containsAll(listOf("E1M1", "E1M2", "E1M3")))
        assertTrue(archive.wallTextures.containsKey("STARTAN3"))
        assertTrue(archive.wallTextures.containsKey("DOORBLU"))
        assertTrue(archive.flats.containsKey("FLOOR4_8"))
        assertTrue(archive.flats.containsKey("NUKAGE1"))
        assertTrue(archive.sprites.containsKey("PISGA0"))
        assertTrue(archive.sprites.containsKey("TROOA0"))
        assertTrue(archive.sounds.containsKey("DSPISTOL"))
        assertTrue(archive.sounds.containsKey("DSDOROPN"))

        val pistolSound = archive.sounds["DSPISTOL"]
        assertNotNull(pistolSound)
        assertEquals(11025, pistolSound!!.sampleRate)
        assertTrue(pistolSound.samples.isNotEmpty())
    }

    @Test
    fun pwadOverride_replacesIwadLump() {
        val iwad = WadParser.parse(SyntheticIwadBuilder.buildDemoIwadBytes(), "iwad.wad")
        val customData = "OVERRIDE_LUMP".toByteArray()
        val pwad = WadFile(
            sourceName = "patch.wad",
            type = WadType.PWAD,
            lumps = listOf(WadLump("CUSTOM01", 0, customData.size, customData))
        )
        val archive = WadArchive(iwad, listOf(pwad))
        val loaded = archive.getLumpData("CUSTOM01")
        assertNotNull(loaded)
        assertEquals("OVERRIDE_LUMP", String(loaded!!))
    }

    @Test(expected = IllegalArgumentException::class)
    fun wadParser_rejectsCorruptMagic() {
        WadParser.parse(ByteArray(24) { 0x41 }, "bad.wad")
    }

    @Test
    fun bspTraversal_resolvesPlayerStartSubsector() {
        val wad = WadParser.parse(SyntheticIwadBuilder.buildDemoIwadBytes(), "demo.wad")
        val archive = WadArchive(wad)
        val map = LevelMap.loadFromWad(archive, "E1M1")

        assertTrue(map.sectors.size >= 5)
        assertTrue(map.nodes.isNotEmpty())
        assertTrue(map.subSectors.isNotEmpty())

        val sec = map.sectorAt(FixedMath.fromInt(192), FixedMath.fromInt(128))
        assertEquals(0, sec.index)
        assertEquals("FLOOR4_8", sec.floorPic)
    }
}
