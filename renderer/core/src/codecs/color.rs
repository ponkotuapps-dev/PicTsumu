//! 色メタデータをサイズ制限付きで走査し、変換しないことを通知する。
use std::{
    fs::File,
    io::{self, BufRead, BufReader, Read, Seek, SeekFrom},
};

const MAX_CHUNKS: usize = 65_536;
const ICC_WARNING: &str =
    "Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged";
const HDR_WARNING: &str = "JPEG may contain an HDR gain map; HDR is not reproduced";

/// 色宣言を検査して保守的に警告する。ICC の判定には展開・数値比較を行うが、画像の画素は変換しない。
pub(crate) fn color_warnings(
    input: &File,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<Vec<&'static str>> {
    super::inspect::check_cancel(cancel)?;
    let mut file = input.try_clone()?;
    file.seek(SeekFrom::Start(0))?;
    let mut magic = [0; 12];
    let mut count = 0;
    while count < magic.len() {
        match file.read(&mut magic[count..]) {
            Ok(0) => break,
            Ok(n) => count += n,
            Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
            Err(error) => return Err(error),
        }
    }
    let mut warnings = Vec::new();
    let color = if count >= 8 && magic[..8] == *b"\x89PNG\r\n\x1a\n" {
        let details = super::inspect::inspect_png_color_details(file.try_clone()?, cancel)
            .map_err(super::inspect::InspectError::into_io_error)?;
        if details.color_unsupported {
            warnings.push("PNG has an unsupported color profile; RGB values are unchanged");
        }
        if details.hdr {
            warnings.push(
                "PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged",
            );
        }
        if details.xmp_unverified {
            warnings.push("PNG XMP cannot be fully inspected; HDR may not be reproduced");
        }
        Some(
            super::inspect::inspect_cancelable(file.try_clone()?, cancel)
                .map_err(super::inspect::InspectError::into_io_error)?
                .exif_color,
        )
    } else if count >= 2 && magic[..2] == [0xff, 0xd8] {
        let (icc, gain_map, xmp_unknown) = jpeg_metadata(&mut file, cancel)?;
        if icc == Some(false) {
            warnings.push(ICC_WARNING);
        }
        if gain_map {
            warnings.push(HDR_WARNING);
        }
        if xmp_unknown {
            warnings.push("JPEG extended XMP cannot be fully inspected; HDR may not be reproduced");
        }
        Some(
            super::inspect::inspect_cancelable(file.try_clone()?, cancel)
                .map_err(super::inspect::InspectError::into_io_error)?
                .exif_color,
        )
    } else if count >= 12 && &magic[..4] == b"RIFF" && &magic[8..12] == b"WEBP" {
        let (icc, gain_map) = webp_metadata(&mut file, cancel)?;
        if icc == Some(false) {
            warnings.push(ICC_WARNING);
        }
        if gain_map {
            warnings.push("WebP XMP may describe an HDR gain map; HDR is not reproduced");
        }
        Some(super::inspect::webp::header(&file, cancel)?.exif_color)
    } else {
        None
    };
    match color {
        Some(Ok(Some(1))) | Some(Ok(None)) | None => {}
        Some(Ok(Some(_))) => {
            warnings.push("EXIF color space is not sRGB; RGB values are unchanged")
        }
        Some(Err(())) => {
            warnings.push("EXIF color space cannot be verified; RGB values are unchanged")
        }
    }
    Ok(warnings)
}

// Locate the next marker without decompressing entropy-coded data. FF00 is
// a stuffed data byte and FFD0..FFD7 are restart markers, not scan boundaries.
/// JPEG エントロピー符号化データを走査し、パディングと再開始マーカーを除いて次のマーカーを探す。
fn next_scan_marker<R: BufRead>(
    reader: &mut R,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<u8> {
    let mut saw_ff = false;
    loop {
        super::inspect::check_cancel(cancel)?;
        let data = reader.fill_buf()?;
        if data.is_empty() {
            return Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "truncated JPEG scan",
            ));
        }
        let mut consumed = 0;
        let mut marker = None;
        for &byte in data {
            consumed += 1;
            if saw_ff {
                match byte {
                    0xff => continue,
                    0x00 | 0xd0..=0xd7 => saw_ff = false,
                    _ => {
                        marker = Some(byte);
                        break;
                    }
                }
            } else if byte == 0xff {
                saw_ff = true;
            }
        }
        reader.consume(consumed);
        if let Some(marker) = marker {
            return Ok(marker);
        }
    }
}

