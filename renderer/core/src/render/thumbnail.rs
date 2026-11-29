//! Bounded, orientation-aware thumbnail generation shared by CLI and JNI.
pub use super::thumbnail_request::{generate_request, ThumbnailRequest, ThumbnailResult};
use crate::{codecs, image, CancelToken};
use std::{fs::File, io, path::Path};

/// サムネイルの進捗と警告を呼出し側へ通知する。
pub fn generate(
    request: &ThumbnailRequest,
    cancel: &CancelToken,
    mut event: impl FnMut(super::execute::RenderEvent<'_>),
) -> io::Result<ThumbnailResult> {
    crate::codecs::diagnostics::capture(&mut event, |event| generate_inner(request, cancel, event))
}

/// 入力を検査し、向き補正・縮小と WebP 出力を共通処理で実行する。
fn generate_inner(
    request: &ThumbnailRequest,
    cancel: &CancelToken,
    event: &mut impl FnMut(super::execute::RenderEvent<'_>),
) -> io::Result<ThumbnailResult> {
    if request.max_width == 0 || request.max_height == 0 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "thumbnail bounds must be positive",
        ));
    }
    let input = File::open(&request.in_file)?;
    for warning in codecs::color_warnings(&input, Some(cancel))? {
        event(super::execute::RenderEvent::Warning(warning));
        if cancel.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
    }
    let mut image = image::load_any_image(
        &input,
        Path::new(&request.out_file)
            .parent()
            .filter(|p| !p.as_os_str().is_empty())
            .unwrap_or_else(|| Path::new(".")),
        crate::render::resource_limits::MAX_SOURCE_INTERMEDIATE_BYTES,
        crate::render::resource_limits::MAX_ROW_BYTES,
        Some(cancel),
    )?;
    let (source_width, source_height) = image.dimensions();
    let scale = (request.max_width as f64 / source_width as f64)
        .min(request.max_height as f64 / source_height as f64)
        .min(1.0);
    let width = ((source_width as f64 * scale).round() as u32)
        .max(1)
        .min(request.max_width);
    let height = ((source_height as f64 * scale).round() as u32)
        .max(1)
        .min(request.max_height);
    let bytes = u64::from(width) * 4;
    if bytes > crate::render::resource_limits::MAX_ROW_BYTES {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "thumbnail row exceeds budget",
        ));
    }
    let mut row = Vec::new();
    row.try_reserve_exact(bytes as usize)
        .map_err(|_| io::Error::other("cannot allocate thumbnail row"))?;
    row.resize(bytes as usize, 0);
    crate::work::write_atomic_cancelable(Path::new(&request.out_file), cancel, |file| {
        let mut encoder = codecs::ImageEncoder::new(
            file,
            width,
            height,
            codecs::OutputFormat::WebP {
                quality: 75.0,
                lossless: true,
            },
            cancel,
        )?;
        for y in 0..height {
            if cancel.is_cancelled() {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            for x in 0..width {
                if x % 1024 == 0 && cancel.is_cancelled() {
                    return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
                }
                let pixel = image::sample_region(
                    &mut image,
                    (0.0, 0.0, width as f64, height as f64),
                    u64::from(x),
                    u64::from(y),
                    Some(cancel),
                )?;
                row[x as usize * 4..x as usize * 4 + 4].copy_from_slice(&pixel);
            }
            encoder.write_row(&row)?;
            event(super::execute::RenderEvent::Progress {
                row: y + 1,
                total: height,
            });
        }
        encoder.finish()
    })?;
    Ok(ThumbnailResult {
        source_width,
        source_height,
        thumbnail_width: width,
        thumbnail_height: height,
    })
}
