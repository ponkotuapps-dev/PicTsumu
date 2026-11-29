//! CLI のサブコマンド、引数検証、ヘルプと非 Unicode パスの結合試験。

mod support;

use std::process::Command;

/// 試験対象の CLI バイナリを起動する Command を作成する。
fn cli() -> Command {
    Command::new(support::cli_path())
}

/// Test case: Help and version describe the existing subcommands.
#[test]
fn help_and_version_describe_the_existing_subcommands() {
    let help = cli().arg("--help").output().unwrap();
    assert!(help.status.success());
    let text = String::from_utf8(help.stdout).unwrap();
    assert!(
        !text.contains("inspect"),
        "removed command still shown: {text}"
    );
    for command in ["render", "thumbnail", "textBounds", "text-bounds"] {
        assert!(text.contains(command), "missing {command}: {text}");
        let subcommand_help = cli().args([command, "--help"]).output().unwrap();
        assert!(subcommand_help.status.success());
    }
    let version = cli().arg("--version").output().unwrap();
    assert!(version.status.success());
    assert!(String::from_utf8(version.stdout)
        .unwrap()
        .contains(env!("CARGO_PKG_VERSION")));
}

/// Test case: Invalid commands and missing or extra arguments fail before running.
#[test]
fn invalid_commands_and_missing_or_extra_arguments_fail_before_running() {
    for arguments in [
        vec![],
        vec!["missing"],
        vec!["render"],
        vec!["thumbnail"],
        vec!["inspect", "image.png"],
        vec!["render", "a", "b"],
    ] {
        let result = cli().args(&arguments).output().unwrap();
        assert_eq!(result.status.code(), Some(2), "{arguments:?}");
        assert!(result.stdout.is_empty(), "{arguments:?}");
        assert!(String::from_utf8(result.stderr).unwrap().contains("Usage:"));
    }
}

/// Test case: Request path need not be Unicode.
#[cfg(unix)]
#[test]
fn request_path_need_not_be_unicode() {
    use std::{ffi::OsString, os::unix::ffi::OsStringExt};
    let dir = std::env::temp_dir().join(format!("pictsumu-args-{}", std::process::id()));
    std::fs::create_dir(&dir).unwrap();
    let path = dir.join(OsString::from_vec(b"request-\xff.json".to_vec()));
    let output = dir.join("output.png");
    let spec = serde_json::json!({
        "version": 1, "output": {"filePath": output, "format": "png"},
        "workDir": dir, "drawCommands": [
            {"type": "rectFill", "left": 0, "top": 0, "right": 1, "bottom": 1, "color": "#FFFF0000"}
        ]
    });
    std::fs::write(&path, serde_json::to_vec(&spec).unwrap()).unwrap();
    let result = cli().arg("render").arg(&path).output().unwrap();
    assert!(
        result.status.success(),
        "{}",
        String::from_utf8_lossy(&result.stderr)
    );
    assert!(output.exists());
    std::fs::remove_dir_all(dir).unwrap();
}
