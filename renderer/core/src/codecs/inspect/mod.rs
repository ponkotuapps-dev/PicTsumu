//! Bounded header/metadata inspection; this does not validate compressed pixels.
use crate::image::{Orientation, Size};
use std::io::{self, Read, Seek, SeekFrom};

const MAX_EXIF_BYTES: u32 = 1024 * 1024;
const MAX_CHUNKS: usize = 65_536;
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Format {
    Png {
        bit_depth: u8,
        color_type: u8,
        interlaced: bool,
    },
    Jpeg {
        progressive: bool,
        multiple_scans: bool,
        components: u8,
    },
}
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Warning {
    InvalidExif,
    MultipleExif,
    ExifTooLarge,
}
/// デコーダー内部で使用するヘッダー検査結果。
#[derive(Clone, Debug, Eq, PartialEq)]
pub(super) struct DecodeInfo {
    /// 回転適用前の符号化画像の寸法。
    pub size: Size,
    pub format: Format,
    pub orientation: Orientation,
    /// EXIF ColorSpace。解析不能の場合は `Err(())`。
    pub exif_color: Result<Option<u16>, ()>,
    pub warnings: Vec<Warning>,
}
/// 画像メタデータの検査失敗。中止は I/O エラーとして保持する。
#[derive(Debug)]
pub enum InspectError {
    Io(io::Error),
    Invalid(&'static str),
    Unsupported(&'static str),
    TooManyChunks,
}
impl From<io::Error> for InspectError {
    /// I/O エラーを検査エラーに変換する。
    fn from(e: io::Error) -> Self {
        Self::Io(e)
    }
}
impl std::fmt::Display for InspectError {
    /// 検査エラーの種別と詳細を表示する。
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::Io(e) => write!(f, "I/O: {e}"),
            Self::Invalid(s) => write!(f, "invalid image: {s}"),
            Self::Unsupported(s) => write!(f, "unsupported image: {s}"),
            Self::TooManyChunks => write!(f, "too many image chunks"),
        }
    }
}
impl std::error::Error for InspectError {}

impl InspectError {
    /// 中止エラーを保持し、それ以外の検査失敗を InvalidData に変換する。
    pub(crate) fn into_io_error(self) -> io::Error {
        match self {
            InspectError::Io(error) if error.kind() == io::ErrorKind::Interrupted => error,
            other => io::Error::new(io::ErrorKind::InvalidData, other),
        }
    }
}

struct Reader<'a, R> {
    inner: R,
    length: u64,
    cancel: Option<&'a crate::CancelToken>,
}
impl<R: Read + Seek> Reader<'_, R> {
    /// 中止済みのトークンに対して Interrupted エラーを返す。
    fn check_cancel(&self) -> Result<(), InspectError> {
        check_cancel(self.cancel).map_err(InspectError::Io)
    }
    /// 固定長のバイト列を中止確認後に読み取る。
    fn bytes<const N: usize>(&mut self) -> Result<[u8; N], InspectError> {
        self.check_cancel()?;
        let mut bytes = [0; N];
        self.inner.read_exact(&mut bytes)?;
        Ok(bytes)
    }
    /// 入力の長さを超えない範囲だけをシークで読み飛ばす。
    fn skip(&mut self, count: u64) -> Result<(), InspectError> {
        self.check_cancel()?;
        let pos = self.inner.stream_position()?;
        let end = pos
            .checked_add(count)
            .filter(|end| *end <= self.length)
            .ok_or(InspectError::Invalid("truncated segment"))?;
        self.inner.seek(SeekFrom::Start(end))?;
        Ok(())
    }
}
#[derive(Default)]
struct Metadata {
    orientation: Option<Orientation>,
    seen: bool,
    ambiguous: bool,
    warnings: Vec<Warning>,
    exif_color: Option<Result<Option<u16>, ()>>,
}
impl Metadata {
    /// EXIF の重複・CRC・容量・内容を検査してメタデータと警告を更新する。
    fn exif(&mut self, data: Option<&[u8]>, crc_ok: bool) {
        if self.seen {
            self.orientation = None;
            self.ambiguous = true;
            self.exif_color = Some(Err(()));
            if !self.warnings.contains(&Warning::MultipleExif) {
                self.warnings.push(Warning::MultipleExif);
            }
            return;
        }
        self.seen = true;
        if !crc_ok {
            self.warnings.push(Warning::InvalidExif);
            return;
        }
        let Some(data) = data else {
            self.warnings.push(Warning::ExifTooLarge);
            return;
        };
        match parse_tiff(data) {
            Ok(value) => self.orientation = value,
            Err(()) => self.warnings.push(Warning::InvalidExif),
        }
        self.exif_color = Some(parse_exif_color(data));
    }
    /// メタデータを確定し、曖昧な向きは正立として画像情報を返す。
    fn finish(self, size: Size, format: Format) -> DecodeInfo {
        DecodeInfo {
            size,
            format,
            orientation: if self.ambiguous {
                Orientation::Normal
            } else {
                self.orientation.unwrap_or(Orientation::Normal)
            },
            exif_color: self.exif_color.unwrap_or(Ok(None)),
            warnings: self.warnings,
        }
    }
}

