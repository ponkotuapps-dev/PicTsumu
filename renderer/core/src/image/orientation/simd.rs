//! x86_64のSSE2で4×4の32bit画素を転置する。値の演算や色変換は行わない。

use std::arch::x86_64::*;

/// 4×4の転置をSSE2で行い、4画素未満の端はスカラーで処理する。
/// x86_64ではSSE2が必須のため実行時の追加のCPU機能判定は不要。
pub(super) fn transpose_block<const REVERSE_X: bool, const REVERSE_Y: bool>(
    source: &[[u8; 4]],
    dest: &mut [[u8; 4]],
    width: usize,
    height: usize,
    stride: usize,
) {
    assert!(width > 0 && height > 0 && stride >= width);
    assert_eq!(source.len(), width * height);
    assert!(dest.len() >= (height - 1) * stride + width);
    let w4 = width / 4 * 4;
    let h4 = height / 4 * 4;
    for y in (0..h4).step_by(4) {
        let sy = if REVERSE_Y { height - y - 4 } else { y };
        for x in (0..w4).step_by(4) {
            let sx = |i| if REVERSE_X { width - 1 - x - i } else { x + i };
            // SAFETY: 各元行の連続4画素と、4つの出力行の連続4画素は
            // 上のスライス長検査とw4/h4の範囲内にあり、非整列アクセスを使う。
            unsafe {
                let a = _mm_loadu_si128(source.as_ptr().add(sx(0) * height + sy).cast());
                let b = _mm_loadu_si128(source.as_ptr().add(sx(1) * height + sy).cast());
                let c = _mm_loadu_si128(source.as_ptr().add(sx(2) * height + sy).cast());
                let d = _mm_loadu_si128(source.as_ptr().add(sx(3) * height + sy).cast());
                let lo_ab = _mm_unpacklo_epi32(a, b);
                let hi_ab = _mm_unpackhi_epi32(a, b);
                let lo_cd = _mm_unpacklo_epi32(c, d);
                let hi_cd = _mm_unpackhi_epi32(c, d);
                let rows = [
                    _mm_unpacklo_epi64(lo_ab, lo_cd),
                    _mm_unpackhi_epi64(lo_ab, lo_cd),
                    _mm_unpacklo_epi64(hi_ab, hi_cd),
                    _mm_unpackhi_epi64(hi_ab, hi_cd),
                ];
                for (i, row) in rows.into_iter().enumerate() {
                    let dy = if REVERSE_Y { y + 3 - i } else { y + i };
                    _mm_storeu_si128(dest.as_mut_ptr().add(dy * stride + x).cast(), row);
                }
            }
        }
    }
    // 右端と下端を通常の画素単位のコピーで埋める。
    for y in 0..height {
        let sy = if REVERSE_Y { height - 1 - y } else { y };
        let start = if y < h4 { w4 } else { 0 };
        for x in start..width {
            let sx = if REVERSE_X { width - 1 - x } else { x };
            dest[y * stride + x] = source[sx * height + sy];
        }
    }
}
