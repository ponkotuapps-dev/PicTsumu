//! 行入力からタイル画像を構築する。
use super::{invalid, storage_bytes, tile_offset, TileCachedImage, CACHE_BYTES, EDGE};
use crate::{image::Orientation, work::render_recovery::RenderWorkDirectory};
mod oriented;
use oriented::OrientedLayout;
use std::{
    fs::{File, OpenOptions},
    io::{self, Seek, SeekFrom, Write},
    path::Path,
};

/// 行をタイル単位でまとめて書くためのバッファの最大バイト数。
const WRITE_BATCH_BYTES: usize = 4 * 1024 * 1024;
/// 正立化では幅50,000程度でも64行を一括転置できるよう上限を16 MiBにする。
const ORIENTED_BATCH_BYTES: usize = 16 * 1024 * 1024;

/// RGBA 行を上から順に受け取り、一時タイル画像を構築する。
///
/// 未完成または失敗したビルダーの破棄時は作業領域を回収する。
/// [`finish`](Self::finish) は行不足や書込み失敗の画像を返さない。
pub struct Builder {
    /// 出力先のタイル配置ファイル。
    pub(super) file: File,
    /// 入力画像の幅。
    width: u64,
    /// 入力画像の高さ。
    height: u64,
    /// 正立化する場合の元座標と出力座標の関係。
    oriented: Option<OrientedLayout>,
    /// 次に追加する行の元画像 Y 座標。
    next_row: u64,
    /// タイル単位の書出しをまとめる入力行。
    batch: Vec<u8>,
    /// バッチに蓄積した行数。
    batch_rows: usize,
    /// バッファに保持できる行数。ゼロの場合は直接書き込む。
    batch_limit: usize,
    /// 書込みが一度でも失敗したかどうか。
    failed: bool,
    /// 一時ファイルを登録し、失敗・破棄時に回収する作業領域。
    pub(super) work: RenderWorkDirectory,
}
impl Builder {
    /// `parent` に一時領域を作り、指定した幅・高さの画像を構築する。
    ///
    /// `disk_budget` はパディングを含む画素ファイルに対する
    /// 上限であり、ファイルシステムのオーバーヘッドは含まない。
    /// ゼロ寸法、オーバーフロー、予算超過、割当てや I/O の失敗は
    /// エラーを返す。
    pub fn new(parent: &Path, width: u64, height: u64, disk_budget: u64) -> io::Result<Self> {
        Self::new_with_layout(parent, width, height, disk_budget, None)
    }

    /// 元画像の寸法・EXIF方向を指定して、入力行から正立済みタイルを直接構築する。
    ///
    /// 入力は元画像の行順・幅のまま。完成画像の寸法は方向補正後になる。
    /// 最大64行・16 MiBの帯と小ブロックで処理し、元画像の中間ファイルは作らない。
    /// Normalは従来のBuilderと同じ経路・予算を使う。
    pub fn new_oriented(
        parent: &Path,
        width: u64,
        height: u64,
        orientation: Orientation,
        disk_budget: u64,
    ) -> io::Result<Self> {
        if orientation == Orientation::Normal {
            return Self::new(parent, width, height, disk_budget);
        }
        let layout = OrientedLayout::new(width, height, orientation)?;
        Self::new_with_layout(parent, width, height, disk_budget, Some(layout))
    }

