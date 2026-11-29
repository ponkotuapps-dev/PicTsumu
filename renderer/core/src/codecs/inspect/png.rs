//! PNG のチャンク構造・寸法・EXIF・色と HDR のメタデータ検査。

use super::*;

/// A conservative PNG color classification; unsupported declarations are
/// detected, not parsed or converted. Missing declarations mean an sRGB
/// assumption is required and must be retained by the caller.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
#[cfg(test)]
pub(super) enum PngColorHint {
    Unspecified,
    Srgb,
    RequiresConversion,
    /// PQ／HLG の伝達特性または HDR 関連メタデータを含む。
    HdrMetadata,
    /// XMP metadata could not be completely checked for HDR identifiers.
    UnverifiedXmp,
    /// Both an unsupported color declaration and unverified XMP are present.
    UnverifiedXmpAndColor,
}

/// Scan color declarations and bounded ICC profiles without decoding IDAT. This complements,
/// but does not replace, `inspect` or full pixel/CRC validation.
#[cfg(test)]
pub(super) fn inspect_png_color<R: Read + Seek>(input: R) -> Result<PngColorHint, InspectError> {
    inspect_png_color_cancelable(input, None)
}

/// PNG の色・HDR 宣言を中止可能な形で分類する。
#[cfg(test)]
pub(super) fn inspect_png_color_cancelable<R: Read + Seek>(
    input: R,
    cancel: Option<&crate::CancelToken>,
) -> Result<PngColorHint, InspectError> {
    Ok(inspect_png_color_impl(input, cancel, true)?.hint())
}

pub(crate) struct PngColorDetails {
    pub color_unsupported: bool,
    pub hdr: bool,
    pub xmp_unverified: bool,
    #[cfg(test)]
    srgb: bool,
}

#[cfg(test)]
impl PngColorDetails {
    /// 複数の色・HDR 検査結果をテスト用の分類値へまとめる。
    fn hint(&self) -> PngColorHint {
        if self.hdr {
            PngColorHint::HdrMetadata
        } else if self.color_unsupported && self.xmp_unverified {
            PngColorHint::UnverifiedXmpAndColor
        } else if self.color_unsupported {
            PngColorHint::RequiresConversion
        } else if self.xmp_unverified {
            PngColorHint::UnverifiedXmp
        } else if self.srgb {
            PngColorHint::Srgb
        } else {
            PngColorHint::Unspecified
        }
    }
}

/// 色・HDR の個別判定結果を保持したまま PNG を検査する。
pub(crate) fn inspect_png_color_details<R: Read + Seek>(
    input: R,
    cancel: Option<&crate::CancelToken>,
) -> Result<PngColorDetails, InspectError> {
    inspect_png_color_impl(input, cancel, true)
}

/// Validate the color-chunk structure without repeating ICC classification.
/// Decoding only needs structural errors; warnings are collected separately.
#[cfg(test)]
fn validate_png_color_structure<R: Read + Seek>(
    input: R,
    cancel: Option<&crate::CancelToken>,
) -> Result<(), InspectError> {
    inspect_png_color_impl(input, cancel, false).map(|_| ())
}

