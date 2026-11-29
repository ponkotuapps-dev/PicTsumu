//! 一時タイル画像の構築・配置・読出し。
use super::invalid;
mod builder;
mod layout;
mod mapping;
mod reader;
pub use builder::Builder;
pub(crate) use layout::storage_bytes;
use layout::tile_offset;
pub use reader::TileCachedImage;

/// 正方形タイルの最大辺長（ピクセル）。
pub(super) const EDGE: u64 = 64;
/// フルサイズの RGBA タイルに必要なバイト数。
pub(super) const CACHE_BYTES: usize = (EDGE * EDGE * 4) as usize;

#[cfg(test)]
mod layout_tests {
    //! 大きなタイルファイルのオフセットと疎ファイル I/O を検証する。
    /// Test case: Sparse tile I/O beyond two gibibytes.
    #[test]
    #[ignore = "requires a filesystem supporting a sparse file larger than 2 GiB"]
    fn sparse_tile_io_beyond_two_gibibytes() {
        use super::{tile_offset, Builder, TileCachedImage};
        use crate::image::Rect;
        use std::io::{Seek, SeekFrom, Write};
        let parent =
            std::env::temp_dir().join(format!("pictsumu-sparse-tile-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        let (width, height, y) = (64, 8_388_609, 8_388_608);
        let mut builder = Builder::new(
            &parent,
            width,
            height,
            super::storage_bytes(width, height).unwrap(),
        )
        .unwrap();
        builder
            .file
            .seek(SeekFrom::Start(tile_offset(width, height, 0, y)))
            .unwrap();
        builder.file.write_all(&[21, 43, 65, 255]).unwrap();
        #[cfg(unix)]
        {
            use std::os::unix::fs::MetadataExt;
            let metadata = builder.file.metadata().unwrap();
            let allocated = metadata.blocks() * 512;
            eprintln!(
                "sparse tile logical_bytes={} allocated_bytes={allocated}",
                metadata.len()
            );
            assert!(metadata.len() > 2 * 1024 * 1024 * 1024);
            assert!(
                allocated < 1024 * 1024,
                "test filesystem did not preserve holes"
            );
        }
        let mut image = TileCachedImage::new(builder.file, width, height, builder.work).unwrap();
        let mut pixel = [0; 4];
        image
            .get_range(Rect::from_u64(0, y, 1, y + 1).unwrap(), &mut pixel)
            .unwrap();
        assert_eq!(pixel, [21, 43, 65, 255]);
        drop(image);
        assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 0);
        std::fs::remove_dir(parent).unwrap();
    }

    /// Test case: Failed batch cannot be published and is removed.
    #[test]
    fn failed_batch_cannot_be_published_and_is_removed() {
        use super::Builder;
        use std::fs::{self, File};
        let parent =
            std::env::temp_dir().join(format!("pictsumu-failed-batch-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        let mut builder = Builder::new(&parent, 1, 64, 16384).unwrap();
        builder.file = File::open(builder.work.path.join("0.rgba")).unwrap();
        for _ in 0..63 {
            builder.push_row(&[1, 2, 3, 4]).unwrap();
        }
        assert!(builder.push_row(&[1, 2, 3, 4]).is_err());
        assert!(builder.finish().is_err());
        assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
        fs::remove_dir(parent).unwrap();
    }
}

#[cfg(test)]
mod tests {
    //! タイルバッチの失敗回収、パディング予算とマッピング容量を検証する。
    use super::{storage_bytes, tile_offset, Builder};

    /// Test case: Padded storage budget checks dimensions and overflow.
    #[test]
    fn padded_storage_budget_checks_dimensions_and_overflow() {
        assert_eq!(storage_bytes(1, 1).unwrap(), 16384);
        assert_eq!(storage_bytes(65, 65).unwrap(), 65536);
        assert!(storage_bytes(0, 1).is_err());
        assert!(storage_bytes(u64::MAX, u64::MAX).is_err());
    }

    /// 幅に応じた2タイル行の窓を遅延作成し、順方向と境界付近で再利用する。
    #[test]
    fn two_tile_band_window_follows_width_and_reuses_adjacent_bands() {
        use crate::image::Rect;
        let parent =
            std::env::temp_dir().join(format!("pictsumu-mapped-bands-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        for (width, height) in [(1, 1), (65, 257), (577, 257), (4097, 257)] {
            let mut builder = Builder::new(
                &parent,
                width,
                height,
                storage_bytes(width, height).unwrap(),
            )
            .unwrap();
            for y in 0..height {
                let row: Vec<_> = (0..width)
                    .flat_map(|x| [x as u8, y as u8, (x ^ y) as u8, 255])
                    .collect();
                builder.push_row(&row).unwrap();
            }
            let mut image = builder.finish().unwrap();
            let tiles = width.div_ceil(64);
            let band = tiles * 16384;
            let count = height.div_ceil(64).min(2);
            assert_eq!(image.mapping.state(), (None, 0));
            let read = |image: &mut super::TileCachedImage, y| {
                let mut out = [0; 4];
                image
                    .get_range(
                        Rect::from_u64(width - 1, y, width, y + 1).unwrap(),
                        &mut out,
                    )
                    .unwrap();
                assert_eq!(
                    out,
                    [(width - 1) as u8, y as u8, ((width - 1) ^ y) as u8, 255]
                );
            };
            read(&mut image, 0);
            assert_eq!(
                image.mapping.state(),
                (Some((0, count * tiles, (count * band) as usize)), 1)
            );
            if height > 128 {
                read(&mut image, 64);
                assert_eq!(image.mapping.state().1, 1);
                read(&mut image, 128);
                assert_eq!(
                    image.mapping.state(),
                    (Some((tiles, 2 * tiles, (2 * band) as usize)), 2)
                );
                read(&mut image, 127);
                assert_eq!(image.mapping.state().1, 2);
                // 2帯に跨がる矩形も1窓で読み、次の呼出しでも再利用する。
                let mut out = [0; 8];
                image
                    .get_range(Rect::from_u64(0, 127, 1, 129).unwrap(), &mut out)
                    .unwrap();
                assert_eq!(out, [0, 127, 127, 255, 0, 128, 128, 255]);
                assert_eq!(image.mapping.state().1, 2);
                read(&mut image, height - 1);
                assert_eq!(
                    image.mapping.state(),
                    (Some((3 * tiles, 2 * tiles, (2 * band) as usize)), 3)
                );
                read(&mut image, 0);
                assert_eq!(image.mapping.state().1, 4);
            }
            drop(image);
            assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 0);
        }
        std::fs::remove_dir(parent).unwrap();
    }

    /// 2帯・1帯・帯内分割の上限境界を、疎ファイルの独立した画素で確認する。
    #[test]
    fn mapping_window_cap_handles_wide_images() {
        use crate::image::Rect;
        use std::io::{Seek, SeekFrom, Write};
        let parent = std::env::temp_dir().join(format!("pictsumu-map-cap-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        const CAP: usize = 64 * 1024 * 1024;
        for width in [131_072, 131_073, 262_144, 262_145, 1_000_000] {
            let height = 129;
            let mut builder = Builder::new(
                &parent,
                width,
                height,
                storage_bytes(width, height).unwrap(),
            )
            .unwrap();
            // 64 MiB境界およびタイル行境界を跨ぐ矩形を作る。
            let left = (262_144u64 - 2).min(width - 4);
            for y in 62..66 {
                for x in left..left + 4 {
                    builder
                        .file
                        .seek(SeekFrom::Start(tile_offset(width, height, x, y)))
                        .unwrap();
                    builder
                        .file
                        .write_all(&[x as u8, y as u8, (x ^ y) as u8, 255])
                        .unwrap();
                }
            }
            let mut image =
                super::TileCachedImage::new(builder.file, width, height, builder.work).unwrap();
            let mut output = [0; 64];
            image
                .get_range(Rect::from_u64(left, 62, left + 4, 66).unwrap(), &mut output)
                .unwrap();
            let expected: Vec<_> = (62..66)
                .flat_map(|y| {
                    (left..left + 4).flat_map(move |x| [x as u8, y as u8, (x ^ y) as u8, 255])
                })
                .collect();
            assert_eq!(output.as_slice(), expected.as_slice());
            let (state, remaps) = image.mapping.state();
            let (_, _, length) = state.unwrap();
            assert!(length <= CAP);
            if width == 131_072 {
                assert_eq!(remaps, 1);
                assert_eq!(length, CAP);
            } else if width <= 262_144 {
                assert_eq!(remaps, 2);
                assert_eq!(length, width.div_ceil(64) as usize * 16384);
            } else {
                assert!(remaps >= 2);
            }
            drop(image);
            assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 0);
        }
        std::fs::remove_dir(parent).unwrap();
    }

    /// 完成前にファイル長が不正ならマップを作らず拒否し、回収する。
    #[test]
    fn rejects_incomplete_tile_file_before_mapping() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-invalid-map-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        let builder = Builder::new(&parent, 65, 65, 65536).unwrap();
        builder.file.set_len(0).unwrap();
        assert!(super::TileCachedImage::new(builder.file, 65, 65, builder.work).is_err());
        assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 0);
        std::fs::remove_dir(parent).unwrap();
    }

    /// Test case: Offset supports files larger than two gibibytes.
    #[test]
    fn offset_supports_files_larger_than_two_gibibytes() {
        let width = 65_536;
        let height = 65_536;
        assert_eq!(tile_offset(width, height, 0, 32_768), 8_589_934_592);
        assert_eq!(
            tile_offset(width, height, 65_535, 65_535),
            width * height * 4 - 4
        );
    }
}
