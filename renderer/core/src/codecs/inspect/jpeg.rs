//! JPEG のフレーム・走査ヘッダーと EXIF メタデータの制限付き解析。

use super::*;

/// JPEG の最初の走査ヘッダーまで解析し、寸法・形式・EXIF を返す。
pub(super) fn jpeg<R: Read + Seek>(r: &mut Reader<R>) -> Result<DecodeInfo, InspectError> {
    if r.bytes::<2>()? != [0xff, 0xd8] {
        return Err(InspectError::Invalid("missing SOI"));
    }
    let mut metadata = Metadata::default();
    let mut frame: Option<(Size, bool, u8)> = None;
    for _ in 0..MAX_CHUNKS {
        if r.bytes::<1>()?[0] != 0xff {
            return Err(InspectError::Invalid("expected JPEG marker"));
        }
        let marker = loop {
            let b = r.bytes::<1>()?[0];
            if b != 0xff {
                break b;
            }
        };
        if marker == 0 || marker == 0xd8 || (0xd0..=0xd9).contains(&marker) {
            return Err(InspectError::Invalid("unexpected JPEG marker"));
        }
        if marker == 0x01 {
            continue;
        }
        let len = u16::from_be_bytes(r.bytes::<2>()?);
        if len < 2 {
            return Err(InspectError::Invalid("invalid JPEG segment length"));
        }
        let payload = usize::from(len - 2);
        match marker {
            0xe1 => {
                let mut data = vec![0; payload];
                r.inner.read_exact(&mut data)?;
                if data.starts_with(b"Exif\0\0") {
                    metadata.exif(Some(&data[6..]), true);
                }
            }
            0xc0..=0xcf if !matches!(marker, 0xc4 | 0xc8 | 0xcc) => {
                if frame.is_some() || payload < 6 {
                    return Err(InspectError::Invalid("invalid JPEG frame"));
                }
                if !matches!(marker, 0xc0..=0xc2) {
                    return Err(InspectError::Unsupported("JPEG encoding"));
                }
                let d = r.bytes::<6>()?;
                let components = d[5];
                if d[0] != 8 || !matches!(components, 1 | 3) {
                    return Err(InspectError::Unsupported("JPEG precision or components"));
                }
                if payload != 6 + usize::from(components) * 3 {
                    return Err(InspectError::Invalid("JPEG frame length"));
                }
                let w = u16::from_be_bytes([d[3], d[4]]);
                let h = u16::from_be_bytes([d[1], d[2]]);
                let size = Size::new(u64::from(w), u64::from(h))
                    .map_err(|_| InspectError::Invalid("zero dimensions"))?;
                r.skip((payload - 6) as u64)?;
                frame = Some((size, marker == 0xc2, components));
            }
            0xda => {
                let (size, progressive, components) =
                    frame.ok_or(InspectError::Invalid("missing JPEG frame"))?;
                if payload < 1 {
                    return Err(InspectError::Invalid("short JPEG scan"));
                }
                let n = r.bytes::<1>()?[0];
                if n == 0 || n > components || payload != 1 + usize::from(n) * 2 + 3 {
                    return Err(InspectError::Invalid("invalid JPEG scan length"));
                }
                r.skip((payload - 1) as u64)?;
                return Ok(metadata.finish(
                    size,
                    Format::Jpeg {
                        progressive,
                        multiple_scans: progressive || n < components,
                        components,
                    },
                ));
            }
            _ => r.skip(payload as u64)?,
        }
    }
    Err(InspectError::TooManyChunks)
}
