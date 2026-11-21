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
#[derive(Clone, Debug, Eq, PartialEq)]
pub struct ImageInfo {
    pub size: Size,
    pub format: Format,
    pub orientation: Orientation,
    /// EXIF ColorSpace。解析不能の場合は `Err(())`。
    pub exif_color: Result<Option<u16>, ()>,
    pub warnings: Vec<Warning>,
}
#[derive(Debug)]
pub enum InspectError {
    Io(io::Error),
    Invalid(&'static str),
    Unsupported(&'static str),
    TooManyChunks,
}
impl From<io::Error> for InspectError {
    fn from(e: io::Error) -> Self {
        Self::Io(e)
    }
}
impl std::fmt::Display for InspectError {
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

struct Reader<'a, R> {
    inner: R,
    length: u64,
    cancel: Option<&'a crate::CancelToken>,
}
impl<R: Read + Seek> Reader<'_, R> {
    fn check_cancel(&self) -> Result<(), InspectError> {
        check_cancel(self.cancel).map_err(InspectError::Io)
    }
    fn bytes<const N: usize>(&mut self) -> Result<[u8; N], InspectError> {
        self.check_cancel()?;
        let mut bytes = [0; N];
        self.inner.read_exact(&mut bytes)?;
        Ok(bytes)
    }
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
    fn finish(self, size: Size, format: Format) -> ImageInfo {
        ImageInfo {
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
pub fn inspect<R: Read + Seek>(input: R) -> Result<ImageInfo, InspectError> {
    inspect_cancelable(input, None)
}

pub(crate) fn check_cancel(cancel: Option<&crate::CancelToken>) -> io::Result<()> {
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"))
    } else {
        Ok(())
    }
}

pub(crate) fn into_io_error(error: InspectError) -> io::Error {
    match error {
        InspectError::Io(error) if error.kind() == io::ErrorKind::Interrupted => error,
        other => io::Error::new(io::ErrorKind::InvalidData, other),
    }
}

pub(crate) fn inspect_cancelable<R: Read + Seek>(
    mut input: R,
    cancel: Option<&crate::CancelToken>,
) -> Result<ImageInfo, InspectError> {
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
pub use png::{inspect_png_color, PngColorHint};
pub(crate) use png::{inspect_png_color_details, validate_png_color_structure};
pub(crate) use tiff::{parse_exif_color, parse_tiff};

#[cfg(test)]
mod cancellation_tests {
    use super::*;
    use std::io::Cursor;

    struct CancellingReader {
        input: Cursor<Vec<u8>>,
        token: crate::CancelToken,
        reads: usize,
    }
    impl Read for CancellingReader {
        fn read(&mut self, output: &mut [u8]) -> io::Result<usize> {
            self.reads += 1;
            if self.reads == 8 {
                self.token.cancel();
            }
            self.input.read(output)
        }
    }
    impl Seek for CancellingReader {
        fn seek(&mut self, position: SeekFrom) -> io::Result<u64> {
            self.input.seek(position)
        }
    }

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
        assert_eq!(into_io_error(error).kind(), io::ErrorKind::Interrupted);
    }
}
