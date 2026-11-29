//! 直交変換の矩形単位読出しと、ブロック境界を跨ぐ座標・資源上限の回帰試験。

use super::*;

const WIDTH: i64 = 137;
const HEIGHT: i64 = 149;

/// 画像を保存せず座標から独立したRGBAを生成する入力。
#[derive(Default)]
struct Coordinates {
    calls: usize,
    max_pixels: u64,
}

/// 非対称の座標を、アルファも含めて比較用の4成分に符号化する。
fn rgba(x: i64, y: i64) -> [u8; 4] {
    [
        x as u8,
        y as u8,
        (x * 3 + y * 7) as u8,
        (x * 11 + y * 13) as u8,
    ]
}

impl ImageLike for Coordinates {
    /// 固定の非正方形寸法を返す。
    fn dimensions(&self) -> (u64, u64) {
        (WIDTH as u64, HEIGHT as u64)
    }

    /// 契約に従い矩形を生成し、入力範囲の呼出し数・最大面積を記録する。
    fn get_range(&mut self, rect: Rect, output: &mut [u8]) -> io::Result<()> {
        assert!(rect.left >= 0 && rect.top >= 0 && rect.right <= WIDTH && rect.bottom <= HEIGHT);
        assert!(rect.width() > 0 && rect.height() > 0);
        assert_eq!(output.len() as u64, rect.width() * rect.height() * 4);
        self.calls += 1;
        self.max_pixels = self.max_pixels.max(rect.width() * rect.height());
        for (i, pixel) in output.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            *pixel = rgba(
                rect.left + i as i64 % rect.width() as i64,
                rect.top + i as i64 / rect.width() as i64,
            );
        }
        Ok(())
    }
}

/// 全8方向の独立した画素座標式。アフィン実装やブロック実装を参照しない。
fn expected(orientation: Orientation, x: i64, y: i64) -> [u8; 4] {
    use Orientation::*;
    let (sx, sy) = match orientation {
        Normal => (x, y),
        MirrorX => (WIDTH - 1 - x, y),
        Rotate180 => (WIDTH - 1 - x, HEIGHT - 1 - y),
        MirrorY => (x, HEIGHT - 1 - y),
        Transpose => (y, x),
        Rotate90 => (y, HEIGHT - 1 - x),
        Transverse => (WIDTH - 1 - y, HEIGHT - 1 - x),
        Rotate270 => (WIDTH - 1 - y, x),
    };
    rgba(sx, sy)
}

/// 全方向・部分矩形・複数ブロック・端・1画素軸が独立した参照と完全一致する。
#[test]
fn oriented_blocks_match_coordinate_reference() {
    for value in 1..=8 {
        let orientation = Orientation::try_from(value).unwrap();
        let mut source = Coordinates::default();
        let (width, height) = if orientation.swaps_axes() {
            (HEIGHT, WIDTH)
        } else {
            (WIDTH, HEIGHT)
        };
        for (left, top, right, bottom) in [
            (0, 0, width, height),
            (3, 7, 132, 135),
            (63, 62, 129, 130),
            (1, 1, 63, 63),
            (width - 1, 0, width, height),
            (0, height - 1, width, height),
            (width - 1, height - 1, width, height),
        ] {
            let rect = Rect::new(left, top, right, bottom).unwrap();
            let pixels = rect.width() * rect.height();
            let mut output = vec![0; (pixels * 4) as usize];
            source.calls = 0;
            source.max_pixels = 0;
            let mut view = OrientedImage::new(&mut source, orientation).unwrap();
            view.get_range(rect, &mut output).unwrap();
            for (i, pixel) in output.as_chunks::<4>().0.iter().enumerate() {
                let x = left + i as i64 % rect.width() as i64;
                let y = top + i as i64 / rect.width() as i64;
                assert_eq!(
                    *pixel,
                    expected(orientation, x, y),
                    "{orientation:?} ({x}, {y})"
                );
            }
            if orientation.swaps_axes() {
                assert!(view.scratch.len() <= BLOCK_BYTES);
                assert!(source.max_pixels <= (BLOCK_EDGE * BLOCK_EDGE) as u64);
                assert_eq!(
                    source.calls as u64,
                    rect.width().div_ceil(BLOCK_EDGE as u64)
                        * rect.height().div_ceil(BLOCK_EDGE as u64)
                );
            } else {
                assert!(view.scratch.is_empty());
                assert_eq!(source.calls, 1);
            }
        }
    }
}

/// 同じビューを使い回し、SIMD幅の余り全種類・矩形寸法の変化・ストライドを照合する。
#[test]
fn transposed_reused_buffer_and_edge_sizes_match_reference() {
    for value in 5..=8 {
        let orientation = Orientation::try_from(value).unwrap();
        let mut view = OrientedImage::new(Coordinates::default(), orientation).unwrap();
        for width in [1, 2, 3, 4, 5, 6, 7, 8, 9, 15, 16, 31, 63, 64, 65] {
            for height in [1, 2, 3, 4, 5, 6, 7, 8, 9, 15, 16, 31, 63, 64, 65] {
                let left = 31;
                let top = 29;
                let rect = Rect::new(left, top, left + width, top + height).unwrap();
                let mut output = vec![0xff; (width * height * 4) as usize];
                view.get_range(rect, &mut output).unwrap();
                for (i, pixel) in output.as_chunks::<4>().0.iter().enumerate() {
                    let x = left + i as i64 % width;
                    let y = top + i as i64 / width;
                    assert_eq!(
                        *pixel,
                        expected(orientation, x, y),
                        "{orientation:?} ({x}, {y})"
                    );
                }
                assert_eq!(view.scratch.len(), BLOCK_BYTES);
            }
        }
    }
}

/// 2番目のブロックでI/Oに失敗する入力。余分な再読出しを検出する。
#[derive(Default)]
struct FailingSource {
    inner: Coordinates,
}

impl ImageLike for FailingSource {
    /// 座標生成入力と同じ寸法を返す。
    fn dimensions(&self) -> (u64, u64) {
        self.inner.dimensions()
    }

    /// 最初の矩形だけを返し、2回目以降は失敗させる。
    fn get_range(&mut self, rect: Rect, output: &mut [u8]) -> io::Result<()> {
        if self.inner.calls != 0 {
            self.inner.calls += 1;
            return Err(io::Error::other("injected read failure"));
        }
        self.inner.get_range(rect, output)
    }
}

/// 失敗をそのまま返し、後続ブロックを読まない。不正な矩形は入力に届かない。
#[test]
fn oriented_read_propagates_error_and_validates_before_io() {
    let mut source = FailingSource::default();
    let mut view = OrientedImage::new(&mut source, Orientation::Rotate90).unwrap();
    assert!(view
        .get_range(Rect::new(-1, 0, 1, 1).unwrap(), &mut [0; 8])
        .is_err());
    assert!(view
        .get_range(Rect::new(0, 0, 2, 2).unwrap(), &mut [0; 4])
        .is_err());
    let mut output = vec![0; 130 * 70 * 4];
    let error = view
        .get_range(Rect::new(0, 0, 130, 70).unwrap(), &mut output)
        .unwrap_err();
    assert_eq!(error.to_string(), "injected read failure");
    assert_eq!(source.inner.calls, 2);
}
