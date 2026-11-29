//! WebP RIFF と EXIF の検査。
use crate::image::Orientation;
use std::{
    fs::File,
    io::{self, Read, Seek, SeekFrom},
};

// WebPIAppend can retain compressed input in addition to libwebp's decoded
// pixels and output buffer. This limits the former, not the total peak RSS.
/// libwebp が内部保持し得る圧縮入力のファイルサイズ上限。
pub(crate) const MAX_INPUT_BYTES: u64 = 1024 * 1024 * 1024;
/// 一度に解析する EXIF チャンクのバイト数上限。
const MAX_EXIF_BYTES: u32 = 1024 * 1024;

/// 不正な WebP データを表すエラーを作る。
fn bad(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::InvalidData, message)
}
/// 非対応の WebP 入力を表すエラーを作る。
fn unsupported(message: &'static str) -> io::Error {
    io::Error::new(io::ErrorKind::Unsupported, message)
}

/// RIFF チャンクを走査し、元画像の幅・高さと EXIF 方向を取得する。
///
/// 非画像チャンクはシークで飛ばし、EXIF はサイズを制限して読み込む。
/// アニメーション、重複・過大な EXIF、不正な寸法や切れたチャンクは拒否する。
pub(crate) struct WebPHeader {
    pub width: u32,
    pub height: u32,
    pub orientation: Orientation,
    pub exif_color: Result<Option<u16>, ()>,
}

/// WebP ファイルの RIFF 構造と寸法・向きを中止可能な形で検査する。
pub(crate) fn header(input: &File, cancel: Option<&crate::CancelToken>) -> io::Result<WebPHeader> {
    super::check_cancel(cancel)?;
    let mut file = input.try_clone()?;
    let length = file.metadata()?.len();
    if length > MAX_INPUT_BYTES {
        return Err(unsupported("WebP compressed input exceeds 1 GiB limit"));
    }
    file.seek(SeekFrom::Start(0))?;
    let mut riff = [0; 12];
    file.read_exact(&mut riff)?;
    if &riff[..4] != b"RIFF" || &riff[8..] != b"WEBP" {
        return Err(bad("invalid WebP signature"));
    }
    let end = u64::from(u32::from_le_bytes(riff[4..8].try_into().unwrap())) + 8;
    if end < 12 || end > length {
        return Err(bad("truncated WebP RIFF"));
    }
    let mut dimensions = None;
    let mut image_seen = false;
    let mut exif_seen = false;
    let mut orientation = Orientation::Normal;
    let mut exif_color = Ok(None);
    for _ in 0..65_536 {
        super::check_cancel(cancel)?;
        let pos = file.stream_position()?;
        if pos == end {
            return if image_seen {
                dimensions
                    .map(|(width, height)| WebPHeader {
                        width,
                        height,
                        orientation,
                        exif_color,
                    })
                    .ok_or_else(|| bad("missing WebP dimensions"))
            } else {
                Err(bad("missing WebP image"))
            };
        }
        if end - pos < 8 {
            return Err(bad("truncated WebP chunk"));
        }
        let mut chunk = [0; 8];
        file.read_exact(&mut chunk)?;
        let len = u32::from_le_bytes(chunk[4..].try_into().unwrap());
        let next = pos + 8 + u64::from(len) + u64::from(len & 1);
        if next > end {
            return Err(bad("truncated WebP chunk"));
        }
        match &chunk[..4] {
            b"VP8X" => {
                if len != 10 || dimensions.is_some() || image_seen {
                    return Err(bad("invalid WebP extended header"));
                }
                let mut data = [0; 10];
                file.read_exact(&mut data)?;
                if data[0] & 2 != 0 {
                    return Err(unsupported("animated WebP is unsupported"));
                }
                let w =
                    1 + u32::from(data[4]) + (u32::from(data[5]) << 8) + (u32::from(data[6]) << 16);
                let h =
                    1 + u32::from(data[7]) + (u32::from(data[8]) << 8) + (u32::from(data[9]) << 16);
                if w > 16384 || h > 16384 {
                    return Err(unsupported("WebP dimensions exceed decoder limit"));
                }
                dimensions = Some((w, h));
            }
            b"VP8 " | b"VP8L" => {
                if image_seen {
                    return Err(bad("multiple WebP images"));
                }
                image_seen = true;
                let (w, h) = if &chunk[..4] == b"VP8L" {
                    if len < 5 {
                        return Err(bad("truncated WebP lossless header"));
                    }
                    let mut b = [0; 5];
                    file.read_exact(&mut b)?;
                    if b[0] != 0x2f || b[4] & 0xe0 != 0 {
                        return Err(bad("invalid WebP lossless header"));
                    }
                    let bits = u32::from_le_bytes(b[1..5].try_into().unwrap());
                    (1 + (bits & 0x3fff), 1 + ((bits >> 14) & 0x3fff))
                } else {
                    if len < 10 {
                        return Err(bad("truncated WebP lossy header"));
                    }
                    let mut b = [0; 10];
                    file.read_exact(&mut b)?;
                    if b[0] & 1 != 0 || b[3..6] != [0x9d, 0x01, 0x2a] {
                        return Err(bad("invalid WebP lossy header"));
                    }
                    (
                        u32::from(u16::from_le_bytes([b[6], b[7]]) & 0x3fff),
                        u32::from(u16::from_le_bytes([b[8], b[9]]) & 0x3fff),
                    )
                };
                if w == 0 || h == 0 || dimensions.is_some_and(|size| size != (w, h)) {
                    return Err(bad("invalid WebP image dimensions"));
                }
                dimensions = Some((w, h));
            }
            b"EXIF" => {
                if exif_seen || len > MAX_EXIF_BYTES {
                    return Err(unsupported("ambiguous or oversized WebP EXIF"));
                }
                exif_seen = true;
                let mut data = vec![0; len as usize];
                file.read_exact(&mut data)?;
                let tiff = data.strip_prefix(b"Exif\0\0").unwrap_or(&data);
                orientation = crate::codecs::inspect::parse_tiff(tiff)
                    .map_err(|_| bad("invalid WebP EXIF"))?
                    .unwrap_or(Orientation::Normal);
                exif_color = crate::codecs::inspect::parse_exif_color(tiff);
            }
            b"ANIM" | b"ANMF" => return Err(unsupported("animated WebP is unsupported")),
            _ => {}
        }
        file.seek(SeekFrom::Start(next))?;
    }
    Err(bad("too many WebP chunks"))
}
