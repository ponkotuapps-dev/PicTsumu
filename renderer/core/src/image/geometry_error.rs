//! 寸法・座標・EXIF 方向に関する幾何検証のエラー型。

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum GeometryError {
    EmptySize,
    EmptyRectangle,
    OutOfBounds,
    InvalidOrientation,
    Overflow,
}
