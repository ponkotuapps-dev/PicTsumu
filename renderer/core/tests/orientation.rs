//! EXIF 8方向の矩形変換と境界条件を独立した格子で確認する。

use pictsumu_renderer_core::image::{GeometryError, Orientation as E, Rect, Size, Transform};

/// 指定EXIF方向に対する独立した期待画素の格子を返す。
fn fixture(exif: u8) -> Vec<Vec<u8>> {
    // Independent visual reference for the non-square source: abc / def.
    let rows: &[&str] = match exif {
        1 => &["abc", "def"],
        2 => &["cba", "fed"],
        3 => &["fed", "cba"],
        4 => &["def", "abc"],
        5 => &["ad", "be", "cf"],
        6 => &["da", "eb", "fc"],
        7 => &["fc", "eb", "da"],
        8 => &["cf", "be", "ad"],
        _ => unreachable!(),
    };
    rows.iter().map(|row| row.as_bytes().to_vec()).collect()
}
/// 符号なし座標からテスト用の半開矩形を構築する。
fn rect(x0: u64, y0: u64, x1: u64, y1: u64) -> Rect {
    Rect::from_u64(x0, y0, x1, y1).unwrap()
}

/// Test case: Every EXIF orientation and rectangle matches independent grid.
#[test]
fn every_exif_orientation_and_rectangle_matches_independent_grid() {
    for orientation in 1..=8 {
        let transform =
            Transform::new(Size::new(3, 2).unwrap(), E::try_from(orientation).unwrap()).unwrap();
        let expected = fixture(orientation);
        assert_eq!(
            transform.edited_size(),
            Size::new(expected[0].len() as u64, expected.len() as u64).unwrap()
        );
        for y0 in 0..2 {
            for y1 in y0 + 1..=2 {
                for x0 in 0..3 {
                    for x1 in x0 + 1..=3 {
                        let source = rect(x0, y0, x1, y1);
                        let mut coords = Vec::new();
                        for (y, row) in expected.iter().enumerate() {
                            for (x, &pixel) in row.iter().enumerate() {
                                let index = u64::from(pixel - b'a');
                                if x0 <= index % 3
                                    && index % 3 < x1
                                    && y0 <= index / 3
                                    && index / 3 < y1
                                {
                                    coords.push((x as u64, y as u64));
                                }
                            }
                        }
                        let expected_rect = rect(
                            coords.iter().map(|p| p.0).min().unwrap(),
                            coords.iter().map(|p| p.1).min().unwrap(),
                            coords.iter().map(|p| p.0).max().unwrap() + 1,
                            coords.iter().map(|p| p.1).max().unwrap() + 1,
                        );
                        let actual = transform.source_to_edit(source).unwrap();
                        assert_eq!(
                            actual, expected_rect,
                            "exif={orientation}, source={source:?}"
                        );
                        assert_eq!(transform.edit_to_source(actual), Ok(source));
                    }
                }
            }
        }
    }
}

/// Test case: Rejects invalid values and handles extreme boundaries.
#[test]
fn rejects_invalid_values_and_handles_extreme_boundaries() {
    assert_eq!(Size::new(0, 1), Err(GeometryError::EmptySize));
    assert_eq!(E::try_from(0), Err(GeometryError::InvalidOrientation));
    assert_eq!(E::try_from(9), Err(GeometryError::InvalidOrientation));
    assert_eq!(Rect::new(1, 0, 1, 2), Err(GeometryError::EmptyRectangle));
    let transform = Transform::new(Size::new(i64::MAX as u64, 5).unwrap(), E::Rotate90).unwrap();
    let invalid = Rect {
        left: 4,
        top: 0,
        right: 3,
        bottom: 1,
    };
    assert_eq!(
        transform.source_to_edit(invalid),
        Err(GeometryError::EmptyRectangle)
    );
    assert_eq!(
        transform.edit_to_source(invalid),
        Err(GeometryError::EmptyRectangle)
    );
    assert_eq!(
        transform.source_to_edit(Rect::new(-1, 0, 1, 1).unwrap()),
        Err(GeometryError::OutOfBounds)
    );
    let corner = rect(i64::MAX as u64 - 1, 4, i64::MAX as u64, 5);
    assert_eq!(
        transform.edit_to_source(transform.source_to_edit(corner).unwrap()),
        Ok(corner)
    );
    assert_eq!(
        transform.source_to_edit(rect(0, 0, 1, 6)),
        Err(GeometryError::OutOfBounds)
    );
}
