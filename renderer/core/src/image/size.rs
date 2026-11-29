//! 非ゼロ寸法を表し、座標型で表現できる画像サイズを検証する。

use super::GeometryError;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Size {
    width: u64,
    height: u64,
}
impl Size {
    /// 画像の幅を画素単位で返す。
    pub fn width(self) -> u64 {
        self.width
    }
    /// 画像の高さを画素単位で返す。
    pub fn height(self) -> u64 {
        self.height
    }
    /// 非ゼロかつ座標で表現可能な寸法を検証して Size を作る。
    pub fn new(width: u64, height: u64) -> Result<Self, GeometryError> {
        if width == 0 || height == 0 {
            Err(GeometryError::EmptySize)
        } else {
            Ok(Self { width, height })
        }
    }
}
