//! 固定サイズの作業領域で Lanczos 3 の垂直・水平畳み込みを分離する。
//! 中間値は f64 の非量子化 premultiplied RGBA。画像全体・出力全体の中間バッファは持たない。

use super::super::{invalid, ImageLike, Rect};
use crate::CancelToken;
use std::{io, ops::Range};
#[cfg(target_arch = "x86_64")]
mod simd;

// 入力は最大4096画素、出力は最大1024画素ずつ処理する。
const INPUT_BLOCK: u64 = 4096;
const OUTPUT_BLOCK: u64 = 1024;
// 水平係数は最後に使用した1つの形状についてのみ保持し、巨大な形状では逐次計算する。
const MAX_CACHED_OUTPUTS: u64 = 4096;
const MAX_CACHED_WEIGHTS: usize = 65_536;
const MAX_EXACT: u64 = 1 << 53;
// 水平処理済み行の有界キャッシュ。f64 RGBA 最大2 MiB。
const MAX_ROW_CACHE_PIXELS: usize = 65_536;
const MAX_ROW_CACHE_ROWS: usize = 256;

/// 入力軸の寸法、出力矩形の開始位置と長さ。座標計算は旧実装と同じ順序。
#[derive(Clone, Copy, PartialEq)]
struct Axis {
    input: u64,
    origin: f64,
    extent: f64,
    scale: f64,
}
impl Axis {
    /// 不正な入力寸法と非有限な出力範囲・倍率を拒否する。
    fn new(input: u64, origin: f64, end: f64) -> io::Result<Self> {
        let extent = end - origin;
        if input == 0 || input > MAX_EXACT || !extent.is_finite() || extent <= 0.0 {
            return Err(invalid("invalid sampling bounds"));
        }
        let scale = (input as f64 / extent).max(1.0);
        if !scale.is_finite() {
            return Err(invalid("invalid sampling coordinates"));
        }
        Ok(Self {
            input,
            origin,
            extent,
            scale,
        })
    }

    /// 出力画素中心と、画像端でクリップした Lanczos の支持範囲を得る。
    fn kernel(self, output: u64) -> io::Result<Kernel> {
        let center = ((output as f64 + 0.5 - self.origin) / self.extent) * self.input as f64 - 0.5;
        if !center.is_finite() {
            return Err(invalid("invalid sampling coordinates"));
        }
        let (start, end) = support(center, self.scale, self.input);
        if start > end {
            return Err(io::Error::other("empty Lanczos kernel"));
        }
        Ok(Kernel {
            center,
            start,
            end: end + 1,
            offset: 0,
            weight_sum: 0.0,
        })
    }

    /// 軸が整数位置の等倍か判定する。
    fn is_identity(self) -> bool {
        self.extent == self.input as f64 && self.origin.fract() == 0.0
    }

    /// 整数位置の等倍で、指定出力範囲に対応する入力の開始位置を得る。
    fn identity_start(self, range: Range<u64>) -> Option<u64> {
        let start = range.start as f64 - self.origin;
        let end = (range.end - 1) as f64 - self.origin;
        (self.is_identity() && start >= 0.0 && end < self.input as f64).then_some(start as u64)
    }

    /// 入力画素に対応する元の Lanczos 3 係数を計算する。
    fn weight(self, kernel: Kernel, input: u64) -> f64 {
        lanczos_weight((input as f64 - kernel.center) / self.scale)
    }
}

/// 1出力座標に対応する支持範囲。end は排他的、offset は係数キャッシュのオフセット。
#[derive(Clone, Copy, Default)]
struct Kernel {
    center: f64,
    start: u64,
    end: u64,
    offset: usize,
    weight_sum: f64,
}

/// 水平係数のキャッシュ識別子。入力内容には依存しない。
#[derive(Clone, PartialEq)]
struct HorizontalKey {
    axis: Axis,
    output: Range<u64>,
}

