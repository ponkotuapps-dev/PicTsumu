//! x86_64 AVX2によるf64 RGBA積和・安定丸め。FMAや係数量子化は用いない。
use super::{Kernel, PixelSum};
use std::arch::x86_64::*;

/// 実行CPUでAVX2を使用可能か確認する。
pub(super) fn available() -> bool {
    std::arch::is_x86_feature_detected!("avx2")
}

/// 水平の各タップで4成分を同時に積和する。
/// # Safety
/// 呼出し側はAVX2の利用可能性を確認する。スライスの範囲は安全な添字で検査する。
#[target_feature(enable = "avx2")]
pub(super) unsafe fn horizontal_accumulate(
    kernels: &[Kernel],
    weights: &[f64],
    row: &mut [[f64; 4]],
    samples: &[[f64; 4]],
    start: u64,
    end: u64,
) {
    for (kernel, sum) in kernels.iter().zip(row.iter_mut()) {
        let first = kernel.start.max(start);
        let last = kernel.end.min(end);
        if first >= last {
            continue;
        }
        let coeff = kernel.offset + (first - kernel.start) as usize;
        // SAFETY: 各参照は4つの連続したf64を所有する。非整列ロードを用いる。
        let mut acc = unsafe { _mm256_loadu_pd(sum.as_ptr()) };
        for (sample, &wx) in samples[(first - start) as usize..(last - start) as usize]
            .iter()
            .zip(&weights[coeff..coeff + (last - first) as usize])
        {
            let value = unsafe { _mm256_loadu_pd(sample.as_ptr()) };
            // 丸め互換性のためFMAにまとめない。
            acc = _mm256_add_pd(acc, _mm256_mul_pd(value, _mm256_set1_pd(wx)));
        }
        unsafe { _mm256_storeu_pd(sum.as_mut_ptr(), acc) };
    }
}

/// 水平処理済みの各画素を垂直係数で積和する。
/// # Safety
/// AVX2を利用できるCPUで呼ぶ。
#[target_feature(enable = "avx2")]
pub(super) unsafe fn vertical_accumulate(sums: &mut [PixelSum], row: &[[f64; 4]], weight: f64) {
    let weight = _mm256_set1_pd(weight);
    for (sum, sample) in sums.iter_mut().zip(row) {
        // SAFETY: rgba・sampleは4つの連続したf64。PixelSumのweightには触れない。
        unsafe {
            let acc = _mm256_loadu_pd(sum.rgba.as_ptr());
            let value = _mm256_loadu_pd(sample.as_ptr());
            _mm256_storeu_pd(
                sum.rgba.as_mut_ptr(),
                _mm256_add_pd(acc, _mm256_mul_pd(value, weight)),
            );
        }
    }
}