/// JPEG の ICC 断片・XMP・EXIF を走査し、後続スキャンのメタデータも解析する。
fn jpeg_metadata(
    file: &mut File,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<(Option<bool>, bool, bool)> {
    let length = file.metadata()?.len();
    let mut reader = BufReader::new(file);
    reader.seek(SeekFrom::Start(2))?;
    let mut icc = super::icc::JpegProfile::default();
    let mut gain_map = false;
    let mut extended = super::color_xmp::ExtendedXmp::default();
    let mut in_scan = false;
    for _ in 0..MAX_CHUNKS {
        super::inspect::check_cancel(cancel)?;
        let marker = if in_scan {
            next_scan_marker(&mut reader, cancel)?
        } else {
            let mut b = [0; 1];
            reader.read_exact(&mut b)?;
            if b[0] != 0xff {
                return Err(io::Error::new(
                    io::ErrorKind::InvalidData,
                    "invalid JPEG marker",
                ));
            }
            loop {
                super::inspect::check_cancel(cancel)?;
                reader.read_exact(&mut b)?;
                if b[0] != 0xff {
                    break b[0];
                }
            }
        };
        if marker == 0xd9 {
            let (extended_gain_map, uncertain) = extended.finish(cancel)?;
            return Ok((
                icc.is_srgb(cancel)?,
                gain_map || extended_gain_map,
                uncertain,
            ));
        }
        if marker == 0x01 || (0xd0..=0xd7).contains(&marker) {
            continue;
        }
        if marker == 0x00 || marker == 0xd8 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "invalid JPEG marker",
            ));
        }
        let mut size = [0; 2];
        reader.read_exact(&mut size)?;
        let size = u16::from_be_bytes(size);
        if size < 2 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "invalid JPEG segment",
            ));
        }
        let payload = u64::from(size - 2);
        let pos = reader.stream_position()?;
        let end = pos
            .checked_add(payload)
            .filter(|end| *end <= length)
            .ok_or_else(|| io::Error::new(io::ErrorKind::InvalidData, "truncated JPEG segment"))?;
        if marker == 0xe2 && payload >= 12 {
            const ISO_GAIN_MAP: &[u8] = b"urn:iso:std:iso:ts:21496:-1\0";
            let mut identifier = [0; 28];
            let count = (payload as usize).min(identifier.len());
            reader.read_exact(&mut identifier[..count])?;
            if identifier[..count].starts_with(b"ICC_PROFILE\0") {
                reader.seek(SeekFrom::Start(pos))?;
                let mut data = vec![0; payload as usize];
                reader.read_exact(&mut data)?;
                icc.push(&data);
            }
            gain_map |= identifier[..count].starts_with(ISO_GAIN_MAP);
        } else if marker == 0xe1 {
            let mut data = vec![0; payload as usize];
            reader.read_exact(&mut data)?;
            extended.push(&data);
            const XMP: &[u8] = b"http://ns.adobe.com/xap/1.0/\0";
            if let Some(packet) = data.strip_prefix(XMP) {
                extended.record_references(packet);
            }
            gain_map |= data.starts_with(XMP) && super::color_xmp::contains_gain_map(&data);
        }
        reader.seek(SeekFrom::Start(end))?;
        if marker == 0xda {
            in_scan = true;
        }
    }
    Err(io::Error::new(
        io::ErrorKind::InvalidData,
        "too many JPEG segments",
    ))
}

