//! IWAD / PWAD binary parser, patch_t column-post decoder, and DMX sound decoder.

#[derive(Copy, Clone, Debug, PartialEq, Eq)]
pub enum WadType {
    Iwad,
    Pwad,
}

#[derive(Clone, Debug)]
pub struct WadLump {
    pub name: String,
    pub offset: usize,
    pub size: usize,
    pub data: Vec<u8>,
}

#[derive(Clone, Debug)]
pub struct WadFile {
    pub wad_type: WadType,
    pub lumps: Vec<WadLump>,
}

#[derive(Clone, Debug)]
pub struct DoomPatch {
    pub width: u16,
    pub height: u16,
    pub left_offset: i16,
    pub top_offset: i16,
    pub pixels: Vec<i16>,
}

#[derive(Clone, Debug)]
pub struct DmxSound {
    pub name: String,
    pub sample_rate: u16,
    pub samples: Vec<u8>,
}

#[derive(Debug, PartialEq, Eq)]
pub enum WadError {
    TooSmall,
    InvalidMagic([u8; 4]),
    DirectoryOutOfBounds,
    LumpOutOfBounds(String),
}

pub fn read_lump_name(bytes: &[u8]) -> String {
    let mut s = String::with_capacity(8);
    for &b in bytes.iter().take(8) {
        if b == 0 {
            break;
        }
        s.push((b as char).to_ascii_uppercase());
    }
    s
}

#[inline]
fn read_i32_le(bytes: &[u8], ofs: usize) -> i32 {
    i32::from_le_bytes([bytes[ofs], bytes[ofs + 1], bytes[ofs + 2], bytes[ofs + 3]])
}

#[inline]
fn read_u16_le(bytes: &[u8], ofs: usize) -> u16 {
    u16::from_le_bytes([bytes[ofs], bytes[ofs + 1]])
}

#[inline]
fn read_i16_le(bytes: &[u8], ofs: usize) -> i16 {
    i16::from_le_bytes([bytes[ofs], bytes[ofs + 1]])
}

pub fn parse_wad(bytes: &[u8]) -> Result<WadFile, WadError> {
    if bytes.len() < 12 {
        return Err(WadError::TooSmall);
    }
    let magic = [bytes[0], bytes[1], bytes[2], bytes[3]];
    let wad_type = match &magic {
        b"IWAD" => WadType::Iwad,
        b"PWAD" => WadType::Pwad,
        _ => return Err(WadError::InvalidMagic(magic)),
    };

    let num_lumps = read_i32_le(bytes, 4);
    let dir_ofs = read_i32_le(bytes, 8);
    if num_lumps < 0 || dir_ofs < 12 {
        return Err(WadError::DirectoryOutOfBounds);
    }
    let num_lumps = num_lumps as usize;
    let dir_ofs = dir_ofs as usize;
    let dir_end = dir_ofs
        .checked_add(num_lumps.saturating_mul(16))
        .ok_or(WadError::DirectoryOutOfBounds)?;
    if dir_end > bytes.len() {
        return Err(WadError::DirectoryOutOfBounds);
    }

    let mut lumps = Vec::with_capacity(num_lumps);
    for i in 0..num_lumps {
        let entry = dir_ofs + i * 16;
        let file_pos = read_i32_le(bytes, entry);
        let size = read_i32_le(bytes, entry + 4);
        let name = read_lump_name(&bytes[entry + 8..entry + 16]);
        if file_pos < 0 || size < 0 {
            return Err(WadError::LumpOutOfBounds(name));
        }
        let pos = file_pos as usize;
        let sz = size as usize;
        let data = if sz > 0 {
            let end = pos
                .checked_add(sz)
                .ok_or_else(|| WadError::LumpOutOfBounds(name.clone()))?;
            if end > bytes.len() {
                return Err(WadError::LumpOutOfBounds(name));
            }
            bytes[pos..end].to_vec()
        } else {
            Vec::new()
        };
        lumps.push(WadLump {
            name,
            offset: pos,
            size: sz,
            data,
        });
    }

    Ok(WadFile { wad_type, lumps })
}

pub fn parse_patch(data: &[u8]) -> Option<DoomPatch> {
    if data.len() < 8 {
        return None;
    }
    let width = read_u16_le(data, 0);
    let height = read_u16_le(data, 2);
    let left_offset = read_i16_le(data, 4);
    let top_offset = read_i16_le(data, 6);
    if width == 0 || height == 0 || width > 4096 || height > 4096 {
        return None;
    }
    if data.len() < 8 + (width as usize) * 4 {
        return None;
    }
    let mut pixels = vec![-1i16; width as usize * height as usize];
    for x in 0..width as usize {
        let mut ofs = read_i32_le(data, 8 + x * 4) as usize;
        while ofs < data.len() {
            let top_delta = data[ofs];
            if top_delta == 0xFF {
                break;
            }
            if ofs + 3 >= data.len() {
                break;
            }
            let len = data[ofs + 1] as usize;
            let mut p = ofs + 3;
            for i in 0..len {
                if p >= data.len() {
                    break;
                }
                let y = top_delta as usize + i;
                if y < height as usize {
                    pixels[y * width as usize + x] = data[p] as i16;
                }
                p += 1;
            }
            ofs += 4 + len;
        }
    }
    Some(DoomPatch {
        width,
        height,
        left_offset,
        top_offset,
        pixels,
    })
}

pub fn parse_dmx_sound(name: &str, data: &[u8]) -> Option<DmxSound> {
    if data.len() < 8 {
        return None;
    }
    let fmt = read_u16_le(data, 0);
    if fmt != 3 {
        return None;
    }
    let sample_rate = read_u16_le(data, 2);
    let len = read_i32_le(data, 4).max(0) as usize;
    let avail = (data.len() - 8).min(len);
    if avail == 0 {
        return None;
    }
    let (start, end) = if avail > 32 {
        (24, 8 + avail - 16)
    } else {
        (8, 8 + avail)
    };
    Some(DmxSound {
        name: name.to_string(),
        sample_rate,
        samples: data[start..end].to_vec(),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_invalid_magic() {
        let mut bad = vec![0u8; 16];
        bad[0..4].copy_from_slice(b"NOPE");
        assert!(matches!(parse_wad(&bad), Err(WadError::InvalidMagic(_))));
    }

    #[test]
    fn parses_minimal_iwad() {
        let mut buf = Vec::new();
        buf.extend_from_slice(b"IWAD");
        buf.extend_from_slice(&1i32.to_le_bytes());
        buf.extend_from_slice(&16i32.to_le_bytes());
        buf.extend_from_slice(b"TEST");
        buf.extend_from_slice(&12i32.to_le_bytes());
        buf.extend_from_slice(&4i32.to_le_bytes());
        buf.extend_from_slice(b"DEMO\0\0\0\0");

        let wad = parse_wad(&buf).expect("valid IWAD");
        assert_eq!(wad.wad_type, WadType::Iwad);
        assert_eq!(wad.lumps.len(), 1);
        assert_eq!(wad.lumps[0].name, "DEMO");
        assert_eq!(wad.lumps[0].data, b"TEST");
    }
}