    /// 元画像の行幅と正立後のディスク寸法を別々に検証して作業領域を確保する。
    fn new_with_layout(
        parent: &Path,
        width: u64,
        height: u64,
        disk_budget: u64,
        oriented: Option<OrientedLayout>,
    ) -> io::Result<Self> {
        let row = width
            .checked_mul(4)
            .ok_or_else(|| invalid("row overflow"))?;
        if width == 0 || height == 0 || usize::try_from(row).is_err() {
            return Err(invalid("invalid image dimensions"));
        }
        let (output_width, output_height) =
            oriented.map_or((width, height), |layout| layout.dimensions());
        let bytes = storage_bytes(output_width, output_height)?;
        if bytes > disk_budget {
            return Err(invalid("tile image exceeds disk budget"));
        }
        let mut work = RenderWorkDirectory::create(parent)?;
        let path = work.register_file("0.rgba")?;
        let file = OpenOptions::new()
            .read(true)
            .write(true)
            .create_new(true)
            .open(path)?;
        file.set_len(bytes)?;
        let row_bytes = row as usize;
        let batch_limit = Self::batch_limit(row_bytes, oriented.is_some());
        let mut batch = Vec::new();
        if batch_limit > 0 {
            batch
                .try_reserve_exact(batch_limit * row_bytes)
                .map_err(|_| io::Error::other("cannot allocate tile write batch"))?;
        }
        Ok(Self {
            file,
            width,
            height,
            oriented,
            next_row: 0,
            batch,
            batch_rows: 0,
            batch_limit,
            failed: false,
            work,
        })
    }
    /// 1行の長さから、固定バイト予算に収まる最大64行の帯を決める。
    fn batch_limit(row_bytes: usize, oriented: bool) -> usize {
        let budget = if oriented {
            ORIENTED_BATCH_BYTES
        } else {
            WRITE_BATCH_BYTES
        };
        (budget / row_bytes).min(EDGE as usize)
    }

    /// ビルダーが所有する作業ディレクトリのパスを返す。
    pub(crate) fn work_dir(&self) -> &Path {
        &self.work.path
    }

    /// RGBA の行を 1 行追加する。追加バッファは幅にかかわらず上限を設ける。
    ///
    /// `row` は幅の 4 倍のバイト長で、上から順に 1 行ずつ渡す。
    /// 行数超過・長さ不正・書込み失敗はエラーになる。書込み失敗後は
    /// ビルダーを完成させられない。
    pub fn push_row(&mut self, row: &[u8]) -> io::Result<()> {
        self.push_row_cancelable(row, None)
    }

