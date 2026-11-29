//! プロジェクトのネイティブビルドを補助する。
//!
//! Linux では pkg-config で libpng・libjpeg・libwebp・FreeType を検出し、
//! Cargo workspace をビルドする。C ライブラリの取得やビルドは行わず、
//! 事前にインストールされたものを使用する。通常の cargo build も同じ
//! システムライブラリを使用する。
use std::{
    env,
    ffi::OsString,
    path::{Path, PathBuf},
    process::{Command, ExitCode},
};

/// 外部コマンドを実行し、異常終了をエラーとして返す。
fn run(command: &mut Command) -> Result<(), String> {
    eprintln!("+ {command:?}");
    let status = command
        .status()
        .map_err(|e| format!("cannot start {command:?}: {e}"))?;
    if status.success() {
        Ok(())
    } else {
        Err(format!("{command:?} failed: {status}"))
    }
}

/// 事前準備が必要なファイルが存在することを検査する。
fn required_file(path: &Path) -> Result<(), String> {
    if path.is_file() {
        Ok(())
    } else {
        Err(format!(
            "required file not found: {}. Prepare the prerequisite described in README.md",
            path.display()
        ))
    }
}

/// ターゲットの準備済みネイティブライブラリprefixを特定する。
fn native_prefix(root: &Path, variable: &str, triplet: &str) -> Result<PathBuf, String> {
    let vcpkg_root = env::var_os("VCPKG_ROOT")
        .map(PathBuf::from)
        .unwrap_or_else(|| root.join("vcpkg"));
    let prefix = env::var_os(variable)
        .map(PathBuf::from)
        .unwrap_or_else(|| vcpkg_root.join("installed").join(triplet));
    for name in [
        "include/ft2build.h",
        "include/freetype/freetype.h",
        "lib/libfreetype.a",
        "include/png.h",
        "include/jpeglib.h",
        "include/webp/decode.h",
        "include/webp/encode.h",
        "lib/libpng16.a",
        "lib/libjpeg.a",
        "lib/libwebp.a",
        "lib/libsharpyuv.a",
    ] {
        required_file(&prefix.join(name)).map_err(|error| {
            format!(
                "{error} (prefix: {}; override with {variable})",
                prefix.display()
            )
        })?;
    }
    Ok(prefix)
}

/// local.properties に指定された Android SDK のパスを取得する。
fn sdk_from_local_properties(root: &Path) -> Option<PathBuf> {
    let contents = std::fs::read_to_string(root.join("local.properties")).ok()?;
    for line in contents.lines() {
        let line = line.trim();
        if line.starts_with('#') || line.starts_with('!') {
            continue;
        }
        if let Some((key, value)) = line.split_once('=') {
            if key.trim() == "sdk.dir" {
                let value = value
                    .trim()
                    .replace("\\ ", " ")
                    .replace("\\:", ":")
                    .replace("\\\\", "\\");
                if !value.is_empty() {
                    return Some(PathBuf::from(value));
                }
            }
        }
    }
    None
}

/// SDK 配下にある利用可能な NDK から最も新しい版を選択する。
fn highest_ndk(sdk: &Path) -> Option<PathBuf> {
    let mut versions: Vec<(Vec<u64>, PathBuf)> = std::fs::read_dir(sdk.join("ndk"))
        .ok()?
        .filter_map(Result::ok)
        .filter_map(|entry| {
            let name = entry.file_name().into_string().ok()?;
            let version = name
                .split('.')
                .map(str::parse::<u64>)
                .collect::<Result<Vec<_>, _>>()
                .ok()?;
            let compiler = entry
                .path()
                .join("toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-ar");
            if entry.path().is_dir() && compiler.is_file() {
                Some((version, entry.path()))
            } else {
                None
            }
        })
        .collect();
    versions.sort_by(|a, b| a.0.cmp(&b.0));
    versions.pop().map(|(_, path)| path)
}