/// 1行分の水平係数を、固定上限の範囲内だけ保持する。
#[derive(Default)]
struct HorizontalCache {
    key: Option<HorizontalKey>,
    kernels: Vec<Kernel>,
    weights: Vec<f64>,
}
impl HorizontalCache {
    /// 同じ形状の係数を再利用し、上限外ではキャッシュせず逐次処理する。
    fn prepare(&mut self, key: HorizontalKey, cancel: Option<&CancelToken>) -> io::Result<bool> {
        if self.key.as_ref() == Some(&key) {
            return Ok(!self.kernels.is_empty());
        }
        self.key = None;
        self.kernels.clear();
        self.weights.clear();
        let count = key.output.end - key.output.start;
        if count <= MAX_CACHED_OUTPUTS {
            reserve(&mut self.kernels, count as usize)?;
            let mut total = 0usize;
            for x in key.output.clone() {
                check_cancel(cancel)?;
                let mut kernel = key.axis.kernel(x)?;
                let Some(next) = usize::try_from(kernel.end - kernel.start)
                    .ok()
                    .and_then(|n| total.checked_add(n))
                    .filter(|&n| n <= MAX_CACHED_WEIGHTS)
                else {
                    self.kernels.clear();
                    break;
                };
                kernel.offset = total;
                self.kernels.push(kernel);
                total = next;
            }
            if !self.kernels.is_empty() {
                reserve(&mut self.weights, total)?;
                for kernel in &mut self.kernels {
                    for x in kernel.start..kernel.end {
                        if x.is_multiple_of(1024) {
                            check_cancel(cancel)?;
                        }
                        let weight = key.axis.weight(*kernel, x);
                        kernel.weight_sum += weight;
                        self.weights.push(weight);
                    }
                }
            }
        }
        self.key = Some(key);
        Ok(!self.kernels.is_empty())
    }
}

/// 出力1画素の未正規化重み付き premultiplied RGBA と重みの和。
#[derive(Clone, Copy, Default)]
struct PixelSum {
    rgba: [f64; 4],
    weight: f64,
}
impl PixelSum {
    /// 垂直畳み込み済みの1入力列に水平係数を適用する。
    fn add_column(&mut self, column: [f64; 4], wx: f64, vertical_weight: f64) {
        for (sum, sample) in self.rgba.iter_mut().zip(column) {
            *sum += sample * wx;
        }
        self.weight += wx * vertical_weight;
    }

    /// 正規化と丸めを一度だけ行う。旧積和順で再評価が必要な不安定な境界は None。
    fn stable_finish(self) -> Option<[u8; 4]> {
        const GUARD: f64 = 1e-8;
        if self.weight.abs() <= 1e-12 + 1e-10 {
            return None;
        }
        let alpha_sum = self.rgba[3];
        if alpha_sum.abs() <= 1e-10 {
            return self
                .rgba
                .iter()
                .all(|&value| value == 0.0)
                .then_some([0; 4]);
        }
        let alpha = (alpha_sum / self.weight).clamp(0.0, 1.0);
        if alpha_sum <= 1e-12 || alpha <= 0.0 {
            return Some([0; 4]);
        }
        let a = stable_round(alpha * 255.0, GUARD)?;
        let guard = GUARD / alpha;
        Some([
            stable_round(self.rgba[0] / alpha_sum, guard)?,
            stable_round(self.rgba[1] / alpha_sum, guard)?,
            stable_round(self.rgba[2] / alpha_sum, guard)?,
            a,
        ])
    }

    /// 旧実装と同じ正規化・アルファ除算・丸めで出力RGBAを得る。
    fn finish(self) -> io::Result<[u8; 4]> {
        if self.weight.abs() < 1e-12 {
            return Err(io::Error::other("empty Lanczos kernel"));
        }
        let alpha_sum = self.rgba[3];
        let alpha = (alpha_sum / self.weight).clamp(0.0, 1.0);
        if alpha_sum <= 1e-12 || alpha <= 0.0 {
            return Ok([0; 4]);
        }
        let mut result = [0; 4];
        for (out, sample) in result[..3].iter_mut().zip(self.rgba) {
            *out = (sample / alpha_sum).round().clamp(0.0, 255.0) as u8;
        }
        result[3] = (alpha * 255.0).round() as u8;
        Ok(result)
    }
}