/// PNG チャンクを走査し、構造のみの検査または色の詳細判定を行う。
fn inspect_png_color_impl<R: Read + Seek>(
    mut input: R,
    cancel: Option<&crate::CancelToken>,
    classify_icc: bool,
) -> Result<PngColorDetails, InspectError> {
    check_cancel(cancel)?;
    let length = input.seek(SeekFrom::End(0))?;
    input.seek(SeekFrom::Start(0))?;
    let mut r = Reader {
        inner: input,
        length,
        cancel,
    };
    if r.bytes::<8>()? != *b"\x89PNG\r\n\x1a\n" {
        return Err(InspectError::Unsupported("expected PNG"));
    }
    let mut srgb = false;
    let mut cicp_srgb = false;
    let mut cicp_hdr = false;
    let mut other = false;
    let mut legacy = false;
    let mut icc = None;
    let mut hdr = false;
    let mut xmp_unverified = false;
    let mut xmp_bytes = 0usize;
    let mut idat = false;
    for index in 0..MAX_CHUNKS {
        let len = u32::from_be_bytes(r.bytes::<4>()?);
        let kind = r.bytes::<4>()?;
        if len > 0x7fff_ffff || (index == 0 && &kind != b"IHDR") {
            return Err(InspectError::Invalid("invalid PNG chunk"));
        }
        match &kind {
            b"sRGB" => {
                if srgb || idat || len != 1 {
                    return Err(InspectError::Invalid("invalid sRGB chunk"));
                }
                let data = r.bytes::<1>()?;
                let crc = u32::from_be_bytes(r.bytes::<4>()?);
                if data[0] > 3 || crc32(&kind, &data, cancel)? != crc {
                    return Err(InspectError::Invalid("invalid sRGB declaration"));
                }
                srgb = true;
            }
            b"cICP" => {
                if idat || len != 4 {
                    return Err(InspectError::Invalid("invalid cICP chunk"));
                }
                let data = r.bytes::<4>()?;
                let crc = u32::from_be_bytes(r.bytes::<4>()?);
                if crc32(&kind, &data, cancel)? != crc {
                    return Err(InspectError::Invalid("invalid cICP CRC"));
                }
                if data == [1, 13, 0, 1] {
                    cicp_srgb = true;
                } else if matches!(data[1], 16 | 18) {
                    cicp_hdr = true;
                } else {
                    other = true;
                }
                hdr |= matches!(data[1], 16 | 18);
            }
            b"mDCV" | b"cLLI" => {
                if idat {
                    return Err(InspectError::Invalid("color chunk after IDAT"));
                }
                hdr = true;
                r.skip(u64::from(len) + 4)?;
            }
            // Skia's private gain-map chunks and the PNG WG proposal use
            // different capitalizations. Presence is a conservative hint;
            // do not read the potentially large embedded gain-map payload.
            b"gmAP" | b"gdAT" | b"gMAP" | b"gDAT" => {
                hdr = true;
                r.skip(u64::from(len) + 4)?;
            }
            b"iTXt" if classify_icc => {
                const PREFIX: &[u8] = b"XML:com.adobe.xmp\0";
                let prefix_len = (len as usize).min(PREFIX.len());
                let mut prefix = [0u8; PREFIX.len()];
                r.inner.read_exact(&mut prefix[..prefix_len])?;
                let remaining = len as usize - prefix_len;
                if prefix_len != PREFIX.len() || prefix != PREFIX {
                    r.skip(remaining as u64 + 4)?;
                } else if xmp_bytes.saturating_add(len as usize)
                    > super::super::icc::MAX_PROFILE_BYTES
                {
                    xmp_unverified = true;
                    r.skip(remaining as u64 + 4)?;
                } else {
                    xmp_bytes += len as usize;
                    let mut data = prefix.to_vec();
                    data.resize(len as usize, 0);
                    for part in data[prefix_len..].chunks_mut(16 * 1024) {
                        r.check_cancel()?;
                        r.inner.read_exact(part)?;
                    }
                    let expected = u32::from_be_bytes(r.bytes::<4>()?);
                    let text = data.get(prefix_len..).and_then(|rest| {
                        let (&flag, rest) = rest.split_first()?;
                        let (&method, rest) = rest.split_first()?;
                        if flag > 1 || method != 0 {
                            return None;
                        }
                        let lang_end = rest.iter().position(|b| *b == 0)?;
                        let rest = &rest[lang_end + 1..];
                        let translated_end = rest.iter().position(|b| *b == 0)?;
                        Some((flag, &rest[translated_end + 1..]))
                    });
                    if crc32(&kind, &data, cancel)? != expected {
                        xmp_unverified = true;
                    } else if let Some((flag, text)) = text {
                        if flag == 0 {
                            hdr |= super::super::color_xmp::contains_gain_map(text);
                        } else if let Some(out) =
                            super::super::icc::decompress_bounded(text, cancel)?
                        {
                            xmp_bytes = xmp_bytes.saturating_add(out.len());
                            if xmp_bytes > super::super::icc::MAX_PROFILE_BYTES {
                                xmp_unverified = true;
                            } else {
                                hdr |= super::super::color_xmp::contains_gain_map(&out);
                            }
                        } else {
                            xmp_unverified = true;
                        }
                    } else {
                        xmp_unverified = true;
                    }
                }
            }
            b"iCCP" => {
                if idat {
                    return Err(InspectError::Invalid("color chunk after IDAT"));
                }
                if !classify_icc || len as usize > super::super::icc::MAX_PROFILE_BYTES {
                    icc = Some(false);
                    r.skip(u64::from(len) + 4)?;
                } else {
                    let mut data = vec![0; len as usize];
                    for part in data.chunks_mut(16 * 1024) {
                        r.check_cancel()?;
                        r.inner.read_exact(part)?;
                    }
                    let crc = u32::from_be_bytes(r.bytes::<4>()?);
                    let compressed = data
                        .iter()
                        .position(|&byte| byte == 0)
                        .filter(|&p| (1..=79).contains(&p))
                        .and_then(|p| data.get(p + 1..).filter(|rest| rest.first() == Some(&0)));
                    let valid = if let Some(rest) = compressed {
                        crc32(&kind, &data, cancel)? == crc
                            && super::super::icc::compressed_is_srgb(&rest[1..], cancel)?
                    } else {
                        false
                    };
                    icc = Some(icc.is_none() && valid);
                }
            }
            b"gAMA" | b"cHRM" => {
                if idat {
                    return Err(InspectError::Invalid("color chunk after IDAT"));
                }
                legacy = true;
                r.skip(u64::from(len) + 4)?;
            }
            b"IDAT" => {
                idat = true;
                r.skip(u64::from(len) + 4)?;
            }
            b"IEND" => {
                if len != 0 || !idat {
                    return Err(InspectError::Invalid("invalid PNG end"));
                }
                r.skip(4)?;
                return Ok(PngColorDetails {
                    color_unsupported: icc == Some(false)
                        || other
                        || (icc.is_none() && !srgb && !cicp_srgb && !cicp_hdr && legacy),
                    hdr,
                    xmp_unverified,
                    #[cfg(test)]
                    srgb: srgb || cicp_srgb || icc == Some(true),
                });
            }
            _ => r.skip(u64::from(len) + 4)?,
        }
    }
    Err(InspectError::TooManyChunks)
}
/// PNG の寸法・形式・EXIF をチャンク構造の検証とともに取得する。
pub(super) fn png<R: Read + Seek>(r: &mut Reader<R>) -> Result<DecodeInfo, InspectError> {
    let _signature = r.bytes::<8>()?;
    let mut metadata = Metadata::default();
    let mut header = None;
    let mut idat = false;
    for index in 0..MAX_CHUNKS {
        let len = u32::from_be_bytes(r.bytes::<4>()?);
        let kind = r.bytes::<4>()?;
        if len > 0x7fff_ffff {
            return Err(InspectError::Invalid("PNG chunk length"));
        }
        if index == 0 && &kind != b"IHDR" {
            return Err(InspectError::Invalid("IHDR must be first"));
        }
        match &kind {
            b"IHDR" => {
                if header.is_some() || len != 13 {
                    return Err(InspectError::Invalid("invalid IHDR"));
                }
                let data = r.bytes::<13>()?;
                let expected = u32::from_be_bytes(r.bytes::<4>()?);
                if crc32(&kind, &data, r.cancel)? != expected {
                    return Err(InspectError::Invalid("IHDR CRC"));
                }
                let w = u32::from_be_bytes(data[0..4].try_into().unwrap());
                let h = u32::from_be_bytes(data[4..8].try_into().unwrap());
                if w > 0x7fff_ffff || h > 0x7fff_ffff {
                    return Err(InspectError::Invalid("PNG dimensions"));
                }
                let (depth, color) = (data[8], data[9]);
                let valid = match color {
                    0 => [1, 2, 4, 8, 16].contains(&depth),
                    2 | 4 | 6 => [8, 16].contains(&depth),
                    3 => [1, 2, 4, 8].contains(&depth),
                    _ => false,
                };
                if !valid || data[10] != 0 || data[11] != 0 || data[12] > 1 {
                    return Err(InspectError::Unsupported("PNG format"));
                }
                let size = Size::new(u64::from(w), u64::from(h))
                    .map_err(|_| InspectError::Invalid("zero dimensions"))?;
                header = Some((
                    size,
                    Format::Png {
                        bit_depth: depth,
                        color_type: color,
                        interlaced: data[12] == 1,
                    },
                ));
            }
            b"eXIf" => {
                if metadata.seen {
                    r.skip(u64::from(len) + 4)?;
                    metadata.exif(None, true);
                } else if len <= MAX_EXIF_BYTES {
                    let mut data = vec![0; len as usize];
                    r.inner.read_exact(&mut data)?;
                    let expected = u32::from_be_bytes(r.bytes::<4>()?);
                    metadata.exif(Some(&data), crc32(&kind, &data, r.cancel)? == expected);
                } else {
                    r.skip(u64::from(len) + 4)?;
                    metadata.exif(None, true);
                }
            }
            b"IDAT" => {
                idat = true;
                r.skip(u64::from(len) + 4)?;
            }
            b"IEND" => {
                if len != 0 || !idat {
                    return Err(InspectError::Invalid("invalid IEND or missing IDAT"));
                }
                let expected = u32::from_be_bytes(r.bytes::<4>()?);
                if crc32(&kind, &[], r.cancel)? != expected {
                    return Err(InspectError::Invalid("IEND CRC"));
                }
                let (size, format) = header.ok_or(InspectError::Invalid("missing IHDR"))?;
                return Ok(metadata.finish(size, format));
            }
            _ => r.skip(u64::from(len) + 4)?,
        }
    }
    Err(InspectError::TooManyChunks)
}

