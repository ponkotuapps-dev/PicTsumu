//! 文字境界計測の CLI 入口と結果・終了コードの出力。

use std::{path::Path, process::ExitCode};

/// 文字計測要求を読み込み、結果を出力して終了コードを返す。
pub fn main(request: &Path) -> ExitCode {
    let cancel = match crate::signal_cancel::SignalCancel::new() {
        Ok(cancel) => cancel,
        Err(error) => {
            eprintln!("{error}");
            return ExitCode::FAILURE;
        }
    };
    match pictsumu_renderer_core::render::text_bounds::measure_request(request, cancel.token()) {
        Ok(bounds) => {
            println!(
                "RESULT {}",
                serde_json::to_string(&bounds).expect("serializable bounds")
            );
            ExitCode::SUCCESS
        }
        Err(error) => {
            eprintln!("{error}");
            ExitCode::FAILURE
        }
    }
}
