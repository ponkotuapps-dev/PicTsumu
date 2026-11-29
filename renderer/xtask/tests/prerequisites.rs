//! クロスビルド前のネイティブ依存検証と自動取得しない契約を確認する。

use std::{fs, process::Command};

/// Test case: Missing cross dependencies fail without downloading.
#[test]
fn missing_cross_dependencies_fail_without_downloading() {
    let dir = std::env::temp_dir().join(format!("pictsumu-xtask-prereq-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let output = Command::new(env!("CARGO_BIN_EXE_xtask"))
        .args(["build", "windows"])
        .env_remove("PICTSUMU_WINDOWS_PREFIX")
        .env("VCPKG_ROOT", &dir)
        .env("PATH", &dir)
        .output()
        .unwrap();
    assert!(!output.status.success());
    let error = String::from_utf8_lossy(&output.stderr);
    assert!(error.contains("PICTSUMU_WINDOWS_PREFIX"), "{error}");
    assert!(error.contains("README.md"), "{error}");
    assert!(error.contains("x64-mingw-static"), "{error}");
    assert_eq!(fs::read_dir(&dir).unwrap().count(), 0);
    fs::remove_dir(dir).unwrap();
}

/// Test case: Missing header is reported before any build.
#[test]
fn missing_header_is_reported_before_any_build() {
    let dir = std::env::temp_dir().join(format!("pictsumu-xtask-empty-{}", std::process::id()));
    fs::create_dir(&dir).unwrap();
    let output = Command::new(env!("CARGO_BIN_EXE_xtask"))
        .args(["build", "windows"])
        .env("PICTSUMU_WINDOWS_PREFIX", &dir)
        .output()
        .unwrap();
    assert!(!output.status.success());
    let error = String::from_utf8_lossy(&output.stderr);
    assert!(error.contains("include/ft2build.h"), "{error}");
    assert!(!error.contains("curl"), "{error}");
    fs::remove_dir(dir).unwrap();
}

/// Test case: WebP is required before cross compilation.
#[test]
fn webp_is_required_before_cross_compilation() {
    let dir = std::env::temp_dir().join(format!("pictsumu-xtask-webp-{}", std::process::id()));
    fs::create_dir_all(dir.join("include")).unwrap();
    fs::create_dir_all(dir.join("include/freetype")).unwrap();
    fs::create_dir_all(dir.join("lib")).unwrap();
    fs::write(dir.join("include/ft2build.h"), "").unwrap();
    fs::write(dir.join("include/freetype/freetype.h"), "").unwrap();
    fs::write(dir.join("lib/libfreetype.a"), "").unwrap();
    fs::write(dir.join("include/png.h"), "").unwrap();
    fs::write(dir.join("include/jpeglib.h"), "").unwrap();
    let output = Command::new(env!("CARGO_BIN_EXE_xtask"))
        .args(["build", "windows"])
        .env("PICTSUMU_WINDOWS_PREFIX", &dir)
        .output()
        .unwrap();
    assert!(!output.status.success());
    assert!(String::from_utf8_lossy(&output.stderr).contains("include/webp/decode.h"));
    fs::remove_dir_all(dir).unwrap();
}
