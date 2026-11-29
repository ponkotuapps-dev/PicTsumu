//! 入力デコーダーからタイルビルダーへの行転送。
use super::ffi::jpeg::*;
use super::ffi::png::*;
use super::ffi::webp::*;
use super::{native_path, raw_handle};
use crate::work::cancel;
use std::{fs::File, io, path::Path};

struct RowSink<'a> {
    builder: &'a mut crate::image::Builder,
    error: Option<io::Error>,
    cancel: Option<&'a cancel::CancelToken>,
}

/// C デコーダーへ借用中の中止トークンの状態を整数で通知する。
extern "C" fn is_cancelled(context: *mut std::ffi::c_void) -> i32 {
    let token = unsafe { &*(context as *const cancel::CancelToken) };
    i32::from(token.is_cancelled())
}

/// The caller serializes the entire invocation, including decoder destruction.
#[cfg(any(unix, windows))]
pub(crate) fn decode_webp_to_tiles(
    input: &File,
    builder: &mut crate::image::Builder,
    width: u32,
    height: u32,
    cancel: Option<&cancel::CancelToken>,
) -> io::Result<()> {
    let callback = cancel.map(|_| is_cancelled as extern "C" fn(*mut std::ffi::c_void) -> i32);
    let context = cancel.map_or(std::ptr::null_mut(), |token| token as *const _ as *mut _);
    let mut sink = RowSink {
        builder,
        error: None,
        cancel,
    };
    let result = unsafe {
        pictsumu_webp_to_rows(
            raw_handle(input),
            width,
            height,
            callback,
            context,
            write_tile_row,
            &mut sink as *mut _ as *mut _,
        )
    };
    if let Some(error) = sink.error {
        return Err(error);
    }
    match result {
        0 => Ok(()),
        5 => Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled")),
        _ => Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "WebP decoding failed",
        )),
    }
}

/// C デコーダーから受け取った RGBA 行をタイルビルダーへ渡し、失敗を C 側へ通知する。
extern "C" fn write_tile_row(context: *mut std::ffi::c_void, row: *const u8, len: usize) -> i32 {
    let sink = unsafe { &mut *(context as *mut RowSink<'_>) };
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let bytes = unsafe { std::slice::from_raw_parts(row, len) };
        sink.builder.push_row_cancelable(bytes, sink.cancel)
    }));
    match result {
        Ok(Ok(())) => 0,
        Ok(Err(error)) => {
            sink.error = Some(error);
            1
        }
        Err(_) => {
            sink.error = Some(io::Error::other("row sink panicked"));
            1
        }
    }
}

