//! 旧2次元直接積和との比較、ブロック境界、等倍・中止・資源上限を検証する。
use super::*;

/// 最適化前の2次元直接積和を参照値として保持する。
/// 出力矩形は小数座標を許し、入力端では利用可能な重みを正規化する。
fn scalar_reference(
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
    scalar_pixel(source, (input_w, input_h), (cx, cy), (sx, sy), cancel)
}

/// 入力領域の重み付き画素から、非乗算 RGBA の出力 1 画素を計算する。
fn scalar_pixel(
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

/// 座標から再現可能な半透明・不透明・隠れRGBを生成する試験画像。
struct TestImage {
    width: u64,
    height: u64,
    reads: u64,
    max_width: u64,
    pattern: u8,
}
impl TestImage {
    /// 指定寸法とパターンの試験画像を作る。
    fn new(width: u64, height: u64, pattern: u8) -> Self {
        Self {
            width,
            height,
            reads: 0,
            max_width: 0,
            pattern,
        }
    }

    /// 入力全体を保持せず、座標由来の画素を返す。
    fn pixel(&self, x: u64, y: u64) -> [u8; 4] {
        let n = x.wrapping_mul(0x9e3779b1) ^ y.wrapping_mul(0x85ebca77) ^ 0x31415926;
        let n = n.wrapping_mul(0x7feb352d) ^ (n >> 16);
        match self.pattern {
            0 => [n as u8, (n >> 8) as u8, (n >> 16) as u8, (n >> 24) as u8],
            1 => [n as u8, (n >> 8) as u8, (n >> 16) as u8, 255],
            2 => {
                if (x + y).is_multiple_of(2) {
                    [255, 0, 0, 255]
                } else {
                    [0, 0, 255, 0]
                }
            }
            3 => [73, 109, 201, 123],
            _ => [13, 37, 91, 0],
        }
    }
}
impl ImageLike for TestImage {
    /// 試験画像の寸法を返す。
    fn dimensions(&self) -> (u64, u64) {
        (self.width, self.height)
    }
    /// 任意の指定領域の座標模様を生成する。同時に読出し幅を記録する。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        assert!(
            range.left >= 0
                && range.top >= 0
                && range.right as u64 <= self.width
                && range.bottom as u64 <= self.height
        );
        assert_eq!(output.len() as u64, range.width() * range.height() * 4);
        self.reads += 1;
        self.max_width = self.max_width.max(range.width());
        for (i, pixel) in output.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            *pixel = self.pixel(
                range.left as u64 + i as u64 % range.width(),
                range.top as u64 + i as u64 / range.width(),
            );
        }
        Ok(())
    }
}

/// 行出力を旧直接積和と全成分完全一致で比較する。
fn compare(source: &mut TestImage, bounds: (f64, f64, f64, f64), xs: Range<u64>, ys: Range<u64>) {
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    for y in ys {
        let mut pixels = Vec::new();
        sampler
            .sample_row(source, bounds, xs.clone(), y, None, |x, pixel| {
                pixels.push((x, pixel))
            })
            .unwrap();
        assert_eq!(pixels.len() as u64, xs.end - xs.start);
        for (x, actual) in pixels {
            let expected = scalar_reference(source, bounds, x, y, None).unwrap();
            assert_eq!(
                actual, expected,
                "{}x{} pattern={} bounds={bounds:?} ({x},{y})",
                source.width, source.height, source.pattern
            );
        }
    }
}

/// 幅・高さの拡大縮小、小数位置、端、異なる倍率と各種アルファを比較する。
#[test]
fn separable_matches_direct_reference() {
    for pattern in 0..5 {
        let mut source = TestImage::new(17, 13, pattern);
        for (bounds, xs, ys) in [
            ((0., 0., 17., 13.), 0..17, 0..13),
            ((0., 0., 9., 7.), 0..9, 0..7),
            ((0., 0., 31., 27.), 0..31, 0..27),
            ((0., 0., 1., 1.), 0..1, 0..1),
            ((0., 0., 31., 3.), 0..31, 0..3),
            ((-2.25, -1.25, 18.75, 8.25), 0..19, 0..8),
            ((3.25, 4.25, 20.25, 17.25), 3..20, 4..17),
            ((-3., -2., 14., 11.), 0..14, 0..11),
        ] {
            compare(&mut source, bounds, xs, ys);
        }
    }
}

