use super::GeometryError;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Size {
    width: u64,
    height: u64,
}
impl Size {
    pub fn width(self) -> u64 {
        self.width
    }
    pub fn height(self) -> u64 {
        self.height
    }
    pub fn new(width: u64, height: u64) -> Result<Self, GeometryError> {
        if width == 0 || height == 0 {
            Err(GeometryError::EmptySize)
        } else {
            Ok(Self { width, height })
        }
    }
}
