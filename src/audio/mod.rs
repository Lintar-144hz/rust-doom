//! Audio mixer for DMX PCM effects and music synthesis.

pub struct AudioMixer {
    pub sfx_volume: f32,
    pub music_volume: f32,
    pub muted: bool,
}

impl Default for AudioMixer {
    fn default() -> Self {
        Self {
            sfx_volume: 0.8,
            music_volume: 0.5,
            muted: false,
        }
    }
}

impl AudioMixer {
    pub fn mix_u8_pcm(&self, src_u8: &[u8], out_i16: &mut [i16]) {
        if self.muted || self.sfx_volume <= 0.001 {
            out_i16.fill(0);
            return;
        }
        for (dst, &s) in out_i16.iter_mut().zip(src_u8.iter()) {
            let centered = (s as i32 - 128) as f32 * 256.0 * self.sfx_volume;
            *dst = centered.clamp(i16::MIN as f32, i16::MAX as f32) as i16;
        }
    }
}
