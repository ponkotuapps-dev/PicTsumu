# Ubuntu でのビルド

Ubuntu 上で Linux Desktop・Android 向けのビルド、または Windows 向けのクロスビルドを行うための準備を説明する。
各対象に必要なツールとライブラリを用意してから、後述のビルド手順を実行する。
特に断りのないコマンドはプロジェクトルートで実行する。

## 開発用 Python ハーネス

画像の結合試験・試験画像生成など、一部の開発用スクリプトに Python を使う。通常の製品ビルドに Python は不要。Linux では OS に Python 3.9 以降がインストールされ、`python3` で実行できることを前提とする。以下はプロジェクトルートから実行する。

```sh
python3 --version
python3 scripts/check_tracked_path_collisions.py
```

Pillow を使う画像試験を行う場合は、Ubuntu のパッケージを必要に応じてインストールする。

```sh
sudo apt install python3-pil
python3 -m PIL
```

試験ごとの Python・Pillow・コーデックなどの依存と再生成時の注意は [自動試験計画](plans/自動試験計画.md#python-と画像試験の依存制限) を参照する。全スクリプトと全バージョンの組合せは検証していない。

## Debian / Ubuntu パッケージ

```sh
sudo apt update
sudo apt install build-essential linux-libc-dev pkg-config libpng-dev libjpeg-dev libwebp-dev libfreetype-dev zlib1g-dev curl ca-certificates openjdk-21-jdk unzip
```

- `build-essential`：C コンパイラ・`ar` など
- `linux-libc-dev`：Linux API のヘッダー
- `pkg-config`：ライブラリの検出
- `libpng-dev`・`libjpeg-dev`・`libwebp-dev`・`libfreetype-dev`・`zlib1g-dev`：各ライブラリの開発パッケージ
- `curl`・`ca-certificates`：rustup などの取得
- `openjdk-21-jdk`：Gradle と Android SDK ツールに使う JDK
- `unzip`：Android SDK コマンドラインツールの展開

### pkg-config で確認

各ライブラリのバージョンと、コンパイル・リンクに必要なオプションを確認する。

```sh
for package in libpng libjpeg libwebp freetype2 zlib; do
  echo "[$package]"
  pkg-config --modversion "$package"
  pkg-config --cflags --libs "$package"
done
```

## Rust / Cargo

Rust と Cargo は上記の apt コマンドには含まれない。
[rustup のインストール手順](https://rustup.rs/) に従って用意する。最小構成の場合は、標準ライブラリの著作権情報を同梱するため `rustup component add rust-docs` も実行する。
クロスビルドでは、後述する `rustup target add` で対象を追加する。
インストール直後のシェルでは、`source "$HOME/.cargo/env"` で Cargo を PATH に追加する。

## Android SDK

Android アプリや Android 向け renderer をビルドする場合は、[Android SDK Command-Line Tools](https://developer.android.com/studio#command-line-tools-only) を用意する。Android Studio に同梱の SDK も利用できる。ライセンス条件を確認し、SDK に必要なパッケージをインストールする。例えば SDK を `$HOME/android-sdk` に置く場合は、Linux 用 Command-Line Tools の ZIP を取得してから次を実行する。

```sh
export ANDROID_HOME="$HOME/android-sdk"
mkdir -p "$ANDROID_HOME/cmdline-tools"
unzip /path/to/commandlinetools-linux.zip -d "$ANDROID_HOME/cmdline-tools"
mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
  'platforms;android-37.0' 'platform-tools' 'ndk;29.0.14206865' 'cmake;3.22.1'
```

`ANDROID_HOME` は後のシェルでも設定する。既存の SDK を使う場合はそのパスを指定し、不足するパッケージを追加する。Android アプリのビルドには、後述する Android 向け C ライブラリと Rust ターゲットも必要。


## Cargoパッケージ

```
cargo fetch --manifest-path renderer/Cargo.toml
```

## vcpkg の準備

Windows または Android のクロスビルドに vcpkg を使う場合は、プロジェクトルートで次を実行する。既に `vcpkg/` を準備済みなら clone と bootstrap は不要。vcpkg とライブラリの取得は開発者が明示的に行う。

```sh
sudo apt install git curl zip unzip tar pkg-config cmake ninja-build
git clone https://github.com/microsoft/vcpkg.git
export VCPKG_ROOT="$PWD/vcpkg"
"$VCPKG_ROOT/bootstrap-vcpkg.sh"
```

## Windows クロスビルド（Linux ホスト）

MinGW-w64 の x86_64 コンパイラ・binutils、Windows 用 zlib、Rust ターゲット、および **Windows x86_64 向け**に構築済みの libpng・libjpeg・libwebp・FreeType を用意する。Linux 向けライブラリは使えない。

```sh
sudo apt install gcc-mingw-w64-x86-64 g++-mingw-w64-x86-64 binutils-mingw-w64-x86-64 libz-mingw-w64-dev
rustup target add x86_64-pc-windows-gnu
```

既定ではプロジェクト内の `vcpkg/installed/x64-mingw-static/` を自動検出する。別の vcpkg を使う場合は `VCPKG_ROOT`、別の配置を直接指定する場合は `PICTSUMU_WINDOWS_PREFIX` を設定できる。後者が優先される。`PICTSUMU_WINDOWS_PREFIX` は、**Windows x86_64／MinGW-w64 向けにコンパイル済みの libpng・libjpeg・libwebp・FreeType のインストール先ディレクトリ**を指定する。その直下に、少なくとも次のファイルが必要：

```text
指定するディレクトリ/
├── include/
│   ├── ft2build.h と freetype/freetype.h
│   ├── png.h
│   ├── jpeglib.h
│   ├── webp/decode.h と webp/encode.h
│   └── 各ライブラリが必要とする関連ヘッダー
└── lib/
    ├── libpng16.a
    ├── libfreetype.a
    ├── libjpeg.a
    ├── libwebp.a
    └── libsharpyuv.a
```

たとえば上記の `include` と `lib` が `/opt/pictsumu/windows-x86_64/` の直下にある場合は、`export PICTSUMU_WINDOWS_PREFIX=/opt/pictsumu/windows-x86_64` と指定する。ヘッダーや `.a` ファイルそのもののパスではない。`xtask` は上記のヘッダーとライブラリの存在を確認し、実際のアーキテクチャ・ABI の適合はビルド時に確認される。zlib は別途 MinGW のリンカが見つける `libz.a` を使用する。

#### vcpkg を使ったライブラリの準備例

Ubuntu 上で、[vcpkg の MinGW 向け triplet](https://learn.microsoft.com/en-us/vcpkg/users/platforms/mingw) を使ってライブラリを準備できる。次の例はライブラリのソースをネットワークから取得する。`xtask` の実行中にこれらの取得を行うことはない。

```sh
export VCPKG_ROOT="$PWD/vcpkg"
"$VCPKG_ROOT/vcpkg" install \
  libpng:x64-mingw-static \
  libjpeg-turbo:x64-mingw-static \
  'freetype[core]:x64-mingw-static' \
  libwebp:x64-mingw-static
```

`freetype[core]` は既定の追加機能を含めない構成で、上記コマンドはライブラリ準備時に明示的に実行する。

生成先は通常 `$VCPKG_ROOT/installed/x64-mingw-static/`。プロジェクト内の `vcpkg/` を使う場合は後のセッションで `VCPKG_ROOT` や prefix を設定せずにビルドできる。準備したファイルは次のように確認する。

```sh
WINDOWS_PREFIX="$VCPKG_ROOT/installed/x64-mingw-static"
ls "$WINDOWS_PREFIX/include/ft2build.h" \
   "$WINDOWS_PREFIX/include/freetype/freetype.h" \
   "$WINDOWS_PREFIX/lib/libfreetype.a" \
   "$WINDOWS_PREFIX/include/png.h" \
   "$WINDOWS_PREFIX/include/jpeglib.h" \
   "$WINDOWS_PREFIX/lib/libpng16.a" \
   "$WINDOWS_PREFIX/lib/libjpeg.a" \
   "$WINDOWS_PREFIX/include/webp/decode.h" \
   "$WINDOWS_PREFIX/include/webp/encode.h" \
   "$WINDOWS_PREFIX/lib/libwebp.a" \
   "$WINDOWS_PREFIX/lib/libsharpyuv.a"
cargo run --manifest-path renderer/Cargo.toml -p xtask -- build windows
```

`libwebp` はネイティブビルドの必須依存。vcpkg のリビジョンや依存バージョンはこの例では固定していない。

## Android クロスビルド（Linux ホスト）

Rust renderer のAndroid向けビルドに使う依存関係を vcpkg で取得する例。

既定ではプロジェクト内の `vcpkg/installed/arm64-android/` と `vcpkg/installed/x64-android/` を自動検出する。別の vcpkg は `VCPKG_ROOT` で指定でき、ABI ごとの prefix 変数を設定した場合はそちらが優先される。

`PICTSUMU_ANDROID_ARM64_PREFIX` と `PICTSUMU_ANDROID_X86_64_PREFIX` は、それぞれ **Android の `arm64-v8a` 用と `x86_64` 用にコンパイル済みの libpng・libjpeg・libwebp・FreeType のインストール先ディレクトリ**を指定する。２つは異なる ABI のため、Windows 用の prefix や互いのライブラリを流用しない。それぞれに次のファイルが必要：

```text
各 prefix/
├── include/
│   ├── ft2build.h と freetype/freetype.h
│   ├── png.h
│   ├── jpeglib.h
│   └── webp/{decode.h,encode.h}
└── lib/
    ├── libpng16.a
    ├── libfreetype.a
    ├── libjpeg.a
    ├── libwebp.a
    └── libsharpyuv.a
```

各ライブラリに付属する関連ヘッダーも必要。zlib は Android NDK のものを使う。Android SDK Platform 37、NDK、CMake、JDK、対応する Rust ターゲットと、ホスト用 C／C++ コンパイラを準備する。SDK は `ANDROID_HOME` または `local.properties` の `sdk.dir` で指定する。

#### vcpkg での準備例

[公式の Android 向け triplet](https://learn.microsoft.com/en-us/vcpkg/users/platforms/android) は `arm64-android` が `arm64-v8a`、`x64-android` が `x86_64` に対応する。ただし、この環境の既定 triplet は API 28 を指定している。以下では本アプリの最低 API 29 を指定した overlay triplet を明示的に作る。vcpkg のインストールとライブラリのダウンロードは、ビルドスクリプトとは別に開発者が実行する。

プロジェクトルートにいて、上記の「vcpkg の準備」に従い `vcpkg/` を準備済みの場合：

```sh
export VCPKG_ROOT="$PWD/vcpkg"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
mkdir -p build/vcpkg-triplets
cat > build/vcpkg-triplets/arm64-android.cmake <<'EOF'
set(VCPKG_TARGET_ARCHITECTURE arm64)
set(VCPKG_CRT_LINKAGE dynamic)
set(VCPKG_LIBRARY_LINKAGE static)
set(VCPKG_CMAKE_SYSTEM_NAME Android)
set(VCPKG_CMAKE_SYSTEM_VERSION 29)
set(VCPKG_MAKE_BUILD_TRIPLET "--host=aarch64-linux-android")
set(VCPKG_CMAKE_CONFIGURE_OPTIONS -DANDROID_ABI=arm64-v8a)
EOF
cat > build/vcpkg-triplets/x64-android.cmake <<'EOF'
set(VCPKG_TARGET_ARCHITECTURE x64)
set(VCPKG_CRT_LINKAGE dynamic)
set(VCPKG_LIBRARY_LINKAGE static)
set(VCPKG_CMAKE_SYSTEM_NAME Android)
set(VCPKG_CMAKE_SYSTEM_VERSION 29)
set(VCPKG_MAKE_BUILD_TRIPLET "--host=x86_64-linux-android")
set(VCPKG_CMAKE_CONFIGURE_OPTIONS -DANDROID_ABI=x86_64)
EOF
"$VCPKG_ROOT/vcpkg" install --overlay-triplets="$PWD/build/vcpkg-triplets" \
  libpng:arm64-android libjpeg-turbo:arm64-android libwebp:arm64-android 'freetype[core]:arm64-android' \
  libpng:x64-android libjpeg-turbo:x64-android libwebp:x64-android 'freetype[core]:x64-android'
```

`ANDROID_NDK_HOME` は実際にインストールした NDK ディレクトリに合わせる。
生成先は通常 `vcpkg/installed/arm64-android/` と `vcpkg/installed/x64-android/` となる。FreeType の準備状態は ABI ごとに確認できる。

```sh
for triplet in arm64-android x64-android; do
  ls "$VCPKG_ROOT/installed/$triplet/include/ft2build.h" \
     "$VCPKG_ROOT/installed/$triplet/include/freetype/freetype.h" \
     "$VCPKG_ROOT/installed/$triplet/lib/libfreetype.a"
done
```

プロジェクト内の vcpkg を使う場合、準備後は環境変数を設定せずビルドできる：

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo run --manifest-path renderer/Cargo.toml -p xtask -- build android arm64-v8a
cargo run --manifest-path renderer/Cargo.toml -p xtask -- build android x86_64
```

直接 `xtask` を実行する場合、NDK は `local.properties` の `sdk.dir`、次に `ANDROID_HOME`／`ANDROID_SDK_ROOT` にあるインストール済み NDK のうち最新の安定版から検出する。`ANDROID_NDK_HOME` を指定した場合はそちらを優先する。Gradle からの Rust ビルドも `ANDROID_NDK_HOME` があればそれを使う。Android Gradle Plugin の CMake ビルドは別途、AGP が選択した NDK を使用し、不足時に追加インストールする場合がある。triplet の形式や生成されるファイル名が変わった場合は調整が必要。

`xtask` の Android ビルドは既定で debug プロファイルを使う。最適化版を直接ビルドするときは ABI の後ろに `--release` を付ける。Gradle の Android debug／release ビルドは、それぞれ同じ名前の Cargo プロファイルをリンクする。

## ビルド

```sh
# Linux 向け renderer
cargo run --manifest-path renderer/Cargo.toml -p xtask -- build linux

# Android アプリ
./gradlew :appAndroid:assembleDebug
```

Android の署名設定と release ビルドは [Android アプリの署名](AndroidSigning.md) を参照する。

### Fat JAR と renderer のローカルデプロイ

- Gradle の `buildLocalArtifacts` タスクは実行環境の OS・アーキテクチャ向けに Desktop・CLI の Fat JAR と renderer をビルドする。
- Gradle の `deploy` タスクは buildLocalArtifacts に続いて成果物をプロジェクトルートへ差分コピーする。ファイルごとに、コピー先と内容が同じ場合は書き換えない。

```sh
# ビルドのみ
./gradlew buildLocalArtifacts

# ビルド + プロジェクトフォルダにコピー
./gradlew deploy
```
