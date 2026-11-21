//! ディスク上の画像、座標ビュー、デコード、リサイズを扱う。
//!
//! [`ImageLike`] は寸法と矩形の RGBA8 読出しを提供する。[`Builder`] は
//! 行を一時ファイルへタイル配置で書き、[`TileCachedImage`] は小領域を
//! LRU キャッシュから読む。[`LoadedImage`] は EXIF の向きを座標変換として
//! 適用し、[`resized`] は Lanczos フィルタで別の一時画像を生成する。
//!
//! 各操作のディスク・行予算はジョブ全体の資源上限ではない。特に WebP
//! のデコードでは libwebp 内部に画像全体相当の一時メモリを許容する。
mod affine;
mod argb;
mod geometry_error;
mod image_like;
mod image_store;
pub mod orientation;
mod rect;
mod resize;
mod size;
mod tile_cached_image;
mod transform;

#[cfg(any(unix, windows))]
pub use crate::codecs::load_any_image;
#[cfg(any(unix, windows))]
pub use crate::codecs::load_jpeg_oriented;
pub use crate::codecs::LoadedImage;
#[cfg(any(unix, windows))]
pub use crate::codecs::{load_png, load_png_oriented};
pub use argb::Argb;
pub use geometry_error::GeometryError;
pub use image_like::ImageLike;
pub use orientation::{Orientation, OrientedImage};
pub use rect::Rect;
pub use resize::resized;
pub(crate) use resize::sample_region;
pub use size::Size;
pub(crate) use tile_cached_image::storage_bytes;
pub use tile_cached_image::{Builder, TileCachedImage};
pub use transform::Transform;

/// 不正な寸法・領域・バッファ長・予算に対する共通エラーを作る。
pub(crate) fn invalid(message: &'static str) -> std::io::Error {
    std::io::Error::new(std::io::ErrorKind::InvalidInput, message)
}