#[cfg(test)]
mod tests {
    //! PNG の XMP 圧縮展開上限・gain map 警告と色宣言構造を検証する。
    use super::*;
    use std::io::Cursor;

    /// テスト用 PNG の IDAT 前後に iTXt を挿入する。
    fn insert_itxt(png: &mut Vec<u8>, payload: &[u8], after_idat: bool, bad_crc: bool) {
        let name = if after_idat { b"IEND" } else { b"IDAT" };
        let at = png.windows(4).position(|v| v == name).unwrap() - 4;
        let mut chunk = (payload.len() as u32).to_be_bytes().to_vec();
        chunk.extend_from_slice(b"iTXt");
        chunk.extend_from_slice(payload);
        let crc = crc32(b"iTXt", payload, None).unwrap() ^ u32::from(bad_crc);
        chunk.extend_from_slice(&crc.to_be_bytes());
        png.splice(at..at, chunk);
    }

    /// 指定した iTXt を持つテスト用 PNG を構築する。
    fn png_with_itxt(payload: &[u8], after_idat: bool, bad_crc: bool) -> Vec<u8> {
        let mut png = include_bytes!("../../../../../tests/fixtures/icc-absent.png").to_vec();
        insert_itxt(&mut png, payload, after_idat, bad_crc);
        png
    }

