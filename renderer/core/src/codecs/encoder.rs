//! 形式に依存しない RGBA 行入力と出力エンコーダー。
use super::ffi::jpeg::*;
use super::ffi::webp::*;
use super::{raw_handle, PngEncoder};
use crate::CancelToken;
use std::{ffi::c_void, fs::File, io, ptr::NonNull};

/// 最終出力形式と形式固有の設定。
#[derive(Clone, Copy, Debug)]
pub enum OutputFormat {
    Png { compression_level: Option<u8> },
    Jpeg { quality: u8, background: [u8; 3] },
    WebP { quality: f32, lossless: bool },
}

extern "C" fn is_cancelled(context: *mut c_void) -> i32 {
    i32::from(unsafe { &*(context as *const CancelToken) }.is_cancelled())
}
enum Writer<'a> {
    Png(PngEncoder<'a>),
    Jpeg(Option<NonNull<c_void>>),
    WebP(Option<NonNull<c_void>>),
}

/// 書込み済みでない出力先に、上から順に RGBA 行を渡す。
/// WebP は画像全体の ARGB バッファと libwebp の作業領域を一時的に使用する。
pub struct ImageEncoder<'a> {
    writer: Writer<'a>,
    width: u32,
    height: u32,
    rows: u32,
    cancel: &'a CancelToken,
}
impl<'a> ImageEncoder<'a> {
    pub fn new(
        output: &'a File,
        width: u32,
        height: u32,
        format: OutputFormat,
        cancel: &'a CancelToken,
    ) -> io::Result<Self> {
        if cancel.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        if width == 0 || height == 0 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid dimensions",
            ));
        }
        let writer = match format {
            OutputFormat::Png { compression_level } => Writer::Png(match compression_level {
                Some(level) => PngEncoder::new_srgb_compressed(output, width, height, level)?,
                None => PngEncoder::new_srgb(output, width, height)?,
            }),
            OutputFormat::Jpeg {
                quality,
                background,
            } => {
                if !(1..=100).contains(&quality) || width > 65000 || height > 65000 {
                    return Err(io::Error::new(
                        io::ErrorKind::InvalidInput,
                        "invalid JPEG quality or dimensions",
                    ));
                }
                let color = (u32::from(background[0]) << 16)
                    | (u32::from(background[1]) << 8)
                    | u32::from(background[2]);
                Writer::Jpeg(Some(
                    NonNull::new(unsafe {
                        pictsumu_jpeg_encoder_start(
                            raw_handle(output),
                            width,
                            height,
                            i32::from(quality),
                            color,
                        )
                    })
                    .ok_or_else(|| io::Error::other("cannot create JPEG encoder"))?,
                ))
            }
            OutputFormat::WebP { quality, lossless } => {
                if !quality.is_finite()
                    || !(0.0..=100.0).contains(&quality)
                    || width > 16383
                    || height > 16383
                {
                    return Err(io::Error::new(
                        io::ErrorKind::InvalidInput,
                        "invalid WebP quality or dimensions",
                    ));
                }
                let writer = unsafe {
                    pictsumu_webp_encoder_start(
                        raw_handle(output),
                        width,
                        height,
                        quality,
                        i32::from(lossless),
                        is_cancelled,
                        cancel as *const _ as *mut _,
                    )
                };
                Writer::WebP(Some(
                    NonNull::new(writer)
                        .ok_or_else(|| io::Error::other("cannot create WebP encoder"))?,
                ))
            }
        };
        Ok(Self {
            writer,
            width,
            height,
            rows: 0,
            cancel,
        })
    }
    pub fn write_row(&mut self, rgba: &[u8]) -> io::Result<()> {
        if self.cancel.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        if self.rows >= self.height || rgba.len() != self.width as usize * 4 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "invalid output row",
            ));
        }
        match &mut self.writer {
            Writer::Png(w) => w.write_row(rgba)?,
            Writer::Jpeg(w) => {
                if unsafe {
                    pictsumu_jpeg_encoder_row(w.unwrap().as_ptr(), rgba.as_ptr(), rgba.len())
                } != 0
                {
                    return Err(io::Error::other("JPEG row encoding failed"));
                }
            }
            Writer::WebP(w) => {
                if unsafe {
                    pictsumu_webp_encoder_row(w.unwrap().as_ptr(), rgba.as_ptr(), rgba.len())
                } != 0
                {
                    return Err(io::Error::other("WebP row encoding failed"));
                }
            }
        }
        self.rows += 1;
        Ok(())
    }
    pub fn finish(mut self) -> io::Result<()> {
        if self.rows != self.height {
            return Err(io::Error::new(
                io::ErrorKind::InvalidInput,
                "missing output rows",
            ));
        }
        if self.cancel.is_cancelled() {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        let _webp_guard = if matches!(&self.writer, Writer::WebP(_)) {
            Some(super::webp_sync::lock(Some(self.cancel))?)
        } else {
            None
        };
        let writer = std::mem::replace(&mut self.writer, Writer::Jpeg(None));
        finish_with_cancellation(self.cancel, || match writer {
            Writer::Png(w) => w.finish(),
            Writer::Jpeg(mut w) => unsafe {
                if pictsumu_jpeg_encoder_finish(w.take().unwrap().as_ptr()) == 0 {
                    Ok(())
                } else {
                    Err(io::Error::other("image encoding failed"))
                }
            },
            Writer::WebP(mut w) => unsafe {
                if pictsumu_webp_encoder_finish(w.take().unwrap().as_ptr()) == 0 {
                    Ok(())
                } else {
                    Err(io::Error::other("image encoding failed"))
                }
            },
        })
    }
}