/// 環境設定と SDK の配置から NDK のパスを決定する。
fn android_ndk(root: &Path) -> Result<PathBuf, String> {
    if let Some(path) = env::var_os("ANDROID_NDK_HOME") {
        return Ok(PathBuf::from(path));
    }
    let sdk = sdk_from_local_properties(root)
        .or_else(|| env::var_os("ANDROID_HOME").map(PathBuf::from))
        .or_else(|| env::var_os("ANDROID_SDK_ROOT").map(PathBuf::from))
        .ok_or(
            "Android SDK not found; set sdk.dir in local.properties or ANDROID_HOME; see README.md",
        )?;
    highest_ndk(&sdk).ok_or_else(|| format!(
        "No installed Android NDK found under {}; set ANDROID_NDK_HOME or install an NDK; see README.md", sdk.display()
    ))
}

/// Windows 向けの準備済み zlib ライブラリ配置を取得する。
fn windows_zlib_dir() -> Result<PathBuf, String> {
    let output = Command::new("x86_64-w64-mingw32-gcc")
        .arg("-print-file-name=libz.a")
        .output()
        .map_err(|e| format!("MinGW compiler is required (README.md): {e}"))?;
    if !output.status.success() {
        return Err("cannot locate MinGW zlib; see README.md".into());
    }
    let text = std::str::from_utf8(&output.stdout)
        .map_err(|e| e.to_string())?
        .trim();
    let library = PathBuf::from(text);
    required_file(&library)?;
    let library = library.canonicalize().map_err(|e| e.to_string())?;
    Ok(library.parent().expect("library directory").to_path_buf())
}

/// 対象 OS・ABI の依存を検査し、指定プロファイルで Cargo ビルドを実行する。
fn native_build(kind: &str, abi: Option<&str>, release: bool) -> Result<(), String> {
    let renderer = Path::new(env!("CARGO_MANIFEST_DIR"))
        .parent()
        .expect("workspace");
    let root = renderer.parent().expect("project root");
    let (target, prefix, compiler, archiver): (
        Option<&str>,
        Option<PathBuf>,
        Option<OsString>,
        Option<OsString>,
    ) = match (kind, abi) {
        ("linux", None) => {
            run(Command::new("pkg-config").args(["--exists", "libpng", "libjpeg", "libwebp", "freetype2"])).map_err(
                |e| {
                    format!(
                        "Linux libpng, libjpeg, libwebp and FreeType development files are required (README.md): {e}"
                    )
                },
            )?;
            (None, None, None, None)
        }
        ("windows", None) => {
            let prefix = native_prefix(root, "PICTSUMU_WINDOWS_PREFIX", "x64-mingw-static")?;
            let archiver = if cfg!(windows) {
                "x86_64-w64-mingw32-gcc-ar"
            } else {
                "x86_64-w64-mingw32-ar"
            };
            (
                Some("x86_64-pc-windows-gnu"),
                Some(prefix),
                Some("x86_64-w64-mingw32-gcc".into()),
                Some(archiver.into()),
            )
        }
        ("android", Some(abi @ ("arm64-v8a" | "x86_64"))) => {
            let (target, prefix_var) = if abi == "arm64-v8a" {
                ("aarch64-linux-android", "PICTSUMU_ANDROID_ARM64_PREFIX")
            } else {
                ("x86_64-linux-android", "PICTSUMU_ANDROID_X86_64_PREFIX")
            };
            let ndk = android_ndk(root)?;
            let bin = ndk.join("toolchains/llvm/prebuilt/linux-x86_64/bin");
            let compiler = bin.join(format!("{target}29-clang"));
            let archiver = bin.join("llvm-ar");
            required_file(&compiler)?;
            required_file(&archiver)?;
            (
                Some(target),
                Some(native_prefix(
                    root,
                    prefix_var,
                    if abi == "arm64-v8a" {
                        "arm64-android"
                    } else {
                        "x64-android"
                    },
                )?),
                Some(compiler.into_os_string()),
                Some(archiver.into_os_string()),
            )
        }
        _ => {
            return Err(
                "usage: cargo run -p xtask -- build <linux|windows|android> [arm64-v8a|x86_64]"
                    .into(),
            )
        }
    };
    let mut cargo = Command::new("cargo");
    cargo
        .current_dir(renderer)
        .env_remove("PICTSUMU_NATIVE_PREFIX");
    if let (Some(target), Some(prefix), Some(compiler), Some(archiver)) =
        (target, prefix.as_ref(), compiler, archiver)
    {
        let key = target.replace('-', "_");
        cargo
            .env("PICTSUMU_NATIVE_PREFIX", prefix)
            .env(format!("CC_{key}"), &compiler)
            .env(format!("AR_{key}"), &archiver)
            .env(
                format!("CARGO_TARGET_{}_LINKER", key.to_uppercase()),
                &compiler,
            );
    }
    if kind == "windows" {
        cargo.env("PICTSUMU_ZLIB_LIB_DIR", windows_zlib_dir()?);
    }
    cargo.arg("build");
    if release {
        cargo.arg("--release");
    }
    match target {
        None => {
            cargo.arg("--workspace");
        }
        Some(target) => {
            cargo.args([
                "-p",
                if kind == "windows" {
                    "pictsumu-renderer-cli"
                } else {
                    "pictsumu-renderer-android"
                },
                "--target",
                target,
            ]);
        }
    }
    run(&mut cargo)
}

