//! PNG・JPEG・WebP の行エンコーダーの画素と異常系を検証する。

use pictsumu_renderer_core::{
    codecs::{ImageEncoder, OutputFormat},
    image::{load_any_image, Rect},
    CancelToken,
};
use std::{fs, io};

/// Test case: Three encoders write pixels and validate rows.
#[test]
fn three_encoders_write_pixels_and_validate_rows() {
    let dir = std::env::temp_dir().join(format!("pictsumu-encoders-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let token = CancelToken::new();
    for (name, format) in [
        (
            "png",
            OutputFormat::Png {
                compression_level: Some(0),
            },
        ),
        (
            "jpg",
            OutputFormat::Jpeg {
                quality: 100,
                background: [255, 255, 255],
            },
        ),
        (
            "webp",
            OutputFormat::WebP {
                quality: 100.0,
                lossless: true,
            },
        ),
    ] {
        let path = dir.join(name);
        let file = fs::File::create(&path).unwrap();
        let mut encoder = ImageEncoder::new(&file, 64, 64, format, &token).unwrap();
        assert!(encoder.write_row(&[0; 4]).is_err());
        let row: Vec<_> = (0..64).flat_map(|_| [200, 40, 20, 128]).collect();
        for _ in 0..64 {
            encoder.write_row(&row).unwrap();
        }
        encoder.finish().unwrap();
        drop(file);
        let file = fs::File::open(path).unwrap();
        let mut image = load_any_image(&file, &dir, 65536, 256, None).unwrap();
        let mut pixel = [0; 4];
        image
            .get_range(
                Rect {
                    left: 30,
                    top: 30,
                    right: 31,
                    bottom: 31,
                },
                &mut pixel,
            )
            .unwrap();
        if name == "jpg" {
            for (actual, expected) in pixel.into_iter().zip([227, 147, 137, 255]) {
                assert!((i16::from(actual) - expected).abs() <= 3, "JPEG {pixel:?}");
            }
        } else {
            assert_eq!(pixel, [200, 40, 20, 128]);
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// すべてのPNG圧縮レベルで透明画素の隠れRGBを含め、全画素を保持する。
#[test]
fn png_all_compression_levels_preserve_rgba() {
    let dir = std::env::temp_dir().join(format!("pictsumu-png-levels-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let token = CancelToken::new();
    let row_at = |y: u8| -> Vec<u8> {
        (0u8..64)
            .flat_map(|x| {
                [
                    x.wrapping_mul(7),
                    y.wrapping_mul(11),
                    x ^ y,
                    x.wrapping_mul(17),
                ]
            })
            .collect()
    };
    for level in 0..=9 {
        let path = dir.join(format!("{level}.png"));
        let file = fs::File::create(&path).unwrap();
        let mut encoder = ImageEncoder::new(
            &file,
            64,
            32,
            OutputFormat::Png {
                compression_level: Some(level),
            },
            &token,
        )
        .unwrap();
        for y in 0..32 {
            encoder.write_row(&row_at(y)).unwrap();
        }
        encoder.finish().unwrap();
        drop(file);
        let file = fs::File::open(path).unwrap();
        let mut image = load_any_image(&file, &dir, 65536, 256, None).unwrap();
        let mut actual = vec![0; 64 * 4];
        for y in 0..32 {
            image
                .get_range(
                    Rect {
                        left: 0,
                        top: y,
                        right: 64,
                        bottom: y + 1,
                    },
                    &mut actual,
                )
                .unwrap();
            assert_eq!(
                actual,
                row_at(y as u8),
                "compression level {level}, row {y}"
            );
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Invalid options incomplete and cancelled are errors.
#[test]
fn invalid_options_incomplete_and_cancelled_are_errors() {
    let dir = std::env::temp_dir().join(format!("pictsumu-encoder-errors-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("output");
    let file = fs::File::create(&path).unwrap();
    let token = CancelToken::new();
    assert!(ImageEncoder::new(
        &file,
        1,
        1,
        OutputFormat::Jpeg {
            quality: 0,
            background: [0; 3]
        },
        &token
    )
    .is_err());
    assert!(ImageEncoder::new(
        &file,
        16384,
        1,
        OutputFormat::WebP {
            quality: 75.0,
            lossless: false
        },
        &token
    )
    .is_err());
    assert!(ImageEncoder::new(
        &file,
        1,
        1,
        OutputFormat::WebP {
            quality: f32::NAN,
            lossless: false
        },
        &token
    )
    .is_err());
    let encoder = ImageEncoder::new(
        &file,
        1,
        2,
        OutputFormat::Png {
            compression_level: None,
        },
        &token,
    )
    .unwrap();
    assert_eq!(
        encoder.finish().unwrap_err().kind(),
        io::ErrorKind::InvalidInput
    );
    let mut encoder = ImageEncoder::new(
        &file,
        1,
        1,
        OutputFormat::WebP {
            quality: 75.0,
            lossless: false,
        },
        &token,
    )
    .unwrap();
    token.cancel();
    assert_eq!(
        encoder.write_row(&[0; 4]).unwrap_err().kind(),
        io::ErrorKind::Interrupted
    );
    drop(encoder);
    drop(file);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG quality changes encoding and WebP preserves invisible RGB.
#[test]
fn jpeg_quality_changes_encoding_and_webp_preserves_invisible_rgb() {
    let dir = std::env::temp_dir().join(format!("pictsumu-quality-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let token = CancelToken::new();
    for quality in [1, 100] {
        let file = fs::File::create(dir.join(format!("quality-{quality}"))).unwrap();
        let mut encoder = ImageEncoder::new(
            &file,
            32,
            32,
            OutputFormat::Jpeg {
                quality,
                background: [0; 3],
            },
            &token,
        )
        .unwrap();
        for y in 0..32u8 {
            let row: Vec<_> = (0..32u8)
                .flat_map(|x| [x * 8, y * 8, (x ^ y) * 8, 255])
                .collect();
            encoder.write_row(&row).unwrap();
        }
        encoder.finish().unwrap();
    }
    assert_ne!(
        fs::read(dir.join("quality-1")).unwrap(),
        fs::read(dir.join("quality-100")).unwrap()
    );
    let webp = dir.join("transparent.webp");
    let file = fs::File::create(&webp).unwrap();
    let mut encoder = ImageEncoder::new(
        &file,
        1,
        1,
        OutputFormat::WebP {
            quality: 75.0,
            lossless: true,
        },
        &token,
    )
    .unwrap();
    encoder.write_row(&[123, 45, 67, 0]).unwrap();
    encoder.finish().unwrap();
    drop(file);
    let file = fs::File::open(webp).unwrap();
    let mut image = load_any_image(&file, &dir, 16384, 4, None).unwrap();
    let mut pixel = [0; 4];
    image
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 1,
                bottom: 1,
            },
            &mut pixel,
        )
        .unwrap();
    assert_eq!(pixel, [123, 45, 67, 0]);
    drop(image);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: JPEG composites against the requested background.
#[test]
fn jpeg_composites_against_the_requested_background() {
    let dir = std::env::temp_dir().join(format!("pictsumu-jpeg-background-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("output.jpg");
    let file = fs::File::create(&path).unwrap();
    let token = CancelToken::new();
    let mut encoder = ImageEncoder::new(
        &file,
        48,
        16,
        OutputFormat::Jpeg {
            quality: 100,
            background: [10, 20, 30],
        },
        &token,
    )
    .unwrap();
    let row: Vec<_> = (0..48)
        .flat_map(|x| [210, 120, 30, [0, 128, 255][x / 16]])
        .collect();
    for _ in 0..16 {
        encoder.write_row(&row).unwrap();
    }
    encoder.finish().unwrap();
    drop(file);
    let file = fs::File::open(path).unwrap();
    let mut image = load_any_image(&file, &dir, 65536, 256, None).unwrap();
    for (x, expected) in [
        (8, [10, 20, 30, 255]),
        (24, [110, 70, 30, 255]),
        (40, [210, 120, 30, 255]),
    ] {
        let mut pixel = [0; 4];
        image
            .get_range(
                Rect {
                    left: x,
                    top: 8,
                    right: x + 1,
                    bottom: 9,
                },
                &mut pixel,
            )
            .unwrap();
        for (actual, expected) in pixel.into_iter().zip(expected) {
            assert!((i16::from(actual) - expected).abs() <= 3, "pixel {pixel:?}");
        }
    }
    drop(image);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: PNG and JPEG report output write failure.
#[cfg(target_os = "linux")]
#[test]
fn png_and_jpeg_report_output_write_failure() {
    for format in [
        OutputFormat::Png {
            compression_level: Some(0),
        },
        OutputFormat::Jpeg {
            quality: 100,
            background: [0; 3],
        },
    ] {
        let file = fs::OpenOptions::new()
            .write(true)
            .open("/dev/full")
            .unwrap();
        let token = CancelToken::new();
        let encoder = ImageEncoder::new(&file, 1024, 128, format, &token);
        let failed = match encoder {
            Err(_) => true,
            Ok(mut encoder) => {
                let mut row = vec![0; 1024 * 4];
                let mut failed = false;
                for y in 0..128 {
                    for (x, pixel) in row.as_chunks_mut::<4>().0.iter_mut().enumerate() {
                        pixel.copy_from_slice(&[
                            (x * 31 + y * 17) as u8,
                            (x * 7 + y * 23) as u8,
                            (x ^ y) as u8,
                            255,
                        ]);
                    }
                    if encoder.write_row(&row).is_err() {
                        failed = true;
                        break;
                    }
                }
                failed || encoder.finish().is_err()
            }
        };
        assert!(failed, "encoder accepted writes to /dev/full");
    }
}
