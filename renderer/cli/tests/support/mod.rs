//! Resolve test artifacts on the target OS, including Linux-to-Windows builds.
#![allow(dead_code)]

use std::path::PathBuf;

/// Cargo がビルドした試験対象 CLI のパスを返す。
pub fn cli_path() -> PathBuf {
    let built = PathBuf::from(env!("CARGO_BIN_EXE_pictsumu-renderer-cli"));
    if built.is_file() {
        return built;
    }
    let executable = std::env::current_exe().expect("cannot locate test executable");
    executable
        .ancestors()
        .map(|dir| {
            dir.join(if cfg!(windows) {
                "pictsumu-renderer-cli.exe"
            } else {
                "pictsumu-renderer-cli"
            })
        })
        .find(|path| path.is_file())
        .expect("cannot locate CLI in test executable's parent directories")
}

/// CLI パッケージの Cargo.toml があるディレクトリを返す。
pub fn manifest_dir() -> PathBuf {
    let built = PathBuf::from(env!("CARGO_MANIFEST_DIR"));
    if built.join("Cargo.toml").is_file() {
        return built;
    }
    let executable = std::env::current_exe().expect("cannot locate test executable");
    executable
        .ancestors()
        .map(|dir| dir.join("renderer/cli"))
        .find(|path| path.join("Cargo.toml").is_file())
        .expect("cannot locate repository containing the test executable")
}
