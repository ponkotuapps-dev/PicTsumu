//! render・thumbnail コマンドと共通の描画処理。
pub mod draw;
pub mod draw_request;
pub mod execute;
mod progress;
mod request;
pub(crate) mod resource_limits;
#[cfg(any(unix, windows))]
mod source_load;
pub mod text;
pub mod text_bounds;
pub mod thumbnail;
pub mod thumbnail_request;
pub(crate) const MAX_REQUEST_BYTES: usize = 1024 * 1024;

mod blend;
pub(crate) use blend::over;
