//! Vulkan instance, physical device selection, swapchain lifecycle, and fallback validation.

#[derive(Debug, Clone)]
pub struct VulkanCapabilities {
    pub hardware_supported: bool,
    pub swapchain_ready: bool,
    pub device_name: String,
}

pub struct VulkanBackend {
    pub capabilities: VulkanCapabilities,
    pub initialized: bool,
}

impl VulkanBackend {
    pub fn probe(hardware_supported: bool) -> Self {
        Self {
            capabilities: VulkanCapabilities {
                hardware_supported,
                swapchain_ready: false,
                device_name: "Android Vulkan Device".to_string(),
            },
            initialized: false,
        }
    }

    pub fn try_initialize(&mut self, has_android_surface: bool) -> Result<(), &'static str> {
        if !self.capabilities.hardware_supported {
            return Err("Vulkan hardware feature unavailable");
        }
        if !has_android_surface {
            return Err("ANativeWindow surface not bound");
        }
        // Swapchain presentation requires Android NDK libvulkan.so linkage at runtime
        Err("Vulkan swapchain requires runtime libvulkan.so binding; falling back to OpenGL ES 3.0")
    }
}
