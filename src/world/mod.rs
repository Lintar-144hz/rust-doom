//! Map geometry, BSP nodes, subsectors, sectors, and door thinkers.

use crate::engine::Fixed;

#[derive(Copy, Clone, Debug)]
pub struct Vertex {
    pub x: Fixed,
    pub y: Fixed,
}

#[derive(Clone, Debug)]
pub struct Sector {
    pub floor_height: Fixed,
    pub ceiling_height: Fixed,
    pub floor_pic: String,
    pub ceiling_pic: String,
    pub light_level: i16,
    pub special: i16,
    pub tag: i16,
}

#[derive(Clone, Debug)]
pub struct LineDef {
    pub v1: usize,
    pub v2: usize,
    pub flags: u16,
    pub special: i16,
    pub tag: i16,
    pub front_side: i16,
    pub back_side: i16,
}

#[derive(Clone, Debug)]
pub struct BspNode {
    pub x: Fixed,
    pub y: Fixed,
    pub dx: Fixed,
    pub dy: Fixed,
    pub right_child: u16,
    pub left_child: u16,
}

#[derive(Clone, Debug)]
pub struct SubSector {
    pub sector_index: usize,
    pub num_segs: u16,
    pub first_seg: u16,
}

pub struct LevelMap {
    pub name: String,
    pub vertices: Vec<Vertex>,
    pub sectors: Vec<Sector>,
    pub linedefs: Vec<LineDef>,
    pub subsectors: Vec<SubSector>,
    pub nodes: Vec<BspNode>,
}

impl LevelMap {
    pub fn point_on_side(&self, x: Fixed, y: Fixed, node: &BspNode) -> usize {
        if node.dx.0 == 0 {
            return if x.0 <= node.x.0 {
                usize::from(node.dy.0 > 0)
            } else {
                usize::from(node.dy.0 < 0)
            };
        }
        if node.dy.0 == 0 {
            return if y.0 <= node.y.0 {
                usize::from(node.dx.0 < 0)
            } else {
                usize::from(node.dx.0 > 0)
            };
        }
        let dx = (x.0 - node.x.0) as i64;
        let dy = (y.0 - node.y.0) as i64;
        let left = (node.dy.0 >> 16) as i64 * dx;
        let right = dy * (node.dx.0 >> 16) as i64;
        if right < left { 0 } else { 1 }
    }

    pub fn point_in_subsector(&self, x: Fixed, y: Fixed) -> Option<&SubSector> {
        if self.nodes.is_empty() {
            return self.subsectors.first();
        }
        let mut node_num = (self.nodes.len() - 1) as u16;
        while (node_num & 0x8000) == 0 {
            let node = self.nodes.get(node_num as usize)?;
            let side = self.point_on_side(x, y, node);
            node_num = if side == 0 {
                node.right_child
            } else {
                node.left_child
            };
        }
        self.subsectors.get((node_num & 0x7FFF) as usize)
    }
}
