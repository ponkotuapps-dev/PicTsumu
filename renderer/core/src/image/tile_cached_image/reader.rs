//! タイル画像の LRU 読出し。
use super::{invalid, tile_offset, CACHE_BYTES, EDGE};
use crate::image::{image_store::ImageStore, ImageLike, Rect};
use crate::work::render_recovery::RenderWorkDirectory;
use std::{
    collections::VecDeque,
    fs::File,
    io::{self, Read, Seek, SeekFrom},
};

/// 元画像座標の矩形と、そのタイルの画素を保持するキャッシュ項目。
pub(super) struct CachedTile {
    /// 元画像におけるタイルの実際の範囲。端では 64 より小さい。
    rect: Rect,
    /// 行順の RGBA 画素。各画素は R・G・B・A の順に 4 バイト。
    ///
    /// 行ストライドは端の部分タイルを含め常に `EDGE * 4` バイト。
    /// タイル内座標 `(x, y)` のバイトオフセットは
    /// `(y * EDGE + x) * 4` となる。
    ///
    /// 画像の範囲外のパディングは使用しない。
    pixels: Box<[u8; CACHE_BYTES]>,
}

/// ディスク上の RGBA タイルを小さな LRU キャッシュで読む画像。
///
/// タイルは 64×64 ピクセルの固定配置で、端はパディングする。
/// 所有する作業領域は画像の破棄時に回収される。
/// キャッシュ容量は画像の長辺をタイル辺長で割り、端数を切り上げた数。
/// タイルは読出し時に確保され、ジョブ全体のメモリ予算ではない。
pub struct TileCachedImage {
    /// 元画像の寸法と、タイル配置の画素ファイル。
    store: ImageStore,
    /// 先頭が最も新しく使われたタイルの LRU キュー。
    pub(super) cache: VecDeque<CachedTile>,
    /// 長辺に沿うタイルを一列保持できるキャッシュ容量。
    pub(super) cache_tiles: u64,
    /// 画素ファイルを閉じた後に作業領域を削除するため、最後に破棄する。
    _work: RenderWorkDirectory,
}
impl TileCachedImage {
    /// 完成済みのタイルファイルと、それを管理する作業領域を所有する。
    pub(super) fn new(file: File, width: u64, height: u64, work: RenderWorkDirectory) -> Self {
        Self {
            store: ImageStore {
                file,
                width,
                height,
            },
            cache: VecDeque::new(),
            cache_tiles: width.max(height).div_ceil(EDGE),
            _work: work,
        }
    }

    /// 元画像座標における幅と高さをピクセル単位で返す。
    pub fn dimensions(&self) -> (u64, u64) {
        (self.store.width, self.store.height)
    }
    /// 画像内の空でない矩形を、呼出し側のバッファへ RGBA 順に読み出す。
    /// I/O 失敗時は出力が部分的に書き換わる場合がある。
    ///
    /// `output` の長さは `range.width() * range.height() * 4` バイトとする。
    /// 不正な範囲・長さ、計算のオーバーフロー、ファイル読出し失敗は
    /// エラーを返す。読出しに伴い LRU の順序が変化する。
    pub fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        let (width, height) = self.dimensions();
        if range.left >= range.right
            || range.top >= range.bottom
            || range.left < 0
            || range.top < 0
            || range.right as u64 > width
            || range.bottom as u64 > height
        {
            return Err(invalid("invalid image region"));
        }
        let len = range
            .width()
            .checked_mul(range.height())
            .and_then(|n| n.checked_mul(4))
            .and_then(|n| usize::try_from(n).ok())
            .ok_or_else(|| invalid("region size overflow"))?;
        if output.len() != len {
            return Err(invalid("incorrect output buffer size"));
        }
        let row_bytes =
            usize::try_from(range.width() * 4).map_err(|_| invalid("row size overflow"))?;
        for y in range.top..range.bottom {
            let mut x = range.left;
            while x < range.right {
                let left = x / EDGE as i64 * EDGE as i64;
                let top = y / EDGE as i64 * EDGE as i64;
                let index = self
                    .cache
                    .iter()
                    .position(|entry| entry.rect.left == left && entry.rect.top == top);
                let entry = if let Some(index) = index {
                    self.cache.remove(index).expect("cache index")
                } else {
                    let tile = Rect {
                        left,
                        top,
                        right: i64::try_from(
                            (left as u64)
                                .saturating_add(EDGE)
                                .min(width)
                                .min(i64::MAX as u64),
                        )
                        .map_err(|_| invalid("tile coordinate overflow"))?,
                        bottom: i64::try_from(
                            (top as u64)
                                .saturating_add(EDGE)
                                .min(height)
                                .min(i64::MAX as u64),
                        )
                        .map_err(|_| invalid("tile coordinate overflow"))?,
                    };
                    let mut pixels = Box::new([0; CACHE_BYTES]);
                    let ImageStore {
                        file,
                        width,
                        height,
                    } = &mut self.store;
                    file.seek(SeekFrom::Start(tile_offset(
                        *width,
                        *height,
                        left as u64,
                        top as u64,
                    )))?;
                    file.read_exact(&mut pixels[..])?;
                    if self.cache.len() as u64 >= self.cache_tiles {
                        self.cache.pop_back();
                    }
                    CachedTile { rect: tile, pixels }
                };
                self.cache.push_front(entry);
                let entry = self.cache.front().expect("cache filled");
                let tile = entry.rect;
                let pixels = (tile.right - x).min(range.right - x);
                let count = (pixels * 4) as usize;
                let from = (((y - tile.top) * EDGE as i64 + x - tile.left) * 4) as usize;
                let to = (y - range.top) as usize * row_bytes + ((x - range.left) * 4) as usize;
                output[to..to + count].copy_from_slice(&entry.pixels[from..from + count]);
                x += pixels;
            }
        }
        Ok(())
    }
}

impl ImageLike for TileCachedImage {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        TileCachedImage::dimensions(self)
    }
    /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        TileCachedImage::get_range(self, range, output)
    }
}
