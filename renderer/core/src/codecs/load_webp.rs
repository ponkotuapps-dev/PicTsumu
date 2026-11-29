//! WebP の RIFF・EXIF 検査と、直列化された libwebp デコード。
//!
//! 圧縮入力を増分で渡して行をタイルストアに書く。libwebp の内部には
//! 画像全体相当の一時バッファが生じ得るため、デコードはプロセス内で
//! 直列化する。このモジュールは総ピークメモリを保証しない。

use crate::image::{Builder, LoadedImage};
use crate::CancelToken;
use std::{fs::File, io, path::Path};

/// WebP を行単位で正立後のタイルへ渡し、元のEXIF方向を保持した画像を返す。
///
/// `disk_budget` は中間 RGBA 画素、`row_budget` は 1 行の上限を表す。
/// 入力は呼出し終了まで変更してはならない。mutex の待機中および
/// デコード中の中止は `Interrupted` を返し、一時画像を回収する。
pub(crate) fn load(
    input: &File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&CancelToken>,
) -> io::Result<LoadedImage> {
    let header = crate::codecs::inspect::webp::header(input, cancel)?;
    let (width, height, orientation) = (header.width, header.height, header.orientation);
    if u64::from(width) * 4 > row_budget {
        return Err(io::Error::new(
            io::ErrorKind::InvalidData,
            "source row exceeds decode budget",
        ));
    }
    let warnings = super::color::webp_warnings(input, header.exif_color, cancel)?;
    let mut builder = Builder::new_oriented(
        parent,
        u64::from(width),
        u64::from(height),
        orientation,
        disk_budget,
    )?;
    // Cancellation must work while waiting for another WebP decode.
    let guard = crate::codecs::webp_sync::lock(cancel)?;
    let result = crate::codecs::decode_webp_to_tiles(input, &mut builder, width, height, cancel);
    drop(guard);
    result?;
    Ok(LoadedImage::from_oriented(
        builder.finish_cancelable(cancel)?,
        orientation,
        warnings,
    ))
}

#[cfg(test)]
mod tests {
    //! WebP デコードの直列化ロック待機中の中止と後始末を検証する。
    use super::*;
    use std::{sync::mpsc, time::Duration};

    /// Test case: Cancellation while waiting for WebP decoder cleans up.
    #[test]
    fn cancellation_while_waiting_for_webp_decoder_cleans_up() {
        let parent =
            std::env::temp_dir().join(format!("pictsumu-webp-wait-{}", std::process::id()));
        std::fs::create_dir(&parent).unwrap();
        let path = parent.join("input.webp");
        std::fs::write(
            &path,
            include_bytes!("../../../../tests/fixtures/tile-lossless.webp"),
        )
        .unwrap();
        let guard = crate::codecs::webp_sync::WEBP.lock().unwrap();
        let token = CancelToken::new();
        let worker_token = token.clone();
        let worker_parent = parent.clone();
        let (tx, rx) = mpsc::channel();
        let worker = std::thread::spawn(move || {
            let file = File::open(worker_parent.join("input.webp")).unwrap();
            tx.send(()).unwrap();
            load(&file, &worker_parent, 100_000, 1000, Some(&worker_token))
                .err()
                .unwrap()
                .kind()
        });
        rx.recv().unwrap();
        let deadline = std::time::Instant::now() + Duration::from_secs(5);
        while std::fs::read_dir(&parent).unwrap().count() < 2 {
            assert!(
                std::time::Instant::now() < deadline,
                "worker did not enter decode wait"
            );
            std::thread::sleep(Duration::from_millis(1));
        }
        token.cancel();
        assert_eq!(worker.join().unwrap(), io::ErrorKind::Interrupted);
        drop(guard);
        assert_eq!(std::fs::read_dir(&parent).unwrap().count(), 1);
        std::fs::remove_dir_all(parent).unwrap();
    }
}
