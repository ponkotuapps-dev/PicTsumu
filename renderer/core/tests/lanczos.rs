//! Lanczos リサイズの独立参照との比較、透過と中止を確認する。

use pictsumu_renderer_core::image::{resized, Builder, Rect};
use std::fs;

/// Test case: Downscale matches independent lanczos reference.
#[test]
fn downscale_matches_independent_lanczos_reference() {
    // Pillow 10.2.0, RGBA LANCZOS: 5x3 -> 3x2, tolerance permits rounding differences.
    let reference = [
        14, 25, 22, 255, 90, 25, 74, 255, 166, 25, 126, 255, 14, 155, 84, 255, 90, 155, 136, 255,
        166, 155, 188, 255,
    ];
    let dir =
        std::env::temp_dir().join(format!("pictsumu-lanczos-reference-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut builder = Builder::new(&dir, 5, 3, 16384).unwrap();
    for y in 0..3 {
        let row: Vec<u8> = (0..5)
            .flat_map(|x| [x * 45, y * 90, x * 31 + y * 43, 255])
            .collect();
        builder.push_row(&row).unwrap();
    }
    let mut source = builder.finish().unwrap();
    let mut result = resized(&mut source, 3, 2, &dir, 16384, 12, None).unwrap();
    let mut actual = [0; 24];
    result
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 3,
                bottom: 2,
            },
            &mut actual,
        )
        .unwrap();
    for (a, expected) in actual.iter().zip(reference) {
        assert!((i16::from(*a) - expected).abs() <= 2, "{actual:?}");
    }
    drop(result);
    drop(source);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Filtering uses premultiplied alpha and identity preserves pixels.
#[test]
fn filtering_uses_premultiplied_alpha_and_identity_preserves_pixels() {
    let dir = std::env::temp_dir().join(format!("pictsumu-lanczos-alpha-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let mut builder = Builder::new(&dir, 3, 1, 16384).unwrap();
    let original = [255, 0, 0, 255, 0, 0, 255, 0, 0, 0, 255, 0];
    builder.push_row(&original).unwrap();
    let mut source = builder.finish().unwrap();
    let mut same = resized(&mut source, 3, 1, &dir, 16384, 12, None).unwrap();
    let mut actual = [0; 12];
    same.get_range(
        Rect {
            left: 0,
            top: 0,
            right: 3,
            bottom: 1,
        },
        &mut actual,
    )
    .unwrap();
    assert_eq!(actual, original);
    drop(same);
    let mut enlarged = resized(&mut source, 6, 1, &dir, 16384, 24, None).unwrap();
    let mut actual = [0; 24];
    enlarged
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 6,
                bottom: 1,
            },
            &mut actual,
        )
        .unwrap();
    for pixel in actual.as_chunks::<4>().0.iter() {
        assert_eq!(pixel[2], 0, "transparent blue leaked: {actual:?}");
    }
    assert!(actual[3] > actual[7] && actual[7] > actual[11]);
    drop(enlarged);
    drop(source);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Flat color stays constant across tile boundaries.
#[test]
fn flat_color_stays_constant_across_tile_boundaries() {
    let dir = std::env::temp_dir().join(format!("pictsumu-lanczos-tiles-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let (width, height) = (70, 3);
    let mut builder = Builder::new(&dir, width, height, 65536).unwrap();
    let row = [73, 109, 201, 123].repeat(width as usize);
    for _ in 0..height {
        builder.push_row(&row).unwrap();
    }
    let mut source = builder.finish().unwrap();
    let mut output = resized(&mut source, 91, 5, &dir, 32768, 91 * 4, None).unwrap();
    let mut pixels = vec![0; 91 * 5 * 4];
    output
        .get_range(
            Rect {
                left: 0,
                top: 0,
                right: 91,
                bottom: 5,
            },
            &mut pixels,
        )
        .unwrap();
    for pixel in pixels.as_chunks::<4>().0.iter() {
        assert_eq!(*pixel, [73, 109, 201, 123]);
    }
    drop(output);
    drop(source);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Cancellation during filtering removes incomplete output.
#[test]
fn cancellation_during_filtering_removes_incomplete_output() {
    use pictsumu_renderer_core::{image::ImageLike, CancelToken};
    struct Source<'a> {
        token: &'a CancelToken,
        calls: usize,
    }
    impl ImageLike for Source<'_> {
        /// 現在の画像座標系での幅と高さを返す。
        fn dimensions(&self) -> (u64, u64) {
            (2048, 1)
        }
        /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
        fn get_range(&mut self, _: Rect, output: &mut [u8]) -> std::io::Result<()> {
            self.calls += 1;
            if self.calls == 1 {
                self.token.cancel();
            }
            for pixel in output.as_chunks_mut::<4>().0 {
                *pixel = [42, 70, 90, 255];
            }
            Ok(())
        }
    }
    let dir = std::env::temp_dir().join(format!("pictsumu-lanczos-cancel-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let token = CancelToken::new();
    let mut source = Source {
        token: &token,
        calls: 0,
    };
    let result = resized(&mut source, 1, 1, &dir, 16384, 4, Some(&token));
    assert_eq!(
        result.err().unwrap().kind(),
        std::io::ErrorKind::Interrupted
    );
    assert_eq!(source.calls, 1);
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Render and thumbnail use lanczos reference.
#[test]
fn render_and_thumbnail_use_lanczos_reference() {
    use pictsumu_renderer_core::{
        codecs::PngEncoder,
        image::load_any_image,
        render::{
            draw::{self, Bounds, Command},
            thumbnail::{self, ThumbnailRequest},
        },
        CancelToken,
    };
    let reference = [
        14, 25, 22, 255, 90, 25, 74, 255, 166, 25, 126, 255, 14, 155, 84, 255, 90, 155, 136, 255,
        166, 155, 188, 255,
    ];
    let dir = std::env::temp_dir().join(format!("pictsumu-lanczos-entry-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.png");
    let file = fs::File::create(&input).unwrap();
    let mut encoder = PngEncoder::new_srgb(&file, 5, 3).unwrap();
    for y in 0..3 {
        encoder
            .write_row(
                &(0..5)
                    .flat_map(|x| [x * 45, y * 90, x * 31 + y * 43, 255])
                    .collect::<Vec<_>>(),
            )
            .unwrap();
    }
    encoder.finish().unwrap();
    drop(file);
    let output = dir.join("render.png");
    draw::render_png(
        &[Command::Image {
            clip_bounds: None,
            bounds: Bounds {
                left: 0.0,
                top: 0.0,
                right: 3.0,
                bottom: 2.0,
            },
            path: input.clone(),
        }],
        &output,
        &dir,
        65536,
        128,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    let cancelled_output = dir.join("cancelled.png");
    let token = CancelToken::new();
    let command = Command::Image {
        clip_bounds: None,
        bounds: Bounds {
            left: 0.0,
            top: 0.0,
            right: 3.0,
            bottom: 2.0,
        },
        path: input.clone(),
    };
    let error = draw::render_png(
        &[command],
        &cancelled_output,
        &dir,
        65536,
        128,
        &token,
        |_, _| {
            token.cancel();
        },
    )
    .unwrap_err();
    assert_eq!(error.kind(), std::io::ErrorKind::Interrupted);
    assert!(!cancelled_output.exists());
    let thumb = dir.join("thumbnail.thum");
    let result = thumbnail::generate(
        &ThumbnailRequest {
            in_file: input.to_string_lossy().into_owned(),
            out_file: thumb.to_string_lossy().into_owned(),
            max_width: 3,
            max_height: 2,
            max_pixels: None,
        },
        &CancelToken::new(),
        |_| {},
    )
    .unwrap();
    assert_eq!(
        (
            result.source_width,
            result.source_height,
            result.thumbnail_width,
            result.thumbnail_height
        ),
        (5, 3, 3, 2)
    );
    for path in [&output, &thumb] {
        let mut image =
            load_any_image(&fs::File::open(path).unwrap(), &dir, 65536, 128, None).unwrap();
        let mut actual = [0; 24];
        image
            .get_range(Rect::new(0, 0, 3, 2).unwrap(), &mut actual)
            .unwrap();
        for (a, b) in actual.iter().zip(reference) {
            assert!((i16::from(*a) - b).abs() <= 2, "{path:?}: {actual:?}");
        }
    }
    fs::remove_dir_all(dir).unwrap();
}

/// Test case: Render and thumbnail filter transparent RGB without color leaks.
#[test]
fn render_and_thumbnail_filter_transparent_rgb_without_color_leaks() {
    use pictsumu_renderer_core::{
        codecs::PngEncoder,
        image::load_any_image,
        render::{
            draw::{self, Bounds, Command},
            thumbnail::{self, ThumbnailRequest},
        },
        CancelToken,
    };
    let dir = std::env::temp_dir().join(format!(
        "pictsumu-lanczos-entry-alpha-{}",
        std::process::id()
    ));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.png");
    let file = fs::File::create(&input).unwrap();
    let mut encoder = PngEncoder::new_srgb(&file, 6, 1).unwrap();
    encoder
        .write_row(&[
            255, 0, 0, 255, 255, 0, 0, 255, 255, 0, 0, 255, 0, 0, 255, 0, 0, 0, 255, 0, 0, 0, 255,
            0,
        ])
        .unwrap();
    encoder.finish().unwrap();
    drop(file);
    let output = dir.join("render.png");
    draw::render_png(
        &[Command::Image {
            clip_bounds: None,
            bounds: Bounds {
                left: 0.0,
                top: 0.0,
                right: 3.0,
                bottom: 1.0,
            },
            path: input.clone(),
        }],
        &output,
        &dir,
        65536,
        128,
        &CancelToken::new(),
        |_, _| {},
    )
    .unwrap();
    let thumb = dir.join("thumbnail.thum");
    thumbnail::generate(
        &ThumbnailRequest {
            in_file: input.to_string_lossy().into_owned(),
            out_file: thumb.to_string_lossy().into_owned(),
            max_width: 3,
            max_height: 1,
            max_pixels: None,
        },
        &CancelToken::new(),
        |_| {},
    )
    .unwrap();
    for path in [&output, &thumb] {
        let mut image =
            load_any_image(&fs::File::open(path).unwrap(), &dir, 65536, 128, None).unwrap();
        let mut actual = [0; 12];
        image
            .get_range(Rect::new(0, 0, 3, 1).unwrap(), &mut actual)
            .unwrap();
        for pixel in actual.as_chunks::<4>().0.iter().filter(|p| p[3] != 0) {
            assert_eq!((pixel[0], pixel[2]), (255, 0), "{path:?}: {actual:?}");
        }
        assert!(
            actual[3] > actual[7] && actual[7] > actual[11],
            "{actual:?}"
        );
    }
    fs::remove_dir_all(dir).unwrap();
}