    /// Test case: Compressed XMP respects expanded and cumulative limits.
    #[test]
    fn compressed_xmp_respects_expanded_and_cumulative_limits() {
        use std::ffi::{c_int, c_ulong};
        extern "C" {
            /// テスト用 XMP の圧縮に使用する zlib API。
            fn compress2(
                dest: *mut u8,
                dest_len: *mut c_ulong,
                src: *const u8,
                src_len: c_ulong,
                level: c_int,
            ) -> c_int;
        }
        /// 指定展開サイズの圧縮 XMP テストデータを生成する。
        fn compressed_xmp(size: usize) -> Vec<u8> {
            let input = vec![b'x'; size];
            let mut output = vec![0; size + 100];
            let mut len = output.len() as c_ulong;
            assert_eq!(
                unsafe {
                    compress2(
                        output.as_mut_ptr(),
                        &mut len,
                        input.as_ptr(),
                        size as c_ulong,
                        6,
                    )
                },
                0
            );
            output.truncate(len as usize);
            let mut payload = b"XML:com.adobe.xmp\0\x01\0\0\0".to_vec();
            payload.extend_from_slice(&output);
            payload
        }
        let limit = super::super::super::icc::MAX_PROFILE_BYTES;
        let too_large = compressed_xmp(limit + 1);
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(&too_large, false, false))).unwrap(),
            PngColorHint::UnverifiedXmp
        );
        let partial = compressed_xmp(limit / 2 + 1);
        let mut png = png_with_itxt(&partial, false, false);
        insert_itxt(&mut png, &partial, true, false);
        assert_eq!(
            inspect_png_color(Cursor::new(png)).unwrap(),
            PngColorHint::UnverifiedXmp
        );
    }

    /// Test case: PNG XMP gain map and unverified metadata.
    #[test]
    fn png_xmp_gain_map_and_unverified_metadata() {
        let mut plain = b"XML:com.adobe.xmp\0\0\0\0\0".to_vec();
        plain.extend_from_slice(super::super::super::color_xmp::ADOBE_GAIN_MAP);
        for after in [false, true] {
            let png = png_with_itxt(&plain, after, false);
            assert_eq!(
                inspect_png_color(Cursor::new(png)).unwrap(),
                PngColorHint::HdrMetadata
            );
        }
        for identifier in [
            super::super::super::color_xmp::APPLE_GAIN_MAP,
            super::super::super::color_xmp::APPLE_XMP,
        ] {
            let mut apple = b"XML:com.adobe.xmp\0\0\0\0\0".to_vec();
            apple.extend_from_slice(identifier);
            assert_eq!(
                inspect_png_color(Cursor::new(png_with_itxt(&apple, false, false))).unwrap(),
                PngColorHint::HdrMetadata
            );
        }
        let mut compressed = b"XML:com.adobe.xmp\0\x01\0\0\0".to_vec();
        compressed.extend_from_slice(&[
            120, 156, 203, 40, 41, 41, 176, 210, 215, 207, 43, 214, 75, 76, 201, 79, 74, 213, 75,
            206, 207, 213, 207, 72, 41, 210, 77, 79, 204, 204, 211, 205, 77, 44, 208, 55, 212, 51,
            208, 7, 0, 247, 198, 12, 97,
        ]);
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(&compressed, true, false))).unwrap(),
            PngColorHint::HdrMetadata
        );
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(&plain, false, true))).unwrap(),
            PngColorHint::UnverifiedXmp
        );
        compressed.truncate(compressed.len() - 3);
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(&compressed, false, false))).unwrap(),
            PngColorHint::UnverifiedXmp
        );
        let ordinary = b"XML:com.adobe.xmp\0\0\0\0\0ordinary metadata";
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(ordinary, false, false))).unwrap(),
            PngColorHint::Unspecified
        );
        let oversized = vec![b'x'; super::super::super::icc::MAX_PROFILE_BYTES];
        let mut huge_xmp = b"XML:com.adobe.xmp\0\0\0\0\0".to_vec();
        huge_xmp.extend_from_slice(&oversized);
        assert_eq!(
            inspect_png_color(Cursor::new(png_with_itxt(&huge_xmp, false, false))).unwrap(),
            PngColorHint::UnverifiedXmp
        );
    }

    /// Test case: Structure validation skips ICC classification but rejects invalid sRGB.
    #[test]
    fn structure_validation_skips_icc_classification_but_rejects_invalid_srgb() {
        let png = include_bytes!("../../../../../tests/fixtures/icc-generated-lut.png");
        assert_eq!(
            inspect_png_color_impl(Cursor::new(png), None, false)
                .unwrap()
                .hint(),
            PngColorHint::RequiresConversion
        );
        assert_eq!(
            inspect_png_color_impl(Cursor::new(png), None, true)
                .unwrap()
                .hint(),
            PngColorHint::Srgb
        );

        let mut invalid = png.to_vec();
        let idat = invalid.windows(4).position(|v| v == b"IDAT").unwrap();
        // An sRGB chunk after IDAT is structurally invalid in both modes.
        let iend = invalid.windows(4).rposition(|v| v == b"IEND").unwrap() - 4;
        assert!(iend > idat);
        invalid.splice(
            iend..iend,
            [0, 0, 0, 1, b's', b'R', b'G', b'B', 0, 0, 0, 0, 0],
        );
        assert!(validate_png_color_structure(Cursor::new(&invalid), None).is_err());
        assert!(inspect_png_color_cancelable(Cursor::new(&invalid), None).is_err());
    }
}
