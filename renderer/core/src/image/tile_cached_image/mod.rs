//! 一時タイル画像の構築・配置・読出し。
use super::invalid;
mod builder;
mod layout;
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
        let mut image = TileCachedImage::new(builder.file, width, height, builder.work);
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
    //! タイルバッチの失敗回収、パディング予算とキャッシュ容量を検証する。
    use super::{storage_bytes, tile_offset, Builder};

    /// Test case: Padded storage budget checks dimensions and overflow.
    #[test]
    fn padded_storage_budget_checks_dimensions_and_overflow() {
        assert_eq!(storage_bytes(1, 1).unwrap(), 16384);
        assert_eq!(storage_bytes(65, 65).unwrap(), 65536);
        assert!(storage_bytes(0, 1).is_err());
        assert!(storage_bytes(u64::MAX, u64::MAX).is_err());
    }

    /// Test case: Cache capacity follows longest edge and rounds up.
    #[test]
    fn cache_capacity_follows_longest_edge_and_rounds_up() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-cache-size-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        for (width, height, expected) in [
            (1, 1, 1),
            (64, 2, 1),
            (65, 1, 2),
            (1, 65, 2),
            (577, 2, 10),
            (2, 577, 10),
        ] {
            let mut builder = Builder::new(
                &parent,
                width,
                height,
                super::storage_bytes(width, height).unwrap(),
            )
            .unwrap();
            for _ in 0..height {
                builder.push_row(&vec![0; width as usize * 4]).unwrap();
            }
            let image = builder.finish().unwrap();
            assert_eq!(image.cache_tiles, expected, "{width}x{height}");
            assert!(image.cache.is_empty());
        }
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
