//! デコード済み画像と EXIF 正立ビューの選択、入力形式の振り分け。

use crate::image::Orientation;
use crate::image::{ImageLike, OrientedImage, Rect, TileCachedImage};
use std::{io, path::Path};

/// EXIF の向きを適用した座標で画素を読み出せるデコード済み画像。
pub enum LoadedImage {
    /// 変換不要のため、タイルストアから直接読み出す。
    Original(TileCachedImage),
    /// 領域読出し時に EXIF の座標変換を適用する。
    Oriented(OrientedImage<TileCachedImage>),
}

impl LoadedImage {
    /// 正立なら元画像を、それ以外なら EXIF 座標変換を行うビューを返す。
    pub(crate) fn from_orientation(
        source: TileCachedImage,
        orientation: Orientation,
    ) -> io::Result<Self> {
        match orientation {
            Orientation::Normal => Ok(Self::Original(source)),
            _ => Ok(Self::Oriented(OrientedImage::new(source, orientation)?)),
        }
    }

    /// EXIF の向きを適用した後の幅と高さを返す。
    pub fn dimensions(&self) -> (u64, u64) {
        match self {
            Self::Original(image) => image.dimensions(),
            Self::Oriented(image) => image.dimensions(),
        }
    }

    /// 正立後の座標で矩形を読み出す。バッファの条件は [`ImageLike`] に従う。
    pub fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        match self {
            Self::Original(image) => image.get_range(range, output),
            Self::Oriented(image) => image.get_range(range, output),
        }
    }
}

impl ImageLike for LoadedImage {
    /// 現在の画像座標系での幅と高さを返す。
    fn dimensions(&self) -> (u64, u64) {
        LoadedImage::dimensions(self)
    }
    /// 指定矩形の RGBA8 画素を行順に出力バッファへ書き込む。
    fn get_range(&mut self, range: Rect, output: &mut [u8]) -> io::Result<()> {
        LoadedImage::get_range(self, range, output)
    }
}

#[cfg(any(unix, windows))]
use super::{load_jpeg_oriented, load_png_oriented};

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
        load_png_oriented(input, parent, disk_budget, row_budget, cancel)
    } else if count >= 2 && header[..2] == [0xff, 0xd8] {
        load_jpeg_oriented(input, parent, disk_budget, row_budget, cancel)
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
    //! EXIF 正立時の元画像と座標変換ビューの使い分けを検証する。
    use super::LoadedImage;
    use crate::image::Orientation as E;
    use crate::image::{Builder, Rect};
    use std::fs;

    /// Test case: Normal uses source and other orientations use views.
    #[test]
    fn normal_uses_source_and_other_orientations_use_views() {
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
            let mut builder = Builder::new(&parent, 3, 2, 16384).unwrap();
            for row in [b"abc", b"def"] {
                builder
                    .push_row(&row.iter().flat_map(|&v| [v, 0, 0, 255]).collect::<Vec<_>>())
                    .unwrap();
            }
            let mut image =
                LoadedImage::from_orientation(builder.finish().unwrap(), orientation).unwrap();
            assert_eq!(
                matches!(&image, LoadedImage::Original(_)),
                orientation == E::Normal
            );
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