/// xtask の引数を解析して対象ビルドを開始し、結果の終了コードを返す。
fn main() -> ExitCode {
    let args: Vec<String> = env::args().skip(1).collect();
    let result = match args.as_slice() {
        [command, kind] if command == "build" => native_build(kind, None, false),
        [command, kind, flag] if command == "build" && flag == "--release" => {
            native_build(kind, None, true)
        }
        [command, kind, abi] if command == "build" => native_build(kind, Some(abi), false),
        [command, kind, abi, flag] if command == "build" && flag == "--release" => {
            native_build(kind, Some(abi), true)
        }
        _ => Err(
            "usage: cargo run -p xtask -- build <linux|windows|android> [ABI] [--release]".into(),
        ),
    };
    if let Err(error) = result {
        eprintln!("{error}");
        ExitCode::FAILURE
    } else {
        ExitCode::SUCCESS
    }
}

#[cfg(test)]
mod tests {
    //! Android SDK の解決と NDK の版選択を検証する。
    use super::{highest_ndk, sdk_from_local_properties};
    use std::{fs, path::Path};

    /// Test case: SDK configuration and latest available NDK are detected.
    #[test]
    fn sdk_configuration_and_latest_available_ndk_are_detected() {
        let root = std::env::temp_dir().join(format!("pictsumu-sdk-{}", std::process::id()));
        let sdk = root.join("sdk with spaces");
        for version in ["9.0.0", "10.0.0", "99.0.0-preview"] {
            let bin = sdk
                .join("ndk")
                .join(version)
                .join("toolchains/llvm/prebuilt/linux-x86_64/bin");
            fs::create_dir_all(&bin).unwrap();
            fs::write(bin.join("llvm-ar"), "").unwrap();
        }
        fs::create_dir_all(sdk.join("ndk/100.0.0")).unwrap();
        let escaped = sdk.to_string_lossy().replace(' ', "\\ ");
        fs::write(
            root.join("local.properties"),
            format!("# test\nsdk.dir={escaped}\n"),
        )
        .unwrap();
        assert_eq!(
            sdk_from_local_properties(&root).as_deref(),
            Some(sdk.as_path())
        );
        assert_eq!(
            highest_ndk(&sdk).as_deref(),
            Some(Path::new(&sdk).join("ndk/10.0.0").as_path())
        );
        fs::remove_dir_all(root).unwrap();
    }
}
