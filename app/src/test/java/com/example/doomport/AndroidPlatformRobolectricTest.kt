package com.example.doomport

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.doomport.game.SkillLevel
import com.example.doomport.render.ActiveGraphicsBackend
import com.example.doomport.render.GraphicsBackendManager
import com.example.doomport.render.GraphicsBackendPreference
import com.example.doomport.render.GraphicsCapabilities
import com.example.doomport.save.SaveGameManager
import com.example.doomport.wad.SyntheticIwadBuilder
import com.example.doomport.wad.WadArchive
import com.example.doomport.wad.WadParser
import com.example.doomport.game.DoomEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidPlatformRobolectricTest {

    @Test
    fun mainActivity_launchesAndSurvivesPauseResume() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().resume().destroy()
    }

    @Test
    fun graphicsBackendManager_handlesVulkanFallbackHonesty() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val detected = GraphicsBackendManager.detectCapabilities(ctx)
        assertTrue(detected.openGlVersionString.startsWith("OpenGL ES"))

        val fakeCapsNoVulkan = GraphicsCapabilities(
            openGlEs3Supported = true,
            openGlVersionString = "OpenGL ES 3.2",
            vulkanHardwareSupported = false,
            vulkanNativeSwapchainAvailable = false,
            vulkanStatusReason = "Device reports no Vulkan hardware feature"
        )
        val res = GraphicsBackendManager.resolveBackend(GraphicsBackendPreference.VULKAN, fakeCapsNoVulkan)
        assertEquals(ActiveGraphicsBackend.OPENGL_ES_3, res.activeBackend)
        assertTrue(res.fallbackTriggered)
    }

    @Test
    fun saveGameManager_persistsAndRestoresSlotOnDisk() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val mgr = SaveGameManager(ctx)
        val wad = WadParser.parse(SyntheticIwadBuilder.buildDemoIwadBytes(), "demo.wad")
        val eng = DoomEngine(WadArchive(wad)).apply {
            startNewGame("E1M2", SkillLevel.HARD)
            health = 77
            armor = 45
        }
        mgr.saveToSlot(2, eng.captureSnapshot())
        val loaded = mgr.loadFromSlot(2)
        assertNotNull(loaded)
        assertEquals("E1M2", loaded!!.mapName)
        assertEquals(SkillLevel.HARD, loaded.skill)
        assertEquals(77, loaded.health)
        assertEquals(45, loaded.armor)
        mgr.deleteSlot(2)
    }
}
