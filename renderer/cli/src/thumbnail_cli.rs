//! サムネイル生成の CLI 入口、イベントと画像寸法の出力。

use std::{path::Path, process::ExitCode};

/// 要求ファイルまたはフレームからサムネイルを生成し、寸法・進捗・終了コードを返す。
pub fn main(request: &Path, bytes: Option<&[u8]>) -> ExitCode {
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
            println!("WARNING {message}")
        }
        pictsumu_renderer_core::render::execute::RenderEvent::Log(message) => {
            println!("{message}")
        }
        pictsumu_renderer_core::render::execute::RenderEvent::Error(message) => {
            eprintln!("{message}")
        }
    };
    let result = match bytes {
        Some(bytes) => pictsumu_renderer_core::render::thumbnail_request::generate_request_bytes(
            bytes,
            cancel.token(),
            event,
        ),
        None => pictsumu_renderer_core::render::thumbnail::generate_request(
            request,
            cancel.token(),
            event,
        ),
    };
    match result {
        Ok(result) => {
            println!(
                "RESULT {}",
                serde_json::to_string(&result).expect("serializable result")
            );
            ExitCode::SUCCESS
        }
        Err(error) => {
            eprintln!("{error}");
            if error.kind() == std::io::ErrorKind::Interrupted && cancel.token().is_cancelled() {
                ExitCode::from(4)
            } else {
                ExitCode::FAILURE
            }
        }
    }
}