/// ネイティブ行デコーダーを実行し、行・ディスク予算内のタイル画像を生成する。
#[cfg(any(unix, windows))]
#[allow(clippy::too_many_arguments)] // Decoder parameters mirror the native interface and resource limits.
pub(crate) fn decode_to_tiles(
    input: &File,
    builder: &mut crate::image::Builder,
    width: u32,
    height: u32,
    jpeg: bool,
    disk_budget: u64,
    row_budget: u64,
    work_dir: &Path,
    cancel: Option<&cancel::CancelToken>,
) -> io::Result<()> {
    // The native codecs create backing files with Win32 calls.
    #[cfg(windows)]
    let work_dir = &work_dir.canonicalize()?;
    let path = native_path(work_dir)?;
    let callback = cancel.map(|_| is_cancelled as extern "C" fn(*mut std::ffi::c_void) -> i32);
    let context = cancel.map_or(std::ptr::null_mut(), |token| {
        token as *const _ as *mut std::ffi::c_void
    });
    let mut sink = RowSink {
        builder,
        error: None,
        cancel,
    };
    let sink_context = &mut sink as *mut _ as *mut std::ffi::c_void;
    // The JPEG decoder accounts for an unpadded RGBA store itself. Reserve
    // the additional tile padding here so coefficients share the same limit.
    let jpeg_budget = if jpeg {
        let raw = u64::from(width)
            .checked_mul(u64::from(height))
            .and_then(|n| n.checked_mul(4))
            .ok_or_else(|| io::Error::other("JPEG image size overflow"))?;
        let padded = crate::image::storage_bytes(u64::from(width), u64::from(height))?;
        disk_budget
            .checked_sub(padded - raw)
            .ok_or_else(|| io::Error::other("JPEG temporary disk budget exceeded"))?
    } else {
        disk_budget
    };
    let result = unsafe {
        if jpeg {
            pictsumu_jpeg_to_rows(
                raw_handle(input),
                jpeg_budget,
                row_budget,
                width,
                height,
                path.as_ptr(),
                callback,
                context,
                write_tile_row,
                sink_context,
            )
        } else {
            pictsumu_png_to_rows(
                raw_handle(input),
                width,
                height,
                path.as_ptr(),
                disk_budget.saturating_sub(crate::image::storage_bytes(
                    u64::from(width),
                    u64::from(height),
                )?),
                callback,
                context,
                write_tile_row,
                sink_context,
            )
        }
    };
    if let Some(error) = sink.error {
        return Err(error);
    }
    match result {
        0 => Ok(()),
        5 => Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled")),
        3 => Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "unsupported image format or dimensions",
        )),
        2 => Err(io::Error::other("image temporary disk budget exceeded")),
        4 => Err(io::Error::other("JPEG coefficient memory limit exceeded")),
        _ => Err(io::Error::other("image decoding failed")),
    }
}

