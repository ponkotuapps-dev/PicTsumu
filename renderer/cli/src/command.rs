//! CLI サブコマンドの定義、適用条件の判定と実行処理。
#[cfg(windows)]
use crate::windows_desktop;
use crate::{draw_cli, preview_recovery, signal_cancel, text_bounds_cli, thumbnail_cli};
use clap::Subcommand;
use std::{
    path::{Path, PathBuf},
    process::ExitCode,
};

#[derive(Subcommand)]
pub(crate) enum Command {
    /// Recover inactive renderer work directories in an app-owned directory.
    #[command(name = "__recover-work", hide = true)]
    RecoverWork { directory: PathBuf },
    /// Recover known contents of a Desktop preview while the caller owns its lock.
    #[command(name = "__recover-preview", hide = true)]
    RecoverPreview { directory: PathBuf },
    /// Report inactive Desktop output records without removing them.
    #[command(name = "__inspect-output-records", hide = true)]
    InspectOutputRecords { directory: PathBuf },
    /// Recover tracked Desktop output records in an app-owned work directory.
    #[cfg(windows)]
    #[command(name = "__recover-output-records", hide = true)]
    RecoverOutputRecords { directory: PathBuf },
    #[cfg(windows)]
    #[command(name = "__desktop-cancel", hide = true)]
    DesktopCancel { pid: u32, started_ms: u64 },
    /// Render positioned commands from a JSON or JSON5 request.
    Render {
        /// Path to the render request.
        #[arg(value_name = "REQUEST")]
        request: PathBuf,
    },
    /// Measure text bounds from a JSON or JSON5 request.
    #[command(name = "textBounds", visible_alias = "text-bounds")]
    TextBounds {
        /// Path to the text bounds request.
        #[arg(value_name = "REQUEST")]
        request: PathBuf,
    },
    /// Generate a thumbnail and report the source dimensions.
    Thumbnail {
        /// Path to the thumbnail request.
        #[arg(value_name = "REQUEST")]
        request: PathBuf,
    },
}

impl Command {
    /// 描画コマンドにだけ適用できる CLI オプションを判定する。
    pub(crate) fn is_render(&self) -> bool {
        matches!(self, Self::Render { .. })
    }

    /// 管理入力画像にアクセスするコマンドか判定する。
    pub(crate) fn uses_images(&self) -> bool {
        matches!(self, Self::Render { .. } | Self::Thumbnail { .. })
    }

    /// 長さ付き要求を標準入力から受け取るコマンドとパスの組合せか判定する。
    pub(crate) fn has_pipe_request(&self) -> bool {
        matches!(self, Self::Render { request } | Self::Thumbnail { request } if request == Path::new("-"))
    }

    /// 準備済みの要求とオプションでサブコマンドを実行し、終了コードを返す。
    pub(crate) fn execute(self, request_bytes: Option<&[u8]>, track_output: bool) -> ExitCode {
        match self {
            #[cfg(windows)]
            Self::RecoverOutputRecords { directory } => {
                match pictsumu_renderer_core::work::output_recovery::recover_tracked(
                    &directory,
                    |path, error| {
                        eprintln!("Cannot recover output record {}: {error}", path.display())
                    },
                    |path| eprintln!("Invalid output record: {}", path.display()),
                ) {
                    Ok(report) => {
                        println!(
                            "OUTPUT_RECOVERY {} {} {} {}",
                            report.processed, report.skipped, report.errors, report.invalid
                        );
                        if report.errors == 0 && report.invalid == 0 {
                            ExitCode::SUCCESS
                        } else {
                            ExitCode::FAILURE
                        }
                    }
                    Err(error) => {
                        eprintln!(
                            "Cannot scan output records in {}: {error}",
                            directory.display()
                        );
                        ExitCode::FAILURE
                    }
                }
            }
            Self::InspectOutputRecords { directory } => {
                let mut pending = 0u64;
                let result = pictsumu_renderer_core::work::output_journal::visit_records(
                    &directory,
                    |record| {
                        pending += 1;
                        eprintln!("Unrecovered temporary output: {}", record.staging.display());
                        Ok(false)
                    },
                    |path, error| {
                        eprintln!("Cannot inspect output record {}: {error}", path.display())
                    },
                    |path| eprintln!("Invalid output record: {}", path.display()),
                );
                match result {
                    Ok(report) if pending == 0 && report.errors == 0 && report.invalid == 0 => {
                        ExitCode::SUCCESS
                    }
                    Ok(_) => ExitCode::FAILURE,
                    Err(error) => {
                        eprintln!(
                            "Cannot inspect output records in {}: {error}",
                            directory.display()
                        );
                        ExitCode::FAILURE
                    }
                }
            }
            Self::RecoverPreview { directory } => {
                let _cancel = match signal_cancel::SignalCancel::new() {
                    Ok(cancel) => cancel,
                    Err(error) => {
                        eprintln!("cannot prepare preview recovery: {error}");
                        return ExitCode::FAILURE;
                    }
                };
                match preview_recovery::recover(&directory) {
                    Ok(clean) => {
                        println!(
                            "{}",
                            if clean {
                                "PREVIEW CLEAN"
                            } else {
                                "PREVIEW SKIP"
                            }
                        );
                        ExitCode::SUCCESS
                    }
                    Err(error) => {
                        eprintln!("cannot recover preview: {error}");
                        ExitCode::FAILURE
                    }
                }
            }
            Self::RecoverWork { directory } => {
                let _cancel = match signal_cancel::SignalCancel::new() {
                    Ok(cancel) => cancel,
                    Err(error) => {
                        eprintln!("cannot prepare work recovery: {error}");
                        return ExitCode::FAILURE;
                    }
                };
                match pictsumu_renderer_core::work::render_recovery::recover_render_stores(
                    &directory,
                ) {
                    Ok(report) => {
                        println!(
                            "RECOVERY {} {} {}",
                            report.recovered, report.skipped, report.errors
                        );
                        if report.errors == 0 {
                            ExitCode::SUCCESS
                        } else {
                            ExitCode::FAILURE
                        }
                    }
                    Err(error) => {
                        eprintln!("cannot recover render work: {error}");
                        ExitCode::FAILURE
                    }
                }
            }
            #[cfg(windows)]
            Self::DesktopCancel { pid, started_ms } => {
                match windows_desktop::cancel(pid, started_ms) {
                    Ok(()) => ExitCode::SUCCESS,
                    Err(error) => {
                        eprintln!("cannot send cancellation: {error}");
                        ExitCode::FAILURE
                    }
                }
            }
            Self::Render { request } => draw_cli::main(&request, request_bytes, track_output),
            Self::TextBounds { request } => text_bounds_cli::main(&request),
            Self::Thumbnail { request } => thumbnail_cli::main(&request, request_bytes),
        }
    }
}
