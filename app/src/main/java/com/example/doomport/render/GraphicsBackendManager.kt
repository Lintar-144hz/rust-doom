package com.example.doomport.render

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

enum class GraphicsBackendPreference(val label: String) {
    AUTO("Automatic (Recommended)"),
    OPENGL_ES("OpenGL ES 3.0"),
    VULKAN("Vulkan (with OpenGL ES Fallback)")
}

enum class ActiveGraphicsBackend(val label: String) {
    OPENGL_ES_3("OpenGL ES 3.0"),
    VULKAN("Vulkan")
}

data class GraphicsCapabilities(
    val openGlEs3Supported: Boolean,
    val openGlVersionString: String,
    val vulkanHardwareSupported: Boolean,
    val vulkanNativeSwapchainAvailable: Boolean,
    val vulkanStatusReason: String
)

data class BackendResolution(
    val activeBackend: ActiveGraphicsBackend,
    val fallbackTriggered: Boolean,
    val statusMessage: String
)

/**
 * Probes real OpenGL ES 3.0 and Vulkan capabilities on the Android device and resolves
 * the active rendering backend with automatic fallback when Vulkan is unsupported or unavailable.
 */
object GraphicsBackendManager {

    fun detectCapabilities(context: Context): GraphicsCapabilities {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val glEsVersion = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        val major = (glEsVersion ushr 16) and 0xFFFF
        val minor = glEsVersion and 0xFFFF
        val gles3 = major >= 3

        val pm = context.packageManager
        val hasVulkanFeature = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)

        // Check whether native Rust/C++ Vulkan swapchain library (libdoom_rust.so) is packaged
        val nativeLibLoaded = isNativeRustVulkanLoaded()

        val vulkanReason = when {
            !hasVulkanFeature -> "Device reports no Vulkan hardware feature"
            !nativeLibLoaded -> "Device supports Vulkan hardware, but native Rust/NDK Vulkan swapchain library is not bundled in this APK; OpenGL ES 3.0 active"
            else -> "Vulkan 1.x native swapchain ready"
        }

        return GraphicsCapabilities(
            openGlEs3Supported = gles3,
            openGlVersionString = "OpenGL ES $major.$minor",
            vulkanHardwareSupported = hasVulkanFeature,
            vulkanNativeSwapchainAvailable = hasVulkanFeature && nativeLibLoaded,
            vulkanStatusReason = vulkanReason
        )
    }

    fun resolveBackend(
        preference: GraphicsBackendPreference,
        capabilities: GraphicsCapabilities
    ): BackendResolution {
        return when (preference) {
            GraphicsBackendPreference.AUTO -> {
                if (capabilities.vulkanNativeSwapchainAvailable) {
                    BackendResolution(
                        activeBackend = ActiveGraphicsBackend.VULKAN,
                        fallbackTriggered = false,
                        statusMessage = "Auto selected Vulkan"
                    )
                } else {
                    BackendResolution(
                        activeBackend = ActiveGraphicsBackend.OPENGL_ES_3,
                        fallbackTriggered = false,
                        statusMessage = "Auto selected OpenGL ES 3.0 (${capabilities.openGlVersionString})"
                    )
                }
            }
            GraphicsBackendPreference.OPENGL_ES -> {
                BackendResolution(
                    activeBackend = ActiveGraphicsBackend.OPENGL_ES_3,
                    fallbackTriggered = false,
                    statusMessage = "OpenGL ES 3.0 active"
                )
            }
            GraphicsBackendPreference.VULKAN -> {
                if (capabilities.vulkanNativeSwapchainAvailable) {
                    BackendResolution(
                        activeBackend = ActiveGraphicsBackend.VULKAN,
                        fallbackTriggered = false,
                        statusMessage = "Vulkan active"
                    )
                } else {
                    BackendResolution(
                        activeBackend = ActiveGraphicsBackend.OPENGL_ES_3,
                        fallbackTriggered = true,
                        statusMessage = "Fallback to OpenGL ES 3.0: ${capabilities.vulkanStatusReason}"
                    )
                }
            }
        }
    }

    private fun isNativeRustVulkanLoaded(): Boolean {
        return try {
            System.loadLibrary("doom_rust")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }
}
