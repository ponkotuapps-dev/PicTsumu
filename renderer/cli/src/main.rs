//! コマンドライン引数の解析、Desktop との接続条件の検証、単発処理の起動。

use clap::Parser;
use command::Command;
use std::{io::Read, path::PathBuf, process::ExitCode};

mod command;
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

/// CLI 引数を検証し、必要なロック・親パイプ監視を設定してサブコマンドを実行する。
fn main() -> ExitCode {
    let cli = Cli::parse();
    if cli.desktop_parent_pipe {
        signal_cancel::enable_parent_pipe();
    }
    if cli.desktop_request_stdin && !cli.command.has_pipe_request() {
        eprintln!("Desktop pipe requests require render or thumbnail with '-' as the request");
        return ExitCode::FAILURE;
    }
    if cli.desktop_preview_lock.is_some() && !cli.command.is_render() {
        eprintln!("preview lock requires a render request");
        return ExitCode::FAILURE;
    }
    if cli.desktop_output_tracking && !cli.command.is_render() {
        eprintln!("output tracking requires a render request");
        return ExitCode::FAILURE;
    }
    if cli.desktop_input_lock.is_some() && !cli.command.uses_images() {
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
            let mut bytes = Vec::new();
            let mut buffer = [0u8; 16 * 1024];
            while bytes.len() < length {
                let count = (length - bytes.len()).min(buffer.len());
                input.read_exact(&mut buffer[..count])?;
                bytes.try_reserve(count).map_err(std::io::Error::other)?;
                bytes.extend_from_slice(&buffer[..count]);
            }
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
    cli.command
        .execute(request_bytes.as_deref(), cli.desktop_output_tracking)
}
