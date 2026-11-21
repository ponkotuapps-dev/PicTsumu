use clap::{Parser, Subcommand};
use std::{io::Read, path::PathBuf, process::ExitCode};

mod draw_cli;
mod input_lock;
mod preview_lock;
mod preview_recovery;
mod signal_cancel;
mod text_bounds_cli;
mod thumbnail_cli;
#[cfg(windows)]
mod windows_desktop;

/// Render images, create thumbnails and measure text for PicTsumu.
#[derive(Parser)]
#[command(version, about)]
struct Cli {
    /// Cancel if the Desktop parent closes its input pipe.
    #[arg(long, hide = true)]
    desktop_parent_pipe: bool,
    /// Receive one length-prefixed request before monitoring the parent pipe.
    #[arg(long, hide = true, requires = "desktop_parent_pipe")]
    desktop_request_stdin: bool,
    /// Hold a shared lock on the Desktop preview work directory.
    #[arg(long, hide = true, requires = "desktop_request_stdin")]
    desktop_preview_lock: Option<PathBuf>,
    /// Hold a shared lock on Desktop-managed input images.
    #[arg(long, hide = true, requires = "desktop_request_stdin")]
    desktop_input_lock: Option<PathBuf>,
    /// Keep a recoverable output record in the request work directory.
    #[arg(
        long,
        hide = true,
        requires = "desktop_request_stdin",
        conflicts_with = "desktop_preview_lock"
    )]
    desktop_output_tracking: bool,
    /// Isolate the console for a Desktop-controlled job.
    #[cfg(windows)]
    #[arg(long, hide = true)]
    desktop_control: bool,
    #[command(subcommand)]
    command: Command,
}

#[derive(Subcommand)]
enum Command {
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

fn main() -> ExitCode {
    let cli = Cli::parse();
    if cli.desktop_parent_pipe {
        signal_cancel::enable_parent_pipe();
    }
    if cli.desktop_request_stdin {
        match &cli.command {
            Command::Render { request } | Command::Thumbnail { request }
                if request == std::path::Path::new("-") => {}
            _ => {
                eprintln!(
                    "Desktop pipe requests require render or thumbnail with '-' as the request"
                );
                return ExitCode::FAILURE;
            }
        }
    }
    if cli.desktop_preview_lock.is_some() && !matches!(cli.command, Command::Render { .. }) {
        eprintln!("preview lock requires a render request");
        return ExitCode::FAILURE;
    }
    if cli.desktop_output_tracking && !matches!(cli.command, Command::Render { .. }) {
        eprintln!("output tracking requires a render request");
        return ExitCode::FAILURE;
    }
    if cli.desktop_input_lock.is_some()
        && !matches!(
            cli.command,
            Command::Render { .. } | Command::Thumbnail { .. }
        )
    {
        eprintln!("input lock requires a render or thumbnail request");
        return ExitCode::FAILURE;
    }
    #[cfg(windows)]
    if cli.desktop_control {
        if let Err(error) = windows_desktop::prepare() {
            eprintln!("cannot prepare Desktop console: {error}");
            return ExitCode::FAILURE;
        }
    }
    let _preview_lock = match cli
        .desktop_preview_lock
        .as_deref()
        .map(preview_lock::acquire)
        .transpose()
    {
        Ok(lock) => lock,
        Err(error) => {
            eprintln!("cannot lock preview work: {error}");
            return ExitCode::FAILURE;
        }
    };
    let _input_lock = match cli
        .desktop_input_lock
        .as_deref()
        .map(input_lock::acquire)
        .transpose()
    {
        Ok(lock) => lock,
        Err(error) => {
            eprintln!("cannot lock Desktop inputs: {error}");
            return ExitCode::FAILURE;
        }
    };
    let request_bytes = if cli.desktop_request_stdin {
        let result = (|| -> std::io::Result<Vec<u8>> {
            let mut input = std::io::stdin().lock();
            let mut header = [0u8; 4];
            input.read_exact(&mut header)?;
            let length = u32::from_be_bytes(header) as usize;
            if length > 1024 * 1024 {
                return Err(std::io::Error::new(
                    std::io::ErrorKind::InvalidData,
                    "request exceeds size limit",
                ));
            }
            let mut bytes = vec![0; length];
            input.read_exact(&mut bytes)?;
            Ok(bytes)
        })();
        match result {
            Ok(bytes) => Some(bytes),
            Err(error) => {
                eprintln!("cannot read Desktop request: {error}");
                return ExitCode::FAILURE;
            }
        }
    } else {
        None
    };
    match cli.command {
        #[cfg(windows)]
        Command::RecoverOutputRecords { directory } => {
            match pictsumu_renderer_core::work::output_recovery::recover_tracked(
                &directory,
                |path, error| eprintln!("Cannot recover output record {}: {error}", path.display()),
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
        Command::InspectOutputRecords { directory } => {
            let mut pending = 0u64;
            let result = pictsumu_renderer_core::work::output_journal::visit_records(
                &directory,
                |record| {
                    pending += 1;
                    eprintln!("Unrecovered temporary output: {}", record.staging.display());
                    Ok(false)
                },
                |path, error| eprintln!("Cannot inspect output record {}: {error}", path.display()),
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
        Command::RecoverPreview { directory } => {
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
        Command::RecoverWork { directory } => {
            let _cancel = match signal_cancel::SignalCancel::new() {
                Ok(cancel) => cancel,
                Err(error) => {
                    eprintln!("cannot prepare work recovery: {error}");
                    return ExitCode::FAILURE;
                }
            };
            match pictsumu_renderer_core::work::render_recovery::recover_render_stores(&directory) {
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
        Command::DesktopCancel { pid, started_ms } => {
            match windows_desktop::cancel(pid, started_ms) {
                Ok(()) => ExitCode::SUCCESS,
                Err(error) => {
                    eprintln!("cannot send cancellation: {error}");
                    ExitCode::FAILURE
                }
            }
        }
        Command::Render { request } => draw_cli::main(
            &request,
            request_bytes.as_deref(),
            cli.desktop_output_tracking,
        ),
        Command::TextBounds { request } => text_bounds_cli::main(&request),
        Command::Thumbnail { request } => thumbnail_cli::main(&request, request_bytes.as_deref()),
    }
}
