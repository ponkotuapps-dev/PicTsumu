//! EXIF・画像ヘッダーのバイト順、境界、破損と制限を検証する。

use super::{inspect, Format, InspectError, Warning};
use crate::image::{Orientation as E, Size};
use std::io::Cursor;

/// 指定した向きとバイト順のEXIF TIFFを生成する。
fn tiff(value: u16, little: bool) -> Vec<u8> {
    let mut out = Vec::new();
    out.extend_from_slice(if little { b"II" } else { b"MM" });
    let short = |n: u16| {
        if little {
            n.to_le_bytes()
        } else {
            n.to_be_bytes()
        }
    };
    let long = |n: u32| {
        if little {
            n.to_le_bytes()
        } else {
            n.to_be_bytes()
        }
    };
    out.extend_from_slice(&short(42));
    out.extend_from_slice(&long(8));
    out.extend_from_slice(&short(1));
    out.extend_from_slice(&short(0x112));
    out.extend_from_slice(&short(3));
    out.extend_from_slice(&long(1));
    out.extend_from_slice(&short(value));
    out.extend_from_slice(&[0, 0]);
    out.extend_from_slice(&long(0));
    out
}
/// テストチャンク用のCRC32を独立に計算する。
fn crc32(bytes: &[u8]) -> u32 {
    let mut crc = 0xffff_ffffu32;
    for &v in bytes {
        crc ^= u32::from(v);
        for _ in 0..8 {
            crc = if crc & 1 == 1 {
                (crc >> 1) ^ 0xedb88320
            } else {
                crc >> 1
            };
        }
    }
    !crc
}
/// 指定内容のPNGチャンクをCRC付きで構築する。
fn chunk(kind: &[u8; 4], payload: &[u8]) -> Vec<u8> {
    let mut out = (payload.len() as u32).to_be_bytes().to_vec();
    out.extend_from_slice(kind);
    out.extend_from_slice(payload);
    out.extend_from_slice(&crc32(&out[4..]).to_be_bytes());
    out
}
/// 指定EXIFを含むテスト用PNGを構築する。
fn png(exifs: &[Vec<u8>]) -> Vec<u8> {
    let mut out = b"\x89PNG\r\n\x1a\n".to_vec();
    let mut hdr = Vec::new();
    hdr.extend_from_slice(&3u32.to_be_bytes());
    hdr.extend_from_slice(&2u32.to_be_bytes());
    hdr.extend_from_slice(&[8, 2, 0, 0, 0]);
    out.extend(chunk(b"IHDR", &hdr));
    for exif in exifs {
        out.extend(chunk(b"eXIf", exif));
    }
    out.extend(chunk(b"IDAT", b"not-decoded"));
    out.extend(chunk(b"IEND", b""));
    out
}
/// 指定EXIFと走査条件を含むテスト用JPEGヘッダーを構築する。
fn jpeg(exifs: &[Vec<u8>], progressive: bool, scan_components: u8) -> Vec<u8> {
    let mut out = vec![0xff, 0xd8];
    for exif in exifs {
        let mut data = b"Exif\0\0".to_vec();
        data.extend(exif);
        out.extend([0xff, 0xe1]);
        out.extend(((data.len() + 2) as u16).to_be_bytes());
        out.extend(data);
    }
    out.extend([
        0xff,
        if progressive { 0xc2 } else { 0xc0 },
        0,
        17,
        8,
        0,
        2,
        0,
        3,
        3,
        1,
        0x11,
        0,
        2,
        0x11,
        0,
        3,
        0x11,
        0,
    ]);
    out.extend([0xff, 0xda]);
    out.extend((6 + 2 * u16::from(scan_components)).to_be_bytes());
    out.push(scan_components);
    for i in 1..=scan_components {
        out.extend([i, 0]);
    }
    out.extend([0, 63, 0]);
    out
}
/// Test case: All orientations in both byte orders and formats.
#[test]
fn all_orientations_in_both_byte_orders_and_formats() {
    for value in 1..=8 {
        for little in [false, true] {
            let exif = tiff(value, little);
            let p = inspect(Cursor::new(png(std::slice::from_ref(&exif)))).unwrap();
            assert_eq!(p.size, Size::new(3, 2).unwrap());
            assert_eq!(p.orientation, E::try_from(value as u8).unwrap());
            assert_eq!(
                p.format,
                Format::Png {
                    bit_depth: 8,
                    color_type: 2,
                    interlaced: false
                }
            );
            assert!(p.warnings.is_empty());
            let j = inspect(Cursor::new(jpeg(&[exif], false, 3))).unwrap();
            assert_eq!(j.size, p.size);
            assert_eq!(j.orientation, p.orientation);
            assert_eq!(
                j.format,
                Format::Jpeg {
                    progressive: false,
                    multiple_scans: false,
                    components: 3
                }
            );
        }
    }
}
/// Test case: Missing corrupt duplicate and oversize EXIF warn safely.
#[test]
fn missing_corrupt_duplicate_and_oversize_exif_warn_safely() {
    let p = inspect(Cursor::new(png(&[]))).unwrap();
    assert_eq!(p.orientation, E::Normal);
    assert!(p.warnings.is_empty());
    for broken in [tiff(9, true), vec![0, 1, 2], {
        let mut t = tiff(6, true);
        t[4..8].copy_from_slice(&u32::MAX.to_le_bytes());
        t
    }] {
        let p = inspect(Cursor::new(png(std::slice::from_ref(&broken)))).unwrap();
        assert_eq!(p.orientation, E::Normal);
        assert_eq!(p.warnings, vec![Warning::InvalidExif]);
        let j = inspect(Cursor::new(jpeg(&[broken], false, 3))).unwrap();
        assert_eq!(j.orientation, E::Normal);
        assert_eq!(j.warnings, vec![Warning::InvalidExif]);
    }
    let p = inspect(Cursor::new(png(&[tiff(6, true), tiff(8, false)]))).unwrap();
    assert_eq!(p.orientation, E::Normal);
    assert_eq!(p.warnings, vec![Warning::MultipleExif]);
    let p = inspect(Cursor::new(png(&[vec![0; 1024 * 1024 + 1]]))).unwrap();
    assert_eq!(p.orientation, E::Normal);
    assert_eq!(p.warnings, vec![Warning::ExifTooLarge]);
    let mut bad_crc = png(&[tiff(6, true)]);
    let exif_payload_offset = 8 + 25 + 8;
    bad_crc[exif_payload_offset + 8] ^= 1;
    let p = inspect(Cursor::new(bad_crc)).unwrap();
    assert_eq!(p.orientation, E::Normal);
    assert_eq!(p.warnings, vec![Warning::InvalidExif]);
}
/// Test case: JPEG scan modes and existing fixtures.
#[test]
fn jpeg_scan_modes_and_existing_fixtures() {
    assert!(matches!(
        inspect(Cursor::new(jpeg(&[], true, 3))).unwrap().format,
        Format::Jpeg {
            progressive: true,
            multiple_scans: true,
            ..
        }
    ));
    assert!(matches!(
        inspect(Cursor::new(jpeg(&[], false, 1))).unwrap().format,
        Format::Jpeg {
            progressive: false,
            multiple_scans: true,
            ..
        }
    ));
    let bytes = include_bytes!(concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/../../tests/fixtures/sequential-multiscan.jpg"
    ));
    assert!(matches!(
        inspect(Cursor::new(bytes)).unwrap().format,
        Format::Jpeg {
            progressive: false,
            multiple_scans: true,
            ..
        }
    ));
    let bytes = include_bytes!(concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/../../tests/fixtures/rgb8-adam7.png"
    ));
    assert!(matches!(
        inspect(Cursor::new(bytes)).unwrap().format,
        Format::Png {
            interlaced: true,
            ..
        }
    ));
}
/// Test case: Truncation unsupported and bounded segment checks.
#[test]
fn truncation_unsupported_and_bounded_segment_checks() {
    assert!(matches!(
        inspect(Cursor::new(b"x")),
        Err(InspectError::Invalid(_))
    ));
    assert!(matches!(
        inspect(Cursor::new(b"not an image")),
        Err(InspectError::Unsupported(_))
    ));
    let valid = png(&[]);
    for end in 0..valid.len() {
        assert!(
            inspect(Cursor::new(&valid[..end])).is_err(),
            "truncation {end}"
        );
    }
    let mut corrupted = png(&[]);
    corrupted[16] ^= 1;
    assert!(matches!(
        inspect(Cursor::new(corrupted)),
        Err(InspectError::Invalid("IHDR CRC"))
    ));
    let mut invalid_jpeg = jpeg(&[], false, 3);
    invalid_jpeg[4] = 0;
    invalid_jpeg[5] = 1;
    assert!(inspect(Cursor::new(invalid_jpeg)).is_err());
}