/// Inspects seekable input without loading the file or raster into memory.
/// PNG validates IHDR/eXIf CRCs, but skips IDAT CRCs and does not decode pixels.
/// JPEG stops after the first SOS header; later metadata/scans are not inspected.
#[cfg(test)]
fn inspect<R: Read + Seek>(input: R) -> Result<DecodeInfo, InspectError> {
    inspect_cancelable(input, None)
}

/// 中止済みのトークンに対して Interrupted エラーを返す。
pub(crate) fn check_cancel(cancel: Option<&crate::CancelToken>) -> io::Result<()> {
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
    } else {
        Ok(())
    }
}

/// PNG または JPEG のヘッダーを中止可能な形で検査する。
pub(super) fn inspect_cancelable<R: Read + Seek>(
    mut input: R,
    cancel: Option<&crate::CancelToken>,
) -> Result<DecodeInfo, InspectError> {
    check_cancel(cancel)?;
    let length = input.seek(SeekFrom::End(0))?;
    input.seek(SeekFrom::Start(0))?;
    let mut reader = Reader {
        inner: input,
        length,
        cancel,
    };
    let mut signature = [0; 8];
    if length < 2 {
        return Err(InspectError::Invalid("missing signature"));
    }
    let prefix = (length.min(8)) as usize;
    reader.inner.read_exact(&mut signature[..prefix])?;
    reader.inner.seek(SeekFrom::Start(0))?;
    if signature == *b"\x89PNG\r\n\x1a\n" {
        png::png(&mut reader)
    } else if signature[..2] == [0xff, 0xd8] {
        jpeg::jpeg(&mut reader)
    } else {
        Err(InspectError::Unsupported("expected PNG or JPEG"))
    }
}
/// PNG チャンク種別と内容の CRC32 を中止確認付きで計算する。
fn crc32(
    kind: &[u8],
    data: &[u8],
    cancel: Option<&crate::CancelToken>,
) -> Result<u32, InspectError> {
    let mut crc = !0_u32;
    for chunk in [kind, data]
        .into_iter()
        .flat_map(|bytes| bytes.chunks(4096))
    {
        check_cancel(cancel)?;
        for &byte in chunk {
            crc ^= u32::from(byte);
            for _ in 0..8 {
                crc = (crc >> 1) ^ (0xedb88320 & 0_u32.wrapping_sub(crc & 1));
            }
        }
    }
    Ok(!crc)
}

mod jpeg;
mod png;
mod tiff;
pub(crate) mod webp;
pub(crate) use png::inspect_png_color_details;
#[cfg(test)]
use png::{inspect_png_color, PngColorHint};
pub(crate) use tiff::{parse_exif_color, parse_tiff};

#[cfg(test)]
mod cancellation_tests {
    //! 画像チャンク走査中の中止がエラー種別を保持して伝わることを検証する。
    use super::*;
    use std::io::Cursor;

    struct CancellingReader {
        input: Cursor<Vec<u8>>,
        token: crate::CancelToken,
        reads: usize,
    }
    impl Read for CancellingReader {
        /// テスト用入力を読み取り、指定回数の読み取り時に中止を要求する。
        fn read(&mut self, output: &mut [u8]) -> io::Result<usize> {
            self.reads += 1;
            if self.reads == 8 {
                self.token.cancel();
            }
            self.input.read(output)
        }
    }
    impl Seek for CancellingReader {
        /// テスト用入力の位置を変更する。
        fn seek(&mut self, position: SeekFrom) -> io::Result<u64> {
            self.input.seek(position)
        }
    }

    /// Test case: Cancellation interrupts metadata chunk scan.
    #[test]
    fn cancellation_interrupts_metadata_chunk_scan() {
        let token = crate::CancelToken::new();
        let mut data = b"\x89PNG\r\n\x1a\n".to_vec();
        for kind in [b"IHDR", b"tEXt", b"tEXt", b"tEXt", b"IDAT", b"IEND"] {
            data.extend_from_slice(&0_u32.to_be_bytes());
            data.extend_from_slice(kind);
            data.extend_from_slice(&[0; 4]);
        }
        let reader = CancellingReader {
            input: Cursor::new(data),
            token: token.clone(),
            reads: 0,
        };
        let error = png::inspect_png_color_cancelable(reader, Some(&token)).unwrap_err();
        assert!(token.is_cancelled());
        assert_eq!(error.into_io_error().kind(), io::ErrorKind::Interrupted);
    }
}

#[cfg(test)]
mod image_metadata_tests;
#[cfg(test)]
mod tests;