/// WebP の ICC チャンクを上限と中止条件を確認しながら読み取る。
fn read_webp_profile(
    reader: &mut impl Read,
    size: usize,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<Vec<u8>> {
    let mut data = vec![0; size];
    for part in data.chunks_mut(16 * 1024) {
        super::inspect::check_cancel(cancel)?;
        reader.read_exact(part)?;
    }
    super::inspect::check_cancel(cancel)?;
    Ok(data)
}

/// RIFF チャンクから WebP の ICC と HDR XMP の情報を調べる。
fn webp_metadata(
    file: &mut File,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<(Option<bool>, bool)> {
    if file.metadata()?.len() > super::inspect::webp::MAX_INPUT_BYTES {
        return Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "WebP compressed input exceeds 1 GiB limit",
        ));
    }
    file.seek(SeekFrom::Start(4))?;
    let mut size = [0; 4];
    file.read_exact(&mut size)?;
    let end = u64::from(u32::from_le_bytes(size)) + 8;
    if end < 12 || end > file.metadata()?.len() {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "invalid WebP size",
        ));
    }
    file.seek(SeekFrom::Start(12))?;
    let mut icc = None;
    let mut gain_map = false;
    for _ in 0..MAX_CHUNKS {
        super::inspect::check_cancel(cancel)?;
        let pos = file.stream_position()?;
        if pos == end {
            return Ok((icc, gain_map));
        }
        if end - pos < 8 {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "truncated WebP chunk",
            ));
        }
        let mut header = [0; 8];
        file.read_exact(&mut header)?;
        let size = u64::from(u32::from_le_bytes(header[4..].try_into().unwrap()));
        let next = pos + 8 + size + (size & 1);
        if next > end {
            return Err(io::Error::new(
                io::ErrorKind::InvalidData,
                "truncated WebP chunk",
            ));
        }
        if &header[..4] == b"ICCP" {
            let srgb = if size <= super::icc::MAX_PROFILE_BYTES as u64 {
                let data = read_webp_profile(file, size as usize, cancel)?;
                super::icc::is_srgb_cancelable(&data, cancel)?
            } else {
                false
            };
            icc = Some(icc.unwrap_or(true) && srgb);
        } else if &header[..4] == b"XMP " {
            gain_map |= webp_xmp_has_gain_map(file, size, cancel)?;
        }
        file.seek(SeekFrom::Start(next))?;
    }
    Err(io::Error::new(
        io::ErrorKind::InvalidData,
        "too many WebP chunks",
    ))
}

