#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum GeometryError {
    EmptySize,
    EmptyRectangle,
    OutOfBounds,
    InvalidOrientation,
    Overflow,
}
