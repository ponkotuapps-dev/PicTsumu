//! Builderが使用する転置コピーの4方向・SIMD端数・ストライドを独立座標式で照合する。
use super::*;

/// 元ブロックの座標をRGBAに符号化する。
fn pixel(x: usize, y: usize) -> [u8; 4] {
    [
        x as u8,
        y as u8,
        (x * 3 + y * 7) as u8,
        (x * 11 + y * 13) as u8,
    ]
}

/// 転置・90度・逆転置・270度の全画素と未使用ストライド領域を確認する。
#[test]
fn transpose_block_matches_coordinate_reference_and_preserves_padding() {
    for orientation in [
        Orientation::Transpose,
        Orientation::Rotate90,
        Orientation::Transverse,
        Orientation::Rotate270,
    ] {
        for width in [1, 2, 3, 4, 5, 6, 7, 8, 9, 15, 16, 31, 63, 64] {
            for height in [1, 2, 3, 4, 5, 6, 7, 8, 9, 15, 16, 31, 63, 64] {
                let source: Vec<_> = (0..width)
                    .flat_map(|y| (0..height).map(move |x| pixel(x, y)))
                    .collect();
                for stride in [width, width + 3, 64] {
                    let sentinel = [0xfd; 4];
                    let mut dest = vec![sentinel; stride * height];
                    orientation.copy_transposed(&source, &mut dest, width, height, stride);
                    for y in 0..height {
                        for x in 0..stride {
                            let expected = if x >= width {
                                sentinel
                            } else {
                                let (sx, sy) = match orientation {
                                    Orientation::Transpose => (y, x),
                                    Orientation::Rotate90 => (y, width - 1 - x),
                                    Orientation::Transverse => (height - 1 - y, width - 1 - x),
                                    Orientation::Rotate270 => (height - 1 - y, x),
                                    _ => unreachable!(),
                                };
                                pixel(sx, sy)
                            };
                            assert_eq!(
                                dest[y * stride + x],
                                expected,
                                "{orientation:?} {width}x{height} stride {stride} ({x},{y})"
                            );
                        }
                    }
                }
            }
        }
    }
}