// Scan XMP incrementally, including a namespace split across read boundaries.
// The byte search is deliberately conservative; it does not validate XML.
/// WebP XMP を逐次読み込み、バッファ境界をまたぐ gain map の識別子も検出する。
fn webp_xmp_has_gain_map(
    file: &mut impl Read,
    mut remaining: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<bool> {
    let mut buffer = [0u8; 16 * 1024 + super::color_xmp::MAX_GAIN_MAP_LEN - 1];
    let mut prefix = 0;
    let mut found = false;
    while remaining > 0 {
        super::inspect::check_cancel(cancel)?;
        let count = remaining.min(16 * 1024) as usize;
        file.read_exact(&mut buffer[prefix..prefix + count])?;
        let total = prefix + count;
        found |= super::color_xmp::contains_gain_map(&buffer[..total]);
        prefix = total.min(super::color_xmp::MAX_GAIN_MAP_LEN - 1);
        buffer.copy_within(total - prefix..total, 0);
        remaining -= count as u64;
    }
    Ok(found)
}

#[cfg(test)]
mod jpeg_scan_tests {
    //! JPEG のエントロピーデータ走査と後続メタデータ検出・中止を検証する。
    use super::*;
    use std::io::{Cursor, Write};

    /// Test case: Scans stuffed bytes restart markers and later metadata.
    #[test]
    fn scans_stuffed_bytes_restart_markers_and_later_metadata() {
        let path =
            std::env::temp_dir().join(format!("pictsumu-jpeg-markers-{}", std::process::id()));
        let mut data = vec![0xff, 0xd8, 0xff, 0xda, 0, 2, 1, 0xff, 0, 0xff, 0xd0, 2];
        let xmp = b"http://ns.adobe.com/xap/1.0/\0http://ns.adobe.com/hdr-gain-map/1.0/";
        data.extend([0xff, 0xe1]);
        data.extend(((xmp.len() + 2) as u16).to_be_bytes());
        data.extend(xmp);
        data.extend([0xff, 0xda, 0, 2, 3, 0xff, 0xd9]);
        let mut file = File::create(&path).unwrap();
        file.write_all(&data).unwrap();
        drop(file);
        let mut file = File::open(&path).unwrap();
        assert_eq!(jpeg_metadata(&mut file, None).unwrap(), (None, true, false));
        drop(file);
        std::fs::remove_file(path).unwrap();
    }

    /// Test case: Detects Apple gain map in primary XMP.
    #[test]
    fn detects_apple_gain_map_in_primary_xmp() {
        let path = std::env::temp_dir().join(format!("pictsumu-apple-xmp-{}", std::process::id()));
        let mut data = vec![0xff, 0xd8, 0xff, 0xe1];
        let payload = b"http://ns.adobe.com/xap/1.0/\0urn:com:apple:photo:2020:aux:hdrgainmap";
        data.extend(((payload.len() + 2) as u16).to_be_bytes());
        data.extend(payload);
        data.extend([0xff, 0xd9]);
        std::fs::write(&path, data).unwrap();
        let mut file = File::open(&path).unwrap();
        assert_eq!(jpeg_metadata(&mut file, None).unwrap(), (None, true, false));
        drop(file);
        std::fs::remove_file(path).unwrap();
    }

    /// Test case: Marker split at buffer boundary is detected.
    #[test]
    fn marker_split_at_buffer_boundary_is_detected() {
        let path =
            std::env::temp_dir().join(format!("pictsumu-jpeg-boundary-{}", std::process::id()));
        let mut data = vec![0; 8192];
        data[8191] = 0xff;
        data.extend([0x00, 0xff, 0xd1, 0xff, 0xd9]);
        std::fs::write(&path, data).unwrap();
        let mut file = File::open(&path).unwrap();
        let mut reader = BufReader::new(&mut file);
        assert_eq!(next_scan_marker(&mut reader, None).unwrap(), 0xd9);
        drop(reader);
        drop(file);
        std::fs::remove_file(path).unwrap();
    }

    /// Test case: Cancellation interrupts entropy scan after reading a buffer.
    #[test]
    fn cancellation_interrupts_entropy_scan_after_reading_a_buffer() {
        struct CancelAfterRead<'a> {
            input: Cursor<&'a [u8]>,
            token: &'a crate::CancelToken,
            reads: usize,
        }
        impl Read for CancelAfterRead<'_> {
            /// テスト用の読み取りを委譲し、所定のタイミングで中止を通知する。
            fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
                let n = self.input.read(buf)?;
                self.reads += 1;
                self.token.cancel();
                Ok(n)
            }
        }
        let token = crate::CancelToken::new();
        let bytes = vec![0x42; 1024];
        let input = CancelAfterRead {
            input: Cursor::new(&bytes),
            token: &token,
            reads: 0,
        };
        let mut reader = BufReader::with_capacity(64, input);
        let error = next_scan_marker(&mut reader, Some(&token)).unwrap_err();
        assert_eq!(error.kind(), io::ErrorKind::Interrupted);
        assert_eq!(reader.get_ref().reads, 1);
        assert_eq!(reader.get_ref().input.position(), 64);
    }

    /// Run explicitly against a prepared JPEG; excluded from ordinary tests.
    #[cfg(target_os = "linux")]
    #[test]
    #[ignore = "profiles a caller-supplied JPEG and may read a very large file"]
    fn profile_jpeg_metadata_scan() {
        /// テスト用の観測カウンターを取得する。
        fn counters() -> std::collections::BTreeMap<String, u64> {
            std::fs::read_to_string("/proc/self/io")
                .unwrap()
                .lines()
                .filter_map(|line| {
                    let (name, value) = line.split_once(':')?;
                    Some((name.to_string(), value.trim().parse().ok()?))
                })
                .collect()
        }
        let path =
            std::env::var_os("PICTSUMU_PROFILE_JPEG").expect("PICTSUMU_PROFILE_JPEG is required");
        let mut file = File::open(path).unwrap();
        let size = file.metadata().unwrap().len();
        let before = counters();
        let start = std::time::Instant::now();
        let result = jpeg_metadata(&mut file, None).unwrap();
        let seconds = start.elapsed().as_secs_f64();
        let after = counters();
        let peak_rss_bytes = std::fs::read_to_string("/proc/self/status")
            .unwrap()
            .lines()
            .find_map(|line| {
                let kb = line.strip_prefix("VmHWM:")?.split_whitespace().next()?;
                kb.parse::<u64>().ok()?.checked_mul(1024)
            })
            .expect("VmHWM not found");
        let delta = |name| after[name].saturating_sub(before[name]);
        println!(
            "METADATA_PROFILE {}",
            serde_json::json!({
                "input_bytes": size, "elapsed_seconds": seconds,
                "rchar_bytes": delta("rchar"), "wchar_bytes": delta("wchar"),
                "read_bytes": delta("read_bytes"), "write_bytes": delta("write_bytes"),
            "peak_process_rss_bytes": peak_rss_bytes,
                "icc_present": result.0.is_some(), "gain_map": result.1, "xmp_uncertain": result.2,
            })
        );
    }
}

