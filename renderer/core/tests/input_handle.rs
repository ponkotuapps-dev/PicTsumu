//! パスの変化に影響されず既に開いた入力ハンドルを使用することを確認する。

use pictsumu_renderer_core::image::{load_any_image, Rect};
use std::{
    fs::{self, File},
    sync::atomic::{AtomicU64, Ordering},
};

/// Test case: Decoding uses already open input when path changes.
#[test]
fn decoding_uses_already_open_input_when_path_changes() {
    static NEXT: AtomicU64 = AtomicU64::new(0);
    let dir = std::env::temp_dir().join(format!(
        "pictsumu-input-handle-{}-{}",
        std::process::id(),
        NEXT.fetch_add(1, Ordering::Relaxed)
    ));
    fs::create_dir(&dir).unwrap();
    let input = dir.join("input.png");
    let renamed = dir.join("renamed.png");
    fs::write(
        &input,
        include_bytes!("../../../tests/fixtures/tile-exif.webp"),
    )
    .unwrap();
    let opened = File::open(&input).unwrap();
    fs::rename(&input, &renamed).unwrap();
    fs::write(&input, b"replacement").unwrap();
    let mut image = load_any_image(&opened, &dir, 65536, 268, None).unwrap();
    assert_eq!(image.dimensions(), (65, 67));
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
    assert_eq!(pixel, [0, 192, 64, 255]);
    drop(image);
    assert_eq!(fs::read(&input).unwrap(), b"replacement");
    drop(opened);
    fs::remove_dir_all(dir).unwrap();
}
