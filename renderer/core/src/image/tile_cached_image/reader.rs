//! タイル画像の上限付き2タイル行メモリマップ読出し。
use super::{invalid, mapping::MappedBands, CACHE_BYTES, EDGE};
use crate::image::{image_store::ImageStore, ImageLike, Rect};
use crate::work::render_recovery::RenderWorkDirectory;
use std::{fs::File, io};

/// ディスク上の固定長RGBAタイルを最大64 MiBの2タイル行の読取り専用窓から参照する。
/// タイル単位のヒープキャッシュは持たない。完成済み私有ファイルは
/// マッピングの寿命中に書換え・切詰めしない。
pub struct TileCachedImage {
    /// ファイルハンドルと作業領域より先にマッピングを破棄する。
    pub(super) mapping: MappedBands,
    /// 画像の寸法と、タイル配置された画素ファイル。
    store: ImageStore,
    /// ファイルを閉じた後に作業領域を削除する。
    _work: RenderWorkDirectory,
}
impl TileCachedImage {
    /// 完成済みタイルファイルと、その作業領域を所有する。
    pub(super) fn new(
        file: File,
        width: u64,
        height: u64,
        work: RenderWorkDirectory,
    ) -> io::Result<Self> {
        let mapping = match MappedBands::new(&file, width, height) {
            Ok(mapping) => mapping,
            Err(error) => {
                // Windowsでもファイルを閉じてから回収ディレクトリを破棄する。
                drop(file);
                drop(work);
                return Err(error);
            }
        };
        Ok(Self {
            mapping,
            store: ImageStore {
                file,
                width,
                height,
            },
            _work: work,
        })
    }

    /// 画像の幅と高さをピクセル単位で返す。
    pub fn dimensions(&self) -> (u64, u64) {
        (self.store.width, self.store.height)
    }

    /// 画像内の空でない矩形を行順RGBAで読み出す。
    /// タイル行ごとにマップを取得し、各タイルと交差する全行をコピーする。
    /// 不正な矩形・バッファ長やマップ失敗はエラーとして返す。
    /// エラー時に出力が部分的に書き換わる場合がある。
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
        let row_bytes = range.width() as usize * 4;
        let (left, top, right, bottom) = (
            range.left as u64,
            range.top as u64,
            range.right as u64,
            range.bottom as u64,
        );
        let last_band = (bottom - 1) / EDGE;
        let mut y = top;
        while y < bottom {
            let band = y / EDGE;
            let tile_y = band * EDGE;
            let y_end = (tile_y + EDGE).min(bottom);
            let mut x = left;
            while x < right {
                let tile_index = x / EDGE;
                let pixels = self
                    .mapping
                    .tiles(&self.store.file, band, last_band, tile_index)?;
                let span_end =
                    ((tile_index + (pixels.len() / CACHE_BYTES) as u64) * EDGE).min(right);
                while x < span_end {
                    let tile_x = x / EDGE * EDGE;
                    let x_end = (tile_x + EDGE).min(right);
                    let tile_offset = (x / EDGE - tile_index) as usize * CACHE_BYTES;
                    let count = ((x_end - x) * 4) as usize;
                    let source_x = ((x - tile_x) * 4) as usize;
                    let dest_x = ((x - left) * 4) as usize;
                    for row in y..y_end {
                        let from =
                            tile_offset + (row - tile_y) as usize * EDGE as usize * 4 + source_x;
                        let to = (row - top) as usize * row_bytes + dest_x;
                        output[to..to + count].copy_from_slice(&pixels[from..from + count]);
                    }
                    x = x_end;
                }
            }
            y = y_end;
        }
        Ok(())
    }
}

impl ImageLike for TileCachedImage {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        TileCachedImage::dimensions(self)
    }

    /// 指定矩形のRGBA8画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        TileCachedImage::get_range(self, range, output)
    }
}
