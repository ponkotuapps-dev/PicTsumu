//! ディスク上の画像、向き補正、デコード、リサイズを扱う。
//!
//! [`ImageLike`] は寸法と矩形の RGBA8 読出しを提供する。[`Builder`] は
//! 行を一時ファイルへタイル配置で書き、[`TileCachedImage`] は小領域を
//! 最大2タイル行・64 MiBのメモリマップから読む。[`LoadedImage`] は正立済みタイルと元のEXIF方向を
//! 保持し、[`resized`] は Lanczos フィルタで別の一時画像を生成する。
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
pub use crate::codecs::load_jpeg;
#[cfg(any(unix, windows))]
pub use crate::codecs::load_png;
pub use crate::codecs::LoadedImage;
pub use argb::Argb;
pub use geometry_error::GeometryError;
pub use image_like::ImageLike;
pub use orientation::{merge_orientation, Orientation};
pub use rect::Rect;
pub use resize::resized;
pub(crate) use resize::{RowSampler, RowSamplerPool};
pub use size::Size;
pub(crate) use tile_cached_image::storage_bytes;
pub use tile_cached_image::{Builder, TileCachedImage};
pub use transform::Transform;

/// 不正な寸法・領域・バッファ長・予算に対する共通エラーを作る。
pub(crate) fn invalid(message: &'static str) -> std::io::Error {
    std::io::Error::new(std::io::ErrorKind::InvalidInput, message)
}
