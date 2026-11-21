//! 中止・一時領域・出力の確定と回収。
#[cfg(target_os = "linux")]
pub mod anonymous_output;
pub mod cancel;
pub mod cancel_registry;
mod output;
pub mod output_journal;
pub mod output_recovery;
pub(crate) mod platform;
pub mod render_recovery;
#[cfg(target_os = "linux")]
pub mod safe_directory;
mod secure_random;
#[cfg(target_os = "linux")]
pub use output::write_atomic_from_anonymous;
pub use output::{write_atomic, write_atomic_cancelable, write_atomic_cancelable_tracked};
#[cfg(windows)]
pub mod windows_delete;
#[cfg(windows)]
mod windows_directory;
