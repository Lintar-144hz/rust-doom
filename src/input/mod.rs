//! Customizable landscape touchscreen control configuration.

#[derive(Clone, Debug)]
pub struct TouchLayoutConfig {
    pub joystick_x: f32,
    pub joystick_y: f32,
    pub button_scale: f32,
    pub alpha: f32,
    pub sensitivity: f32,
}

impl Default for TouchLayoutConfig {
    fn default() -> Self {
        Self {
            joystick_x: 0.14,
            joystick_y: 0.68,
            button_scale: 1.0,
            alpha: 0.68,
            sensitivity: 1.15,
        }
    }
}
