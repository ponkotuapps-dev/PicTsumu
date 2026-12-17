# Windows でのビルド

Windows 11 x64 上で Windows 向けの Rust レンダラー、Desktop アプリ、JVM CLI をビルドする手順。特に断りのないコマンドは、PowerShell でプロジェクトルートから実行する。Linux 版は [Ubuntu でのビルド](BuildOnUbuntu.md) を参照。

## ビルドツール

- Git for Windows と x64 の JDK 21 を用意する。Desktop の配布ディレクトリ作成には `jpackage.exe` を含む JDK が必要。`JAVA_HOME` はその JDK のルートを指定する。
- Gradle は同じプロジェクト内の Android モジュールも構成するため、Windows 版のビルドでも既存の Android SDK の場所を `ANDROID_HOME` または `local.properties` の `sdk.dir` で指定する。SDK に不足がある場合は Gradle の構成中に追加パッケージが取得されることがある。
- [MSYS2](https://www.msys2.org/) を用意し、MSYS2 の **MINGW64** シェルでパッケージを更新してから次を実行する。

```sh
pacman -Syu
pacman -S --needed mingw-w64-x86_64-gcc mingw-w64-x86_64-binutils mingw-w64-x86_64-zlib
```

更新中にシェルの再起動を求められたら、MINGW64 シェルを開き直して `pacman -Syu` を再実行する。PowerShell では MinGW の `bin` を PATH に追加する。以下のパスは実際のインストール先に合わせる。

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = 'C:\path\to\android-sdk'
$env:Path = "C:\msys64\mingw64\bin;$env:JAVA_HOME\bin;$env:Path"
java -version
jpackage --version
x86_64-w64-mingw32-gcc --version
x86_64-w64-mingw32-gcc-ar --version
$zlib = x86_64-w64-mingw32-gcc '-print-file-name=libz.a'
if ($zlib -eq 'libz.a' -or -not (Test-Path -LiteralPath $zlib -PathType Leaf)) {
    throw 'MinGW の libz.a が見つかりません'
}
.\gradlew.bat --version
```

[rustup](https://rustup.rs/) を導入し、MinGW と同じ GNU ABI の Rust ツールチェーンを用意する。次の設定は現在の PowerShell とその子プロセスに適用される。

```powershell
rustup toolchain install stable-x86_64-pc-windows-gnu
rustup component add rust-docs --toolchain stable-x86_64-pc-windows-gnu
$env:RUSTUP_TOOLCHAIN = 'stable-x86_64-pc-windows-gnu'
$env:CARGO_TARGET_X86_64_PC_WINDOWS_GNU_LINKER = 'x86_64-w64-mingw32-gcc'
rustc -vV
cargo fetch --manifest-path renderer/Cargo.toml
```

## vcpkg でネイティブ依存を準備

[vcpkg の MinGW 向け手順](https://learn.microsoft.com/en-us/vcpkg/users/platforms/mingw) に沿って、ターゲット・ホストともに `x64-mingw-static` を指定する。既に `vcpkg/` を準備済みなら clone と bootstrap は省略できる。初回は vcpkg 本体やライブラリの取得にネット接続が必要。

```powershell
git clone https://github.com/microsoft/vcpkg.git
$env:VCPKG_ROOT = "$PWD\vcpkg"
& "$env:VCPKG_ROOT\bootstrap-vcpkg.bat"
& "$env:VCPKG_ROOT\vcpkg.exe" install --triplet=x64-mingw-static --host-triplet=x64-mingw-static libpng libjpeg-turbo 'freetype[core]' libwebp
```

`xtask` は `vcpkg/installed/x64-mingw-static` を既定で探す。別の vcpkg を使う場合は `VCPKG_ROOT` を指定する。構築済みライブラリを直接使う場合は `PICTSUMU_WINDOWS_PREFIX` にヘッダーの `include/` と静的ライブラリの `lib/` を含むディレクトリを指定する。この設定が最優先。必要なファイル名は [Ubuntu の Windows クロスビルド節](BuildOnUbuntu.md#windows-クロスビルドlinux-ホスト) と共通。zlib は MinGW のコンパイラが見つける `libz.a` を使う。`xtask` 自体は C ライブラリの取得・構築を行わない。

## Windows レンダラーと Desktop 配布ディレクトリ

まず `xtask` で最適化版のレンダラーをビルドし、作成した EXE を Gradle に渡す。`-PpictsumuRenderer` を指定すると、Gradle はレンダラーを再ビルドせず、その EXE を同梱する。Ubuntu でクロスビルド済みの Windows x64 用 EXE を同梱する場合も同じ指定を使える。

```powershell
cargo run --manifest-path renderer/Cargo.toml -p xtask -- build windows --release
.\renderer\target\x86_64-pc-windows-gnu\release\pictsumu-renderer-cli.exe --version
.\gradlew.bat --configure-on-demand :appJvm:createDistributable '-PpictsumuRenderer=renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe'
Get-ChildItem .\appJvm\build\compose\binaries\main\app -Recurse -Filter '*.exe'
```

起動ファイルは `appJvm/build/compose/binaries/main/app/PicTsumu/PicTsumu.exe`。画像を追加して PNG を保存し、配布ディレクトリからの動作を確認できる。配布先での依存関係は、同梱されたレンダラー EXE を対象に MinGW の `objdump -p <EXE のパス>` の `DLL Name` を確認し、開発ツールのない Windows でも起動と保存を確認する。`createDistributable` の成果物はアプリと実行環境を含むディレクトリ。配布用の MSI は [releasePackage と Launch4j](配布物の管理.md#java-ランタイムと対応ソース) で作成し、Java を同梱しない。

Desktop と CLI の OSS 情報は Gradle が各モジュールの `build/generated/oss/main/` に自動生成する。Python 3 の `python` と MinGW の `x86_64-w64-mingw32-gcc` が PATH にあることを確認する。ビルドと同じ vcpkg と MinGW を使い、[4種類の OSS 情報と原文](未整理.md#oss-情報の生成)、`renderer-licenses/` を同梱する。初回は POM 取得のために Maven リポジトリへの接続が必要。

ProGuard を使う配布ディレクトリは同じプロパティを渡して `:appJvm:createReleaseDistributable` で作る。成果物は `appJvm/build/compose/binaries/main-release/app/PicTsumu` に出力される。付属 JRE でのランチャーの `--version`、同梱 renderer のハッシュと起動、Gradle OSS 情報の同梱を Windows 11 x64 で確認した。 [Compose の配布手順](https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html)

Windows 11 x64 では、システムディレクトリだけを `PATH` に指定し、試験用の `LOCALAPPDATA` と別の作業ディレクトリから配布版を起動できた。起動試験では親ランチャーと、`PicTsumu` ウィンドウを持つ子 `PicTsumu.exe` の PID と起動時刻を記録する。後始末では子のウィンドウを閉じて終了を待ち、親・子と試験から起動したレンダラーが残っていないことを確認する。この条件で子を閉じると親は終了コード 0 で終了した。

Windows の最適化版 CLI でサムネイルの Exif 回転・Lanczos 縮小・透過・異常要求を確認するには、Pillow を用意して次を実行する。

```powershell
.\runPython.bat tests/integration/thumbnail.py --renderer renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe
```

### 配布用 MSI の準備

[配布物の管理](配布物の管理.md#windows-の配布試験)の手順に従い、試験用 VM と資格情報を準備する。Launch4j 3.50 は Gradle が取得する。ホストの x64 JDK の `java.exe` と `jlink.exe`、Python、7-Zip の `7z.exe`、WiX 3 の `candle.exe` と `light.exe`、送信時には Wrangler を PATH に置く。リポジトリ直下に [禁止語リスト](WebSite.md) `forbiddenWords.json5` を用意する。

全モジュールの `check detekt lint` は Android の OSS 情報も生成するため、Android NDK と両 ABI の依存が必要になる。Windows では [API 29 用の triplet](BuildOnUbuntu.md#android-クロスビルドlinux-ホスト) 2ファイルを同じ内容で `build/vcpkg-triplets/` に用意し、次を実行する。NDK のパスは導入済みの版に合わせる。

```powershell
$env:ANDROID_NDK_HOME = "$env:ANDROID_HOME\ndk\28.2.13676358"
$env:PICTSUMU_NATIVE_PREFIX = "$env:VCPKG_ROOT\installed\x64-mingw-static"
$env:PICTSUMU_ZLIB_LIB_DIR = Split-Path -Parent (x86_64-w64-mingw32-gcc '-print-file-name=libz.a')
rustup target add aarch64-linux-android x86_64-linux-android
& "$env:VCPKG_ROOT\vcpkg.exe" install --host-triplet=x64-mingw-static `
    "--overlay-triplets=$PWD/build/vcpkg-triplets" `
    libpng:arm64-android libjpeg-turbo:arm64-android libwebp:arm64-android 'freetype[core]:arm64-android' `
    libpng:x64-android libjpeg-turbo:x64-android libwebp:x64-android 'freetype[core]:x64-android'
```

Desktop の単体試験は開発用 renderer を Cargo で直接ビルドするため、上記のネイティブ依存と zlib のパスが必要になる。Android のホスト単体試験では一時ディレクトリにシンボリックリンクを作成できることも確認する。

### MSI の試作

Windows 11 x64 で、WiX Toolset 3.11.2 の `candle.exe` と `light.exe` を PATH に置き、リポジトリのルートから JDK 21 の `jpackage.exe` を実行した。

```powershell
& "$env:JAVA_HOME\bin\jpackage.exe" --type msi --app-image appJvm/build/compose/binaries/main-release/app/PicTsumu --name PicTsumu --app-version 1.0.6 --win-upgrade-uuid 1d803379-404f-3e33-814a-686abf3d3f0a --dest .tools/windows-msi
```

Windows の Compose 配布名を PicTsumu に設定したイメージから、全ユーザー向け MSI 1.0.6 を生成した。MSI の製品名は PicTsumu、既定の配置先は C:\Program Files\PicTsumu、ランチャーは PicTsumu.exe。全ユーザー向け旧試作の UpgradeCode を維持した。MSI のテーブル検査と配布イメージの PicTsumu.exe --version は成功。Windows 11 Home の試験用複製 VM で、全ユーザー版 1.0.4 から 1.0.6 への実更新に成功した。旧 `C:\Program Files\appJvm` と旧製品登録が消え、`PicTsumu 1.0.6` だけが登録された。新しい配置先の `PicTsumu.exe` から起動し、既存画像セルを復元できた。試験後に VM を停止し、接続画面を閉じた。

アンインストールは Windows Installer の標準処理に任せる。アプリ固有のアンインストール処理は設けない。2026-11-24 に `Win11Home-Clean` のエクスポートから作成した別 VM で、全ユーザー向け 1.0.6 の新規インストール、`C:\Program Files\PicTsumu\PicTsumu.exe` の初回起動、Windows の「インストールされているアプリ」からのアンインストールに成功した。ゲストでは導入時と削除時に UAC を承認した。削除後に製品登録とインストール先が消え、ドキュメントに転送しておいた保存済み PNG が残ることを確認した。試験用 VM は停止し、接続画面を閉じた。

旧試作 MSI（1.0.2／1.0.3）の File テーブルは209件あり、`appJvm.exe`、`pictsumu-renderer-cli.exe`、`jvm.dll` を確認した。WiX の `dark.exe -x` で展開し、元の配布イメージと共通する208件の相対パスと SHA-256 が一致した。元のイメージには `app/.jpackage.xml`、MSI には `app/.package` がそれぞれ含まれる。WiX はダウングレード検出の行に上限版がないという ICE61 警告を出した。制限付き実行環境では `msiexec /a` が Windows Installer サービスへの接続を拒否され、終了コード1601を返した。その後、修正版 MSI 1.0.2／1.0.3 を Windows 11 Home x64（26300.9457）の Hyper-V VM で検証した。別途 JDK を入れずに 1.0.2 のインストールと起動、19×13 PNG の取り込み・プレビュー・保存を確認し、出力の全247画素が期待値と一致した。同じアプリ本体を収録した 1.0.3 への更新後は旧 MSI の登録が残らず、起動時に画像テーブルと保存先が復元された。アンインストール後は製品登録とランチャーが消え、保存済み PNG が残り、アプリとレンダラーのプロセスが終了していることを確認した。

修正版 MSI 1.0.2 と 1.0.3 の埋め込み CAB を展開すると、全209ファイルの名前と SHA-256 が一致した。さらに 1.0.3 の配置テーブルを使って ProGuard 付き配布ディレクトリと照合し、共通208ファイルの相対パスと SHA-256 が一致した。1.0.3 のインストール後に 1.0.2 を起動するダウングレード試験は未実施。

ウィンドウなしのキャンセル用コンソールに対応したレンダラーを同梱し、`--win-per-user-install` を付けて生成した試作 MSI 1.0.4 を、クリーンな Windows 11 Home のチェックポイントを複製した VM で試験した。画像の取り込みと19×13 PNG の保存を確認し、32019×32013の PNG を描画途中で中止すると出力ファイルは作成されなかった。ゲストのアプリと端末、ホストの VM 接続画面の残留がないことを確認した。

同じ複製 VM で、取り込み進捗の修正を含むユーザー単位 MSI 1.0.5 に更新した。既存画像の復元、サムネイル生成の段階と行数の表示、中止時の既存画像の保持を確認した。1.0.5 に対して 1.0.4 MSI を起動するとダウングレードされる。1.0.5 に再更新してアンインストールすると製品登録が消え、保存した PNG は保持された。 2026-11-24 に同じ複製 VM で修正版の全ユーザー向け MSI 1.0.4 を実行した。ゲストの UAC 承認後、`C:\Program Files\appJvm` への配置と、そこにある `appJvm.exe` からの起動、既存の画像セルの復元を確認した。アプリを通常終了し、ゲストをシャットダウンして VM 接続画面を閉じた。

## Fat JAR と renderer のローカルデプロイ

`buildLocalArtifacts` と `deploy` は、Gradle からホスト向けの `cargo build` を直接呼ぶ。これらのタスクを使う場合は、上記の GNU ホストツールチェーンを選んだ PowerShell で、Cargo にもライブラリとリンカを指定する。

```powershell
$env:PICTSUMU_NATIVE_PREFIX = "$env:VCPKG_ROOT\installed\x64-mingw-static"
# PICTSUMU_WINDOWS_PREFIX を指定した場合は同じパスを使う
if ($env:PICTSUMU_WINDOWS_PREFIX) { $env:PICTSUMU_NATIVE_PREFIX = $env:PICTSUMU_WINDOWS_PREFIX }
$env:PICTSUMU_ZLIB_LIB_DIR = Split-Path -Parent (Resolve-Path -LiteralPath $zlib).Path
$env:CC_x86_64_pc_windows_gnu = 'x86_64-w64-mingw32-gcc'
$env:AR_x86_64_pc_windows_gnu = 'x86_64-w64-mingw32-gcc-ar'
.\gradlew.bat --configure-on-demand :buildLocalArtifacts
# ビルド後にルートへ配置する場合
.\gradlew.bat --configure-on-demand :deploy
```

`deploy` でルートに配置されるのは `picTsumu-windows-x64.jar`、`picTsumuCli-windows-x64.jar`、`pictsumu-renderer-windows-x64.exe`。JAR は `java -jar` で実行する。

## Android

現行の Android レンダラービルドは Linux ホスト用 NDK の `linux-x86_64` を指定している。APK や AAB のビルドは [Ubuntu での Android ビルド手順](BuildOnUbuntu.md#android-クロスビルドlinux-ホスト) を使う。

## Windows での確認状況

2026-11-21 に Windows 11 x64（OS ビルド 26300）で、Zulu JDK 21.0.5、Gradle 9.9.1、Rust 1.100.0 GNU、MSYS2 MinGW GCC 16.2.0、vcpkg のポート定義 `24f4f7fb` を使い、レンダラーの最適化版、Desktop の配布ディレクトリ、両 Fat JAR とローカル配置を確認した。Gradle の構成時に Android SDK に NDK 28.2.13676358 が追加された。

- レンダラーが出力した PNG・JPEG・WebP と WebP サムネイルを Pillow で読み、寸法と画素を確認した。最適化版 EXE のインポートテーブルに現れた DLL は Windows のシステム DLL だった。
- 配布ディレクトリに同梱されたレンダラーは最適化版と SHA-256 が一致し、旧試作の配布版 `appJvm.exe --version` が終了コード 0 で終了した。Desktop の画面操作による PNG 保存は上記の MSI 1.0.2 で確認した。
- ローカル配置後に両方の起動用バッチでバージョンを確認し、JVM CLI の JAR が隣のレンダラーを自動選択して正しい画素の PNG を保存することを確認した。
- 同じ MinGW 設定で `cargo test --manifest-path renderer/Cargo.toml -p xtask` と `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-cli --test draw_cli` が成功した。開発ツールを追加する前の Windows 11 Home VM は Hyper-V の `Win11Home-Clean` チェックポイントに保存した。

## 開発用 Python ハーネス

画像の結合試験・試験画像生成など、一部の開発用スクリプトに Python を使う。通常の製品ビルドに Python は不要。この節は Windows PowerShell でプロジェクトルートから実行する例で、ネットワークが必要。Python 3.12 は例であり、全スクリプトとの互換性は未検証。

[uv の公式インストーラー](https://docs.astral.sh/uv/getting-started/installation/)で uv をローカルに置き、Python 本体と仮想環境もプロジェクト内に作る。インストーラーの内容と取得元を確認してから実行する。

```powershell
New-Item -ItemType Directory -Force .tools | Out-Null
Invoke-WebRequest -UseBasicParsing https://astral.sh/uv/install.ps1 -OutFile .tools\uv-install.ps1
Get-Content .tools\uv-install.ps1
```

内容を確認したら、同じ PowerShell で続ける。

```powershell
$env:UV_UNMANAGED_INSTALL = "$PWD\.tools\uv"
$env:UV_PYTHON_INSTALL_DIR = "$PWD\.tools\python"
$env:UV_CACHE_DIR = "$PWD\.tools\uv-cache"
Invoke-Expression (Get-Content -Raw .tools\uv-install.ps1)
& .\.tools\uv\uv.exe --version
& .\.tools\uv\uv.exe python install 3.12
& .\.tools\uv\uv.exe venv --managed-python --python 3.12 .venv
.\runPython.bat --version
.\runPython.bat scripts\check_tracked_path_collisions.py
```

Pillow が必要な画像試験を行う場合は、次でこの仮想環境に追加する。バージョンは固定していない。試験画像の再生成では Pillow やコーデックの版で結果が変わり得るため、各試験の説明を確認する。

```powershell
& .\.tools\uv\uv.exe pip install --python .\.venv\Scripts\python.exe Pillow
.\runPython.bat -m PIL
```

`runPython.bat` は `.venv\Scripts\python.exe` に引数を渡す。仮想環境の有効化は不要。環境変数の設定は現在の PowerShell にだけ適用される。別のシェルで uv を使うときも、上記と同じ Python の配置先とキャッシュを使うには `UV_PYTHON_INSTALL_DIR` と `UV_CACHE_DIR` を設定する。uv がユーザーの bin ディレクトリを PATH に追加するよう案内しても、ここでの実行には PATH の変更は不要。ユーザーの bin ディレクトリへの起動用ファイルの作成と Windows レジストリへの登録を省く場合は、`python install --no-bin --no-registry 3.12` を指定できる。

`.tools/` と `.venv/` は Git 管理せず、Windows と Linux でそれぞれ作る。試験によっては Pillow 以外の OS ツールや画面環境が必要で、Linux 専用の試験もある。詳細は [自動試験計画](plans/自動試験計画.md) を参照。

2026-11-21 に Windows x64（OS ビルド 26300、PowerShell 7.6.9）で、uv 0.13.9、CPython 3.12.16、Pillow 13.0.0 を導入した。`runPython.bat` でのバージョン表示、パス衝突検査、Pillow の診断（PNG・JPEG・WebP 対応）、Python の終了コードの引き継ぎを確認した。

試験スクリプトの実行方法は [開発用 Python の実行](未整理.md#開発用-python-の実行) を参照。
