//! Lanczos 3 による画像リサンプリング。

use super::{invalid, Builder, ImageLike, Rect, TileCachedImage};
use std::{io, path::Path};

/// 出力ピクセルの中心で Lanczos 3 を評価し、画像をリサイズする。
///
/// 入力は `ImageLike` のままとし、出力画像だけを実体化する。RGB は
/// アルファを乗算してフィルタ処理し、色空間の変換は行わない。
///
/// 出力は `parent` 内の一時タイル画像に書く。`disk_budget` は出力画素の
/// バイト数、`row_budget` は出力 1 行のバイト数を制限し、入力やキャッシュを
/// 含むジョブ全体の予算ではない。幅・高さは非ゼロかつ 2^53 以下とする。
/// 寸法不正、予算超過、入力読出し・出力書込み失敗時はエラーを返す。
/// 中止時は `Interrupted` を返し、未完成の一時画像は破棄する。
pub fn resized(
    source: &mut impl ImageLike,
    width: u64,
    height: u64,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<TileCachedImage> {
    let (source_w, source_h) = source.dimensions();
    // Above this limit f64 cannot represent every pixel coordinate exactly.
    const MAX_EXACT: u64 = 1 << 53;
    if [source_w, source_h, width, height]
        .iter()
        .any(|n| *n == 0 || *n > MAX_EXACT)
    {
        return Err(invalid("invalid or imprecise image dimensions"));
    }
    let row_bytes = width
        .checked_mul(4)
        .filter(|bytes| *bytes <= row_budget)
        .and_then(|bytes| usize::try_from(bytes).ok())
        .ok_or_else(|| invalid("output row exceeds budget"))?;
    let mut row = Vec::new();
    row.try_reserve_exact(row_bytes)
        .map_err(|_| io::Error::other("cannot allocate output row"))?;
    row.resize(row_bytes, 0);
    let mut builder = Builder::new(parent, width, height, disk_budget)?;
    for y in 0..height {
        for x in 0..width {
            if cancel.is_some_and(crate::CancelToken::is_cancelled) {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let pixel = sample_region(
                source,
                (0.0, 0.0, width as f64, height as f64),
                x,
                y,
                cancel,
            )?;
            let at = x as usize * 4;
            row[at..at + 4].copy_from_slice(&pixel);
        }
        builder.push_row_cancelable(&row, cancel)?;
    }
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    builder.finish_cancelable(cancel)
}

/// 中心からの距離に対する Lanczos 3 の重みを求める。
fn lanczos_weight(distance: f64) -> f64 {
    let distance = distance.abs();
    if distance < 1e-12 {
        return 1.0;
    }
    if distance >= 3.0 {
        return 0.0;
    }
    let x = std::f64::consts::PI * distance;
    (x.sin() / x) * ((x / 3.0).sin() / (x / 3.0))
}

/// 出力矩形の画素中心を入力画像へ対応させ、Lanczos 3 で読む。
/// 出力矩形は小数座標を許し、入力端では利用可能な重みを正規化する。
pub(crate) fn sample_region(
    source: &mut impl ImageLike,
    bounds: (f64, f64, f64, f64),
    x: u64,
    y: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<[u8; 4]> {
    let (input_w, input_h) = source.dimensions();
    let (left, top, right, bottom) = bounds;
    let (width, height) = (right - left, bottom - top);
    if input_w == 0
        || input_h == 0
        || input_w > (1 << 53)
        || input_h > (1 << 53)
        || !width.is_finite()
        || !height.is_finite()
        || width <= 0.0
        || height <= 0.0
    {
        return Err(invalid("invalid sampling bounds"));
    }
    let sx = (input_w as f64 / width).max(1.0);
    let sy = (input_h as f64 / height).max(1.0);
    let cx = ((x as f64 + 0.5 - left) / width) * input_w as f64 - 0.5;
    let cy = ((y as f64 + 0.5 - top) / height) * input_h as f64 - 0.5;
    if ![sx, sy, cx, cy].iter().all(|v| v.is_finite()) {
        return Err(invalid("invalid sampling coordinates"));
    }
    // An integer-positioned identity mapping has exact integer coordinates.
    // Computing those through division and multiplication can introduce tiny
    // rounding errors, sending most pixels through the Lanczos kernel instead.
    let (identity_x, identity_y) = (x as f64 - left, y as f64 - top);
    if width == input_w as f64
        && height == input_h as f64
        && left.fract() == 0.0
        && top.fract() == 0.0
        && identity_x >= 0.0
        && identity_y >= 0.0
        && identity_x < input_w as f64
        && identity_y < input_h as f64
    {
        let (ix, iy) = (identity_x as u64, identity_y as u64);
        let mut pixel = [0; 4];
        source.get_range(
            Rect::from_u64(ix, iy, ix + 1, iy + 1)
                .map_err(|_| invalid("pixel coordinate overflow"))?,
            &mut pixel,
        )?;
        return Ok(pixel);
    }
    lanczos_pixel(source, (input_w, input_h), (cx, cy), (sx, sy), cancel)
}

/// Lanczos フィルタの入力支持範囲を計算し、画像境界に収める。
fn support(center: f64, scale: f64, input: u64) -> (u64, u64) {
    let start = (center - 3.0 * scale).ceil().max(0.0) as u64;
    let end = ((center + 3.0 * scale).floor() as u64).min(input - 1);
    (start, end)
}

/// 入力領域の重み付き画素から、非乗算 RGBA の出力 1 画素を計算する。
fn lanczos_pixel(
    source: &mut impl ImageLike,
    input: (u64, u64),
    center: (f64, f64),
    scale: (f64, f64),
    cancel: Option<&crate::CancelToken>,
) -> io::Result<[u8; 4]> {
    let (cx, cy) = center;
    let (sx, sy) = scale;
    let (x0, x1) = support(cx, sx, input.0);
    let (y0, y1) = support(cy, sy, input.1);
    let mut weight_sum = 0.0;
    let mut alpha_sum = 0.0;
    let mut rgb = [0.0; 3];
    let mut visited = 0u64;
    for y in y0..=y1 {
        let wy = lanczos_weight((y as f64 - cy) / sy);
        if wy == 0.0 {
            continue;
        }
        for x in x0..=x1 {
            visited = visited.wrapping_add(1);
            if visited.is_multiple_of(1024) && cancel.is_some_and(crate::CancelToken::is_cancelled)
            {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let weight = wy * lanczos_weight((x as f64 - cx) / sx);
            if weight == 0.0 {
                continue;
            }
            let mut pixel = [0; 4];
            source.get_range(
                Rect::from_u64(
                    x,
                    y,
                    x.checked_add(1)
                        .ok_or_else(|| io::Error::other("pixel coordinate overflow"))?,
                    y.checked_add(1)
                        .ok_or_else(|| io::Error::other("pixel coordinate overflow"))?,
                )
                .map_err(|_| io::Error::other("pixel coordinate overflow"))?,
                &mut pixel,
            )?;
            let alpha = f64::from(pixel[3]) / 255.0;
            weight_sum += weight;
            alpha_sum += alpha * weight;
            for channel in 0..3 {
                rgb[channel] += f64::from(pixel[channel]) * alpha * weight;
            }
        }
    }
    if weight_sum.abs() < 1e-12 {
        return Err(io::Error::other("empty Lanczos kernel"));
    }
    let alpha = (alpha_sum / weight_sum).clamp(0.0, 1.0);
    if alpha_sum <= 1e-12 || alpha <= 0.0 {
        return Ok([0; 4]);
    }
    let mut result = [0; 4];
    for channel in 0..3 {
        result[channel] = (rgb[channel] / alpha_sum).round().clamp(0.0, 255.0) as u8;
    }
    result[3] = (alpha * 255.0).round() as u8;
    Ok(result)
}

#[cfg(test)]
mod tests {
    //! 大座標で等倍サンプリングした場合の透過色保持を検証する。
    use super::*;

    struct TransparentSource {
        calls: usize,
    }
    impl ImageLike for TransparentSource {
        /// 現在の画像座標系での幅と高さを返す。
        fn dimensions(&self) -> (u64, u64) {
            (130_000, 130_000)
        }
        /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
        fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
            self.calls += 1;
            assert_eq!(range, Rect::new(63, 63, 64, 64).unwrap());
            output.copy_from_slice(&[13, 37, 91, 0]);
            Ok(())
        }
    }

    /// Test case: Integer identity preserves transparent RGB at large coordinates.
    #[test]
    fn integer_identity_preserves_transparent_rgb_at_large_coordinates() {
        let mut source = TransparentSource { calls: 0 };
        let pixel =
            sample_region(&mut source, (0.0, 0.0, 130_000.0, 130_000.0), 63, 63, None).unwrap();
        assert_eq!(pixel, [13, 37, 91, 0]);
        assert_eq!(source.calls, 1);
    }
}
