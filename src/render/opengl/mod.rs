//! OpenGL ES 3.0 backend state and texture presentation descriptor.

pub struct OpenGlEsBackend {
    pub preserve_aspect_ratio: bool,
    pub scanlines: bool,
    pub initialized: bool,
}

impl OpenGlEsBackend {
    pub fn new() -> Self {
        Self {
            preserve_aspect_ratio: true,
            scanlines: false,
            initialized: false,
        }
    }

    pub fn validate_context(&mut self, major_version: u32) -> bool {
        self.initialized = major_version >= 3;
        self.initialized
    }
}

impl Default for OpenGlEsBackend {
    fn default() -> Self {
        Self::new()
    }
}
