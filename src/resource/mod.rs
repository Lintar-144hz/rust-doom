//! Resource manager for merged IWAD/PWAD lumps, PLAYPAL, COLORMAP, flats, and sprites.

use std::collections::HashMap;
use crate::wad::{parse_dmx_sound, parse_patch, DmxSound, DoomPatch, WadFile, WadLump};

pub struct ResourceManager {
    lumps: Vec<WadLump>,
    by_name: HashMap<String, usize>,
    pub sounds: HashMap<String, DmxSound>,
    pub sprites: HashMap<String, DoomPatch>,
}

impl ResourceManager {
    pub fn from_wads(iwad: WadFile, pwads: Vec<WadFile>) -> Self {
        let mut lumps = iwad.lumps;
        for p in pwads {
            lumps.extend(p.lumps);
        }
        let mut by_name = HashMap::with_capacity(lumps.len());
        for (i, l) in lumps.iter().enumerate() {
            by_name.insert(l.name.clone(), i);
        }
        let mut sounds = HashMap::new();
        let mut sprites = HashMap::new();
        let mut in_sprites = false;
        for l in &lumps {
            match l.name.as_str() {
                "S_START" | "SS_START" => in_sprites = true,
                "S_END" | "SS_END" => in_sprites = false,
                _ => {
                    if in_sprites {
                        if let Some(p) = parse_patch(&l.data) {
                            sprites.insert(l.name.clone(), p);
                        }
                    } else if l.name.starts_with("DS") {
                        if let Some(s) = parse_dmx_sound(&l.name, &l.data) {
                            sounds.insert(l.name.clone(), s);
                        }
                    }
                }
            }
        }
        Self {
            lumps,
            by_name,
            sounds,
            sprites,
        }
    }

    pub fn lump_data(&self, name: &str) -> Option<&[u8]> {
        self.by_name
            .get(&name.to_ascii_uppercase())
            .map(|&idx| self.lumps[idx].data.as_slice())
    }
}
