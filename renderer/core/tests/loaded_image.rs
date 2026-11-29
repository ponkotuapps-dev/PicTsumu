//! 公開ローダーが正立済みタイルと色警告を返すことを実ファイルで確認する。
use pictsumu_renderer_core::image::{
    load_any_image, load_png, Builder, ImageLike, Orientation, Rect,
};
use std::{
    fs,
    path::{Path, PathBuf},
};

/// リポジトリ内の独立した元画像を解決する。
fn fixtures() -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../../tests/fixtures")
}

/// 公開ローダーの6形式・8方向・2バイト順で、実ファイルのタイルも正立済みと確認する。
#[test]
fn loads_preoriented_tile_pixels_for_all_formats() {
    let parent = std::env::temp_dir().join(format!("pictsumu-loaded-tiles-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let source = fixtures().join("orientation_cases");
    let grids = [
        ["abc", "def", ""],
        ["cba", "fed", ""],
        ["fed", "cba", ""],
        ["def", "abc", ""],
        ["ad", "be", "cf"],
        ["da", "eb", "fc"],
        ["fc", "eb", "da"],
        ["cf", "be", "ad"],
    ];
    let rgb: [[u8; 3]; 6] = [
        [220, 20, 20],
        [20, 220, 20],
        [20, 20, 220],
        [220, 220, 20],
        [220, 20, 220],
        [20, 220, 220],
    ];
    let jpeg: [[u8; 3]; 6] = [
        [220, 20, 20],
        [19, 220, 20],
        [21, 20, 220],
        [219, 220, 20],
        [221, 20, 220],
        [20, 220, 220],
    ];
    let lossy: [[u8; 3]; 6] = [
        [125, 71, 25],
        [152, 132, 127],
        [0, 51, 125],
        [240, 186, 140],
        [118, 98, 94],
        [116, 168, 241],
    ];
    for (kind, ext) in [
        ("png", "png"),
        ("png-adam7", "png"),
        ("jpg", "jpg"),
        ("jpg-progressive", "jpg"),
        ("webp", "webp"),
        ("webp-lossy", "webp"),
    ] {
        let (expected, tolerance) = match kind {
            "jpg" | "jpg-progressive" => (jpeg, 3),
            "webp-lossy" => (lossy, 3),
            _ => (rgb, 0),
        };
        for suffix in ["", "-le"] {
            for value in 1..=8u8 {
                let orientation = Orientation::try_from(value).unwrap();
                let path = source.join(format!("{kind}-{value}{suffix}.{ext}"));
                let input = fs::File::open(path).unwrap();
                let mut image = if ext == "png" {
                    load_png(&input, &parent, 1024 * 1024, 12, None).unwrap()
                } else {
                    load_any_image(&input, &parent, 1024 * 1024, 12, None).unwrap()
                };
                let (width, height) = if value <= 4 { (3, 2) } else { (2, 3) };
                assert_eq!(orientation.apply_size(3, 2), (width, height));
                assert_eq!(image.original_orientation(), orientation);
                assert_eq!(image.dimensions(), (width, height));
                let mut pixels = [0; 24];
                image
                    .get_range(Rect::from_u64(0, 0, width, height).unwrap(), &mut pixels)
                    .unwrap();
                let dirs: Vec<_> = fs::read_dir(&parent)
                    .unwrap()
                    .map(|e| e.unwrap().path())
                    .collect();
                assert_eq!(dirs.len(), 1, "only one pixel store");
                assert_eq!(
                    fs::read_dir(&dirs[0]).unwrap().count(),
                    2,
                    "marker and one pixel file"
                );
                let raw = fs::read(dirs[0].join("0.rgba")).unwrap();
                assert_eq!(raw.len(), 16384);
                for (y, row) in grids[(value - 1) as usize]
                    .iter()
                    .enumerate()
                    .take(height as usize)
                {
                    for (x, letter) in row.bytes().enumerate() {
                        let want = expected[(letter - b'a') as usize];
                        let pos = (y * width as usize + x) * 4;
                        for channel in 0..3 {
                            assert!(
                                (i16::from(pixels[pos + channel]) - i16::from(want[channel])).abs()
                                    <= tolerance,
                                "{kind} {value} ({x},{y})"
                            );
                        }
                        assert_eq!(pixels[pos + 3], 255);
                        let tile_pos = (y * 64 + x) * 4;
                        assert_eq!(raw[tile_pos..tile_pos + 4], pixels[pos..pos + 4]);
                    }
                }
                drop(image);
                assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
            }
        }
    }
    fs::remove_dir(parent).unwrap();
}

/// ローダーで得た警告が借用したImageLikeからも同じ内容で得られる。
#[test]
fn color_warnings_follow_loaded_images_and_borrows() {
    let parent =
        std::env::temp_dir().join(format!("pictsumu-loaded-warnings-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    for extension in ["png", "jpg", "webp"] {
        let input = fs::File::open(fixtures().join(format!("color-exif-be.{extension}"))).unwrap();
        let mut loaded = load_any_image(&input, &parent, 1024 * 1024, 4096, None).unwrap();
        let warnings = loaded.color_warnings().to_vec();
        assert!(
            warnings
                .iter()
                .any(|w| w.contains("EXIF color space is not sRGB")),
            "{extension}: {warnings:?}"
        );
        let borrowed: &mut dyn ImageLike = &mut loaded;
        assert_eq!(borrowed.color_warnings(), warnings);
        assert_eq!(ImageLike::color_warnings(&borrowed), warnings);
        drop(loaded);
        assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
    }
    let mut builder = Builder::new(&parent, 1, 1, 16384).unwrap();
    builder.push_row(&[1, 2, 3, 4]).unwrap();
    let raw = builder.finish().unwrap();
    assert!(raw.color_warnings().is_empty());
    drop(raw);
    fs::remove_dir(parent).unwrap();
}
