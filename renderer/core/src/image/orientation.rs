//! Exact orthogonal image orientation and half-open crop coordinates.
//! Pixel decoding, EXIF parsing, filtering and output sampling are separate.

use super::{affine::Affine, GeometryError, Size};
#[cfg(target_arch = "x86_64")]
mod simd;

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
    /// 指定された元画像寸法を向き補正後の幅・高さに変換する。
    pub const fn apply_size(self, width: u64, height: u64) -> (u64, u64) {
        if self.swaps_axes() {
            (height, width)
        } else {
            (width, height)
        }
    }

    /// 元画像のX軸とY軸が入れ替わる変換かを返す。
    pub(super) const fn swaps_axes(self) -> bool {
        matches!(
            self,
            Self::Transpose | Self::Rotate90 | Self::Transverse | Self::Rotate270
        )
    }

    /// 元画像のX軸が正立座標で負方向へ進むかを返す。
    pub(super) const fn reverses_source_x(self) -> bool {
        matches!(
            self,
            Self::MirrorX | Self::Rotate180 | Self::Transverse | Self::Rotate270
        )
    }

    /// 元画像のY軸が正立座標で負方向へ進むかを返す。
    pub(super) const fn reverses_source_y(self) -> bool {
        matches!(
            self,
            Self::Rotate180 | Self::MirrorY | Self::Rotate90 | Self::Transverse
        )
    }

    /// 軸を交換しない場合、元矩形の行順RGBAを出力方向に並べ替える。
    pub(super) fn orient_in_place(self, pixels: &mut [[u8; 4]], width: usize) {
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
    pub(super) fn copy_transposed(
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
        let (width, height) = self.apply_size(source.width(), source.height());
        let size = Size::new(width, height)?;
        let matrix = match self {
            Self::Normal => Affine {
                a: 1,
                b: 0,
                c: 0,
                d: 1,
                tx: 0,
                ty: 0,
            },
            Self::MirrorX => Affine {
                a: -1,
                b: 0,
                c: 0,
                d: 1,
                tx: w,
                ty: 0,
            },
            Self::Rotate180 => Affine {
                a: -1,
                b: 0,
                c: 0,
                d: -1,
                tx: w,
                ty: h,
            },
            Self::MirrorY => Affine {
                a: 1,
                b: 0,
                c: 0,
                d: -1,
                tx: 0,
                ty: h,
            },
            Self::Transpose => Affine {
                a: 0,
                b: 1,
                c: 1,
                d: 0,
                tx: 0,
                ty: 0,
            },
            Self::Rotate90 => Affine {
                a: 0,
                b: -1,
                c: 1,
                d: 0,
                tx: h,
                ty: 0,
            },
            Self::Transverse => Affine {
                a: 0,
                b: -1,
                c: -1,
                d: 0,
                tx: h,
                ty: w,
            },
            Self::Rotate270 => Affine {
                a: 0,
                b: 1,
                c: -1,
                d: 0,
                tx: 0,
                ty: w,
            },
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

/// `orientation1` を適用してから、その結果に `orientation2` を適用する合成方向。
///
/// EXIFの向き補正に将来のユーザー回転・反転を重ねる場合は、この順序で渡す。
/// 鏡像と回転の順序は交換できない。画素や画像寸法には依存しない。
pub const fn merge_orientation(
    orientation1: Orientation,
    orientation2: Orientation,
) -> Orientation {
    let swapped = orientation1.swaps_axes();
    // 最初の変換が軸を交換すると、2番目の変換のX/Y反転が作用する元軸も入れ替わる。
    let (second_x, second_y) = if swapped {
        (
            orientation2.reverses_source_y(),
            orientation2.reverses_source_x(),
        )
    } else {
        (
            orientation2.reverses_source_x(),
            orientation2.reverses_source_y(),
        )
    };
    let swap = swapped ^ orientation2.swaps_axes();
    let reverse_x = orientation1.reverses_source_x() ^ second_x;
    let reverse_y = orientation1.reverses_source_y() ^ second_y;
    match (swap, reverse_x, reverse_y) {
        (false, false, false) => Orientation::Normal,
        (false, true, false) => Orientation::MirrorX,
        (false, true, true) => Orientation::Rotate180,
        (false, false, true) => Orientation::MirrorY,
        (true, false, false) => Orientation::Transpose,
        (true, false, true) => Orientation::Rotate90,
        (true, true, true) => Orientation::Transverse,
        (true, true, false) => Orientation::Rotate270,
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

#[cfg(test)]
mod tests;