/// 水平処理済みの入力行を入力Yの剰余で保持する。別画像・別形状の値は再利用しない。
#[derive(Default)]
struct FilteredRows {
    pixels: Vec<[f64; 4]>,
    tags: Vec<Option<u64>>,
    width: usize,
}
impl FilteredRows {
    /// 既存行を無効化し、次の入力から読み直す。
    fn clear(&mut self) {
        self.tags.fill(None);
    }

    /// 最大支持行数が予算に収まる場合だけキャッシュを使う。
    fn configure(&mut self, width: usize, rows: usize) -> io::Result<bool> {
        if rows == 0
            || rows > MAX_ROW_CACHE_ROWS
            || width
                .checked_mul(rows)
                .is_none_or(|n| n > MAX_ROW_CACHE_PIXELS)
        {
            return Ok(false);
        }
        if self.width != width || self.tags.len() != rows {
            resize_buffer(&mut self.pixels, width * rows, [0.0; 4])?;
            resize_buffer(&mut self.tags, rows, None)?;
            self.clear();
            self.width = width;
        }
        Ok(true)
    }
}

/// 1画像分の水平係数・処理済み行を再利用する行サンプラー。
/// メモリは入力寸法・出力面積によらない固定上限。
#[derive(Default)]
pub(crate) struct RowSampler {
    horizontal: HorizontalCache,
    source_id: Option<usize>,
    last_output_y: Option<u64>,
    filtered: FilteredRows,
    #[cfg(target_arch = "x86_64")]
    rounded: Vec<Option<[u8; 4]>>,
    block_kernels: Vec<Kernel>,
    sums: Vec<PixelSum>,
    vertical: Vec<[f64; 4]>,
    rgba: Vec<u8>,
}
/// 並んだ画像を交互に描く場合も係数と水平処理済み行を再利用する。
/// 8画像に限定するため、同時に描画する画像数に比例してメモリが増えない。
const MAX_RENDER_SAMPLERS: usize = 8;

/// 描画命令IDごとのサンプラーを固定個数のLRUで保持する。
#[derive(Default)]
pub(crate) struct RowSamplerPool {
    entries: Vec<(usize, RowSampler)>,
}

impl RowSamplerPool {
    /// 呼出し側のIDはジョブ内で一意かつ入力画像が不変であること。
    pub(crate) fn select(&mut self, id: usize) -> &mut RowSampler {
        let mut sampler = if let Some(index) = self.entries.iter().position(|entry| entry.0 == id) {
            self.entries.remove(index).1
        } else if self.entries.len() == MAX_RENDER_SAMPLERS {
            // 固定上限に到達した場合は古いサンプラーの確保済みバッファを再利用する。
            self.entries.remove(0).1
        } else {
            RowSampler::default()
        };
        sampler.select_source(id);
        self.entries.push((id, sampler));
        &mut self.entries.last_mut().expect("inserted sampler").1
    }
}

impl RowSampler {
    /// ジョブ内で一意な不変入力のIDを選ぶ。別画像へ切り替えた場合は処理済み行を無効化する。
    /// IDを指定しない呼出しは画像内容の行キャッシュを使用しない。
    pub(crate) fn select_source(&mut self, id: usize) {
        if self.source_id != Some(id) {
            self.source_id = Some(id);
            self.filtered.clear();
            self.last_output_y = None;
        }
    }

