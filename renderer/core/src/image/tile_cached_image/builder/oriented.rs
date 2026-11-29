//! 元画像の帯を正立後のタイルへ直接書き込む。回転済みの別画像は作らない。
use super::{invalid, tile_offset, CACHE_BYTES, EDGE};
use crate::{
    image::{Orientation, Rect, Size, Transform},
    CancelToken,
};
use std::{
    fs::File,
    io::{self, Seek, SeekFrom, Write},
};

/// 入力帯の境界と正立後のタイル位置を計算する。
#[derive(Clone, Copy)]
pub(super) struct OrientedLayout {
    transform: Transform,
}

impl OrientedLayout {
    /// 元画像の寸法とEXIF方向から正立座標を構築する。
    pub(super) fn new(width: u64, height: u64, orientation: Orientation) -> io::Result<Self> {
        if width > i64::MAX as u64 || height > i64::MAX as u64 {
            return Err(invalid("oriented image dimensions exceed coordinate range"));
        }
        let size = Size::new(width, height).map_err(|_| invalid("invalid oriented image size"))?;
        let transform =
            Transform::new(size, orientation).map_err(|_| invalid("invalid image orientation"))?;
        Ok(Self { transform })
    }

    /// 正立後のディスク画像の寸法を返す。
    pub(super) fn dimensions(self) -> (u64, u64) {
        let size = self.transform.edited_size();
        (size.width(), size.height())
    }

    /// 入力Yが正立後のタイル境界に到達したか判定する。
    /// 負方向に進む場合は最初の端数帯を先に書く。
    pub(super) fn is_band_end(self, next_y: u64) -> bool {
        let y = if self.transform.exif_orientation().reverses_source_y() {
            self.transform.source_size().height() - next_y
        } else {
            next_y
        };
        y.is_multiple_of(EDGE)
    }

    /// 入力Xの小矩形を正立後のタイル境界で分割する。
    fn next_x(self, x: u64) -> u64 {
        let width = self.transform.source_size().width();
        let count = if self.transform.exif_orientation().reverses_source_x() {
            (width - x - 1) % EDGE + 1
        } else {
            EDGE - x % EDGE
        };
        x + count.min(width - x)
    }

    /// 正立後の同じタイル内に収まる入力ブロックを読み、4バイト画素単位で変換する。
    pub(super) fn write_rows(
        self,
        file: &mut File,
        rows: &[u8],
        first_y: u64,
        count: usize,
        cancel: Option<&CancelToken>,
    ) -> io::Result<()> {
        let source_width = self.transform.source_size().width();
        let source_stride = source_width as usize * 4;
        let (width, height) = self.dimensions();
        let orientation = self.transform.exif_orientation();
        let mut packed = [0u8; CACHE_BYTES];
        let mut tile = [0u8; CACHE_BYTES];
        let mut x = 0;
        while x < source_width {
            if cancel.is_some_and(CancelToken::is_cancelled) {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let end = self.next_x(x);
            let source_rect = Rect::from_u64(x, first_y, end, first_y + count as u64)
                .map_err(|_| invalid("invalid input block"))?;
            let dest = self
                .transform
                .source_to_edit(source_rect)
                .map_err(|_| invalid("invalid oriented output block"))?;
            let (w, h) = (dest.width() as usize, dest.height() as usize);
            let row_bytes = (end - x) as usize * 4;
            let packed = &mut packed[..row_bytes * count];
            for (i, row) in packed.chunks_exact_mut(row_bytes).enumerate() {
                let from = i * source_stride + x as usize * 4;
                row.copy_from_slice(&rows[from..from + row_bytes]);
            }

            // 正立後のストライドは部分タイルでも64画素。右端パディングはゼロ。
            tile.fill(0);
            if orientation.swaps_axes() {
                orientation.copy_transposed(
                    packed.as_chunks::<4>().0,
                    tile.as_chunks_mut::<4>().0,
                    w,
                    h,
                    EDGE as usize,
                );
            } else {
                orientation.orient_in_place(packed.as_chunks_mut::<4>().0, w);
                for (i, row) in packed.chunks_exact(w * 4).enumerate() {
                    let offset = i * EDGE as usize * 4;
                    tile[offset..offset + row.len()].copy_from_slice(row);
                }
            }
            Self::write_block(file, width, height, dest, &tile)?;
            x = end;
        }
        Ok(())
    }

    /// タイルの全横幅が揃ったときは連続書込みし、予算で分割された部分幅だけ行単位で書く。
    /// 他の帯がすでに書いた有効画素は上書きしない。
    fn write_block(
        file: &mut File,
        width: u64,
        height: u64,
        dest: Rect,
        tile: &[u8; CACHE_BYTES],
    ) -> io::Result<()> {
        let (x, y) = (dest.left as u64, dest.top as u64);
        let (w, h) = (dest.width() as usize, dest.height() as usize);
        let tile_left = x / EDGE * EDGE;
        let tile_top = y / EDGE * EDGE;
        if dest.right as u64 > (tile_left + EDGE).min(width)
            || dest.bottom as u64 > (tile_top + EDGE).min(height)
        {
            return Err(invalid("oriented block crosses a tile boundary"));
        }
        let stride = EDGE as usize * 4;
        if x == tile_left && dest.width() == (width - tile_left).min(EDGE) {
            file.seek(SeekFrom::Start(tile_offset(width, height, x, y)))?;
            file.write_all(&tile[..h * stride])?;
        } else {
            for row in 0..h {
                file.seek(SeekFrom::Start(tile_offset(
                    width,
                    height,
                    x,
                    y + row as u64,
                )))?;
                file.write_all(&tile[row * stride..row * stride + w * 4])?;
            }
        }
        Ok(())
    }
}
