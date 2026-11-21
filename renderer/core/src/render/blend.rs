//! ARGB 色変換と非乗算アルファの合成。
use crate::image::Argb;

pub(crate) fn argb(c: Argb) -> [u8; 4] {
    [
        (c.0 >> 16) as u8,
        (c.0 >> 8) as u8,
        c.0 as u8,
        (c.0 >> 24) as u8,
    ]
}
pub(crate) fn over(dst: &mut [u8], src: [u8; 4]) {
    let sa = u32::from(src[3]);
    if sa == 0 {
        return;
    }
    if sa == 255 {
        dst.copy_from_slice(&src);
        return;
    }
    let da = u32::from(dst[3]);
    let alpha = sa * 255 + da * (255 - sa);
    for c in 0..3 {
        let n = u32::from(src[c]) * sa * 255 + u32::from(dst[c]) * da * (255 - sa);
        dst[c] = ((n + alpha / 2) / alpha) as u8;
    }
    dst[3] = ((alpha + 127) / 255) as u8;
}