    /// 指定出力行の半開範囲を描画順に通知する。中止・I/O失敗を伝播する。
    /// 等倍整数位置はRGBAを直接読み、完全透明画素のRGBも保存する。
    pub(crate) fn sample_row(
        &mut self,
        source: &mut impl ImageLike,
        bounds: (f64, f64, f64, f64),
        output: Range<u64>,
        y: u64,
        cancel: Option<&CancelToken>,
        mut emit: impl FnMut(u64, [u8; 4]),
    ) -> io::Result<()> {
        check_cancel(cancel)?;
        if output.start >= output.end {
            return Ok(());
        }
        let (width, height) = source.dimensions();
        let x_axis = Axis::new(width, bounds.0, bounds.2)?;
        let y_axis = Axis::new(height, bounds.1, bounds.3)?;
        if let (Some(ix), Some(iy)) = (
            x_axis.identity_start(output.clone()),
            y_axis.identity_start(
                y..y.checked_add(1)
                    .ok_or_else(|| invalid("pixel coordinate overflow"))?,
            ),
        ) {
            return self.copy_identity(source, ix, iy, output, cancel, emit);
        }
        let y_kernel = y_axis.kernel(y)?;
        let key = HorizontalKey {
            axis: x_axis,
            output: output.clone(),
        };
        if self.horizontal.key.as_ref() != Some(&key) {
            self.filtered.clear();
            self.last_output_y = None;
        }
        let sequential = self
            .last_output_y
            .is_some_and(|previous| previous.checked_add(1) == Some(y));
        self.last_output_y = Some(y);
        let cached = self.horizontal.prepare(key, cancel)?;
        let count = output.end - output.start;
        let max_rows = (6.0 * y_axis.scale).ceil() as u64;
        let max_rows = max_rows.saturating_add(1).min(y_axis.input);
        if cached
            && self.source_id.is_some()
            && sequential
            && self.filtered.configure(
                count as usize,
                usize::try_from(max_rows).unwrap_or(usize::MAX),
            )?
        {
            return self.sample_cached_rows(
                source,
                x_axis,
                y_axis,
                y_kernel,
                output.start,
                cancel,
                emit,
            );
        }
        let mut block_start = output.start;
        while block_start < output.end {
            check_cancel(cancel)?;
            let block_end = block_start.saturating_add(OUTPUT_BLOCK).min(output.end);
            let count = (block_end - block_start) as usize;
            let (kernels, weights) = if cached {
                let first = (block_start - output.start) as usize;
                (
                    &self.horizontal.kernels[first..first + count],
                    self.horizontal.weights.as_slice(),
                )
            } else {
                self.block_kernels.clear();
                reserve(&mut self.block_kernels, count)?;
                for x in block_start..block_end {
                    self.block_kernels.push(x_axis.kernel(x)?);
                }
                (self.block_kernels.as_slice(), &[][..])
            };
            resize_buffer(&mut self.sums, count, PixelSum::default())?;
            self.sums.fill(PixelSum::default());
            // 支持範囲の左端・右端は出力座標に対して単調。巨大縮小でも入力ブロックを分割する。
            let mut input_start = kernels.first().unwrap().start;
            let input_end = kernels.last().unwrap().end;
            while input_start < input_end {
                check_cancel(cancel)?;
                let end = (input_start + INPUT_BLOCK).min(input_end);
                let length = (end - input_start) as usize;
                resize_buffer(&mut self.vertical, length, [0.0; 4])?;
                self.vertical.fill([0.0; 4]);
                resize_buffer(&mut self.rgba, length * 4, 0)?;
                let vertical_weight = vertical_columns(
                    source,
                    y_axis,
                    y_kernel,
                    input_start..end,
                    &mut self.rgba,
                    &mut self.vertical,
                    cancel,
                )?;
                for (kernel, sum) in kernels.iter().zip(&mut self.sums) {
                    let start = kernel.start.max(input_start);
                    let stop = kernel.end.min(end);
                    if start >= stop {
                        continue;
                    }
                    for x in start..stop {
                        if x.is_multiple_of(1024) {
                            check_cancel(cancel)?;
                        }
                        let wx = if cached {
                            weights[kernel.offset + (x - kernel.start) as usize]
                        } else {
                            x_axis.weight(*kernel, x)
                        };
                        if wx != 0.0 {
                            sum.add_column(
                                self.vertical[(x - input_start) as usize],
                                wx,
                                vertical_weight,
                            );
                        }
                    }
                }
                input_start = end;
            }
            for (i, (&sum, &kernel)) in self.sums.iter().zip(kernels).enumerate() {
                let pixel = if let Some(pixel) = sum.stable_finish() {
                    pixel
                } else {
                    direct_pixel(
                        source,
                        x_axis,
                        y_axis,
                        kernel,
                        y_kernel,
                        if cached { Some(weights) } else { None },
                        &mut self.rgba,
                        cancel,
                    )?
                };
                emit(block_start + i as u64, pixel);
            }
            block_start = block_end;
        }
        check_cancel(cancel)
    }

