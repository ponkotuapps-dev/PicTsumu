//! Small deterministic images for tile-backed renderer tests.
use pictsumu_renderer_core::image::{Builder, TileCachedImage};
use std::{io, path::Path};

pub enum MockCommand {
    Rect {
        left: i32,
        top: i32,
        right: i32,
        bottom: i32,
        rgba: [u8; 4],
    },
    Triangle {
        vertices: [(i32, i32); 3],
        rgba: [u8; 4],
    },
    Quad {
        vertices: [(i32, i32); 4],
        rgba: [u8; 4],
    },
}

// Simple polygons use pixel-center coverage, including points on an edge.
/// 指定画素位置がテスト用多角形の内部にあるか判定する。
fn in_polygon(vertices: &[(i32, i32)], x: i32, y: i32) -> bool {
    let (px, py) = (i64::from(x) * 2 + 1, i64::from(y) * 2 + 1);
    let mut inside = false;
    for i in 0..vertices.len() {
        let (ax, ay) = vertices[i];
        let (bx, by) = vertices[(i + 1) % vertices.len()];
        let (ax, ay, bx, by) = (
            i64::from(ax) * 2,
            i64::from(ay) * 2,
            i64::from(bx) * 2,
            i64::from(by) * 2,
        );
        let cross =
            i128::from(bx - ax) * i128::from(py - ay) - i128::from(by - ay) * i128::from(px - ax);
        if cross == 0
            && px >= ax.min(bx)
            && px <= ax.max(bx)
            && py >= ay.min(by)
            && py <= ay.max(by)
        {
            return true;
        }
        if (ay > py) != (by > py) && ((by > ay && cross > 0) || (by < ay && cross < 0)) {
            inside = !inside;
        }
    }
    inside
}

/// 描画命令を用いて独立した試験画像を生成する。
pub fn mock_image(
    parent: &Path,
    width: u32,
    height: u32,
    commands: &[MockCommand],
) -> io::Result<TileCachedImage> {
    if width == 0 || height == 0 || u64::from(width) * u64::from(height) > 1_048_576 {
        return Err(io::Error::new(
            io::ErrorKind::InvalidInput,
            "mock image dimensions exceed test limit",
        ));
    }
    let mut builder = Builder::new(
        parent,
        u64::from(width),
        u64::from(height),
        u64::from(width).div_ceil(64) * u64::from(height).div_ceil(64) * 16384,
    )?;
    let mut row = vec![0; width as usize * 4];
    for y in 0..height as i32 {
        row.fill(0);
        for x in 0..width as i32 {
            for command in commands {
                let color = match command {
                    MockCommand::Rect {
                        left,
                        top,
                        right,
                        bottom,
                        rgba,
                    } if x >= *left && x < *right && y >= *top && y < *bottom => Some(rgba),
                    MockCommand::Triangle { vertices, rgba } if in_polygon(vertices, x, y) => {
                        Some(rgba)
                    }
                    MockCommand::Quad { vertices, rgba } if in_polygon(vertices, x, y) => {
                        Some(rgba)
                    }
                    _ => None,
                };
                if let Some(color) = color {
                    row[x as usize * 4..x as usize * 4 + 4].copy_from_slice(color);
                }
            }
        }
        builder.push_row(&row)?;
    }
    builder.finish()
}
