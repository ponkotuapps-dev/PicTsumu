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
    pub fn new(source: Size, exif: Orientation) -> Result<Self, GeometryError> {
        if source.width() == 0 || source.height() == 0 {
            return Err(GeometryError::EmptySize);
        }
        let (w, h) = (i128::from(source.width()), i128::from(source.height()));
        let (matrix, size) = match exif {
            Orientation::Normal => (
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
            Orientation::MirrorX => (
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
            Orientation::Rotate180 => (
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
            Orientation::MirrorY => (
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
            Orientation::Transpose => (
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
            Orientation::Rotate90 => (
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
            Orientation::Transverse => (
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
            Orientation::Rotate270 => (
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
        Ok(Self {
            source,
            edited: size,
            forward: matrix,
            exif,
        })
    }
    pub fn exif_orientation(self) -> Orientation {
        self.exif
    }
    pub fn source_size(self) -> Size {
        self.source
    }
    pub fn edited_size(self) -> Size {
        self.edited
    }
    pub fn source_to_edit(self, rect: Rect) -> Result<Rect, GeometryError> {
        rect.validate(self.source)?;
        let result = self.forward.rectangle(rect)?;
        result.validate(self.edited)?;
        Ok(result)
    }
    pub fn edit_to_source(self, rect: Rect) -> Result<Rect, GeometryError> {
        rect.validate(self.edited)?;
        let result = self.forward.inverse().rectangle(rect)?;
        result.validate(self.source)?;
        Ok(result)
    }
}