    /// 水平処理済みの行を再利用して垂直畳み込みを行う。f64中間値を量子化しない。
    #[allow(clippy::too_many_arguments)]
    fn sample_cached_rows(
        &mut self,
        source: &mut impl ImageLike,
        x_axis: Axis,
        y_axis: Axis,
        y_kernel: Kernel,
        output_start: u64,
        cancel: Option<&CancelToken>,
        mut emit: impl FnMut(u64, [u8; 4]),
    ) -> io::Result<()> {
        let kernels = &self.horizontal.kernels;
        let count = kernels.len();
        resize_buffer(&mut self.sums, count, PixelSum::default())?;
        self.sums.fill(PixelSum::default());
        let mut vertical_weight = 0.0;
        // 同じ入力Yが次の出力行に含まれていれば再計算しない。
        for y in y_kernel.start..y_kernel.end {
            check_cancel(cancel)?;
            let wy = y_axis.weight(y_kernel, y);
            if wy == 0.0 {
                continue;
            }
            let slot = (y % self.filtered.tags.len() as u64) as usize;
            let row = &mut self.filtered.pixels[slot * count..(slot + 1) * count];
            if self.filtered.tags[slot] != Some(y) {
                self.filtered.tags[slot] = None;
                horizontal_row(
                    source,
                    y,
                    kernels,
                    &self.horizontal.weights,
                    row,
                    &mut self.rgba,
                    &mut self.vertical,
                    cancel,
                )?;
                self.filtered.tags[slot] = Some(y);
            }
            accumulate_vertical(&mut self.sums, row, wy);
            vertical_weight += wy;
        }
        #[cfg(target_arch = "x86_64")]
        let use_simd = simd::available();
        #[cfg(target_arch = "x86_64")]
        if use_simd {
            resize_buffer(&mut self.rounded, count, None)?;
            // SAFETY: AVX2の利用可能性を確認済み。
            unsafe { simd::finish_row(&self.sums, kernels, vertical_weight, &mut self.rounded) };
        }
        for (i, (&sum, &kernel)) in self.sums.iter().zip(kernels).enumerate() {
            let sum = PixelSum {
                weight: kernel.weight_sum * vertical_weight,
                ..sum
            };
            #[cfg(target_arch = "x86_64")]
            let stable = if use_simd {
                self.rounded[i]
            } else {
                sum.stable_finish()
            };
            #[cfg(not(target_arch = "x86_64"))]
            let stable = sum.stable_finish();
            let pixel = if let Some(pixel) = stable {
                pixel
            } else {
                direct_pixel(
                    source,
                    x_axis,
                    y_axis,
                    kernel,
                    y_kernel,
                    Some(&self.horizontal.weights),
                    &mut self.rgba,
                    cancel,
                )?
            };
            emit(output_start + i as u64, pixel);
        }
        check_cancel(cancel)
    }

    /// 整数等倍は最大入力ブロックの範囲読出しだけで処理する。補間・丸めを行わない。
    fn copy_identity(
        &mut self,
        source: &mut impl ImageLike,
        mut ix: u64,
        iy: u64,
        output: Range<u64>,
        cancel: Option<&CancelToken>,
        mut emit: impl FnMut(u64, [u8; 4]),
    ) -> io::Result<()> {
        let mut x = output.start;
        while x < output.end {
            check_cancel(cancel)?;
            let length = (output.end - x).min(INPUT_BLOCK);
            resize_buffer(&mut self.rgba, length as usize * 4, 0)?;
            source.get_range(
                Rect::from_u64(ix, iy, ix + length, iy + 1)
                    .map_err(|_| invalid("pixel coordinate overflow"))?,
                &mut self.rgba,
            )?;
            check_cancel(cancel)?;
            for (i, pixel) in self.rgba.as_chunks::<4>().0.iter().enumerate() {
                emit(x + i as u64, *pixel);
            }
            x += length;
            ix += length;
        }
        Ok(())
    }
}

/// 飽和範囲の整数部と小数部を一度だけ求め、安定した丸め結果を返す。
/// 半整数近傍は旧積和で再評価するため、ここで libm の round/trunc を重複呼出ししない。
#[inline]
fn stable_round(value: f64, guard: f64) -> Option<u8> {
    if value <= 0.0 {
        return Some(0);
    }
    if value >= 255.0 {
        return Some(255);
    }
    let base = value as u8;
    let fraction = value - f64::from(base);
    if (fraction - 0.5).abs() <= guard {
        None
    } else {
        Some(base + u8::from(fraction > 0.5))
    }
}