fn finish_with_cancellation(
    cancel: &CancelToken,
    finish: impl FnOnce() -> io::Result<()>,
) -> io::Result<()> {
    let result = finish();
    if cancel.is_cancelled() {
        Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
    } else {
        result
    }
}
impl Drop for ImageEncoder<'_> {
    fn drop(&mut self) {
        match &mut self.writer {
            Writer::Jpeg(w) => {
                if let Some(p) = w.take() {
                    unsafe { pictsumu_jpeg_encoder_abort(p.as_ptr()) }
                }
            }
            Writer::WebP(w) => {
                if let Some(p) = w.take() {
                    unsafe { pictsumu_webp_encoder_abort(p.as_ptr()) }
                }
            }
            Writer::Png(_) => {}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cancellation_during_finish_is_reported() {
        let cancel = CancelToken::new();
        let error = finish_with_cancellation(&cancel, || {
            cancel.cancel();
            Ok(())
        })
        .unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
    }

    #[test]
    fn cancellation_after_real_png_finish_is_reported() {
        let path = std::env::temp_dir().join(format!(
            "pictsumu-png-finish-cancel-{}-{:?}.png",
            std::process::id(),
            std::thread::current().id()
        ));
        let file = std::fs::File::create(&path).unwrap();
        let cancel = CancelToken::new();
        let mut png = PngEncoder::new_srgb(&file, 1, 1).unwrap();
        png.write_row(&[123, 45, 67, 255]).unwrap();
        let error = finish_with_cancellation(&cancel, || {
            png.finish()?;
            cancel.cancel();
            Ok(())
        })
        .unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
        drop(file);
        std::fs::remove_file(path).unwrap();
    }

    #[test]
    fn webp_native_encoder_honors_cancellation_during_finish() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        extern "C" fn cancel_after_first_check(context: *mut c_void) -> i32 {
            let checks = unsafe { &*(context as *const AtomicUsize) };
            i32::from(checks.fetch_add(1, Ordering::SeqCst) >= 1)
        }
        let path = std::env::temp_dir().join(format!(
            "pictsumu-webp-finish-cancel-{}-{:?}.webp",
            std::process::id(),
            std::thread::current().id()
        ));
        let file = std::fs::File::create(&path).unwrap();
        let checks = AtomicUsize::new(0);
        let encoder = unsafe {
            pictsumu_webp_encoder_start(
                raw_handle(&file),
                64,
                64,
                75.0,
                0,
                cancel_after_first_check,
                &checks as *const _ as *mut c_void,
            )
        };
        assert!(!encoder.is_null());
        let row = [127u8; 64 * 4];
        for _ in 0..64 {
            assert_eq!(
                unsafe { pictsumu_webp_encoder_row(encoder, row.as_ptr(), row.len()) },
                0
            );
        }
        assert_ne!(unsafe { pictsumu_webp_encoder_finish(encoder) }, 0);
        assert!(checks.load(Ordering::SeqCst) >= 2);
        drop(file);
        std::fs::remove_file(path).unwrap();
    }
}