/// 4成分の正規化・安定丸めを同時に行う。丸め境界はNoneを返して旧積和へ戻す。
/// # Safety
/// AVX2を利用できるCPUで呼ぶ。
#[target_feature(enable = "avx2")]
unsafe fn finish(pixel: PixelSum) -> Option<[u8; 4]> {
    const GUARD: f64 = 1e-8;
    if pixel.weight.abs() <= 1e-12 + 1e-10 {
        return None;
    }
    let alpha_sum = pixel.rgba[3];
    if alpha_sum.abs() <= 1e-10 {
        return pixel.rgba.iter().all(|&v| v == 0.0).then_some([0; 4]);
    }
    let alpha = (alpha_sum / pixel.weight).clamp(0.0, 1.0);
    if alpha_sum <= 1e-12 || alpha <= 0.0 {
        return Some([0; 4]);
    }
    // SAFETY: rgbaは4つの連続したf64。値は有効な画像の有限積和から来る。
    let rgb = _mm256_div_pd(
        unsafe { _mm256_loadu_pd(pixel.rgba.as_ptr()) },
        _mm256_set1_pd(alpha_sum),
    );
    let values = _mm256_blend_pd(rgb, _mm256_set1_pd(alpha * 255.0), 8);
    let zero = _mm256_setzero_pd();
    let max = _mm256_set1_pd(255.0);
    let positive = _mm256_cmp_pd(values, zero, _CMP_GT_OQ);
    let below_max = _mm256_cmp_pd(values, max, _CMP_LT_OQ);
    let inside = _mm256_and_pd(positive, below_max);
    let values = _mm256_min_pd(_mm256_max_pd(values, zero), max);
    let base = _mm256_cvtepi32_pd(_mm256_cvttpd_epi32(values));
    let fraction = _mm256_sub_pd(values, base);
    let half = _mm256_set1_pd(0.5);
    let distance = _mm256_andnot_pd(_mm256_set1_pd(-0.0), _mm256_sub_pd(fraction, half));
    let guard_rgb = GUARD / alpha;
    let guard = _mm256_set_pd(GUARD, guard_rgb, guard_rgb, guard_rgb);
    let near = _mm256_cmp_pd(distance, guard, _CMP_LE_OQ);
    if _mm256_movemask_pd(_mm256_and_pd(inside, near)) != 0 {
        return None;
    }
    let round_up = _mm256_and_pd(
        _mm256_cmp_pd(fraction, half, _CMP_GT_OQ),
        _mm256_set1_pd(1.0),
    );
    let lanes = _mm256_cvttpd_epi32(_mm256_add_pd(base, round_up));
    let mut output = [0i32; 4];
    // SAFETY: 4個のi32に非整列ストアする。飽和範囲内の整数だけが入る。
    unsafe { _mm_storeu_si128(output.as_mut_ptr().cast(), lanes) };
    Some(output.map(|n| n as u8))
}

/// 行まとめてAVX2丸めを計算する。戻り値Noneの画素は呼出し側が旧積和順で再評価する。
/// # Safety
/// AVX2を利用できるCPUで呼ぶ。
#[target_feature(enable = "avx2")]
pub(super) unsafe fn finish_row(
    sums: &[PixelSum],
    kernels: &[Kernel],
    vertical_weight: f64,
    output: &mut [Option<[u8; 4]>],
) {
    for ((&sum, kernel), dest) in sums.iter().zip(kernels).zip(output) {
        *dest = unsafe {
            finish(PixelSum {
                weight: kernel.weight_sum * vertical_weight,
                ..sum
            })
        };
    }
}

#[cfg(test)]
mod tests {
    //! AVX2丸めと移植可能なf64実装の一致を検証する。
    use super::*;

    /// 丸め境界・飽和・透明・様々な有限値でスカラーと同じ値または同じ再評価判定になる。
    #[test]
    fn avx2_rounding_matches_scalar() {
        if !available() {
            return;
        }
        for i in 0..50_000u64 {
            let n = i.wrapping_mul(0x9e3779b1).wrapping_add(17);
            let alpha = (n % 10_000) as f64 / 10_000.0;
            let weight = 1.0 + (n % 100) as f64 * 0.01;
            let alpha_sum = alpha * weight;
            let sum = PixelSum {
                weight,
                rgba: [
                    alpha_sum * ((n % 800) as f64 / 2.0 - 30.0),
                    alpha_sum * ((n % 1024) as f64 / 4.0),
                    alpha_sum * ((n % 2048) as f64 / 8.0),
                    alpha_sum,
                ],
            };
            assert_eq!(unsafe { finish(sum) }, sum.stable_finish());
        }
        for sum in [
            PixelSum::default(),
            PixelSum {
                weight: 1.,
                rgba: [0.; 4],
            },
            PixelSum {
                weight: 1.,
                rgba: [127.5, 34., 255., 1.],
            },
            PixelSum {
                weight: 1.,
                rgba: [0., 0., 0., 0.5 / 255.],
            },
        ] {
            assert_eq!(unsafe { finish(sum) }, sum.stable_finish());
        }
    }
}
