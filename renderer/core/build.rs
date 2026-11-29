//! 対象プラットフォームのネイティブ依存と C コーデックのビルド・リンク設定。

use std::{env, path::PathBuf};

/// ターゲットに応じてネイティブライブラリと C ソースをコンパイル・リンクする。
fn main() {
    let sources = [
        "src/codecs/png.c",
        "src/font/text_font.c",
        "src/codecs/jpeg_decode.c",
        "src/codecs/jpeg_encode.c",
        "src/codecs/webp_encode.c",
        "src/codecs/webp_decode.c",
        "src/codecs/work_file.c",
        "src/work/commit_file.c",
    ];
    for source in sources {
        println!("cargo:rerun-if-changed={source}");
    }
    println!("cargo:rerun-if-changed=src/work/platform_io.h");
    println!("cargo:rerun-if-env-changed=PICTSUMU_NATIVE_PREFIX");
    println!("cargo:rerun-if-env-changed=PICTSUMU_ZLIB_LIB_DIR");

    let target = env::var("TARGET").expect("Cargo target");
    let host = env::var("HOST").expect("Cargo host");
    println!("cargo:rerun-if-changed=src/work/open_directory_linux.c");
    let prefix = env::var_os("PICTSUMU_NATIVE_PREFIX").map(PathBuf::from);
    let mut native = cc::Build::new();
    native
        .files(sources)
        .include("src/work")
        .std("c11")
        .warnings(true)
        .extra_warnings(true);
    if target.contains("linux") && !target.contains("android") {
        native.file("src/work/open_directory_linux.c");
    }
    if let Some(ref prefix) = prefix {
        native.include(prefix.join("include"));
    } else {
        assert_eq!(
            target, host,
            "cross-compilation requires PICTSUMU_NATIVE_PREFIX with target libraries and headers"
        );
        // Ask pkg-config for metadata first, but emit link instructions after the wrapper archive.
        for package in ["libpng", "libjpeg", "libwebp", "freetype2"] {
            let info = pkg_config::Config::new()
                .cargo_metadata(false)
                .probe(package)
                .unwrap_or_else(|error| {
                    panic!("{package} development files are required: {error}")
                });
            for include in info.include_paths {
                native.include(include);
            }
        }
    }
    native.compile("pictsumu_codecs");
    if prefix.is_none() {
        println!("cargo:rustc-link-lib=z");
    }

    if let Some(prefix) = prefix {
        println!(
            "cargo:rustc-link-search=native={}",
            prefix.join("lib").display()
        );
        println!("cargo:rustc-link-lib=static=freetype");
        println!("cargo:rustc-link-lib=static=png16");
        println!("cargo:rustc-link-lib=static=jpeg");
        println!("cargo:rustc-link-lib=static=webp");
        println!("cargo:rustc-link-lib=static=sharpyuv");
        if target.contains("windows") {
            if let Some(dir) = env::var_os("PICTSUMU_ZLIB_LIB_DIR") {
                println!(
                    "cargo:rustc-link-search=native={}",
                    PathBuf::from(dir).display()
                );
            }
            println!("cargo:rustc-link-lib=static=z");
        } else {
            println!("cargo:rustc-link-lib=z");
            println!("cargo:rustc-link-lib=m");
        }
    } else {
        for package in ["libpng", "libjpeg", "libwebp", "freetype2"] {
            pkg_config::Config::new()
                .probe(package)
                .expect("native library metadata");
        }
    }
}
