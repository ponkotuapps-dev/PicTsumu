//! 横長画像のバッチ書込みとランダム領域読出しのストレス試験。

use pictsumu_renderer_core::image::{Builder, Rect};
use std::fs;

// The decoded file is 4 GB; the input row and checks stay bounded.
/// Test case: Wide image batched write and random reads.
#[test]
#[ignore = "writes a 4 GB tile file and measures a wide image"]
fn wide_image_batched_write_and_random_reads() {
    let parent = std::env::temp_dir().join(format!("pictsumu-wide-batched-{}", std::process::id()));
    fs::create_dir(&parent).unwrap();
    let (width, height) = (100_000u64, 10_000u64);
    let bytes = width.div_ceil(64) * height.div_ceil(64) * 16384;
    let mut builder = Builder::new(&parent, width, height, bytes).unwrap();
    let mut row = vec![0u8; width as usize * 4];
    eprintln!("PROGRESS 0 {height}");
    for y in 0..height {
        for (x, pixel) in row.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            pixel.copy_from_slice(&[
                (x % 251) as u8,
                (y % 251) as u8,
                ((x as u64 + y) % 251) as u8,
                255,
            ]);
        }
        builder.push_row(&row).unwrap();
        if (y + 1) % 256 == 0 || y + 1 == height {
            eprintln!("PROGRESS {} {height}", y + 1);
        }
    }
    let mut image = builder.finish().unwrap();
    for (x, y) in [(0, 0), (63, 63), (64, 64), (99_999, 9_999), (50_000, 5000)] {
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
        assert_eq!(
            pixel,
            [(x % 251) as u8, (y % 251) as u8, ((x + y) % 251) as u8, 255]
        );
    }
    drop(image);
    assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
    fs::remove_dir(parent).unwrap();
}
