//! Exact orthogonal image orientation and half-open crop coordinates.
//! Pixel decoding, EXIF parsing, filtering and output sampling are separate.

use super::{invalid, GeometryError, ImageLike, Rect, Size, TileCachedImage, Transform};
use std::io;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
#[repr(u8)]
pub enum Orientation {
    Normal = 1,
    MirrorX,
    Rotate180,
    MirrorY,
    Transpose,
    Rotate90,
    Transverse,
    Rotate270,
}
impl TryFrom<u8> for Orientation {
    type Error = GeometryError;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            1 => Ok(Self::Normal),
            2 => Ok(Self::MirrorX),
            3 => Ok(Self::Rotate180),
            4 => Ok(Self::MirrorY),
            5 => Ok(Self::Transpose),
            6 => Ok(Self::Rotate90),
            7 => Ok(Self::Transverse),
            8 => Ok(Self::Rotate270),
            _ => Err(GeometryError::InvalidOrientation),
        }
    }
}

/// 入力画像をコピーせず、所有または借用して座標変換するビュー。
pub struct OrientedImage<S = TileCachedImage> {
    /// 変換前の画像。所有値または可変参照を保持する。
    source: S,
    /// 変換前後の座標の対応。
    transform: Transform,
}
impl<S: ImageLike> OrientedImage<S> {
    /// 入力画像に EXIF 方向を適用するビューを作る。
    ///
    /// 入力は値として保持する。借用したい場合は可変参照を渡せる。
    /// 寸法が不正、または座標変換を構築できない場合はエラーを返す。
    pub fn new(source: S, orientation: Orientation) -> io::Result<Self> {
        let (width, height) = source.dimensions();
        let size = Size::new(width, height).map_err(|_| invalid("invalid source size"))?;
        let transform =
            Transform::new(size, orientation).map_err(|_| invalid("invalid orientation"))?;
        Ok(Self { source, transform })
    }

    /// 座標変換後の幅と高さを返す。
    pub fn dimensions(&self) -> (u64, u64) {
        let size = self.transform.edited_size();
        (size.width(), size.height())
    }

    /// 表示方向のピクセルを、入力画像を通して隙間なく読み出す。
    ///
    /// 範囲と出力バッファの条件は [`ImageLike`] に従う。入力画像の
    /// 読出しエラーを伝播し、出力が部分的に書き換わる場合がある。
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
        for (index, pixel) in output.as_chunks_mut::<4>().0.iter_mut().enumerate() {
            let index = index as u64;
            let x = range.left + (index % range.width()) as i64;
            let y = range.top + (index / range.width()) as i64;
            let rect =
                Rect::new(x, y, x + 1, y + 1).map_err(|_| invalid("invalid oriented pixel"))?;
            let source = self
                .transform
                .edit_to_source(rect)
                .map_err(|_| invalid("oriented pixel out of bounds"))?;
            self.source.get_range(source, pixel)?;
        }
        Ok(())
    }
}

impl<S: ImageLike> ImageLike for OrientedImage<S> {
    fn dimensions(&self) -> (u64, u64) {
        OrientedImage::dimensions(self)
    }
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        OrientedImage::get_range(self, range, output)
    }
}
