//! WebP の可逆・非可逆・透過・EXIF と不正入力の結合試験。

use pictsumu_renderer_core::image::{load_any_image, Orientation, Rect};
use std::{fs, io};

const LOSSLESS: &[u8] = include_bytes!("../../../tests/fixtures/tile-lossless.webp");
const EXIF: &[u8] = include_bytes!("../../../tests/fixtures/tile-exif.webp");
const LOSSY: &[u8] = include_bytes!("../../../tests/fixtures/tile-lossy-alpha.webp");

/// 指定座標の独立した期待RGBA画素を返す。
fn expected(x: usize, y: usize) -> [u8; 4] {
    [
        (x * 3) as u8,
        (y * 3) as u8,
        (x + y) as u8,
        if (x + y).is_multiple_of(3) { 100 } else { 255 },
    ]
}

// Replace the fixture's EXIF payload while keeping the WebP raster unchanged.
/// 指定方向とバイト順のEXIFを含むテスト用WebPを構築する。
fn with_orientation(orientation: u16, little_endian: bool, exif_prefix: bool) -> Vec<u8> {
    let mut webp = EXIF.to_vec();
    let offset = webp.windows(4).rposition(|bytes| bytes == b"EXIF").unwrap();
    let old_len = u32::from_le_bytes(webp[offset + 4..offset + 8].try_into().unwrap()) as usize;
    assert_eq!(offset + 8 + old_len + old_len % 2, webp.len());
    webp.truncate(offset);
    let u16_bytes = |v: u16| {
        if little_endian {
            v.to_le_bytes()
        } else {
            v.to_be_bytes()
        }
    };
    let u32_bytes = |v: u32| {
        if little_endian {
            v.to_le_bytes()
        } else {
            v.to_be_bytes()
        }
    };
    let mut exif = Vec::new();
    if exif_prefix {
        exif.extend_from_slice(b"Exif\0\0");
    }
    exif.extend_from_slice(if little_endian { b"II" } else { b"MM" });
    exif.extend_from_slice(&u16_bytes(42));
    exif.extend_from_slice(&u32_bytes(8));
    exif.extend_from_slice(&u16_bytes(1));
    exif.extend_from_slice(&u16_bytes(0x0112));
    exif.extend_from_slice(&u16_bytes(3));
    exif.extend_from_slice(&u32_bytes(1));
    exif.extend_from_slice(&u16_bytes(orientation));
    exif.extend_from_slice(&[0, 0]);
    exif.extend_from_slice(&u32_bytes(0));
    webp.extend_from_slice(b"EXIF");
    webp.extend_from_slice(&(exif.len() as u32).to_le_bytes());
    webp.extend_from_slice(&exif);
    if exif.len() % 2 != 0 {
        webp.push(0);
    }
    let riff_size = (webp.len() - 8) as u32;
    webp[4..8].copy_from_slice(&riff_size.to_le_bytes());
    webp
}

