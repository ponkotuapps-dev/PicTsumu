//! JPEG を一時タイル画像へデコードし、EXIF の向きを適用する。

use crate::image::{invalid, Builder, LoadedImage};
use std::io;
use std::path::Path;

/// JPEG をEXIF正立後のタイル画像へ直接デコードし、元の方向を保持する。
///
/// `disk_budget` は RGBA 画素と progressive JPEG の係数ファイルを含む。
/// `row_budget` はデコード行の上限であり、プロセス全体のメモリ上限ではない。
/// `parent` 内の一時作業領域は戻り値の画像が破棄されるまで保持される。
/// 同期呼出しが戻るまで入力ファイルを変更してはならない。
///
/// 非対応形式・メタデータ、予算超過、I/O・デコード失敗時はエラーを返す。
/// 中止時のエラー種別は `Interrupted`。
#[cfg(any(unix, windows))]
pub fn load_jpeg(
    input: &std::fs::File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<LoadedImage> {
    use crate::codecs::inspect::{inspect_cancelable, Format, InspectError};
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let info =
        inspect_cancelable(input.try_clone()?, cancel).map_err(InspectError::into_io_error)?;
    if !info.warnings.is_empty() || !matches!(info.format, Format::Jpeg { .. }) {
        return Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "unsupported JPEG metadata or format",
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
    let warnings = super::color::jpeg_warnings(input, info.exif_color, cancel)?;
    let mut builder = Builder::new_oriented(parent, width, height, info.orientation, disk_budget)?;
    let work_path = builder.work_dir().to_path_buf();
    crate::codecs::decode_to_tiles(
        input,
        &mut builder,
        width as u32,
        height as u32,
        true,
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
