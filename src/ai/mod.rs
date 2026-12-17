//! Map objects (Mobj) and enemy AI state transitions.

use crate::engine::Fixed;

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum MobjKind {
    Player,
    Zombieman,
    Shotgunner,
    Imp,
    Demon,
    Cacodemon,
    Baron,
    Barrel,
}

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum AiState {
    Idle,
    Chase,
    Pain,
    Dead,
}

#[derive(Clone, Debug)]
pub struct Mobj {
    pub id: u32,
    pub kind: MobjKind,
    pub x: Fixed,
    pub y: Fixed,
    pub z: Fixed,
    pub angle_bam: u32,
    pub health: i32,
    pub alive: bool,
    pub state: AiState,
}

impl Mobj {
    pub fn apply_damage(&mut self, damage: i32) {
        if !self.alive {
            return;
        }
        self.health = (self.health - damage).max(0);
        if self.health == 0 {
            self.alive = false;
            self.state = AiState::Dead;
        } else {
            self.state = AiState::Pain;
        }
    }
}
