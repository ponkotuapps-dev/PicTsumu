//! EXIF 方向に基づく元画像と正立画像の双方向矩形変換。

use super::{affine::Affine, GeometryError, Orientation, Rect, Size};

/// EXIF の向きに対応する座標変換。画素データは変更しない。
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Transform {
    source: Size,
    edited: Size,
    forward: Affine,
    exif: Orientation,
}
impl Transform {
    /// 元画像の寸法と EXIF 方向から正立座標への変換を構築する。
    pub fn new(source: Size, exif: Orientation) -> Result<Self, GeometryError> {
        if source.width() == 0 || source.height() == 0 {
            return Err(GeometryError::EmptySize);
        }
        let (matrix, size) = exif.affine(source)?;
        Ok(Self {
            source,
            edited: size,
            forward: matrix,
            exif,
        })
    }
    /// 変換に使用した EXIF 方向を返す。
    pub fn exif_orientation(self) -> Orientation {
        self.exif
    }
    /// 変換前の画像寸法を返す。
    pub fn source_size(self) -> Size {
        self.source
    }
    /// 正立後の画像寸法を返す。
    pub fn edited_size(self) -> Size {
        self.edited
    }
    /// 元画像内の矩形を正立座標へ変換し、前後の境界を検査する。
    pub fn source_to_edit(self, rect: Rect) -> Result<Rect, GeometryError> {
        rect.validate(self.source)?;
        let result = self.forward.rectangle(rect)?;
        result.validate(self.edited)?;
        Ok(result)
    }
    /// 正立座標の矩形を元画像へ逆変換し、前後の境界を検査する。
    pub fn edit_to_source(self, rect: Rect) -> Result<Rect, GeometryError> {
        rect.validate(self.edited)?;
        let result = self.forward.inverse().rectangle(rect)?;
        result.validate(self.source)?;
        Ok(result)
    }
}
