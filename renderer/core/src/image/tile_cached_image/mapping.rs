//! 完成済みの固定長タイルファイルを、画像幅に応じた上限付きの2タイル行の窓で参照する。
use super::{invalid, storage_bytes, CACHE_BYTES, EDGE};
use memmap2::{Mmap, MmapOptions};
use std::{fs::File, io};

/// マップ窓に保持するタイル行数（画素128行分）。
const WINDOW_BANDS: u64 = 2;

/// 1画像の論理マッピング窓の上限（64 MiB）。
const MAX_WINDOW_BYTES: u64 = 64 * 1024 * 1024;
const MAX_WINDOW_TILES: u64 = MAX_WINDOW_BYTES / CACHE_BYTES as u64;

/// 連続したタイルを保持する読取り専用マッピング。
struct Window {
    first: u64,
    count: u64,
    map: Mmap,
}

/// 画像ごとに1個のマッピング窓を遅延確保する。
/// タイル画素をヒープにコピーせず、OSのページキャッシュに委ねる。
pub(super) struct MappedBands {
    band_tiles: u64,
    window_bands: u64,
    bands: u64,
    window: Option<Window>,
    #[cfg(test)]
    mappings: usize,
}

impl MappedBands {
    /// パディングを含むファイル長・最大窓長を検証する。マップはまだ作らない。
    pub(super) fn new(file: &File, width: u64, height: u64) -> io::Result<Self> {
        let length = storage_bytes(width, height)?;
        let band_tiles = width.div_ceil(EDGE);
        let bands = height.div_ceil(EDGE);
        if file.metadata()?.len() != length {
            return Err(invalid("invalid tile file length"));
        }
        let window_bands = (MAX_WINDOW_TILES / band_tiles).min(WINDOW_BANDS).min(bands);
        Ok(Self {
            band_tiles,
            window_bands,
            bands,
            window: None,
            #[cfg(test)]
            mappings: 0,
        })
    }

    /// 指定タイルから同じ窓内で連続して読める画素を返す。
    /// 2帯が収まれば従来通り隣接帯を保持し、1帯も収まらない場合は
    /// 固定上限のタイル列に分割する。返す範囲は現在の帯を越えない。
    pub(super) fn tiles(
        &mut self,
        file: &File,
        band: u64,
        last_band: u64,
        tile: u64,
    ) -> io::Result<&[u8]> {
        if band > last_band || last_band >= self.bands || tile >= self.band_tiles {
            return Err(invalid("invalid tile position"));
        }
        let index = band * self.band_tiles + tile;
        let total = self.bands * self.band_tiles;
        let (wanted_first, wanted_last) = if self.window_bands != 0 {
            (
                band * self.band_tiles,
                (last_band.min(band + self.window_bands - 1) + 1) * self.band_tiles - 1,
            )
        } else {
            (index, index)
        };
        if !self
            .window
            .as_ref()
            .is_some_and(|w| wanted_first >= w.first && wanted_last < w.first + w.count)
        {
            let (first, count) = if self.window_bands != 0 {
                let mut first_band = band;
                if self.window_bands == 2
                    && band == last_band
                    && self
                        .window
                        .as_ref()
                        .is_some_and(|w| band * self.band_tiles == w.first + w.count)
                {
                    first_band = band.saturating_sub(1);
                }
                first_band = first_band.min(self.bands - self.window_bands);
                (
                    first_band * self.band_tiles,
                    self.window_bands * self.band_tiles,
                )
            } else {
                let first = index / MAX_WINDOW_TILES * MAX_WINDOW_TILES;
                (first, (total - first).min(MAX_WINDOW_TILES))
            };
            let offset = first * CACHE_BYTES as u64;
            let length = (count * CACHE_BYTES as u64) as usize;
            // 旧窓を先に解放し、1画像につき1マッピングの上限を維持する。
            self.window = None;
            // SAFETY: Builderから所有権を移した完成済み私有ファイルを変更しない。
            // マップとファイルは作業領域の削除前に破棄する。offset/lengthは
            // 検証済みファイル範囲内で、OSのマップ粒度の調整はmemmap2が行う。
            let map = unsafe { MmapOptions::new().offset(offset).len(length).map(file)? };
            self.window = Some(Window { first, count, map });
            #[cfg(test)]
            {
                self.mappings += 1;
            }
        }
        let window = self.window.as_ref().expect("mapping installed");
        let start = ((index - window.first) * CACHE_BYTES as u64) as usize;
        let count = (window.first + window.count - index).min(self.band_tiles - tile);
        Ok(&window.map[start..start + count as usize * CACHE_BYTES])
    }

    /// テスト用にマッピング範囲・作成回数を返す。
    #[cfg(test)]
    pub(super) fn state(&self) -> (Option<(u64, u64, usize)>, usize) {
        (
            self.window
                .as_ref()
                .map(|w| (w.first, w.count, w.map.len())),
            self.mappings,
        )
    }
}
