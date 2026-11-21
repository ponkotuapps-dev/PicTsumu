//! 固定長タイルの配置とサイズ。
use super::{invalid, CACHE_BYTES, EDGE};
use std::io;

/// 元画像上のピクセルの、タイル配置ファイル内バイトオフセットを求める。
///
/// 呼出し側は座標が画像内にあり、画像全体のバイト数が計算可能であることを
/// 保証する。各タイルはパディングを含む固定長の領域を占める。
pub(super) fn tile_offset(width: u64, _height: u64, x: u64, y: u64) -> u64 {
    let tile_index = (y / EDGE) * width.div_ceil(EDGE) + x / EDGE;
    tile_index * CACHE_BYTES as u64 + ((y % EDGE) * EDGE + x % EDGE) * 4
}

/// パディングを含むタイルファイルのサイズを計算する。
pub(crate) fn storage_bytes(width: u64, height: u64) -> io::Result<u64> {
    if width == 0 || height == 0 {
        return Err(invalid("invalid image dimensions"));
    }
    width
        .div_ceil(EDGE)
        .checked_mul(height.div_ceil(EDGE))
        .and_then(|n| n.checked_mul(CACHE_BYTES as u64))
        .ok_or_else(|| invalid("tile image size overflow"))
}