/// 丸め境界の画素だけ、従来の y→x 順序・積和の式で再評価する。
/// 入力の取得はブロック化し、巨大な支持範囲でも作業メモリを増やさない。
/// 水平係数は既存キャッシュがあれば再利用し、元の積和順序は保持する。
#[allow(clippy::too_many_arguments)]
fn direct_pixel(
    source: &mut impl ImageLike,
    x_axis: Axis,
    y_axis: Axis,
    x_kernel: Kernel,
    y_kernel: Kernel,
    weights: Option<&[f64]>,
    rgba: &mut Vec<u8>,
    cancel: Option<&CancelToken>,
) -> io::Result<[u8; 4]> {
    let mut sum = PixelSum::default();
    for y in y_kernel.start..y_kernel.end {
        check_cancel(cancel)?;
        let wy = y_axis.weight(y_kernel, y);
        if wy == 0.0 {
            continue;
        }
        let mut start = x_kernel.start;
        while start < x_kernel.end {
            check_cancel(cancel)?;
            let end = (start + INPUT_BLOCK).min(x_kernel.end);
            resize_buffer(rgba, (end - start) as usize * 4, 0)?;
            source.get_range(
                Rect::from_u64(start, y, end, y + 1)
                    .map_err(|_| invalid("pixel coordinate overflow"))?,
                rgba,
            )?;
            check_cancel(cancel)?;
            for (i, pixel) in rgba.as_chunks::<4>().0.iter().enumerate() {
                let wx = match weights {
                    Some(weights) => {
                        weights[x_kernel.offset + (start - x_kernel.start) as usize + i]
                    }
                    None => x_axis.weight(x_kernel, start + i as u64),
                };
                let weight = wy * wx;
                if weight == 0.0 {
                    continue;
                }
                let alpha = f64::from(pixel[3]) / 255.0;
                sum.weight += weight;
                sum.rgba[3] += alpha * weight;
                for channel in 0..3 {
                    sum.rgba[channel] += f64::from(pixel[channel]) * alpha * weight;
                }
            }
            start = end;
        }
    }
    sum.finish()
}

/// 利用可能なSIMDで垂直積和し、それ以外のCPUでは移植可能なf64処理を行う。
fn accumulate_vertical(sums: &mut [PixelSum], row: &[[f64; 4]], weight: f64) {
    #[cfg(target_arch = "x86_64")]
    if simd::available() {
        // SAFETY: AVX2が利用可能なCPUだけで呼出す。
        unsafe { simd::vertical_accumulate(sums, row, weight) };
        return;
    }
    for (sum, sample) in sums.iter_mut().zip(row) {
        for (acc, &value) in sum.rgba.iter_mut().zip(sample) {
            *acc += value * weight;
        }
    }
}

/// 水平畳み込みのブロック積和。利用可能なCPUではSIMDを使う。
fn accumulate_horizontal(
    kernels: &[Kernel],
    weights: &[f64],
    row: &mut [[f64; 4]],
    samples: &[[f64; 4]],
    start: u64,
    end: u64,
) {
    #[cfg(target_arch = "x86_64")]
    if simd::available() {
        // SAFETY: AVX2が利用可能なCPUだけで呼出す。
        unsafe { simd::horizontal_accumulate(kernels, weights, row, samples, start, end) };
        return;
    }
    for (kernel, sum) in kernels.iter().zip(row.iter_mut()) {
        let first = kernel.start.max(start);
        let last = kernel.end.min(end);
        if first >= last {
            continue;
        }
        let coeff = kernel.offset + (first - kernel.start) as usize;
        for (&sample, &wx) in samples[(first - start) as usize..(last - start) as usize]
            .iter()
            .zip(&weights[coeff..coeff + (last - first) as usize])
        {
            for channel in 0..4 {
                sum[channel] += sample[channel] * wx;
            }
        }
    }
}

