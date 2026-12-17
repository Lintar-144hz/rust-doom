//! Collision detection, step height checks, and ray/segment intersection.

use crate::engine::Fixed;
use crate::world::{LevelMap, LineDef};

pub const MAX_STEP_HEIGHT: Fixed = Fixed(24 << 16);

#[derive(Copy, Clone, Debug)]
pub struct MoveCheck {
    pub allowed: bool,
    pub floor_z: Fixed,
    pub ceiling_z: Fixed,
}

pub fn box_intersects_segment(
    left: i32,
    bottom: i32,
    right: i32,
    top: i32,
    x1: i32,
    y1: i32,
    x2: i32,
    y2: i32,
) -> bool {
    let dx = (x2 - x1) as i64;
    let dy = (y2 - y1) as i64;
    let side = |px: i32, py: i32| -> i8 {
        let c = dx * (py - y1) as i64 - dy * (px - x1) as i64;
        if c > 0 { 1 } else if c < 0 { -1 } else { 0 }
    };
    let s1 = side(left, bottom);
    let s2 = side(right, bottom);
    let s3 = side(right, top);
    let s4 = side(left, top);
    !(s1 == s2 && s2 == s3 && s3 == s4 && s1 != 0)
}

pub fn check_linedefs_blocking(map: &LevelMap, x: Fixed, y: Fixed, radius: Fixed) -> bool {
    let bl = x.0 - radius.0;
    let br = x.0 + radius.0;
    let bb = y.0 - radius.0;
    let bt = y.0 + radius.0;
    for ld in &map.linedefs {
        let v1 = &map.vertices[ld.v1];
        let v2 = &map.vertices[ld.v2];
        if v1.x.0.max(v2.x.0) < bl
            || v1.x.0.min(v2.x.0) > br
            || v1.y.0.max(v2.y.0) < bb
            || v1.y.0.min(v2.y.0) > bt
        {
            continue;
        }
        if !box_intersects_segment(bl, bb, br, bt, v1.x.0, v1.y.0, v2.x.0, v2.y.0) {
            continue;
        }
        if ld.back_side < 0 || (ld.flags & 1) != 0 || (ld.flags & 4) == 0 {
            return true;
        }
    }
    false
}