#[cfg(test)]
mod webp_xmp_tests {
    //! WebP の ICC と XMP 読込み、境界をまたぐ識別子・中止・サイズ上限を検証する。
    use super::*;
    use std::io::Cursor;

    /// Test case: Cancels during WebP profile read.
    #[test]
    fn cancels_during_webp_profile_read() {
        struct CancelReader<'a> {
            remaining: usize,
            token: &'a crate::CancelToken,
        }
        impl Read for CancelReader<'_> {
            /// テスト用の読み取りを委譲し、所定のタイミングで中止を通知する。
            fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
                let n = self.remaining.min(buf.len());
                buf[..n].fill(1);
                self.remaining -= n;
                self.token.cancel();
                Ok(n)
            }
        }
        let token = crate::CancelToken::new();
        let mut reader = CancelReader {
            remaining: 32768,
            token: &token,
        };
        assert_eq!(
            read_webp_profile(&mut reader, 32768, Some(&token))
                .unwrap_err()
                .kind(),
            io::ErrorKind::Interrupted
        );
        assert_eq!(reader.remaining, 16384);
    }

    /// Test case: Rejects oversized input before scanning metadata.
    #[test]
    fn rejects_oversized_input_before_scanning_metadata() {
        let path =
            std::env::temp_dir().join(format!("pictsumu-webp-color-limit-{}", std::process::id()));
        let mut file = File::create(&path).unwrap();
        file.set_len(super::super::inspect::webp::MAX_INPUT_BYTES + 1)
            .unwrap();
        assert_eq!(
            webp_metadata(&mut file, None).unwrap_err().kind(),
            io::ErrorKind::Unsupported
        );
        drop(file);
        std::fs::remove_file(path).unwrap();
    }

    /// Test case: Detects namespace across buffer boundary and cancels.
    #[test]
    fn detects_namespace_across_buffer_boundary_and_cancels() {
        const NEEDLE: &[u8] = b"http://ns.adobe.com/hdr-gain-map/1.0/";
        let mut data = vec![b'x'; 16 * 1024 - 8];
        data.extend_from_slice(NEEDLE);
        assert!(webp_xmp_has_gain_map(&mut Cursor::new(&data), data.len() as u64, None).unwrap());
        assert!(!webp_xmp_has_gain_map(&mut Cursor::new(b"ordinary XMP"), 12, None).unwrap());
        for needle in [
            super::super::color_xmp::APPLE_GAIN_MAP,
            super::super::color_xmp::APPLE_XMP,
        ] {
            let mut apple = vec![b'x'; 16 * 1024 - 10];
            apple.extend_from_slice(needle);
            assert!(
                webp_xmp_has_gain_map(&mut Cursor::new(&apple), apple.len() as u64, None).unwrap()
            );
        }
        struct CancelReader<'a> {
            inner: Cursor<&'a [u8]>,
            token: &'a crate::CancelToken,
        }
        impl Read for CancelReader<'_> {
            /// テスト用の読み取りを委譲し、所定のタイミングで中止を通知する。
            fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
                let n = self.inner.read(buf)?;
                self.token.cancel();
                Ok(n)
            }
        }
        let token = crate::CancelToken::new();
        let mut reader = CancelReader {
            inner: Cursor::new(&data),
            token: &token,
        };
        assert_eq!(
            webp_xmp_has_gain_map(&mut reader, data.len() as u64, Some(&token))
                .unwrap_err()
                .kind(),
            io::ErrorKind::Interrupted
        );
    }
}
