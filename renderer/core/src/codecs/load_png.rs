//! PNG を一時タイル画像へデコードし、EXIF の向きを適用する。

use crate::image::{invalid, Builder, LoadedImage, TileCachedImage};
use std::io;
use std::path::Path;

/// PNG を読み込み、追加の中間画素を作らずに EXIF の向きを適用する。
///
/// 対応形式、予算、入力の寿命、エラー条件は [`load_png`] と同じ。
/// 正立なら元のタイル画像を返し、それ以外の EXIF 方向は読出し時に変換する。
#[cfg(any(unix, windows))]
pub fn load_png_oriented(
    input: &std::fs::File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<LoadedImage> {
    let (source, info) = load_png(input, parent, disk_budget, row_budget, cancel)?;
    LoadedImage::from_orientation(source, info.orientation)
}

/// PNG をディスク上の RGBA8 画像にデコードする。
///
/// 画素はファイルの向きのまま返すため、呼出し側が返された EXIF を適用する。
/// 色プロファイルによる RGB 値の変換は行わず、曖昧な EXIF は拒否する。
/// 呼出し中の入力変更は禁止。
/// 予算は中間画素と 1 行に対する制限であり、libpng やジョブ全体は含まない。
/// `parent` 内の作業領域は戻り値の画像が破棄されるまで保持する。
/// 中止時のエラー種別は `Interrupted`。
#[cfg(any(unix, windows))]
pub fn load_png(
    input: &std::fs::File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<(TileCachedImage, crate::codecs::inspect::ImageInfo)> {
    use crate::codecs::inspect::{
        inspect_cancelable, validate_png_color_structure, Format, InspectError,
    };
    let cancelled = || cancel.is_some_and(crate::CancelToken::is_cancelled);
    if cancelled() {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let info =
        inspect_cancelable(input.try_clone()?, cancel).map_err(InspectError::into_io_error)?;
    validate_png_color_structure(input.try_clone()?, cancel)
        .map_err(InspectError::into_io_error)?;
    if !info.warnings.is_empty() || !matches!(info.format, Format::Png { .. }) {
        return Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "unsupported PNG format, metadata, or color profile",
        ));
    }
    let width = info.size.width();
    let height = info.size.height();
    let row = width
        .checked_mul(4)
        .ok_or_else(|| invalid("source row overflow"))?;
    if row > row_budget || row > 64 * 1024 * 1024 {
        return Err(invalid("source row exceeds decode budget"));
    }
    if cancelled() {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let mut builder = Builder::new(parent, width, height, disk_budget)?;
    let work_path = builder.work_dir().to_path_buf();
    crate::codecs::decode_to_tiles(
        input,
        &mut builder,
        width as u32,
        height as u32,
        false,
        disk_budget,
        row_budget,
        &work_path,
        cancel,
    )?;
    Ok((builder.finish_cancelable(cancel)?, info))
}
