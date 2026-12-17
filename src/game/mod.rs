//! Core 35 Hz game loop state, weapons, skills, and TicCmd demo streams.

use crate::engine::{bam_to_radians, radians_to_bam, DoomRng, Fixed};

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum SkillLevel {
    Baby,
    Easy,
    Medium,
    Hard,
    Nightmare,
}

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum WeaponType {
    Fist,
    Pistol,
    Shotgun,
    Chaingun,
    RocketLauncher,
    PlasmaRifle,
    Bfg9000,
    Chainsaw,
    SuperShotgun,
}

#[derive(Copy, Clone, Debug, Default)]
pub struct TicCmd {
    pub forward_move: f32,
    pub side_move: f32,
    pub turn_delta: f32,
    pub fire: bool,
    pub use_action: bool,
    pub run: bool,
}

pub struct GameSession {
    pub skill: SkillLevel,
    pub tic_count: u32,
    pub health: i32,
    pub armor: i32,
    pub current_weapon: WeaponType,
    pub clips: i32,
    pub shells: i32,
    pub player_x: Fixed,
    pub player_y: Fixed,
    pub player_angle: u32,
    pub rng: DoomRng,
    pub demo_log: Vec<TicCmd>,
}

impl GameSession {
    pub fn new(skill: SkillLevel) -> Self {
        Self {
            skill,
            tic_count: 0,
            health: 100,
            armor: 0,
            current_weapon: WeaponType::Pistol,
            clips: 50,
            shells: 0,
            player_x: Fixed::from_int(192),
            player_y: Fixed::from_int(128),
            player_angle: 0x4000_0000,
            rng: DoomRng::new(),
            demo_log: Vec::new(),
        }
    }

    pub fn tick(&mut self, cmd: TicCmd) {
        self.tic_count += 1;
        self.demo_log.push(cmd);
        let rad = bam_to_radians(self.player_angle) - (cmd.turn_delta as f64 * 0.06);
        self.player_angle = radians_to_bam(rad);
        let speed = if cmd.run { 10.0 } else { 6.0 };
        let cos_a = rad.cos();
        let sin_a = rad.sin();
        self.player_x = Fixed(self.player_x.0 + Fixed::from_f64(cos_a * cmd.forward_move as f64 * speed).0);
        self.player_y = Fixed(self.player_y.0 + Fixed::from_f64(sin_a * cmd.forward_move as f64 * speed).0);
        if cmd.fire && self.current_weapon == WeaponType::Pistol && self.clips > 0 {
            self.clips -= 1;
            let _ = self.rng.p_random();
        }
    }
}
