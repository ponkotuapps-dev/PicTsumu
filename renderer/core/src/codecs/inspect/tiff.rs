//! EXIF TIFF のバイト順・IFD・Orientation と ColorSpace の読み取り。

use super::*;

/// Parses only TIFF IFD0 Orientation. No pointer is followed outside the bounded buffer.
pub(crate) fn parse_tiff(data: &[u8]) -> Result<Option<Orientation>, ()> {
    let little = match data.get(..2) {
        Some(b"II") => true,
        Some(b"MM") => false,
        _ => return Err(()),
    };
    let u16_at = |pos: usize| -> Result<u16, ()> {
        let b: [u8; 2] = data
            .get(pos..pos.checked_add(2).ok_or(())?)
            .ok_or(())?
            .try_into()
            .map_err(|_| ())?;
        Ok(if little {
            u16::from_le_bytes(b)
        } else {
            u16::from_be_bytes(b)
        })
    };
    let u32_at = |pos: usize| -> Result<u32, ()> {
        let b: [u8; 4] = data
            .get(pos..pos.checked_add(4).ok_or(())?)
            .ok_or(())?
            .try_into()
            .map_err(|_| ())?;
        Ok(if little {
            u32::from_le_bytes(b)
        } else {
            u32::from_be_bytes(b)
        })
    };
    if u16_at(2)? != 42 {
        return Err(());
    }
    let offset = usize::try_from(u32_at(4)?).map_err(|_| ())?;
    if offset < 8 {
        return Err(());
    }
    let count = usize::from(u16_at(offset)?);
    let entries = offset.checked_add(2).ok_or(())?;
    let end = entries
        .checked_add(count.checked_mul(12).ok_or(())?)
        .ok_or(())?;
    if end.checked_add(4).ok_or(())? > data.len() {
        return Err(());
    }
    let mut result = None;
    for i in 0..count {
        let p = entries + i * 12;
        if u16_at(p)? == 0x0112 {
            if result.is_some() || u16_at(p + 2)? != 3 || u32_at(p + 4)? != 1 {
                return Err(());
            }
            let value = u16_at(p + 8)?;
            result =
                Some(Orientation::try_from(u8::try_from(value).map_err(|_| ())?).map_err(|_| ())?);
        }
    }
    Ok(result)
}

/// TIFF IFD0 の ExifIFD ポインタから ColorSpace を取得する。
/// TIFF データ外の参照・型不正・重複は不明として扱う。
pub(crate) fn parse_exif_color(data: &[u8]) -> Result<Option<u16>, ()> {
    let little = match data.get(..2) {
        Some(b"II") => true,
        Some(b"MM") => false,
        _ => return Err(()),
    };
    let read16 = |p: usize| -> Result<u16, ()> {
        let b: [u8; 2] = data
            .get(p..p.checked_add(2).ok_or(())?)
            .ok_or(())?
            .try_into()
            .map_err(|_| ())?;
        Ok(if little {
            u16::from_le_bytes(b)
        } else {
            u16::from_be_bytes(b)
        })
    };
    let read32 = |p: usize| -> Result<u32, ()> {
        let b: [u8; 4] = data
            .get(p..p.checked_add(4).ok_or(())?)
            .ok_or(())?
            .try_into()
            .map_err(|_| ())?;
        Ok(if little {
            u32::from_le_bytes(b)
        } else {
            u32::from_be_bytes(b)
        })
    };
    let entries = |offset: usize| -> Result<std::ops::Range<usize>, ()> {
        if offset < 8 {
            return Err(());
        }
        let count = usize::from(read16(offset)?);
        let start = offset.checked_add(2).ok_or(())?;
        let end = start
            .checked_add(count.checked_mul(12).ok_or(())?)
            .ok_or(())?;
        if end.checked_add(4).ok_or(())? > data.len() {
            return Err(());
        }
        Ok(start..end)
    };
    if read16(2)? != 42 {
        return Err(());
    }
    let root = usize::try_from(read32(4)?).map_err(|_| ())?;
    let mut sub_ifd = None;
    for p in entries(root)?.step_by(12) {
        if read16(p)? == 0x8769 {
            if sub_ifd.is_some() || read16(p + 2)? != 4 || read32(p + 4)? != 1 {
                return Err(());
            }
            sub_ifd = Some(usize::try_from(read32(p + 8)?).map_err(|_| ())?);
        }
    }
    let Some(offset) = sub_ifd else {
        return Ok(None);
    };
    let mut color = None;
    for p in entries(offset)?.step_by(12) {
        if read16(p)? == 0xa001 {
            if color.is_some() || read16(p + 2)? != 3 || read32(p + 4)? != 1 {
                return Err(());
            }
            color = Some(read16(p + 8)?);
        }
    }
    Ok(color)
}

#[cfg(test)]
mod color_tests {
    //! EXIF IFD の型・範囲・バイト順と色空間を検証する。
    use super::parse_exif_color;

    /// Test case: EXIF ifd bounds types and endianness.
    #[test]
    fn exif_ifd_bounds_types_and_endianness() {
        for little in [true, false] {
            let u16bytes = |v: u16| {
                if little {
                    v.to_le_bytes()
                } else {
                    v.to_be_bytes()
                }
            };
            let u32bytes = |v: u32| {
                if little {
                    v.to_le_bytes()
                } else {
                    v.to_be_bytes()
                }
            };
            let mut data = Vec::new();
            data.extend(if little { b"II" } else { b"MM" });
            data.extend(u16bytes(42));
            data.extend(u32bytes(8));
            data.extend(u16bytes(1));
            data.extend(u16bytes(0x8769));
            data.extend(u16bytes(4));
            data.extend(u32bytes(1));
            data.extend(u32bytes(26));
            data.extend(u32bytes(0));
            data.extend(u16bytes(1));
            data.extend(u16bytes(0xa001));
            data.extend(u16bytes(3));
            data.extend(u32bytes(1));
            data.extend(u16bytes(2));
            data.extend([0, 0]);
            data.extend(u32bytes(0));
            assert_eq!(parse_exif_color(&data), Ok(Some(2)));
            let mut srgb = data.clone();
            srgb[36..38].copy_from_slice(&u16bytes(1));
            assert_eq!(parse_exif_color(&srgb), Ok(Some(1)));
            let mut bad_pointer = data.clone();
            bad_pointer[18..22].copy_from_slice(&u32bytes(u32::MAX));
            assert!(parse_exif_color(&bad_pointer).is_err());
            let mut wrong_type = data.clone();
            wrong_type[30..32].copy_from_slice(&u16bytes(4));
            assert!(parse_exif_color(&wrong_type).is_err());
            let mut duplicate = data[..26].to_vec();
            duplicate.extend(u16bytes(2));
            duplicate.extend(&data[28..40]);
            duplicate.extend(&data[28..40]);
            duplicate.extend(u32bytes(0));
            assert!(parse_exif_color(&duplicate).is_err());
            for end in 0..data.len() {
                assert!(parse_exif_color(&data[..end]).is_err());
            }
        }
    }
}
