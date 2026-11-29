//! Exact orthogonal image orientation and half-open crop coordinates.
//! Pixel decoding, EXIF parsing, filtering and output sampling are separate.

use super::{
    affine::Affine, invalid, GeometryError, ImageLike, Rect, Size, TileCachedImage, Transform,
};
use std::io;
#[cfg(target_arch = "x86_64")]
mod simd;

/// 軸交換時の一時バッファの最大辺長。画像全体を保持しない。
const BLOCK_EDGE: usize = 64;
const BLOCK_BYTES: usize = BLOCK_EDGE * BLOCK_EDGE * 4;

/// EXIF Orientation 1〜8に対応する直交変換。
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
impl Orientation {
    /// 元画像のX軸とY軸が入れ替わる変換かを返す。
    fn swaps_axes(self) -> bool {
        matches!(
            self,
            Self::Transpose | Self::Rotate90 | Self::Transverse | Self::Rotate270
        )
    }

    /// 軸を交換しない場合、元矩形の行順RGBAを出力方向に並べ替える。
    fn orient_in_place(self, pixels: &mut [[u8; 4]], width: usize) {
        match self {
            Self::Normal => {}
            Self::MirrorX => {
                for row in pixels.chunks_exact_mut(width) {
                    row.reverse();
                }
            }
            Self::Rotate180 => pixels.reverse(),
            Self::MirrorY => {
                let height = pixels.len() / width;
                for y in 0..height / 2 {
                    let opposite = height - 1 - y;
                    let (before, after) = pixels.split_at_mut(opposite * width);
                    before[y * width..(y + 1) * width].swap_with_slice(&mut after[..width]);
                }
            }
            _ => unreachable!("orientation swaps axes"),
        }
    }

    /// 転置元の小矩形を出力バッファ上の矩形に変換する。
    fn copy_transposed(
        self,
        source: &[[u8; 4]],
        dest: &mut [[u8; 4]],
        width: usize,
        height: usize,
        stride: usize,
    ) {
        match self {
            Self::Transpose => transpose_block::<false, false>(source, dest, width, height, stride),
            Self::Rotate90 => transpose_block::<true, false>(source, dest, width, height, stride),
            Self::Transverse => transpose_block::<true, true>(source, dest, width, height, stride),
            Self::Rotate270 => transpose_block::<false, true>(source, dest, width, height, stride),
            _ => unreachable!("orientation does not swap axes"),
        }
    }

