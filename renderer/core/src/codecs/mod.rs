//! ネイティブデコーダー、画像出力と安全なファイル確定。
mod color;
mod color_xmp;
mod decode;
pub(crate) mod diagnostics;
mod encoder;
mod ffi;
mod icc;
mod icc_lut;
mod icc_mpe;
mod icc_mpe_curve;
pub mod inspect;
#[cfg(any(unix, windows))]
mod load_jpeg;
#[cfg(any(unix, windows))]
mod load_png;
#[cfg(any(unix, windows))]
pub(crate) mod load_webp;
mod loaded_image;
mod png;
pub(crate) mod webp_sync;

pub(crate) use decode::{decode_to_tiles, decode_webp_to_tiles};
pub use encoder::{ImageEncoder, OutputFormat};
#[cfg(any(unix, windows))]
pub use load_jpeg::load_jpeg_oriented;
#[cfg(any(unix, windows))]
pub use load_png::{load_png, load_png_oriented};
#[cfg(any(unix, windows))]
pub use loaded_image::load_any_image;
pub use loaded_image::LoadedImage;
pub use png::PngEncoder;

use crate::work::platform::{native_path, raw_handle};

pub(crate) use color::color_warnings;