/// 入力1行を固定ブロックで読み、係数キャッシュを使って水平畳み込みする。
#[allow(clippy::too_many_arguments)]
fn horizontal_row(
    source: &mut impl ImageLike,
    y: u64,
    kernels: &[Kernel],
    weights: &[f64],
    row: &mut [[f64; 4]],
    rgba: &mut Vec<u8>,
    premultiplied: &mut Vec<[f64; 4]>,
    cancel: Option<&CancelToken>,
) -> io::Result<()> {
    row.fill([0.0; 4]);
    let mut start = kernels.first().unwrap().start;
    let stop = kernels.last().unwrap().end;
    while start < stop {
        check_cancel(cancel)?;
        let end = (start + INPUT_BLOCK).min(stop);
        let len = (end - start) as usize;
        resize_buffer(rgba, len * 4, 0)?;
        resize_buffer(premultiplied, len, [0.0; 4])?;
        source.get_range(
            Rect::from_u64(start, y, end, y + 1)
                .map_err(|_| invalid("pixel coordinate overflow"))?,
            rgba,
        )?;
        check_cancel(cancel)?;
        for (pixel, value) in rgba.as_chunks::<4>().0.iter().zip(premultiplied.iter_mut()) {
            let alpha = f64::from(pixel[3]) / 255.0;
            *value = [
                f64::from(pixel[0]) * alpha,
                f64::from(pixel[1]) * alpha,
                f64::from(pixel[2]) * alpha,
                alpha,
            ];
        }
        accumulate_horizontal(kernels, weights, row, premultiplied, start, end);
        start = end;
    }
    Ok(())
}

/// 入力ブロックの各列について垂直方向の重み付き premultiplied RGBA を計算する。
/// 入力行を一度に小領域で読み出し、入力高さが大きくても中間行を蓄積しない。
fn vertical_columns(
    source: &mut impl ImageLike,
    axis: Axis,
    kernel: Kernel,
    input: Range<u64>,
    rgba: &mut [u8],
    columns: &mut [[f64; 4]],
    cancel: Option<&CancelToken>,
) -> io::Result<f64> {
    let mut total = 0.0;
    for y in kernel.start..kernel.end {
        check_cancel(cancel)?;
        let wy = axis.weight(kernel, y);
        if wy == 0.0 {
            continue;
        }
        source.get_range(
            Rect::from_u64(input.start, y, input.end, y + 1)
                .map_err(|_| invalid("pixel coordinate overflow"))?,
            rgba,
        )?;
        check_cancel(cancel)?;
        total += wy;
        for (pixel, sum) in rgba.as_chunks::<4>().0.iter().zip(columns.iter_mut()) {
            let alpha = f64::from(pixel[3]) / 255.0;
            sum[0] += f64::from(pixel[0]) * alpha * wy;
            sum[1] += f64::from(pixel[1]) * alpha * wy;
            sum[2] += f64::from(pixel[2]) * alpha * wy;
            sum[3] += alpha * wy;
        }
    }
    Ok(total)
}

/// 前の長さに関係なく、指定長を確保できるようにする。
fn reserve<T>(buffer: &mut Vec<T>, length: usize) -> io::Result<()> {
    if length > buffer.capacity() {
        buffer
            .try_reserve_exact(length - buffer.len())
            .map_err(|_| io::Error::other("cannot allocate Lanczos scratch buffer"))?;
    }
    Ok(())
}

/// 上限内の指定長に作業バッファを調整する。再利用時は不要な再確保を避ける。
fn resize_buffer<T: Clone>(buffer: &mut Vec<T>, length: usize, value: T) -> io::Result<()> {
    reserve(buffer, length)?;
    buffer.resize(length, value);
    Ok(())
}

/// 中止済みの処理では以降の入力読出しを行わない。
fn check_cancel(cancel: Option<&CancelToken>) -> io::Result<()> {
    if cancel.is_some_and(CancelToken::is_cancelled) {
        Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
    } else {
        Ok(())
    }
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

/// Lanczos フィルタの入力支持範囲を計算し、画像境界に収める。
fn support(center: f64, scale: f64, input: u64) -> (u64, u64) {
    let start = (center - 3.0 * scale).ceil().max(0.0) as u64;
    let end = ((center + 3.0 * scale).floor() as u64).min(input - 1);
    (start, end)
}

#[cfg(test)]
mod tests;
