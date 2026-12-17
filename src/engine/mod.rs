//! Fixed-point math (16.16), BAM angles, and deterministic 256-entry DOOM RNG.

pub const FRACBITS: i32 = 16;
pub const FRACUNIT: i32 = 1 << FRACBITS;
pub const TICRATE: u32 = 35;

#[derive(Copy, Clone, Debug, PartialEq, Eq, Default)]
pub struct Fixed(pub i32);

impl Fixed {
    pub const ZERO: Fixed = Fixed(0);
    pub const ONE: Fixed = Fixed(FRACUNIT);

    #[inline]
    pub const fn from_int(v: i32) -> Self {
        Self(v << FRACBITS)
    }

    #[inline]
    pub const fn to_int(self) -> i32 {
        self.0 >> FRACBITS
    }

    #[inline]
    pub fn from_f64(v: f64) -> Self {
        Self((v * FRACUNIT as f64) as i32)
    }

    #[inline]
    pub fn to_f64(self) -> f64 {
        self.0 as f64 / FRACUNIT as f64
    }

    #[inline]
    pub fn mul(self, rhs: Self) -> Self {
        Self(((self.0 as i64 * rhs.0 as i64) >> FRACBITS) as i32)
    }

    #[inline]
    pub fn div(self, rhs: Self) -> Self {
        if (self.0.abs() as i64 >> 14) >= rhs.0.abs() as i64 {
            return if (self.0 ^ rhs.0) < 0 {
                Self(i32::MIN)
            } else {
                Self(i32::MAX)
            };
        }
        Self((((self.0 as i64) << FRACBITS) / rhs.0 as i64) as i32)
    }

    #[inline]
    pub fn approx_dist(dx: Self, dy: Self) -> Self {
        let adx = dx.0.abs();
        let ady = dy.0.abs();
        if adx < ady {
            Self(adx + ady - (adx >> 1))
        } else {
            Self(adx + ady - (ady >> 1))
        }
    }
}

pub const ANG45: u32 = 0x2000_0000;
pub const ANG90: u32 = 0x4000_0000;
pub const ANG180: u32 = 0x8000_0000;
pub const ANG270: u32 = 0xC000_0000;

#[inline]
pub fn bam_to_radians(bam: u32) -> f64 {
    (bam as f64 / 4_294_967_296.0) * std::f64::consts::TAU
}

#[inline]
pub fn radians_to_bam(rad: f64) -> u32 {
    let norm = rad.rem_euclid(std::f64::consts::TAU);
    ((norm / std::f64::consts::TAU) * 4_294_967_296.0) as u32
}

pub struct DoomRng {
    prnd_idx: usize,
    mrnd_idx: usize,
}

impl Default for DoomRng {
    fn default() -> Self {
        Self::new()
    }
}

impl DoomRng {
    pub const fn new() -> Self {
        Self {
            prnd_idx: 0,
            mrnd_idx: 0,
        }
    }

    pub fn p_random(&mut self) -> u8 {
        self.prnd_idx = (self.prnd_idx + 1) & 0xFF;
        RNDDATA[self.prnd_idx]
    }

    pub fn m_random(&mut self) -> u8 {
        self.mrnd_idx = (self.mrnd_idx + 1) & 0xFF;
        RNDDATA[self.mrnd_idx]
    }

    pub fn clear(&mut self) {
        self.prnd_idx = 0;
        self.mrnd_idx = 0;
    }
}

pub const RNDDATA: [u8; 256] = [
    0, 8, 109, 220, 222, 241, 149, 107, 75, 248, 254, 140, 16, 66,
    74, 21, 211, 47, 80, 242, 154, 27, 205, 128, 161, 89, 77, 36,
    95, 110, 85, 48, 212, 140, 211, 249, 22, 79, 200, 50, 28, 188,
    52, 140, 202, 120, 68, 145, 62, 70, 184, 190, 91, 197, 152, 224,
    149, 104, 25, 178, 252, 182, 202, 182, 141, 197, 4, 81, 181, 242,
    145, 42, 39, 227, 156, 198, 225, 193, 219, 93, 122, 175, 249, 0,
    175, 143, 70, 239, 46, 246, 163, 53, 163, 109, 168, 135, 2, 235,
    25, 92, 20, 145, 138, 77, 69, 166, 78, 176, 173, 212, 166, 113,
    94, 161, 41, 50, 239, 49, 111, 164, 70, 60, 2, 37, 171, 75,
    136, 156, 11, 56, 42, 146, 138, 229, 73, 146, 77, 61, 98, 196,
    135, 106, 63, 197, 195, 86, 96, 203, 113, 101, 170, 247, 181, 113,
    80, 250, 108, 7, 255, 237, 129, 226, 79, 107, 112, 166, 103, 241,
    24, 223, 239, 120, 198, 58, 60, 82, 128, 3, 184, 66, 143, 224,
    145, 224, 81, 206, 163, 45, 63, 90, 168, 119, 248, 136, 93, 127,
    220, 22, 145, 135, 122, 134, 156, 220, 181, 122, 220, 196, 49, 142,
    218, 84, 85, 81, 121, 124, 58, 183, 175, 173, 91, 211, 143, 98,
    116, 117, 98, 195, 85, 232, 224, 164, 182, 101, 167, 17, 188, 15,
    116, 54, 134, 97, 180, 47, 24, 188, 126, 225, 130, 166, 75, 32,
    66, 165, 89, 166,
];

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fixed_mul_and_div_match_doom() {
        let a = Fixed::from_int(3);
        let b = Fixed::from_f64(2.5);
        assert_eq!(a.mul(b).to_f64(), 7.5);
        assert_eq!(Fixed::from_int(15).div(Fixed::from_int(3)).to_int(), 5);
    }

    #[test]
    fn rng_matches_m_random_table() {
        let mut rng = DoomRng::new();
        assert_eq!(rng.p_random(), 8);
        assert_eq!(rng.p_random(), 109);
        assert_eq!(rng.p_random(), 220);
    }
}
