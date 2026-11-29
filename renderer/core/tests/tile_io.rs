//! タイルバンドのバッチ書込み回数を計測する。

#![cfg(target_os = "linux")]

use pictsumu_renderer_core::image::{Builder, Rect};
use std::{fs, io};

/// 現在プロセスの書込みシステムコール数を取得する。
fn write_calls() -> io::Result<u64> {
    let data = fs::read_to_string("/proc/self/io")?;
    data.lines()
        .find_map(|line| {
            line.strip_prefix("syscw:")
                .and_then(|v| v.trim().parse().ok())
        })
        .ok_or_else(|| io::Error::other("syscw is not available"))
}

/// Test case: One tile band uses one write per tile.
#[test]
fn one_tile_band_uses_one_write_per_tile() {
    let parent = std::env::temp_dir().join(format!("pictsumu-write-io-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let mut builder = Builder::new(&parent, 4096, 64, 4096 * 64 * 4).unwrap();
    let before = write_calls().unwrap();
    let row = vec![173; 4096 * 4];
    for _ in 0..64 {
        builder.push_row(&row).unwrap();
    }
    let mut image = builder.finish().unwrap();
    let writes = write_calls().unwrap() - before;
    assert!(writes <= 70, "expected about 64 writes, got {writes}");
    let mut pixel = [0; 4];
    image
        .get_range(
            Rect {
                left: 4095,
                top: 63,
                right: 4096,
                bottom: 64,
            },
            &mut pixel,
        )
        .unwrap();
    assert_eq!(pixel, [173; 4]);
    drop(image);
    fs::remove_dir(parent).unwrap();
}