#[cfg(all(test, any(unix, windows)))]
mod tests {
    //! PNG・Adam7・Progressive JPEG・WebP のデコード中止と作業ファイル回収を検証する。
    use super::super::PngEncoder;
    use super::*;
    use std::fs;
    /// Test case: PNG raw decoder checks cancellation between rows.
    #[test]
    fn png_raw_decoder_checks_cancellation_between_rows() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// 2行を受け取った時点で中止を要求するテスト用コールバック。
        extern "C" fn stop_after_two_rows(context: *mut std::ffi::c_void) -> i32 {
            let calls = unsafe { &*(context as *const AtomicUsize) };
            i32::from(calls.fetch_add(1, Ordering::SeqCst) >= 2)
        }
        let dir = std::env::temp_dir().join(format!("pictsumu-png-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        let png_path = dir.join("input.png");
        let png = File::create(&png_path).unwrap();
        let mut encoder = PngEncoder::new(&png, 1, 4).unwrap();
        for value in 0..4 {
            encoder.write_row(&[value, 0, 0, 255]).unwrap();
        }
        encoder.finish().unwrap();
        drop(png);
        let png = File::open(&png_path).unwrap();
        /// テストでデコードされた行を回収するコールバック。
        extern "C" fn collect_row(
            context: *mut std::ffi::c_void,
            row: *const u8,
            len: usize,
        ) -> i32 {
            let output = unsafe { &mut *(context as *mut Vec<u8>) };
            output.extend_from_slice(unsafe { std::slice::from_raw_parts(row, len) });
            0
        }
        let mut rows = Vec::<u8>::new();
        let calls = AtomicUsize::new(0);
        let result = unsafe {
            pictsumu_png_to_rows(
                raw_handle(&png),
                1,
                4,
                std::ptr::null(),
                0,
                Some(stop_after_two_rows),
                &calls as *const _ as *mut std::ffi::c_void,
                collect_row,
                &mut rows as *mut _ as *mut std::ffi::c_void,
            )
        };
        assert_eq!(result, 5);
        assert_eq!(calls.load(Ordering::SeqCst), 3);
        drop(png);
        assert_eq!(rows, [0, 0, 0, 255, 1, 0, 0, 255]);
        fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: Adam7 uses a long Windows work path.
    #[cfg(windows)]
    #[test]
    fn adam7_uses_a_long_windows_work_path() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-long-decode-{}", std::process::id()));
        let work = parent
            .join("画像".repeat(16))
            .join("a".repeat(110))
            .join("b".repeat(110));
        fs::create_dir_all(&work).unwrap();
        let path = parent.join("input.png");
        fs::write(
            &path,
            include_bytes!("../../../../tests/fixtures/rgb8-adam7.png"),
        )
        .unwrap();
        let input = File::open(path).unwrap();
        let (tiles, _) =
            crate::codecs::load_png::load_png(&input, &work, 1024 * 1024, 4096, None).unwrap();
        drop(tiles);
        drop(input);
        assert_eq!(fs::read_dir(&work).unwrap().count(), 0);
        fs::remove_dir_all(parent).unwrap();
    }

    /// Test case: Adam7 cancellation during pass cleans up work file.
    #[test]
    fn adam7_cancellation_during_pass_cleans_up_work_file() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// テスト用の中止条件を C デコーダーへ返す。
        extern "C" fn stop(context: *mut std::ffi::c_void) -> i32 {
            let calls = unsafe { &*(context as *const AtomicUsize) };
            i32::from(calls.fetch_add(1, Ordering::SeqCst) >= 15)
        }
        /// デコード行を保存せず成功を返すテスト用コールバック。
        extern "C" fn ignore(_: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
            0
        }
        let dir =
            std::env::temp_dir().join(format!("pictsumu-adam7-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        let png_path = dir.join("input.png");
        fs::write(
            &png_path,
            include_bytes!("../../../../tests/fixtures/tile-adam7.png"),
        )
        .unwrap();
        let input = File::open(&png_path).unwrap();
        let work = native_path(&dir).unwrap();
        let calls = AtomicUsize::new(0);
        let result = unsafe {
            pictsumu_png_to_rows(
                raw_handle(&input),
                19,
                13,
                work.as_ptr(),
                19 * 13 * 4,
                Some(stop),
                &calls as *const _ as *mut _,
                ignore,
                std::ptr::null_mut(),
            )
        };
        assert_eq!(result, 5);
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
        fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: Progressive JPEG cancelled during coefficient access cleans up.
    #[test]
    fn progressive_jpeg_cancelled_during_coefficient_access_cleans_up() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// テスト用の中止条件を C デコーダーへ返す。
        extern "C" fn stop(context: *mut std::ffi::c_void) -> i32 {
            let calls = unsafe { &*(context as *const AtomicUsize) };
            i32::from(calls.fetch_add(1, Ordering::SeqCst) >= 1)
        }
        /// デコード行の受領数を更新するテスト用コールバック。
        extern "C" fn count(context: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
            let rows = unsafe { &*(context as *const AtomicUsize) };
            rows.fetch_add(1, Ordering::SeqCst);
            0
        }
        let dir =
            std::env::temp_dir().join(format!("pictsumu-jpeg-coeff-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        let path = dir.join("input.jpg");
        fs::write(
            &path,
            include_bytes!("../../../../tests/fixtures/tile-progressive.jpg"),
        )
        .unwrap();
        let input = File::open(&path).unwrap();
        let work = native_path(&dir).unwrap();
        let calls = AtomicUsize::new(0);
        let rows = AtomicUsize::new(0);
        let result = unsafe {
            pictsumu_jpeg_to_rows(
                raw_handle(&input),
                1024 * 1024,
                1024 * 1024,
                3,
                2,
                work.as_ptr(),
                Some(stop),
                &calls as *const _ as *mut _,
                count,
                &rows as *const _ as *mut _,
            )
        };
        assert_eq!(result, 5);
        assert_eq!(calls.load(Ordering::SeqCst), 2);
        assert_eq!(rows.load(Ordering::SeqCst), 0);
        drop(input);
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
        fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: JPEG and WebP stop after a delivered row.
    #[test]
    fn jpeg_and_webp_stop_after_a_delivered_row() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// テスト用の中止条件を C デコーダーへ返す。
        extern "C" fn stop(context: *mut std::ffi::c_void) -> i32 {
            let rows = unsafe { &*(context as *const AtomicUsize) };
            i32::from(rows.load(Ordering::SeqCst) != 0)
        }
        /// デコード行の受領数を更新するテスト用コールバック。
        extern "C" fn count(context: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
            let rows = unsafe { &*(context as *const AtomicUsize) };
            rows.fetch_add(1, Ordering::SeqCst);
            0
        }
        let dir =
            std::env::temp_dir().join(format!("pictsumu-codec-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        let work = native_path(&dir).unwrap();
        let cases: &[(&[u8], u32, u32, bool)] = &[
            (
                include_bytes!("../../../../tests/fixtures/tile-baseline.jpg"),
                3,
                2,
                true,
            ),
            (
                include_bytes!("../../../../tests/fixtures/tile-progressive.jpg"),
                3,
                2,
                true,
            ),
            (
                include_bytes!("../../../../tests/fixtures/tile-lossless.webp"),
                67,
                67,
                false,
            ),
            (
                include_bytes!("../../../../tests/fixtures/tile-lossy-alpha.webp"),
                67,
                67,
                false,
            ),
        ];
        for (bytes, width, height, jpeg) in cases {
            let path = dir.join("input");
            fs::write(&path, bytes).unwrap();
            let input = File::open(&path).unwrap();
            let rows = AtomicUsize::new(0);
            let context = &rows as *const _ as *mut std::ffi::c_void;
            let result = unsafe {
                if *jpeg {
                    pictsumu_jpeg_to_rows(
                        raw_handle(&input),
                        1024 * 1024,
                        1024 * 1024,
                        *width,
                        *height,
                        work.as_ptr(),
                        Some(stop),
                        context,
                        count,
                        context,
                    )
                } else {
                    pictsumu_webp_to_rows(
                        raw_handle(&input),
                        *width,
                        *height,
                        Some(stop),
                        context,
                        count,
                        context,
                    )
                }
            };
            assert_eq!(result, 5);
            assert_eq!(rows.load(Ordering::SeqCst), 1);
            drop(input);
            assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
        }
        fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: WebP stops between input chunks before image data.
    #[test]
    fn webp_stops_between_input_chunks_before_image_data() {
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// テスト用の中止条件を C デコーダーへ返す。
        extern "C" fn stop(context: *mut std::ffi::c_void) -> i32 {
            let calls = unsafe { &*(context as *const AtomicUsize) };
            i32::from(calls.fetch_add(1, Ordering::SeqCst) >= 1)
        }
        /// デコード行の受領数を更新するテスト用コールバック。
        extern "C" fn count(context: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
            let rows = unsafe { &*(context as *const AtomicUsize) };
            rows.fetch_add(1, Ordering::SeqCst);
            0
        }
        let dir =
            std::env::temp_dir().join(format!("pictsumu-webp-chunk-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        let path = dir.join("input.webp");
        let original = include_bytes!("../../../../tests/fixtures/tile-lossless.webp");
        // Extended WebP with a large ancillary chunk before its VP8L bitstream.
        // No image row can be delivered until the second input chunk is read.
        let mut image = b"RIFF\0\0\0\0WEBPVP8X\x0a\0\0\0\x04\0\0\0\x42\0\0\x42\0\0XMP ".to_vec();
        image.extend_from_slice(&32768u32.to_le_bytes());
        image.resize(image.len() + 32768, 0);
        image.extend_from_slice(&original[12..]);
        let size = (image.len() - 8) as u32;
        image[4..8].copy_from_slice(&size.to_le_bytes());
        fs::write(&path, &image).unwrap();
        let file = File::open(&path).unwrap();
        let rows = AtomicUsize::new(0);
        let result = unsafe {
            pictsumu_webp_to_rows(
                raw_handle(&file),
                67,
                67,
                None,
                std::ptr::null_mut(),
                count,
                &rows as *const _ as *mut _,
            )
        };
        assert_eq!(result, 0, "test image must decode successfully");
        assert_eq!(rows.load(Ordering::SeqCst), 67);
        let calls = AtomicUsize::new(0);
        rows.store(0, Ordering::SeqCst);
        let result = unsafe {
            pictsumu_webp_to_rows(
                raw_handle(&file),
                67,
                67,
                Some(stop),
                &calls as *const _ as *mut _,
                count,
                &rows as *const _ as *mut _,
            )
        };
        assert_eq!(result, 5);
        assert_eq!(calls.load(Ordering::SeqCst), 2);
        assert_eq!(rows.load(Ordering::SeqCst), 0);
        drop(file);
        fs::remove_dir_all(dir).unwrap();
    }

    /// Test case: WebP stops after first compressed block.
    #[test]
    fn webp_stops_after_first_compressed_block() {
        use super::super::{ImageEncoder, OutputFormat};
        use std::sync::atomic::{AtomicUsize, Ordering};
        /// テスト用の中止条件を C デコーダーへ返す。
        extern "C" fn stop(context: *mut std::ffi::c_void) -> i32 {
            let calls = unsafe { &*(context as *const AtomicUsize) };
            i32::from(calls.fetch_add(1, Ordering::SeqCst) >= 1)
        }
        /// デコード行の受領数を更新するテスト用コールバック。
        extern "C" fn count(context: *mut std::ffi::c_void, _: *const u8, _: usize) -> i32 {
            let rows = unsafe { &*(context as *const AtomicUsize) };
            rows.fetch_add(1, Ordering::SeqCst);
            0
        }
        let dir =
            std::env::temp_dir().join(format!("pictsumu-webp-block-cancel-{}", std::process::id()));
        fs::create_dir(&dir).unwrap();
        for lossless in [true, false] {
            let path = dir.join(if lossless {
                "lossless.webp"
            } else {
                "lossy.webp"
            });
            let file = File::create(&path).unwrap();
            let token = cancel::CancelToken::new();
            let mut encoder = ImageEncoder::new(
                &file,
                256,
                256,
                OutputFormat::WebP {
                    quality: 100.0,
                    lossless,
                },
                &token,
            )
            .unwrap();
            let mut random = 0x1234_5678u32;
            for _ in 0..256 {
                let mut row = [0u8; 256 * 4];
                for pixel in row.as_chunks_mut::<4>().0 {
                    for channel in &mut pixel[..3] {
                        random ^= random << 13;
                        random ^= random >> 17;
                        random ^= random << 5;
                        *channel = random as u8;
                    }
                    pixel[3] = 255;
                }
                encoder.write_row(&row).unwrap();
            }
            encoder.finish().unwrap();
            drop(file);
            assert!(fs::metadata(&path).unwrap().len() > 16384);
            let prefix = fs::read(&path).unwrap();
            assert_eq!(&prefix[12..16], if lossless { b"VP8L" } else { b"VP8 " });
            let file = File::open(&path).unwrap();
            let rows = AtomicUsize::new(0);
            let result = unsafe {
                pictsumu_webp_to_rows(
                    raw_handle(&file),
                    256,
                    256,
                    None,
                    std::ptr::null_mut(),
                    count,
                    &rows as *const _ as *mut _,
                )
            };
            assert_eq!(result, 0);
            assert_eq!(rows.load(Ordering::SeqCst), 256);
            rows.store(0, Ordering::SeqCst);
            let calls = AtomicUsize::new(0);
            let result = unsafe {
                pictsumu_webp_to_rows(
                    raw_handle(&file),
                    256,
                    256,
                    Some(stop),
                    &calls as *const _ as *mut _,
                    count,
                    &rows as *const _ as *mut _,
                )
            };
            assert_eq!(result, 5);
            assert_eq!(calls.load(Ordering::SeqCst), 2);
            assert_eq!(rows.load(Ordering::SeqCst), 0);
            drop(file);
        }
        fs::remove_dir_all(dir).unwrap();
    }
}