/// Test case: WebP EXIF all orientations and byte orders match every pixel.
#[test]
fn webp_exif_all_orientations_and_byte_orders_match_every_pixel() {
    let dir = std::env::temp_dir().join(format!("pictsumu-webp-orient-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.webp");
    for orientation in 1..=8 {
        for little_endian in [false, true] {
            for exif_prefix in [false, true] {
                fs::write(
                    &path,
                    with_orientation(orientation, little_endian, exif_prefix),
                )
                .unwrap();
                let file = fs::File::open(&path).unwrap();
                let mut image = load_any_image(&file, &dir, 65536, 67 * 4, None).unwrap();
                assert_eq!(
                    image.original_orientation(),
                    Orientation::try_from(orientation as u8).unwrap()
                );
                let (width, height) = if orientation <= 4 { (67, 65) } else { (65, 67) };
                assert_eq!(
                    image.dimensions(),
                    (width, height),
                    "orientation {orientation}"
                );
                let mut pixels = vec![0; (width * height * 4) as usize];
                image
                    .get_range(
                        Rect {
                            left: 0,
                            top: 0,
                            right: width.try_into().unwrap(),
                            bottom: height.try_into().unwrap(),
                        },
                        &mut pixels,
                    )
                    .unwrap();
                for y in 0..height as usize {
                    for x in 0..width as usize {
                        let (sx, sy) = match orientation {
                            1 => (x, y),
                            2 => (66 - x, y),
                            3 => (66 - x, 64 - y),
                            4 => (x, 64 - y),
                            5 => (y, x),
                            6 => (y, 64 - x),
                            7 => (66 - y, 64 - x),
                            8 => (66 - y, x),
                            _ => unreachable!(),
                        };
                        let index = (y * width as usize + x) * 4;
                        assert_eq!(
                            &pixels[index..index + 4],
                            &expected(sx, sy),
                            "orientation {orientation}, ({x}, {y})"
                        );
                    }
                }
                drop(image);
                assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
            }
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: WebP rejects invalid EXIF orientation.
#[test]
fn webp_rejects_invalid_exif_orientation() {
    let dir =
        std::env::temp_dir().join(format!("pictsumu-webp-exif-errors-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.webp");
    for value in [0, 9] {
        fs::write(&path, with_orientation(value, true, false)).unwrap();
        let file = fs::File::open(&path).unwrap();
        assert_eq!(
            load_any_image(&file, &dir, 100_000, 1000, None)
                .err()
                .unwrap()
                .kind(),
            io::ErrorKind::InvalidData
        );
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: WebP EXIF reaches thumbnail and positioned render.
#[test]
fn webp_exif_reaches_thumbnail_and_positioned_render() {
    use pictsumu_renderer_core::{
        render::{draw, thumbnail},
        CancelToken,
    };
    let dir = std::env::temp_dir().join(format!("pictsumu-webp-output-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.webp");
    fs::write(&input, with_orientation(6, true, false)).unwrap();
    let thumbnail_path = dir.join("thumbnail.thum");
    let result = thumbnail::generate(
        &thumbnail::ThumbnailRequest {
            in_file: input.to_str().unwrap().into(),
            out_file: thumbnail_path.to_str().unwrap().into(),
            max_width: 65,
            max_height: 67,
            max_pixels: None,
        },
        &CancelToken::new(),
        |_| {},
    )
    .unwrap();
    assert_eq!((result.source_width, result.source_height), (65, 67));
    assert_eq!((result.thumbnail_width, result.thumbnail_height), (65, 67));
    let bytes = fs::read(&thumbnail_path).unwrap();
    assert_eq!(&bytes[0..4], b"RIFF");
    assert_eq!(&bytes[8..12], b"WEBP");
    let output_path = dir.join("output.png");
    draw::render_png(
        &[draw::Command::Image {
            clip_bounds: None,
            bounds: draw::Bounds {
                left: 0.0,
                top: 0.0,
                right: 65.0,
                bottom: 67.0,
            },
            path: input,
        }],
        &output_path,
        &dir,
        65536,
        67 * 4,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    for path in [thumbnail_path, output_path] {
        let file = fs::File::open(path).unwrap();
        let mut image = load_any_image(&file, &dir, 65536, 67 * 4, None).unwrap();
        assert_eq!(image.dimensions(), (65, 67));
        for (x, y) in [(0, 0), (63, 62), (64, 64)] {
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
            assert_eq!(pixel, expected(y as usize, 64 - x as usize));
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: WebP loads lossless lossy alpha and EXIF.
#[test]
fn webp_loads_lossless_lossy_alpha_and_exif() {
    let dir = std::env::temp_dir().join(format!("pictsumu-webp-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.webp");
    for (data, rotated, lossy) in [
        (LOSSLESS, false, false),
        (EXIF, true, false),
        (LOSSY, false, true),
    ] {
        fs::write(&path, data).unwrap();
        let file = fs::File::open(&path).unwrap();
        let mut image = load_any_image(&file, &dir, 65536, 67 * 4, None).unwrap();
        assert_eq!(
            image.dimensions(),
            if rotated { (65, 67) } else { (67, 67) }
        );
        for (x, y) in [(0, 0), (63, 62), (64, 64), (64, 66)] {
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
            let (sx, sy) = if rotated {
                (y as usize, 64 - x as usize)
            } else {
                (x as usize, y as usize)
            };
            let want = expected(sx, sy);
            assert_eq!(pixel[3], want[3]);
            if !lossy {
                assert_eq!(pixel, want);
            }
        }
        drop(image);
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: WebP rejects truncation and limits without leaving work files.
#[test]
fn webp_rejects_truncation_and_limits_without_leaving_work_files() {
    let dir = std::env::temp_dir().join(format!("pictsumu-webp-errors-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let path = dir.join("input.webp");
    for data in [&LOSSLESS[..20], &LOSSLESS[..LOSSLESS.len() - 3]] {
        fs::write(&path, data).unwrap();
        let file = fs::File::open(&path).unwrap();
        assert!(load_any_image(&file, &dir, 100_000, 1000, None).is_err());
        assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    }
    fs::write(&path, LOSSLESS).unwrap();
    let file = fs::File::open(&path).unwrap();
    assert!(load_any_image(&file, &dir, 1, 1000, None).is_err());
    assert!(load_any_image(&file, &dir, 100_000, 1, None).is_err());
    let token = pictsumu_renderer_core::CancelToken::new();
    token.cancel();
    assert_eq!(
        load_any_image(&file, &dir, 100_000, 1000, Some(&token))
            .err()
            .unwrap()
            .kind(),
        io::ErrorKind::Interrupted
    );
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 1);
    drop(file);
    fs::remove_dir_all(dir).unwrap();
}
