//! 32 ビット ARGB 色値。

/// `0xAARRGGBB` 形式の非乗算アルファ付き色。
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Argb(pub u32);

impl Argb {
    /// 非乗算アルファ付きの RGBA8 バイト列へ変換する。
    pub(crate) fn rgba(self) -> [u8; 4] {
        [
            (self.0 >> 16) as u8,
            (self.0 >> 8) as u8,
            self.0 as u8,
            (self.0 >> 24) as u8,
        ]
    }

    /// `#AARRGGBB` 形式の文字列を検証して色値に変換する。
    pub(crate) fn parse(value: &str) -> std::io::Result<Self> {
        if value.len() != 9
            || !value.starts_with('#')
            || !value.as_bytes()[1..].iter().all(u8::is_ascii_hexdigit)
        {
            return Err(super::invalid("color must be #AARRGGBB"));
        }
        Ok(Self(
            u32::from_str_radix(&value[1..], 16).map_err(|_| super::invalid("invalid color"))?,
        ))
    }
}

#[cfg(test)]
mod tests {
    //! 色の文字列表現と描画用のバイト順を固定する回帰試験。
    use super::*;

    /// アルファを含む大小文字混在の16進表記とRGBA順の変換を確認する。
    #[test]
    fn parse_and_rgba_preserve_channels() {
        let color = Argb::parse("#7fAb23CD").unwrap();
        assert_eq!(color, Argb(0x7fab23cd));
        assert_eq!(color.rgba(), [0xab, 0x23, 0xcd, 0x7f]);
        for invalid in ["7fAb23CD", "#123456", "#1234567z", "#123456789", "#é123456"] {
            assert_eq!(
                Argb::parse(invalid).unwrap_err().kind(),
                std::io::ErrorKind::InvalidInput
            );
        }
    }
}
