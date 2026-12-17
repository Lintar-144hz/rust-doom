//! Save/Load binary state serialization.

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct SaveHeader {
    pub map_name: String,
    pub health: i32,
    pub armor: i32,
    pub tic_count: u32,
}
