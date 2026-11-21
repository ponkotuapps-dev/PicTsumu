//! 32 ビット ARGB 色値。

/// `0xAARRGGBB` 形式の非乗算アルファ付き色。
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Argb(pub u32);