    /// 中止を確認しながら次の RGBA 行をタイル用バッファと作業ファイルに追加する。
    pub(crate) fn push_row_cancelable(
        &mut self,
        row: &[u8],
        cancel: Option<&crate::CancelToken>,
    ) -> io::Result<()> {
        if cancel.is_some_and(crate::CancelToken::is_cancelled) {
            self.failed = true;
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        if self.failed {
            return Err(io::Error::other("tile write previously failed"));
        }
        if self.next_row >= self.height {
            return Err(invalid("too many rows"));
        }
        let expected = usize::try_from(self.width * 4).map_err(|_| invalid("row size overflow"))?;
        if row.len() != expected {
            return Err(invalid("incorrect row size"));
        }
        if self.batch_limit == 0 {
            let result = self.write_unbuffered_row(row, cancel);
            if result.is_err() {
                self.failed = true;
            }
            result?;
            self.next_row += 1;
            return Ok(());
        }
        self.batch.extend_from_slice(row);
        self.batch_rows += 1;
        self.next_row += 1;
        let band_end = self.oriented.map_or_else(
            || self.next_row.is_multiple_of(EDGE),
            |layout| layout.is_band_end(self.next_row),
        );
        if self.batch_rows == self.batch_limit || band_end {
            if let Err(error) = self.flush_batch(cancel) {
                self.failed = true;
                return Err(error);
            }
        }
        Ok(())
    }

    /// 行がバッチに収まらない場合、タイルごとの範囲へ直接書く。
    fn write_unbuffered_row(
        &mut self,
        row: &[u8],
        cancel: Option<&crate::CancelToken>,
    ) -> io::Result<()> {
        if let Some(layout) = self.oriented {
            return layout.write_rows(&mut self.file, row, self.next_row, 1, cancel);
        }
        let mut x = 0;
        while x < self.width {
            if cancel.is_some_and(crate::CancelToken::is_cancelled) {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            let tile_width = (self.width - x).min(EDGE);
            self.file.seek(SeekFrom::Start(tile_offset(
                self.width,
                self.height,
                x,
                self.next_row,
            )))?;
            let start = (x * 4) as usize;
            self.file
                .write_all(&row[start..start + (tile_width * 4) as usize])?;
            x += tile_width;
        }
        Ok(())
    }

    /// 蓄積した行をタイルごとの連続領域に変換して書き出す。
    fn flush_batch(&mut self, cancel: Option<&crate::CancelToken>) -> io::Result<()> {
        if self.batch_rows == 0 {
            return Ok(());
        }
        let first_row = self.next_row - self.batch_rows as u64;
        if let Some(layout) = self.oriented {
            layout.write_rows(
                &mut self.file,
                &self.batch,
                first_row,
                self.batch_rows,
                cancel,
            )?;
            self.batch.clear();
            self.batch_rows = 0;
            return Ok(());
        }
        let row_bytes = (self.width * 4) as usize;
        let mut tile = [0u8; CACHE_BYTES];
        let mut x = 0;
        while x < self.width {
            if cancel.is_some_and(crate::CancelToken::is_cancelled) {
                return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
            }
            tile.fill(0);
            let tile_width = (self.width - x).min(EDGE);
            let part_bytes = (tile_width * 4) as usize;
            let start = (x * 4) as usize;
            for row in 0..self.batch_rows {
                let source = row * row_bytes + start;
                let destination = row * EDGE as usize * 4;
                tile[destination..destination + part_bytes]
                    .copy_from_slice(&self.batch[source..source + part_bytes]);
            }
            self.file.seek(SeekFrom::Start(tile_offset(
                self.width,
                self.height,
                x,
                first_row,
            )))?;
            self.file
                .write_all(&tile[..self.batch_rows * EDGE as usize * 4])?;
            x += tile_width;
        }
        self.batch.clear();
        self.batch_rows = 0;
        Ok(())
    }

    /// 全行を書き終えた画像の所有権を [`TileCachedImage`] に渡す。
    ///
    /// 行が不足している場合、過去に書込みが失敗した場合、最後の
    /// 書出しが失敗した場合はエラーを返し、一時領域を回収する。
    pub fn finish(self) -> io::Result<TileCachedImage> {
        self.finish_cancelable(None)
    }

    /// 全行がそろったことを確認し、残りのバッチを中止可能な形で書き出す。
    pub(crate) fn finish_cancelable(
        mut self,
        cancel: Option<&crate::CancelToken>,
    ) -> io::Result<TileCachedImage> {
        if cancel.is_some_and(crate::CancelToken::is_cancelled) {
            return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
        }
        if self.failed {
            return Err(io::Error::other("tile write previously failed"));
        }
        if self.next_row != self.height {
            return Err(invalid("image has missing rows"));
        }
        self.flush_batch(cancel)?;
        let (width, height) = self
            .oriented
            .map_or((self.width, self.height), |layout| layout.dimensions());
        Ok(TileCachedImage::new(self.file, width, height, self.work))
    }
}

#[cfg(test)]
mod cancellation_tests {
    //! 最後の行バッチの確定中止と未完成データ回収を検証する。
    use super::*;

    /// Test case: Cancelled final batch is discarded.
    #[test]
    fn cancelled_final_batch_is_discarded() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-tile-cancel-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        let mut builder = Builder::new(&parent, 128, 1, 32768).unwrap();
        builder.push_row(&[0; 512]).unwrap();
        let token = crate::CancelToken::new();
        token.cancel();
        let error = match builder.finish_cancelable(Some(&token)) {
            Ok(_) => panic!("cancelled builder was published"),
            Err(error) => error,
        };
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
        assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 0);
        std::fs::remove_dir(parent).unwrap();
    }
}

#[cfg(test)]
mod tests;
