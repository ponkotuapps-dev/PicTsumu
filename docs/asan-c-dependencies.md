# Linux の C 依存を含む AddressSanitizer 試験

ASan は AddressSanitizer（アドレスサニタイザー）の略称です。
プログラム実行中に、配列の範囲外アクセスや解放済みメモリへのアクセスなど、メモリの不正な使用を検出するツールです。

この手順は、用意済みのソースを明示的に構築する試験用手順である。プロジェクトの通常ビルドでは依存を取得・構築しない。以下のソースは、検証時にローカルの `vcpkg/buildtrees` に存在したものを使用した。異なる版を使う場合はパスと結果を記録する。ソースがなければ事前に別途用意する。

- zlib v1.4、libpng v1.6.59、libjpeg-turbo 3.2.1、libwebp v1.6.0、FreeType 2.15.0
- GCC、CMake、Ninja、Rust、各パッケージのビルドに必要なツール
- ビルド先は空き容量のあるディスク上とし、他のビルドやインストール先と分離する

次の例はプロジェクトルートから実行する。JPEG の SIMD と FreeType の bzip2・PNG・HarfBuzz・Brotli は無効にするため、配布構成の全機能のサニタイザー試験にはならない。

```sh
ASAN_WORK="$PWD/renderer/target/asan-deps"
ASAN_PREFIX="$ASAN_WORK/prefix"
ASAN_FLAGS='-fsanitize=address -fno-omit-frame-pointer -O1'

cmake -S vcpkg/buildtrees/zlib/src/v1.4-d8f41485d5.clean -B "$ASAN_WORK/zlib" -G Ninja \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_C_FLAGS="$ASAN_FLAGS" \
  -DCMAKE_INSTALL_PREFIX="$ASAN_PREFIX" -DCMAKE_INSTALL_LIBDIR=lib \
  -DZLIB_BUILD_SHARED=OFF -DZLIB_BUILD_STATIC=ON -DZLIB_BUILD_TESTING=OFF
cmake --build "$ASAN_WORK/zlib" --target install --parallel 1

cmake -S vcpkg/buildtrees/libpng/src/v1.6.59-1479063350.clean -B "$ASAN_WORK/png" -G Ninja \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_C_FLAGS="$ASAN_FLAGS" \
  -DCMAKE_INSTALL_PREFIX="$ASAN_PREFIX" -DCMAKE_INSTALL_LIBDIR=lib \
  -DZLIB_LIBRARY="$ASAN_PREFIX/lib/libz.a" -DZLIB_INCLUDE_DIR="$ASAN_PREFIX/include" \
  -DPNG_SHARED=OFF -DPNG_STATIC=ON -DPNG_TESTS=OFF -DPNG_TOOLS=OFF
cmake --build "$ASAN_WORK/png" --target install --parallel 1

cmake -S vcpkg/buildtrees/libjpeg-turbo/src/3.2.1-ee65a5ebd8.clean -B "$ASAN_WORK/jpeg" -G Ninja \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_C_FLAGS="$ASAN_FLAGS" \
  -DCMAKE_INSTALL_PREFIX="$ASAN_PREFIX" -DCMAKE_INSTALL_LIBDIR=lib \
  -DENABLE_SHARED=OFF -DENABLE_STATIC=ON -DWITH_SIMD=OFF -DWITH_TURBOJPEG=OFF -DWITH_TOOLS=OFF -DWITH_TESTS=OFF
cmake --build "$ASAN_WORK/jpeg" --target install --parallel 1

cmake -S vcpkg/buildtrees/libwebp/src/v1.6.0-bbdfbfe91d.clean -B "$ASAN_WORK/webp" -G Ninja \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_C_FLAGS="$ASAN_FLAGS" \
  -DCMAKE_INSTALL_PREFIX="$ASAN_PREFIX" -DCMAKE_INSTALL_LIBDIR=lib -DBUILD_SHARED_LIBS=OFF \
  -DWEBP_BUILD_ANIM_UTILS=OFF -DWEBP_BUILD_CWEBP=OFF -DWEBP_BUILD_DWEBP=OFF \
  -DWEBP_BUILD_GIF2WEBP=OFF -DWEBP_BUILD_IMG2WEBP=OFF -DWEBP_BUILD_VWEBP=OFF \
  -DWEBP_BUILD_WEBPINFO=OFF -DWEBP_BUILD_LIBWEBPMUX=OFF -DWEBP_BUILD_WEBPMUX=OFF -DWEBP_BUILD_EXTRAS=OFF
cmake --build "$ASAN_WORK/webp" --target install --parallel 1

cmake -S vcpkg/buildtrees/freetype/src/VER-2-15-0-3d629f2ee2.clean -B "$ASAN_WORK/freetype" -G Ninja \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_C_FLAGS="$ASAN_FLAGS" \
  -DCMAKE_INSTALL_PREFIX="$ASAN_PREFIX" -DCMAKE_INSTALL_LIBDIR=lib -DBUILD_SHARED_LIBS=OFF \
  -DFT_REQUIRE_ZLIB=ON -DZLIB_LIBRARY="$ASAN_PREFIX/lib/libz.a" -DZLIB_INCLUDE_DIR="$ASAN_PREFIX/include" \
  -DFT_DISABLE_BZIP2=ON -DFT_DISABLE_PNG=ON -DFT_DISABLE_HARFBUZZ=ON -DFT_DISABLE_BROTLI=ON
cmake --build "$ASAN_WORK/freetype" --target install --parallel 1
```