    /// 元画像の半開座標を正立座標へ写す行列と、正立後の寸法を返す。
    pub(super) fn affine(self, source: Size) -> Result<(Affine, Size), GeometryError> {
        let (w, h) = (i128::from(source.width()), i128::from(source.height()));
        let (matrix, size) = match self {
            Self::Normal => (
                Affine {
                    a: 1,
                    b: 0,
                    c: 0,
                    d: 1,
                    tx: 0,
                    ty: 0,
                },
                source,
            ),
            Self::MirrorX => (
                Affine {
                    a: -1,
                    b: 0,
                    c: 0,
                    d: 1,
                    tx: w,
                    ty: 0,
                },
                source,
            ),
            Self::Rotate180 => (
                Affine {
                    a: -1,
                    b: 0,
                    c: 0,
                    d: -1,
                    tx: w,
                    ty: h,
                },
                source,
            ),
            Self::MirrorY => (
                Affine {
                    a: 1,
                    b: 0,
                    c: 0,
                    d: -1,
                    tx: 0,
                    ty: h,
                },
                source,
            ),
            Self::Transpose => (
                Affine {
                    a: 0,
                    b: 1,
                    c: 1,
                    d: 0,
                    tx: 0,
                    ty: 0,
                },
                Size::new(source.height(), source.width())?,
            ),
            Self::Rotate90 => (
                Affine {
                    a: 0,
                    b: -1,
                    c: 1,
                    d: 0,
                    tx: h,
                    ty: 0,
                },
                Size::new(source.height(), source.width())?,
            ),
            Self::Transverse => (
                Affine {
                    a: 0,
                    b: -1,
                    c: -1,
                    d: 0,
                    tx: h,
                    ty: w,
                },
                Size::new(source.height(), source.width())?,
            ),
            Self::Rotate270 => (
                Affine {
                    a: 0,
                    b: 1,
                    c: -1,
                    d: 0,
                    tx: 0,
                    ty: w,
                },
                Size::new(source.height(), source.width())?,
            ),
        };
        Ok((matrix, size))
    }
}
impl TryFrom<u8> for Orientation {
    type Error = GeometryError;
    /// EXIF Orientation の整数値1〜8を列挙値に変換し、それ以外を拒否する。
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
    /// 軸交換する矩形を読み出す固定上限のバッファ。必要になってから確保する。
    scratch: Vec<u8>,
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
        Ok(Self {
            source,
            transform,
            scratch: Vec::new(),
        })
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
        let orientation = self.transform.exif_orientation();
        if !orientation.swaps_axes() {
            let source = self
                .transform
                .edit_to_source(range)
                .map_err(|_| invalid("oriented region out of bounds"))?;
            self.source.get_range(source, output)?;
            orientation.orient_in_place(output.as_chunks_mut::<4>().0, range.width() as usize);
            return Ok(());
        }
        self.read_transposed(range, output.as_chunks_mut::<4>().0, orientation)
    }

    /// 軸を交換する画像を小矩形に分割し、1ブロックにつき1回だけ元画像を読む。
    fn read_transposed(
        &mut self,
        range: Rect,
        output: &mut [[u8; 4]],
        orientation: Orientation,
    ) -> io::Result<()> {
        if self.scratch.is_empty() {
            self.scratch
                .try_reserve_exact(BLOCK_BYTES)
                .map_err(|_| io::Error::other("cannot allocate orientation block"))?;
            self.scratch.resize(BLOCK_BYTES, 0);
        }
        let stride = range.width() as usize;
        let height = range.height() as usize;
        for y in (0..height).step_by(BLOCK_EDGE) {
            let h = (height - y).min(BLOCK_EDGE);
            for x in (0..stride).step_by(BLOCK_EDGE) {
                let w = (stride - x).min(BLOCK_EDGE);
                let block = Rect {
                    left: range.left + x as i64,
                    top: range.top + y as i64,
                    right: range.left + (x + w) as i64,
                    bottom: range.top + (y + h) as i64,
                };
                let source = self
                    .transform
                    .edit_to_source(block)
                    .map_err(|_| invalid("oriented block out of bounds"))?;
                let scratch = &mut self.scratch[..w * h * 4];
                self.source.get_range(source, scratch)?;
                orientation.copy_transposed(
                    scratch.as_chunks::<4>().0,
                    &mut output[y * stride + x..],
                    w,
                    h,
                    stride,
                );
            }
        }
        Ok(())
    }
}

#[cfg(target_arch = "x86_64")]
use simd::transpose_block;

/// 転置と必要な軸反転を同じ4バイト画素コピーにまとめる。
/// srcの幅は出力高さ、srcの高さは出力幅。反転の有無はコンパイル時に決まる。
#[cfg(not(target_arch = "x86_64"))]
fn transpose_block<const REVERSE_X: bool, const REVERSE_Y: bool>(
    source: &[[u8; 4]],
    dest: &mut [[u8; 4]],
    width: usize,
    height: usize,
    stride: usize,
) {
    for y in 0..height {
        let sy = if REVERSE_Y { height - 1 - y } else { y };
        let row = &mut dest[y * stride..y * stride + width];
        for (x, pixel) in row.iter_mut().enumerate() {
            let sx = if REVERSE_X { width - 1 - x } else { x };
            *pixel = source[sx * height + sy];
        }
    }
}

impl<S: ImageLike> ImageLike for OrientedImage<S> {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        OrientedImage::dimensions(self)
    }
    /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        OrientedImage::get_range(self, range, output)
    }
}

#[cfg(test)]
mod tests;