/// 水平キャッシュ・入力ブロック・出力ブロック上限を越えても参照値と一致する。
#[test]
fn bounded_blocks_and_uncached_weights_match_reference() {
    compare(
        &mut TestImage::new(4200, 3, 0),
        (0., 0., 2., 2.),
        0..2,
        0..2,
    );
    compare(
        &mut TestImage::new(7, 2, 1),
        (0., 0., 4200., 3.),
        0..4200,
        1..2,
    );
    // 1出力画素の支持範囲が係数キャッシュ上限を越える。
    let mut source = TestImage::new(70_000, 1, 0);
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    let mut actual = None;
    sampler
        .sample_row(&mut source, (0., 0., 1., 1.), 0..1, 0, None, |_, p| {
            actual = Some(p)
        })
        .unwrap();
    assert!(source.max_width <= INPUT_BLOCK);
    assert!(source.reads < 20);
    assert!(sampler.horizontal.weights.is_empty());
    let expected = scalar_reference(&mut source, (0., 0., 1., 1.), 0, 0, None).unwrap();
    assert_eq!(actual.unwrap(), expected);
}

/// 半整数の色・アルファ境界を旧積和順で評価し、透明な画素の不要な再読出しを避ける。
#[test]
fn rounding_guard_preserves_half_integer_boundaries() {
    let alpha_half = PixelSum {
        rgba: [0.0, 0.0, 0.0, 0.5 / 255.0],
        weight: 1.0,
    };
    assert!(alpha_half.stable_finish().is_none());
    let color_half = PixelSum {
        rgba: [127.5, 80.0, 20.0, 1.0],
        weight: 1.0,
    };
    assert!(color_half.stable_finish().is_none());
    let transparent = PixelSum {
        rgba: [0.0; 4],
        weight: 1.0,
    };
    assert!(transparent.stable_finish().is_some());
    let ordinary = PixelSum {
        rgba: [127.25, 80.0, 20.0, 1.0],
        weight: 1.0,
    };
    assert!(ordinary.stable_finish().is_some());
}

/// 大きな整数等倍位置では透明RGBを完全に保存し、範囲読出しで済む。
#[test]
fn integer_identity_preserves_transparent_rgb_at_large_coordinates() {
    let mut source = TestImage::new(130_000, 130_000, 4);
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    let mut pixels = Vec::new();
    sampler
        .sample_row(
            &mut source,
            (0., 0., 130_000., 130_000.),
            63..65,
            63,
            None,
            |_, pixel| pixels.push(pixel),
        )
        .unwrap();
    assert_eq!(pixels, [[13, 37, 91, 0]; 2]);
    assert_eq!(source.reads, 1);
}

/// 1/2縮小の読出し呼出し数を旧積和と比較し、行単位取得と作業領域上限を確認する。
#[test]
fn row_sampling_reduces_range_reads() {
    let mut source = TestImage::new(128, 96, 0);
    let bounds = (0., 0., 64., 48.);
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    let mut output = Vec::new();
    for y in 0..48 {
        sampler
            .sample_row(&mut source, bounds, 0..64, y, None, |_, pixel| {
                output.push(pixel)
            })
            .unwrap();
    }
    let batched_reads = source.reads;
    assert!(source.max_width > 1 && source.max_width <= INPUT_BLOCK);
    assert!(sampler.horizontal.kernels.len() as u64 <= MAX_CACHED_OUTPUTS);
    assert!(sampler.horizontal.weights.len() <= MAX_CACHED_WEIGHTS);
    assert!(sampler.vertical.len() as u64 <= INPUT_BLOCK);
    assert!(sampler.rgba.len() as u64 <= INPUT_BLOCK * 4);
    assert!(sampler.sums.len() as u64 <= OUTPUT_BLOCK);
    source.reads = 0;
    for y in 0..48 {
        for x in 0..64 {
            assert_eq!(
                output[(y * 64 + x) as usize],
                scalar_reference(&mut source, bounds, x, y, None).unwrap()
            );
        }
    }
    eprintln!("row reads={batched_reads}, direct reads={}", source.reads);
    assert!(batched_reads * 100 < source.reads);
}

