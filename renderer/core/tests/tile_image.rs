//! タイル格納・任意矩形読出し・向き補正・画像形式と回収を確認する。

use pictsumu_renderer_core::image::{Orientation, Orientation as E, OrientedImage};
use pictsumu_renderer_core::{image::Builder, image::Rect};
use std::fs;

/// 座標からテスト用の期待RGBA画素を生成する。
fn pixel(x: u64, y: u64) -> [u8; 4] {
    [x as u8, y as u8, (x ^ y) as u8, 255]
}

/// Test case: Adam7 uses bounded disk and decodes every pixel.
#[test]
fn adam7_uses_bounded_disk_and_decodes_every_pixel() {
    use pictsumu_renderer_core::image::load_any_image;
    let dir = std::env::temp_dir().join(format!("pictsumu-adam7-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.png");
    fs::write(
        &path,
        include_bytes!("../../../tests/fixtures/tile-adam7.png"),
    )
    .unwrap();
    let input = fs::File::open(&path).unwrap();
    let budget = 64 * 64 * 4 + 19 * 13 * 4;
    assert!(load_any_image(&input, &dir, budget - 1, 19 * 4, None).is_err());
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    let mut image = load_any_image(&input, &dir, budget, 19 * 4, None).unwrap();
    let mut data = vec![0; 19 * 13 * 4];
    image
        .get_range(Rect::new(0, 0, 19, 13).unwrap(), &mut data)
        .unwrap();
    for y in 0..13usize {
        for x in 0..19usize {
            assert_eq!(
                &data[(y * 19 + x) * 4..][..4],
                &[x as u8, y as u8, (x * 3 + y * 7) as u8, 255],
                "{x},{y}"
            );
        }
    }
    drop(image);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Adam7 preserves RGBA with partial transparency.
#[test]
fn adam7_preserves_rgba_with_partial_transparency() {
    use pictsumu_renderer_core::image::load_any_image;
    let dir = std::env::temp_dir().join(format!("pictsumu-adam7-alpha-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.png");
    fs::write(
        &path,
        include_bytes!("../../../tests/fixtures/tile-adam7-rgba.png"),
    )
    .unwrap();
    let input = fs::File::open(&path).unwrap();
    let mut image = load_any_image(&input, &dir, 64 * 64 * 4 + 13 * 9 * 4, 13 * 4, None).unwrap();
    let mut data = vec![0; 13 * 9 * 4];
    image
        .get_range(Rect::new(0, 0, 13, 9).unwrap(), &mut data)
        .unwrap();
    for y in 0..9usize {
        for x in 0..13usize {
            assert_eq!(
                &data[(y * 13 + x) * 4..][..4],
                &[
                    (x * 19) as u8,
                    (y * 27) as u8,
                    (x * 11 + y * 7) as u8,
                    (x * 13 + y * 17) as u8
                ],
                "{x},{y}"
            );
        }
    }
    drop(image);
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Adam7 normalizes palette grayscale and sixteen bit.
#[test]
fn adam7_normalizes_palette_grayscale_and_sixteen_bit() {
    use pictsumu_renderer_core::image::load_any_image;
    let dir = std::env::temp_dir().join(format!("pictsumu-adam7-formats-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let fixtures: [(&[u8], usize, usize); 3] = [
        (
            include_bytes!("../../../tests/fixtures/tile-adam7-pal4.png"),
            11,
            7,
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-adam7-gray1.png"),
            9,
            5,
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-adam7-rgba16.png"),
            7,
            6,
        ),
    ];
    for (format, (bytes, width, height)) in fixtures.into_iter().enumerate() {
        let path = dir.join(format!("input-{format}"));
        fs::write(&path, bytes).unwrap();
        let input = fs::File::open(&path).unwrap();
        let mut image = load_any_image(
            &input,
            &dir,
            64 * 64 * 4 + (width * height * 4) as u64,
            (width * 4) as u64,
            None,
        )
        .unwrap();
        let mut data = vec![0; width * height * 4];
        image
            .get_range(
                Rect::new(0, 0, width as i64, height as i64).unwrap(),
                &mut data,
            )
            .unwrap();
        for y in 0..height {
            for x in 0..width {
                let expected = match format {
                    0 => {
                        let i = ((x + 3 * y) % 16) as u8;
                        [i * 13, i * 11, i * 7, i * 17]
                    }
                    1 => {
                        let v = ((x + y) % 2 * 255) as u8;
                        [v, v, v, 255]
                    }
                    _ => [
                        (x * 31) as u8,
                        (y * 41) as u8,
                        ((x * 13 + y * 17) % 256) as u8,
                        ((x * 19 + y * 29) % 256) as u8,
                    ],
                };
                assert_eq!(
                    &data[(y * width + x) * 4..][..4],
                    &expected,
                    "format {format} ({x},{y})"
                );
            }
        }
        drop(image);
        fs::remove_file(path).unwrap();
    }
    fs::remove_dir(dir).unwrap();
}
/// Test case: Streamed rows and arbitrary regions cross tile edges.
#[test]
fn streamed_rows_and_arbitrary_regions_cross_tile_edges() {
    let dir = std::env::temp_dir().join(format!("pictsumu-tile-test-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut builder = Builder::new(&dir, 67, 67, 65536).unwrap();
    assert!(builder.push_row(&[0; 4]).is_err());
    for y in 0..67 {
        let row: Vec<u8> = (0..67).flat_map(|x| pixel(x, y)).collect();
        builder.push_row(&row).unwrap();
    }
    assert!(builder.push_row(&vec![0; 67 * 4]).is_err());
    let mut image = builder.finish().unwrap();
    // Each complete or partial tile is contiguous on disk, in tile-row order.
    let work_dir = fs::read_dir(&dir).unwrap().next().unwrap().unwrap().path();
    let disk = fs::read(work_dir.join("0.rgba")).unwrap();
    let mut expected_disk = Vec::new();
    for top in [0, 64] {
        for left in [0, 64] {
            for y in top..top + 64 {
                for x in left..left + 64 {
                    expected_disk.extend_from_slice(&if x < 67 && y < 67 {
                        pixel(x, y)
                    } else {
                        [0; 4]
                    });
                }
            }
        }
    }
    assert_eq!(disk, expected_disk);
    let active =
        pictsumu_renderer_core::work::render_recovery::recover_render_stores(&dir).unwrap();
    assert_eq!(active.recovered, 0);
    assert_eq!(active.skipped, 1);
    assert_eq!(image.dimensions(), (67, 67));
    for rect in [
        Rect {
            left: 0,
            top: 0,
            right: 67,
            bottom: 67,
        },
        Rect {
            left: 63,
            top: 62,
            right: 67,
            bottom: 67,
        },
        Rect {
            left: 66,
            top: 66,
            right: 67,
            bottom: 67,
        },
        Rect {
            left: 64,
            top: 64,
            right: 66,
            bottom: 66,
        },
    ] {
        let mut got = vec![0; (rect.width() * rect.height() * 4) as usize];
        image.get_range(rect, &mut got).unwrap();
        let expected: Vec<u8> = (rect.top..rect.bottom)
            .flat_map(|y| {
                (rect.left..rect.right)
                    .flat_map(move |x| pixel(x.try_into().unwrap(), y.try_into().unwrap()))
            })
            .collect();
        assert_eq!(got, expected);
    }
    assert!(image
        .get_range(
            Rect {
                left: 67,
                top: 0,
                right: 68,
                bottom: 1
            },
            &mut [0; 4]
        )
        .is_err());
    assert!(image
        .get_range(
            Rect {
                left: i64::MAX,
                top: 0,
                right: i64::MAX,
                bottom: 1
            },
            &mut [0; 8]
        )
        .is_err());
    assert!(image
        .get_range(Rect::new(-1, 0, 1, 1).unwrap(), &mut [0; 8])
        .is_err());
    for invalid in [
        Rect {
            left: 3,
            top: 0,
            right: 2,
            bottom: 1,
        },
        Rect {
            left: 0,
            top: 3,
            right: 1,
            bottom: 2,
        },
        Rect {
            left: 0,
            top: 0,
            right: 0,
            bottom: 1,
        },
        Rect {
            left: 0,
            top: 0,
            right: 1,
            bottom: 0,
        },
    ] {
        assert!(image.get_range(invalid, &mut []).is_err());
    }
    assert!(image
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 1,
                bottom: 1
            },
            &mut [0; 3]
        )
        .is_err());
    drop(image);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    assert!(Builder::new(&dir, 2, 2, 16383).is_err());
    let mut incomplete = Builder::new(&dir, 2, 2, 16384).unwrap();
    incomplete.push_row(&[0; 8]).unwrap();
    assert!(incomplete.finish().is_err());
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Rotate resize and cancel with bounded intermediates.
#[test]
fn rotate_resize_and_cancel_with_bounded_intermediates() {
    use pictsumu_renderer_core::{image::resized, CancelToken};
    let dir = std::env::temp_dir().join(format!("pictsumu-tile-transform-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut builder = Builder::new(&dir, 3, 2, 16384).unwrap();
    // Each pixel's red byte is a unique letter, making orientation obvious.
    for row in [b"abc", b"def"] {
        let rgba: Vec<u8> = row.iter().flat_map(|v| [*v, 0, 0, 255]).collect();
        builder.push_row(&rgba).unwrap();
    }
    let mut source = builder.finish().unwrap();
    for (direction, expected) in [
        (Orientation::Rotate90, "daebfc"),
        (Orientation::Rotate180, "fedcba"),
        (Orientation::Rotate270, "cfbead"),
    ] {
        let mut transformed = OrientedImage::new(&mut source, direction).unwrap();
        let (w, h) = transformed.dimensions();
        let mut pixels = vec![0; (w * h * 4) as usize];
        transformed
            .get_range(
                Rect {
                    left: 0,
                    top: 0,
                    right: w.try_into().unwrap(),
                    bottom: h.try_into().unwrap(),
                },
                &mut pixels,
            )
            .unwrap();
        assert_eq!(
            pixels
                .as_chunks::<4>()
                .0
                .iter()
                .map(|p| p[0])
                .collect::<Vec<_>>(),
            expected.as_bytes()
        );
        assert_eq!(
            fs::read_dir(&dir).unwrap().count(),
            1,
            "rotation created a temporary image"
        );
    }
    let mut small = resized(&mut source, 2, 1, &dir, 16384, 8, None).unwrap();
    let mut got = [0; 8];
    small
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 2,
                bottom: 1,
            },
            &mut got,
        )
        .unwrap();
    assert_eq!(got[0], b'c');
    assert!((got[4] as i16 - b'e' as i16).abs() <= 1);
    assert_eq!(
        [got[1], got[2], got[3], got[5], got[6], got[7]],
        [0, 0, 255, 0, 0, 255]
    );
    drop(small);
    assert!(resized(&mut source, 2, 1, &dir, 16383, 8, None).is_err());
    assert!(resized(&mut source, 2, 1, &dir, 16384, 7, None).is_err());
    let token = CancelToken::new();
    assert!(token.cancel());
    let err = match resized(&mut source, 2, 1, &dir, 16384, 8, Some(&token)) {
        Ok(_) => panic!("cancelled resize succeeded"),
        Err(e) => e,
    };
    assert_eq!(err.kind(), std::io::ErrorKind::Interrupted);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1); // Only the original image remains.
    drop(source);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: PNG decodes into tiled store and cleans up on failure.
#[test]
fn png_decodes_into_tiled_store_and_cleans_up_on_failure() {
    use pictsumu_renderer_core::{image::load_png, CancelToken};
    use std::fs::OpenOptions;
    let dir = std::env::temp_dir().join(format!("pictsumu-tile-png-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.png");
    let file = OpenOptions::new()
        .read(true)
        .write(true)
        .create_new(true)
        .open(&path)
        .unwrap();
    let mut encoder = pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 67, 67).unwrap();
    for y in 0..67 {
        let row: Vec<_> = (0..67).flat_map(|x| pixel(x, y)).collect();
        encoder.write_row(&row).unwrap();
    }
    encoder.finish().unwrap();
    let (mut image, info) = load_png(&file, &dir, 65536, 67 * 4, None).unwrap();
    assert_eq!(info.orientation, Orientation::Normal);
    let loaded =
        pictsumu_renderer_core::image::load_png_oriented(&file, &dir, 65536, 67 * 4, None).unwrap();
    assert!(matches!(
        &loaded,
        pictsumu_renderer_core::image::LoadedImage::Original(_)
    ));
    drop(loaded);
    let mut got = [0; 24];
    image
        .get_range(
            Rect {
                left: 63,
                top: 63,
                right: 66,
                bottom: 65,
            },
            &mut got,
        )
        .unwrap();
    let expected: Vec<_> = (63..65)
        .flat_map(|y| {
            (63..66).flat_map(move |x| pixel(x.try_into().unwrap(), y.try_into().unwrap()))
        })
        .collect();
    assert_eq!(got.as_slice(), expected);
    drop(image);
    assert!(load_png(&file, &dir, 65535, 67 * 4, None).is_err());
    assert!(load_png(&file, &dir, 65536, 67 * 4 - 1, None).is_err());
    let token = CancelToken::new();
    token.cancel();
    assert_eq!(
        load_png(&file, &dir, 65536, 67 * 4, Some(&token))
            .err()
            .unwrap()
            .kind(),
        std::io::ErrorKind::Interrupted
    );
    let damaged_path = dir.join("damaged.png");
    fs::copy(&path, &damaged_path).unwrap();
    let damaged = OpenOptions::new()
        .read(true)
        .write(true)
        .open(&damaged_path)
        .unwrap();
    damaged
        .set_len(damaged.metadata().unwrap().len() - 8)
        .unwrap();
    assert!(load_png(&damaged, &dir, 65536, 67 * 4, None).is_err());
    drop(damaged);
    fs::remove_file(damaged_path).unwrap();
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    drop(file);
    fs::remove_file(path).unwrap();
    fs::remove_dir(dir).unwrap();
}

/// Test case: Oriented view applies all EXIF orientations.
#[test]
fn oriented_view_applies_all_exif_orientations() {
    use pictsumu_renderer_core::image::OrientedImage;
    let dir = std::env::temp_dir().join(format!("pictsumu-oriented-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    for (orientation, expected, dims) in [
        (E::Normal, "abcdef", (3, 2)),
        (E::MirrorX, "cbafed", (3, 2)),
        (E::Rotate180, "fedcba", (3, 2)),
        (E::MirrorY, "defabc", (3, 2)),
        (E::Transpose, "adbecf", (2, 3)),
        (E::Rotate90, "daebfc", (2, 3)),
        (E::Transverse, "fcebda", (2, 3)),
        (E::Rotate270, "cfbead", (2, 3)),
    ] {
        let mut builder = Builder::new(&dir, 3, 2, 16384).unwrap();
        for row in [b"abc", b"def"] {
            builder
                .push_row(&row.iter().flat_map(|v| [*v, 0, 0, 255]).collect::<Vec<_>>())
                .unwrap();
        }
        let mut view = OrientedImage::new(builder.finish().unwrap(), orientation).unwrap();
        assert_eq!(view.dimensions(), dims);
        let mut got = [0; 24];
        view.get_range(
            Rect {
                left: 0,
                top: 0,
                right: dims.0.try_into().unwrap(),
                bottom: dims.1.try_into().unwrap(),
            },
            &mut got,
        )
        .unwrap();
        assert_eq!(
            got.as_chunks::<4>()
                .0
                .iter()
                .map(|p| p[0])
                .collect::<Vec<_>>(),
            expected.as_bytes()
        );
        assert!(view
            .get_range(Rect::new(-1, 0, 1, 1).unwrap(), &mut [0; 8])
            .is_err());
        let mut corner = [0; 4];
        view.get_range(
            Rect {
                left: (dims.0 - 1).try_into().unwrap(),
                top: (dims.1 - 1).try_into().unwrap(),
                right: dims.0.try_into().unwrap(),
                bottom: dims.1.try_into().unwrap(),
            },
            &mut corner,
        )
        .unwrap();
        assert_eq!(corner[0], *expected.as_bytes().last().unwrap());
        assert!(view
            .get_range(
                Rect {
                    left: i64::MAX,
                    top: 0,
                    right: i64::MAX,
                    bottom: 1
                },
                &mut [0; 8]
            )
            .is_err());
        assert!(view
            .get_range(
                Rect {
                    left: 0,
                    top: 0,
                    right: 1,
                    bottom: 1
                },
                &mut [0; 3]
            )
            .is_err());
    }
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: PNG EXIF is applied by oriented loader.
#[test]
fn png_exif_is_applied_by_oriented_loader() {
    use pictsumu_renderer_core::image::load_any_image;
    use std::fs::OpenOptions;
    let dir = std::env::temp_dir().join(format!("pictsumu-png-exif-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.png");
    let file = OpenOptions::new()
        .read(true)
        .write(true)
        .create_new(true)
        .open(&path)
        .unwrap();
    let mut encoder = pictsumu_renderer_core::codecs::PngEncoder::new_srgb(&file, 3, 2).unwrap();
    for row in [b"abc", b"def"] {
        encoder
            .write_row(&row.iter().flat_map(|v| [*v, 0, 0, 255]).collect::<Vec<_>>())
            .unwrap();
    }
    encoder.finish().unwrap();
    drop(file);
    let original = fs::read(&path).unwrap();
    let tiff = [
        b'I', b'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 1, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0,
    ];
    let mut chunk = (tiff.len() as u32).to_be_bytes().to_vec();
    chunk.extend_from_slice(b"eXIf");
    chunk.extend_from_slice(&tiff);
    let mut crc = !0_u32;
    for &byte in &chunk[4..] {
        crc ^= u32::from(byte);
        for _ in 0..8 {
            crc = if crc & 1 != 0 {
                (crc >> 1) ^ 0xedb88320
            } else {
                crc >> 1
            };
        }
    }
    chunk.extend_from_slice(&(!crc).to_be_bytes());
    let mut with_exif = original[..33].to_vec();
    with_exif.extend(chunk);
    with_exif.extend_from_slice(&original[33..]);
    fs::write(&path, with_exif).unwrap();
    let file = std::fs::File::open(&path).unwrap();
    let mut view = load_any_image(&file, &dir, 16384, 12, None).unwrap();
    assert!(matches!(
        &view,
        pictsumu_renderer_core::image::LoadedImage::Oriented(_)
    ));
    assert_eq!(view.dimensions(), (2, 3));
    let mut pixels = [0; 24];
    view.get_range(
        Rect {
            left: 0,
            top: 0,
            right: 2,
            bottom: 3,
        },
        &mut pixels,
    )
    .unwrap();
    assert_eq!(
        pixels
            .as_chunks::<4>()
            .0
            .iter()
            .map(|p| p[0])
            .collect::<Vec<_>>(),
        b"daebfc"
    );
    drop(view);
    drop(file);
    fs::remove_file(path).unwrap();
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: JPEG baseline and progressive decode to oriented tile store.
#[test]
fn jpeg_baseline_and_progressive_decode_to_oriented_tile_store() {
    use pictsumu_renderer_core::{image::load_jpeg_oriented, CancelToken};
    let dir = std::env::temp_dir().join(format!("pictsumu-jpeg-tile-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let expected: [[u8; 3]; 6] = [
        [220, 20, 30],
        [16, 225, 36],
        [27, 24, 219],
        [198, 180, 36],
        [26, 177, 196],
        [207, 31, 178],
    ];
    for (name, bytes) in [
        (
            "baseline.jpg",
            include_bytes!("../../../tests/fixtures/tile-baseline.jpg").as_slice(),
        ),
        (
            "progressive.jpg",
            include_bytes!("../../../tests/fixtures/tile-progressive.jpg").as_slice(),
        ),
    ] {
        let path = dir.join(name);
        fs::write(&path, bytes).unwrap();
        let file = std::fs::File::open(&path).unwrap();
        let mut view = load_jpeg_oriented(&file, &dir, 64 * 1024, 12, None).unwrap();
        assert!(matches!(
            &view,
            pictsumu_renderer_core::image::LoadedImage::Original(_)
        ));
        assert_eq!(view.dimensions(), (3, 2));
        let mut pixels = [0; 24];
        view.get_range(
            Rect {
                left: 0,
                top: 0,
                right: 3,
                bottom: 2,
            },
            &mut pixels,
        )
        .unwrap();
        for (actual, expected) in pixels.as_chunks::<4>().0.iter().zip(expected) {
            for (a, b) in actual[..3].iter().zip(expected) {
                assert!((i16::from(*a) - i16::from(b)).abs() <= 2);
            }
            assert_eq!(actual[3], 255);
        }
        drop(view);
        assert!(load_jpeg_oriented(&file, &dir, 23, 12, None).is_err());
        assert!(load_jpeg_oriented(&file, &dir, 64 * 1024, 11, None).is_err());
        if name == "progressive.jpg" {
            assert!(load_jpeg_oriented(&file, &dir, 16384, 12, None).is_err());
        }
        let token = CancelToken::new();
        token.cancel();
        assert_eq!(
            load_jpeg_oriented(&file, &dir, 64 * 1024, 12, Some(&token))
                .err()
                .unwrap()
                .kind(),
            std::io::ErrorKind::Interrupted
        );
        drop(file);
        fs::remove_file(path).unwrap();
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    }
    let original = include_bytes!("../../../tests/fixtures/tile-baseline.jpg");
    let tiff = [
        b'I', b'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 1, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0,
    ];
    let mut jpeg = original[..2].to_vec();
    jpeg.extend_from_slice(&[0xff, 0xe1, 0, 34]);
    jpeg.extend_from_slice(b"Exif\0\0");
    jpeg.extend_from_slice(&tiff);
    jpeg.extend_from_slice(&original[2..]);
    let path = dir.join("oriented.jpg");
    fs::write(&path, jpeg).unwrap();
    let file = std::fs::File::open(&path).unwrap();
    let mut view =
        pictsumu_renderer_core::image::load_any_image(&file, &dir, 64 * 1024, 12, None).unwrap();
    assert_eq!(view.dimensions(), (2, 3));
    let mut first = [0; 4];
    view.get_range(
        Rect {
            left: 0,
            top: 0,
            right: 1,
            bottom: 1,
        },
        &mut first,
    )
    .unwrap();
    for (a, b) in first[..3].iter().zip(expected[3]) {
        assert!((i16::from(*a) - i16::from(b)).abs() <= 2);
    }
    drop(view);
    drop(file);
    fs::remove_file(path).unwrap();
    let path = dir.join("wrong-extension.png");
    fs::write(&path, original).unwrap();
    let file = std::fs::File::open(&path).unwrap();
    let mut view =
        pictsumu_renderer_core::image::load_any_image(&file, &dir, 64 * 1024, 12, None).unwrap();
    assert_eq!(view.dimensions(), (3, 2));
    let mut first = [0; 4];
    view.get_range(
        Rect {
            left: 0,
            top: 0,
            right: 1,
            bottom: 1,
        },
        &mut first,
    )
    .unwrap();
    for (a, b) in first[..3].iter().zip(expected[0]) {
        assert!((i16::from(*a) - i16::from(b)).abs() <= 2);
    }
    drop(view);
    drop(file);
    fs::remove_file(path).unwrap();
    fs::remove_dir(dir).unwrap();
}

/// Test case: Image loader rejects unsupported and cancelled inputs.
#[test]
fn image_loader_rejects_unsupported_and_cancelled_inputs() {
    use pictsumu_renderer_core::{image::load_any_image, CancelToken};
    let dir = std::env::temp_dir().join(format!("pictsumu-any-test-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input");
    for (bytes, kind) in [
        (
            b"RIFF\x04\x00\x00\x00WEBP".as_slice(),
            std::io::ErrorKind::InvalidData,
        ),
        (b"?".as_slice(), std::io::ErrorKind::Unsupported),
    ] {
        fs::write(&path, bytes).unwrap();
        let file = std::fs::File::open(&path).unwrap();
        assert_eq!(
            load_any_image(&file, &dir, 100, 100, None)
                .err()
                .unwrap()
                .kind(),
            kind
        );
        let token = CancelToken::new();
        token.cancel();
        assert_eq!(
            load_any_image(&file, &dir, 100, 100, Some(&token))
                .err()
                .unwrap()
                .kind(),
            std::io::ErrorKind::Interrupted
        );
    }
    fs::remove_file(path).unwrap();
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Cache keeps recent tiles and evicts the least recently used.
#[test]
fn cache_keeps_recent_tiles_and_evicts_the_least_recently_used() {
    let dir = std::env::temp_dir().join(format!("pictsumu-lru-test-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    // The partial tenth column counts toward the long-edge capacity.
    let width = 64 * 9 + 1;
    let height = 65;
    let mut builder = Builder::new(
        &dir,
        width,
        height,
        width.div_ceil(64) * height.div_ceil(64) * 16384,
    )
    .unwrap();
    for y in 0..height {
        let row: Vec<u8> = (0..width).flat_map(|x| pixel(x, y)).collect();
        builder.push_row(&row).unwrap();
    }
    let mut image = builder.finish().unwrap();
    let read = |image: &mut pictsumu_renderer_core::image::TileCachedImage, tile: u64, y: u64| {
        let mut out = [0; 4];
        image
            .get_range(
                Rect::from_u64(tile * 64, y, tile * 64 + 1, y + 1).unwrap(),
                &mut out,
            )
            .map(|_| out)
    };
    for index in 0..10 {
        assert_eq!(read(&mut image, index, 0).unwrap(), pixel(index * 64, 0));
    }
    assert_eq!(read(&mut image, 0, 0).unwrap(), pixel(0, 0));
    assert_eq!(read(&mut image, 0, 64).unwrap(), pixel(0, 64));
    let work = fs::read_dir(&dir).unwrap().next().unwrap().unwrap().path();
    fs::OpenOptions::new()
        .write(true)
        .open(work.join("0.rgba"))
        .unwrap()
        .set_len(0)
        .unwrap();
    assert_eq!(read(&mut image, 0, 0).unwrap(), pixel(0, 0));
    assert!(read(&mut image, 1, 0).is_err());
    assert_eq!(read(&mut image, 9, 0).unwrap(), pixel(9 * 64, 0));
    assert_eq!(read(&mut image, 0, 64).unwrap(), pixel(0, 64));
    drop(image);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Bounded batches preserve rows across partial tiles and band boundaries.
#[test]
fn bounded_batches_preserve_rows_across_partial_tiles_and_band_boundaries() {
    let dir = std::env::temp_dir().join(format!("pictsumu-batch-test-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    // Each row is 80,004 bytes: the 4 MiB cap forces a flush before row 64.
    let width = 20_001u64;
    let height = 67u64;
    let mut builder = Builder::new(
        &dir,
        width,
        height,
        width.div_ceil(64) * height.div_ceil(64) * 16384,
    )
    .unwrap();
    for y in 0..height {
        let row: Vec<_> = (0..width).flat_map(|x| pixel(x, y)).collect();
        builder.push_row(&row).unwrap();
    }
    let mut image = builder.finish().unwrap();
    for (x, y) in [
        (0, 0),
        (64, 50),
        (63, 51),
        (20_000, 52),
        (19_999, 63),
        (0, 64),
        (20_000, 66),
    ] {
        let mut actual = [0; 4];
        image
            .get_range(
                Rect {
                    left: x,
                    top: y,
                    right: x + 1,
                    bottom: y + 1,
                },
                &mut actual,
            )
            .unwrap();
        assert_eq!(
            actual,
            pixel(x.try_into().unwrap(), y.try_into().unwrap()),
            "pixel ({x},{y})"
        );
    }
    drop(image);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

mod support;

/// Test case: Mock image supports shapes and command order.
#[test]
fn mock_image_supports_shapes_and_command_order() {
    use support::{mock_image, MockCommand};
    let dir = std::env::temp_dir().join(format!("pictsumu-mock-image-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut image = mock_image(
        &dir,
        8,
        8,
        &[
            MockCommand::Rect {
                left: 0,
                top: 0,
                right: 8,
                bottom: 8,
                rgba: [255, 0, 0, 255],
            },
            MockCommand::Triangle {
                vertices: [(0, 0), (8, 0), (0, 8)],
                rgba: [0, 255, 0, 255],
            },
            MockCommand::Quad {
                vertices: [(2, 2), (6, 2), (6, 6), (2, 6)],
                rgba: [0, 0, 255, 255],
            },
        ],
    )
    .unwrap();
    for (x, y, expected) in [
        (0, 0, [0, 255, 0, 255]),
        (7, 7, [255, 0, 0, 255]),
        (3, 3, [0, 0, 255, 255]),
    ] {
        let mut pixel = [0; 4];
        image
            .get_range(
                Rect {
                    left: x,
                    top: y,
                    right: x + 1,
                    bottom: y + 1,
                },
                &mut pixel,
            )
            .unwrap();
        assert_eq!(pixel, expected);
    }
    drop(image);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Normalizes noninterlaced palette and grayscale to RGBA.
#[test]
fn normalizes_noninterlaced_palette_and_grayscale_to_rgba() {
    use pictsumu_renderer_core::image::load_png;
    use std::io::Write;
    let dir = std::env::temp_dir().join(format!("pictsumu-png-formats-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let cases: &[(&[u8], &[u8])] = &[
        (
            include_bytes!("../../../tests/fixtures/tile-palette-alpha.png"),
            &[255, 0, 0, 255, 0, 255, 0, 128, 0, 0, 255, 0],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-gray1.png"),
            &[0, 0, 0, 255, 255, 255, 255, 255, 0, 0, 0, 255],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-gray16.png"),
            &[0, 0, 0, 255, 128, 128, 128, 255, 255, 255, 255, 255],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-gray2.png"),
            &[0, 0, 0, 255, 85, 85, 85, 255, 255, 255, 255, 255],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-gray-alpha.png"),
            &[20, 20, 20, 40, 128, 128, 128, 127, 250, 250, 250, 255],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-rgb16.png"),
            &[
                0x12, 0xab, 0xff, 255, 0, 0x80, 0, 255, 0xee, 0x11, 0x22, 255,
            ],
        ),
        (
            include_bytes!("../../../tests/fixtures/tile-rgba16.png"),
            &[0x12, 0xab, 0xff, 0x77, 0, 0x80, 0, 0, 0xee, 0x11, 0x22, 255],
        ),
    ];
    for (index, (input, expected)) in cases.iter().enumerate() {
        let path = dir.join(format!("input-{index}.png"));
        fs::File::create(&path).unwrap().write_all(input).unwrap();
        let file = fs::File::open(&path).unwrap();
        let (mut image, _) = load_png(&file, &dir, 16384, 12, None).unwrap();
        let mut pixels = [0; 12];
        image
            .get_range(
                Rect {
                    left: 0,
                    top: 0,
                    right: 3,
                    bottom: 1,
                },
                &mut pixels,
            )
            .unwrap();
        assert_eq!(&pixels[..], *expected, "fixture {index}");
        drop(image);
        drop(file);
        fs::remove_file(path).unwrap();
    }
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Orientation accepts and composes with any image like.
#[test]
fn orientation_accepts_and_composes_with_any_image_like() {
    use pictsumu_renderer_core::image::ImageLike;
    struct MemoryImage;
    impl ImageLike for MemoryImage {
        /// 現在の画像座標系での幅と高さを返す。
        fn dimensions(&self) -> (u64, u64) {
            (3, 2)
        }
        /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
        fn get_range(&mut self, range: Rect, output: &mut [u8]) -> std::io::Result<()> {
            if range.left < 0
                || range.top < 0
                || range.right > 3
                || range.bottom > 2
                || range.width() == 0
                || range.height() == 0
                || output.len() as u64 != range.width() * range.height() * 4
            {
                return Err(std::io::Error::new(
                    std::io::ErrorKind::InvalidInput,
                    "bad region",
                ));
            }
            let width = range.width() as i64;
            for (i, pixel) in output.as_chunks_mut::<4>().0.iter_mut().enumerate() {
                let x = range.left + i as i64 % width;
                let y = range.top + i as i64 / width;
                *pixel = [b'a' + (y * 3 + x) as u8, 0, 0, 255];
            }
            Ok(())
        }
    }
    let mut source = MemoryImage;
    let source: &mut dyn ImageLike = &mut source;
    let rotated = OrientedImage::new(source, Orientation::Rotate90).unwrap();
    let mut twice = OrientedImage::new(rotated, Orientation::Rotate90).unwrap();
    assert_eq!(twice.dimensions(), (3, 2));
    let mut pixels = [0; 24];
    twice
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 3,
                bottom: 2,
            },
            &mut pixels,
        )
        .unwrap();
    assert_eq!(
        pixels
            .as_chunks::<4>()
            .0
            .iter()
            .map(|p| p[0])
            .collect::<Vec<_>>(),
        b"fedcba"
    );
    assert!(twice
        .get_range(
            Rect {
                left: 3,
                top: 0,
                right: 4,
                bottom: 1
            },
            &mut [0; 4]
        )
        .is_err());
}
