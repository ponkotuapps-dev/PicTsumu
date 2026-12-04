//! Lanczos 3 による画像リサンプリング。

use super::{invalid, Builder, ImageLike, TileCachedImage};
mod sampler;
pub(crate) use sampler::{RowSampler, RowSamplerPool};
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
    let mut sampler = RowSampler::default();
    sampler.select_source(0);
    for y in 0..height {
        sampler.sample_row(
            source,
            (0.0, 0.0, width as f64, height as f64),
            0..width,
            y,
            cancel,
            |x, pixel| {
                let at = x as usize * 4;
                row[at..at + 4].copy_from_slice(&pixel);
            },
        )?;
        builder.push_row_cancelable(&row, cancel)?;
    }
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    builder.finish_cancelable(cancel)
}