/// 1画素軸・縦横の極端な比率と、同じサンプラーを異なる形状で再利用する場合を検証する。
#[test]
fn degenerate_axes_and_reused_geometry_match_reference() {
    for (width, height, target_w, target_h) in [
        (1, 15, 11, 2),
        (13, 1, 2, 17),
        (1, 1, 19, 23),
        (23, 3, 5, 29),
        (3, 23, 29, 5),
    ] {
        for pattern in 0..5 {
            compare(
                &mut TestImage::new(width, height, pattern),
                (0., 0., target_w as f64, target_h as f64),
                0..target_w,
                0..target_h,
            );
        }
    }
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    let mut first = TestImage::new(17, 13, 0);
    let mut second = TestImage::new(17, 13, 2);
    for y in 0..7 {
        for (index, (source, bounds)) in [
            (&mut first, (0., 0., 9., 7.)),
            (&mut second, (-0.25, -0.5, 8.75, 7.5)),
        ]
        .into_iter()
        .enumerate()
        {
            sampler.select_source(index);
            let mut pixels = Vec::new();
            sampler
                .sample_row(source, bounds, 0..9, y, None, |_, pixel| pixels.push(pixel))
                .unwrap();
            for x in 0..9 {
                assert_eq!(
                    pixels[x as usize],
                    scalar_reference(source, bounds, x, y, None).unwrap()
                );
            }
        }
    }
}

/// 同じ寸法・配置の異なる入力を続けて処理しても、水平中間行を流用しない。
#[test]
fn filtered_rows_are_scoped_to_input_identity() {
    let mut sampler = RowSampler::default();
    let mut first = TestImage::new(32, 24, 0);
    let mut second = TestImage::new(32, 24, 2);
    let bounds = (0., 0., 16., 12.);
    for (id, source) in [(0, &mut first), (1, &mut second)] {
        sampler.select_source(id);
        for y in 0..12 {
            let mut pixels = Vec::new();
            sampler
                .sample_row(source, bounds, 0..16, y, None, |_, pixel| {
                    pixels.push(pixel)
                })
                .unwrap();
            for x in 0..16 {
                assert_eq!(
                    pixels[x as usize],
                    scalar_reference(source, bounds, x, y, None).unwrap()
                );
            }
        }
        assert!(sampler.filtered.pixels.len() <= MAX_ROW_CACHE_PIXELS);
        assert!(sampler.filtered.tags.len() <= MAX_ROW_CACHE_ROWS);
    }
}

/// 同時描画する複数画像の係数と処理済み行を保ち、単一サンプラーより範囲読出しを削減する。
#[test]
fn sampler_pool_reuses_rows_across_interleaved_images() {
    let mut pool = RowSamplerPool::default();
    let mut single = RowSampler::default();
    let mut pooled = [TestImage::new(41, 33, 0), TestImage::new(37, 31, 2)];
    let mut uncached = [TestImage::new(41, 33, 0), TestImage::new(37, 31, 2)];
    let bounds = [(0.0, 0.0, 20.0, 16.0), (20.0, 0.0, 39.0, 16.0)];
    for y in 0..16 {
        for (id, (x, right)) in [(0, 20), (20, 39)].into_iter().enumerate() {
            let mut actual = Vec::new();
            pool.select(id)
                .sample_row(&mut pooled[id], bounds[id], x..right, y, None, |_, p| {
                    actual.push(p)
                })
                .unwrap();
            let mut expected = Vec::new();
            single.select_source(id);
            single
                .sample_row(&mut uncached[id], bounds[id], x..right, y, None, |_, p| {
                    expected.push(p)
                })
                .unwrap();
            assert_eq!(actual, expected);
        }
    }
    assert!(
        pooled.iter().map(|s| s.reads).sum::<u64>() < uncached.iter().map(|s| s.reads).sum::<u64>()
    );
    // 新しい画像が多数あっても固定上限で古いキャッシュが追い出される。
    for id in 2..MAX_RENDER_SAMPLERS + 2 {
        pool.select(id);
    }
    assert_eq!(pool.entries.len(), MAX_RENDER_SAMPLERS);
    assert!(!pool.entries.iter().any(|entry| entry.0 == 0));
    let mut actual = Vec::new();
    let mut new_image = TestImage::new(41, 33, 1);
    pool.select(0)
        .sample_row(&mut new_image, bounds[0], 0..20, 3, None, |_, p| {
            actual.push(p)
        })
        .unwrap();
    for x in 0..20 {
        assert_eq!(
            actual[x as usize],
            scalar_reference(&mut new_image, bounds[0], x, 3, None).unwrap()
        );
    }
}
