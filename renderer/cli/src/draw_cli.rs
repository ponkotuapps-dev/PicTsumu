//! Single-shot command renderer; intentionally independent of worker state.
use std::{path::Path, process::ExitCode};

/// 要求ファイルまたは受信済みフレームを描画し、進捗と終了コードを CLI に返す。
pub fn main(request: &Path, bytes: Option<&[u8]>, track_output: bool) -> ExitCode {
    let cancel = match crate::signal_cancel::SignalCancel::new() {
        Ok(cancel) => cancel,
        Err(error) => {
            eprintln!("{error}");
            return ExitCode::FAILURE;
        }
    };
    let event = |event: pictsumu_renderer_core::render::execute::RenderEvent<'_>| match event {
        pictsumu_renderer_core::render::execute::RenderEvent::Progress { row, total } => {
            println!("PROGRESS {row} {total}")
        }
        pictsumu_renderer_core::render::execute::RenderEvent::Warning(message) => {
            println!("WARNING {}", message.replace(['\r', '\n'], " "))
        }
        pictsumu_renderer_core::render::execute::RenderEvent::Log(message) => {
            println!("{}", message.replace(['\r', '\n'], " "))
        }
        pictsumu_renderer_core::render::execute::RenderEvent::Error(message) => {
            eprintln!("{}", message.replace(['\r', '\n'], " "))
        }
    };
    let result = match bytes {
        Some(bytes) => pictsumu_renderer_core::render::execute::render_request_bytes_with_tracking(
            bytes,
            cancel.token(),
            track_output,
            event,
        ),
        None => {
            pictsumu_renderer_core::render::execute::render_request(request, cancel.token(), event)
        }
    };
    match result {
        Ok(()) => {
            println!("Render completed");
            ExitCode::SUCCESS
        }
        Err(error)
            if error.kind() == std::io::ErrorKind::Interrupted && cancel.token().is_cancelled() =>
        {
            ExitCode::from(4)
        }
        Err(_) => ExitCode::FAILURE,
    }
}
