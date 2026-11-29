//! 正立済みタイル画像と元のEXIF方向の保持、入力形式の振り分け。

use crate::image::{ImageLike, Orientation, Rect, TileCachedImage};
use std::{io, path::Path};

/// デコード時にEXIF方向を適用済みのタイル画像。
pub struct LoadedImage {
    /// 正立後の座標で格納された画素。読出し時に向き補正しない。
    image: TileCachedImage,
    /// 元画像のEXIF方向。指定がなければNormal。
    original_orientation: Orientation,
    /// 元ファイルの色メタデータをロード時に検査した結果。
    color_warnings: Vec<&'static str>,
}

impl LoadedImage {
    /// 正立済みとして構築したタイル画像を、元のEXIF方向と共に保持する。
    pub(crate) fn from_oriented(
        image: TileCachedImage,
        original_orientation: Orientation,
        color_warnings: Vec<&'static str>,
    ) -> Self {
        Self {
            image,
            original_orientation,
            color_warnings,
        }
    }

    /// ロード時に検査した色メタデータの警告を返す。
    pub fn color_warnings(&self) -> &[&'static str] {
        &self.color_warnings
    }

    /// 元画像のEXIF方向を返す。画素には適用済みなので再適用しない。
    pub fn original_orientation(&self) -> Orientation {
        self.original_orientation
    }

    /// EXIF の向きを適用した後の幅と高さを返す。
    pub fn dimensions(&self) -> (u64, u64) {
        self.image.dimensions()
    }

    /// 正立後の矩形をタイル画像から直接読み出す。バッファの条件は[`ImageLike`]に従う。
    pub fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        self.image.get_range(range, output)
    }
}

impl ImageLike for LoadedImage {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        LoadedImage::dimensions(self)
    }
    /// ロード時に取得済みの警告を返す。
    fn color_warnings(&self) -> &[&'static str] {
        LoadedImage::color_warnings(self)
    }
    /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        LoadedImage::get_range(self, range, output)
    }
}

#[cfg(any(unix, windows))]
use super::{load_jpeg, load_png};

/// ファイル内容でデコーダーを選び、EXIF 正立後の画像を返す。
///
/// WebP はプロセス内でデコードを直列化し、画像全体相当の一時メモリを使う。
/// 同期呼出しが戻るまで入力ファイルを変更してはならない。
///
/// `parent` に中間画像を作り、戻り値の破棄時に回収する。`disk_budget` と
/// `row_budget` は各デコーダーの上限であり、ジョブ全体の使用量ではない。
/// 未知の形式、非対応のメタデータ、予算超過、I/O・デコードの失敗は
/// エラーを返す。中止時のエラー種別は `Interrupted`。
#[cfg(any(unix, windows))]
pub fn load_any_image(
    input: &std::fs::File,
    parent: &Path,
    disk_budget: u64,
    row_budget: u64,
    cancel: Option<&crate::CancelToken>,
) -> io::Result<LoadedImage> {
    use std::io::{Read, Seek, SeekFrom};
    if cancel.is_some_and(crate::CancelToken::is_cancelled) {
        return Err(io::Error::new(io::ErrorKind::Interrupted, "cancelled"));
    }
    let mut source = input.try_clone()?;
    source.seek(SeekFrom::Start(0))?;
    let mut header = [0; 12];
    let mut count = 0;
    while count < header.len() {
        match source.read(&mut header[count..]) {
            Ok(0) => break,
            Ok(n) => count += n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e),
        }
    }
    if count >= 8 && header[..8] == *b"\x89PNG\r\n\x1a\n" {
        load_png(input, parent, disk_budget, row_budget, cancel)
    } else if count >= 2 && header[..2] == [0xff, 0xd8] {
        load_jpeg(input, parent, disk_budget, row_budget, cancel)
    } else if count >= 12 && &header[..4] == b"RIFF" && &header[8..12] == b"WEBP" {
        crate::codecs::load_webp::load(input, parent, disk_budget, row_budget, cancel)
    } else {
        Err(io::Error::new(
            io::ErrorKind::Unsupported,
            "unknown image format",
        ))
    }
}

#[cfg(test)]
mod tests {
    //! 正立済みタイル画像の直接読出しと元の方向の保持を検証する。
    use super::LoadedImage;
    use crate::image::Orientation as E;
    use crate::image::{Builder, Rect};
    use std::fs;

    /// 全方向で正立済みタイル画像を直接読み、元のEXIF方向を保持する。
    #[test]
    fn loaded_image_retains_orientation_and_reads_preoriented_tiles() {
        let parent = std::env::temp_dir().join(format!("pictsumu-loaded-{}", std::process::id()));
        fs::create_dir(&parent).unwrap();
        for (orientation, expected) in [
            (E::Normal, "abcdef"),
            (E::MirrorX, "cbafed"),
            (E::Rotate180, "fedcba"),
            (E::MirrorY, "defabc"),
            (E::Transpose, "adbecf"),
            (E::Rotate90, "daebfc"),
            (E::Transverse, "fcebda"),
            (E::Rotate270, "cfbead"),
        ] {
            let mut builder = Builder::new_oriented(&parent, 3, 2, orientation, 16384).unwrap();
            for row in [b"abc", b"def"] {
                builder
                    .push_row(&row.iter().flat_map(|&v| [v, 0, 0, 255]).collect::<Vec<_>>())
                    .unwrap();
            }
            let mut image =
                LoadedImage::from_oriented(builder.finish().unwrap(), orientation, Vec::new());
            assert_eq!(image.original_orientation(), orientation);
            let (width, height) = image.dimensions();
            let mut pixels = [0; 24];
            image
                .get_range(Rect::from_u64(0, 0, width, height).unwrap(), &mut pixels)
                .unwrap();
            assert_eq!(
                pixels
                    .as_chunks::<4>()
                    .0
                    .iter()
                    .map(|p| p[0])
                    .collect::<Vec<_>>(),
                expected.as_bytes()
            );
            drop(image);
            assert_eq!(fs::read_dir(&parent).unwrap().count(), 0);
        }
        fs::remove_dir(parent).unwrap();
    }
}
