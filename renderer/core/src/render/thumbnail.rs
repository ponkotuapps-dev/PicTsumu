//! Bounded, orientation-aware thumbnail generation shared by CLI and JNI.
pub use super::thumbnail_request::{generate_request, ThumbnailRequest, ThumbnailResult};
use crate::{codecs, image, CancelToken};
use std::{fs::File, io, path::Path};

/// UIの既定値と同じ1.5 MP。旧要求にmaxPixelsがない場合も適用する。
const DEFAULT_MAX_PIXELS: u64 = 1_500_000;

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
    if request.max_width == 0 || request.max_height == 0 || request.max_pixels == Some(0) {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "thumbnail bounds must be positive",
        ));
    }
    let input = File::open(&request.in_file)?;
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
    for &warning in image.color_warnings() {
        event(super::execute::RenderEvent::Warning(warning));
        if cancel.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
    }
    let (source_width, source_height) = image.dimensions();
    let (width, height) = thumbnail_size(
        source_width,
        source_height,
        request.max_width,
        request.max_height,
        request.max_pixels.unwrap_or(DEFAULT_MAX_PIXELS),
    );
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
        let mut sampler = image::RowSampler::default();
        let mut progress = super::progress::ProgressThrottle::default();
        sampler.select_source(0);
        for y in 0..height {
            sampler.sample_row(
                &mut image,
                (0.0, 0.0, width as f64, height as f64),
                0..u64::from(width),
                u64::from(y),
                Some(cancel),
                |x, pixel| row[x as usize * 4..x as usize * 4 + 4].copy_from_slice(&pixel),
            )?;
            encoder.write_row(&row)?;
            if y + 1 < height {
                progress.report(y + 1, height, event);
            }
        }
        cancel.check()?;
        progress.finish_rows(height, event);
        encoder.finish()
    })?;
    Ok(ThumbnailResult {
        source_width,
        source_height,
        thumbnail_width: width,
        thumbnail_height: height,
    })
}

/// 縦横・面積の上限を満たす縮小寸法を求める。面積上限に達しない場合は従来の丸めを維持する。
fn thumbnail_size(sw: u64, sh: u64, mw: u32, mh: u32, max_pixels: u64) -> (u32, u32) {
    let mw = mw.min(super::thumbnail_request::MAX_THUMBNAIL_EDGE);
    let mh = mh.min(super::thumbnail_request::MAX_THUMBNAIL_EDGE);
    let scale = (f64::from(mw) / sw as f64)
        .min(f64::from(mh) / sh as f64)
        .min(1.0);
    let w = ((sw as f64 * scale).round() as u32).clamp(1, mw);
    let h = ((sh as f64 * scale).round() as u32).clamp(1, mh);
    if u64::from(w) * u64::from(h) <= max_pixels {
        return (w, h);
    }
    let scale = scale.min((max_pixels as f64 / (sw as f64 * sh as f64)).sqrt());
    let w = (sw as f64 * scale).floor().max(1.0) as u64;
    let h = (sh as f64 * scale).floor().max(1.0) as u64;
    // 極端な縦横比で短辺を1pxにした場合も、整数積が上限を超えない。
    let w = w.min(u64::from(mw)).min(max_pixels);
    let h = h.min(u64::from(mh)).min(max_pixels / w);
    (w as u32, h as u32)
}

#[cfg(test)]
mod tests {
    use super::{thumbnail_size, DEFAULT_MAX_PIXELS};

    /// 面積上限をどれほど大きくしてもGPUテクスチャの長辺上限を超えない。
    #[test]
    fn thumbnail_edge_limit_takes_precedence() {
        assert_eq!(
            thumbnail_size(8192, 4096, u32::MAX, u32::MAX, u64::MAX),
            (4096, 2048)
        );
        assert_eq!(
            thumbnail_size(4096, 8192, u32::MAX, u32::MAX, u64::MAX),
            (2048, 4096)
        );
        assert_eq!(
            thumbnail_size(8192, 8192, 16383, 16383, u64::MAX),
            (4096, 4096)
        );
        assert_eq!(
            thumbnail_size(8192, 4096, 16383, 16383, 2_000_000),
            (2000, 1000)
        );
        assert_eq!(
            thumbnail_size(8192, 4096, 1024, 4096, u64::MAX),
            (1024, 512)
        );
        assert_eq!(thumbnail_size(4096, 1, 16383, 16383, u64::MAX), (4096, 1));
    }

    /// 面積制限、非正方形、極端な縦横比、従来の丸めと拡大禁止を検証する。
    #[test]
    fn respects_thumbnail_pixel_limit() {
        assert_eq!(
            thumbnail_size(4000, 4000, 16383, 16383, DEFAULT_MAX_PIXELS),
            (1224, 1224)
        );
        assert_eq!(thumbnail_size(400, 200, 256, 256, 8192), (128, 64));
        assert_eq!(thumbnail_size(200, 400, 256, 256, 8192), (64, 128));
        assert_eq!(thumbnail_size(1000000, 1, 256, 256, 3), (3, 1));
        assert_eq!(thumbnail_size(1, 1000000, 256, 256, 3), (1, 3));
        for (w, h) in [
            (1, 1),
            (4000, 4000),
            (8192, 4096),
            (4096, 8192),
            (1, 1000000),
            (1000000, 1),
        ] {
            assert_eq!(thumbnail_size(w, h, 4096, 4096, 1), (1, 1));
        }
        assert_eq!(thumbnail_size(3, 2, 256, 256, 100), (3, 2));
        assert_eq!(thumbnail_size(400, 201, 256, 256, u64::MAX), (256, 129));
        for limit in 1..1000 {
            let (w, h) = thumbnail_size(913, 327, 256, 256, limit);
            assert!(w > 0 && h > 0 && u64::from(w) * u64::from(h) <= limit);
        }
    }
}