プロジェクトの C コードも計装し、上記の静的ライブラリをリンクして core と文字関連 CLI を試験する。ASan のランタイムを対象テストとその子 CLI に読み込ませる。通常の Rust コード自体はこの手順では計装しない。

```sh
ASAN_LIB="$(gcc -print-file-name=libasan.so)"
env CARGO_TARGET_DIR="$ASAN_WORK/target" CC=gcc PICTSUMU_NATIVE_PREFIX="$ASAN_PREFIX" \
  CFLAGS="-fsanitize=address -fno-omit-frame-pointer -I$ASAN_PREFIX/include/freetype2" \
  CARGO_TARGET_X86_64_UNKNOWN_LINUX_GNU_RUSTFLAGS='-C link-arg=-lasan' \
  CARGO_TARGET_X86_64_UNKNOWN_LINUX_GNU_RUNNER="/usr/bin/env LD_PRELOAD=$ASAN_LIB ASAN_OPTIONS=detect_leaks=1" \
  cargo test --manifest-path renderer/Cargo.toml -j 1 -p pictsumu-renderer-core \
  --target x86_64-unknown-linux-gnu --lib --tests -- --test-threads=1

env CARGO_TARGET_DIR="$ASAN_WORK/target" CC=gcc PICTSUMU_NATIVE_PREFIX="$ASAN_PREFIX" \
  CFLAGS="-fsanitize=address -fno-omit-frame-pointer -I$ASAN_PREFIX/include/freetype2" \
  CARGO_TARGET_X86_64_UNKNOWN_LINUX_GNU_RUSTFLAGS='-C link-arg=-lasan' \
  CARGO_TARGET_X86_64_UNKNOWN_LINUX_GNU_RUNNER="/usr/bin/env LD_PRELOAD=$ASAN_LIB ASAN_OPTIONS=detect_leaks=1" \
  cargo test --manifest-path renderer/Cargo.toml -j 1 -p pictsumu-renderer-cli \
  --target x86_64-unknown-linux-gnu --test text_bounds --test text_cli -- --test-threads=1
```

各アーカイブの `nm -u` に ASan シンボルがあることと、対象実行ファイルの `ldd` に ASan があり、システムの画像ライブラリが動的リンクされていないことを確認する。サニタイザーの報告、除外テスト、依存ライブラリの版・ビルド設定、資源制限を結果に記録する。

## JPEG SIMD を有効にした補助試験

x86_64 で SIMD を有効にするには NASM が必要。上の JPEG 構築で `-DWITH_SIMD=ON` を指定し、システムと混在してリンクする場合は `JPEG_LIB_VERSION` と実際のロード先の両方を一致させる。Ubuntu の libjpeg ABI 8 と同居させる例では libjpeg-turbo に `-DWITH_JPEG8=ON` を指定する。`nm` で ASan シンボルを確認し、`ldd` で試験用ライブラリが解決されることを確認する。SIMD が有効なビルドであるだけでは実行を証明できないので、必要なら GDB などで SIMD 関数への到達を確認する。

NASM で構築された手書きアセンブリは ASan によって計装されない。周囲の C コードでの検出と、SIMD 命令内部のメモリ検査を区別する。システムの他ライブラリを使う試験や、Rust 自体が未計装の試験は、それぞれの範囲を明記する。
