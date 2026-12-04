//! 非乗算アルファの RGBA8 合成。
/// 非乗算アルファの RGBA8 画素を source-over で合成する。
#[inline]
pub(crate) fn over(dst: &mut [u8], src: [u8; 4]) {
    let sa = u32::from(src[3]);
    if sa == 0 {
        return;
    }
    // 透明な背景への合成は非乗算RGBAのままコピーできる。
    if sa == 255 || dst[3] == 0 {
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

#[cfg(test)]
mod tests {
    use super::over;

    /// 完全透明な背景の隠れRGBは合成結果に影響しない。透明な入力だけは背景を保持する。
    #[test]
    fn transparent_destination_matches_source_over() {
        for alpha in 0..=255 {
            let mut dst = [123, 45, 67, 0];
            let src = [91, 221, 17, alpha];
            over(&mut dst, src);
            assert_eq!(dst, if alpha == 0 { [123, 45, 67, 0] } else { src });
        }
    }
}