/// Test case: PNG EXIF after idat and large raster is skipped.
#[test]
fn png_exif_after_idat_and_large_raster_is_skipped() {
    use std::{
        cell::Cell,
        io::{Read, Seek, SeekFrom},
        rc::Rc,
    };
    struct Counting {
        cursor: Cursor<Vec<u8>>,
        read: Rc<Cell<usize>>,
    }
    impl Read for Counting {
        /// 読み取り量を記録しながらテスト入力を読み取る。
        fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
            let n = self.cursor.read(buf)?;
            self.read.set(self.read.get() + n);
            Ok(n)
        }
    }
    impl Seek for Counting {
        /// テスト入力をシークする。
        fn seek(&mut self, from: SeekFrom) -> std::io::Result<u64> {
            self.cursor.seek(from)
        }
    }
    let mut image = png(&[]);
    // Replace the first IDAT and IEND with a multi-megabyte chunk and later EXIF.
    image.truncate(8 + 25);
    image.extend(chunk(b"IDAT", &vec![0; 5 * 1024 * 1024]));
    image.extend(chunk(b"eXIf", &tiff(6, true)));
    image.extend(chunk(b"IEND", b""));
    let counter = Rc::new(Cell::new(0));
    let info = inspect(Counting {
        cursor: Cursor::new(image),
        read: counter.clone(),
    })
    .unwrap();
    assert_eq!(info.orientation, E::Rotate90);
    assert!(counter.get() < 1024, "read {} bytes", counter.get());
}

/// Test case: Metadata cannot panic on truncated and arbitrary ifds.
#[test]
fn metadata_cannot_panic_on_truncated_and_arbitrary_ifds() {
    let original = tiff(6, true);
    for len in 0..original.len() {
        let info = inspect(Cursor::new(png(&[original[..len].to_vec()]))).unwrap();
        assert_eq!(info.orientation, E::Normal);
        assert_eq!(info.warnings, vec![Warning::InvalidExif]);
    }
    let mut seed = 1_u32;
    for len in 0..128 {
        let mut bytes = vec![0; len];
        for b in &mut bytes {
            seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
            *b = (seed >> 24) as u8;
        }
        let result = std::panic::catch_unwind(|| inspect(Cursor::new(png(&[bytes]))));
        assert!(result.is_ok());
    }
}
