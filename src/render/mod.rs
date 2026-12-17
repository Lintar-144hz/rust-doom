//! Graphics backend selection, framebuffer management, OpenGL ES, and Vulkan modules.

pub mod opengl;
pub mod vulkan;

pub const SCREEN_WIDTH: usize = 320;
pub const SCREEN_HEIGHT: usize = 200;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum GraphicsBackend {
    Auto,
    OpenGlEs3,
    Vulkan,
}

pub struct Framebuffer {
    pub width: usize,
    pub height: usize,
    pub rgba: Vec<u32>,
}

impl Framebuffer {
    pub fn new() -> Self {
        Self {
            width: SCREEN_WIDTH,
            height: SCREEN_HEIGHT,
            rgba: vec![0xFF00_0000; SCREEN_WIDTH * SCREEN_HEIGHT],
        }
    }

    pub fn clear(&mut self, color: u32) {
        self.rgba.fill(color);
    }
}

impl Default for Framebuffer {
    fn default() -> Self {
        Self::new()
    }
}
