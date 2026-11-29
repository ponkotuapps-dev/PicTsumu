//! PNG を一時タイル画像へデコードし、EXIF の向きを適用する。

use crate::image::{invalid, Builder, LoadedImage};
use std::io;
use std::path::Path;

/// PNG を正立後のタイル画像へ直接デコードする。
///
/// 元のEXIF方向・色警告を保持し、RGB値の色変換は行わない。曖昧なEXIFは拒否する。
/// 呼出し中の入力変更は禁止。ディスク・1行の予算はジョブ全体の資源上限ではない。
/// 作業領域は戻り値の破棄まで保持し、中止時はInterruptedを返す。
#[cfg(any(unix, windows))]
pub fn load_png(
    input: &std::fs::File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<LoadedImage> {
    use crate::codecs::inspect::{inspect_cancelable, Format, InspectError};
    let cancelled = || cancel.is_some_and(crate::CancelToken::is_cancelled);
    if cancelled() {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let info =
        inspect_cancelable(input.try_clone()?, cancel).map_err(InspectError::into_io_error)?;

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
    let warnings = super::color::png_warnings(input, info.exif_color, cancel)?;
    let mut builder = Builder::new_oriented(parent, width, height, info.orientation, disk_budget)?;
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
    Ok(LoadedImage::from_oriented(
        builder.finish_cancelable(cancel)?,
        info.orientation,
        warnings,
    ))
}
