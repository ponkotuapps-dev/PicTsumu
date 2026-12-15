# PicTsumu

PicTsumu は、複数の画像を表に並べて 1 枚の画像にまとめる Android・デスクトップ向けアプリです。

[公式サイト](https://pictsumu.ponkotuapps.dev/) · [オンラインヘルプ](https://pictsumu.ponkotuapps.dev/help/)

<img src="webSite/help/images/table.png" alt="Android 版の表タブに画像を配置した例" width="320">

## ダウンロード

**現在は初回リリース前です。**

## 使い方

[オンラインヘルプ](https://pictsumu.ponkotuapps.dev/help/)で操作方法を確認できます。
リポジトリを手元に取得している場合は、`webSite/help/index.html` をブラウザーで開くとオフラインでも読めます。

## ビルド環境の準備

UI には Compose Multiplatform、レイアウト計算には Kotlin Multiplatform、画像処理には Rust を使っています。
JDK 21、Rust（Cargo）、画像処理用の C ライブラリ、Android SDK、Python 3 を用意してください。
Gradle が [OSS 情報](docs/未整理.md#oss-情報の生成) を自動生成します。初回は Maven リポジトリへの接続が必要です。

Gradle が Android モジュールも構成するため、デスクトップ版だけをビルドする場合でも Android SDK が必要です。
SDK の場所を環境変数 `ANDROID_HOME` または `local.properties` の `sdk.dir` に指定してください。

- [Ubuntu のセットアップ](docs/BuildOnUbuntu.md)
- [Windows のセットアップ](docs/BuildOnWindows.md)

以下のコマンドはプロジェクトルートで実行します。

## デスクトップ版の起動

どちらの OS でも、アプリをインストールせずにプロジェクトルートから起動できます。

### Ubuntu x64

Gradle が Cargo で開発用レンダラーをビルドしてからアプリを起動します。

```sh
./gradlew :appJvm:run
```

### Windows x64

[ローカルデプロイ用の環境変数](docs/BuildOnWindows.md#fat-jar-と-renderer-のローカルデプロイ)を設定した PowerShell で実行します。
`:deploy` で JAR とレンダラーをビルドしてプロジェクトルートに配置し、`picTsumu.bat` でアプリを起動します。

```powershell
.\gradlew.bat --configure-on-demand :deploy
.\picTsumu.bat
```

## Android 版のビルドと端末へのインストール

Ubuntu で [Android 向けのクロスビルド環境](docs/BuildOnUbuntu.md#android-クロスビルドlinux-ホスト)を準備します。
USB デバッグを有効にした端末を接続し、次のコマンドでデバッグ APK をビルドしてインストールします。

```sh
./gradlew :appAndroid:assembleDebug
adb install appAndroid/build/outputs/apk/debug/appAndroid-debug.apk
```

## Windows 版 CLI

配布用 MSI には [PicTsumu CLI](docs/PicTsumuCli.md#windows-msi) も含まれます。GUI からエクスポートした ZIP を PowerShell で画像に変換できます。

```powershell
& "$env:ProgramFiles\PicTsumu\picTsumuCli.exe" --inZip .\table.zip .\output.png
```

## CLI 専用 DEB のビルド

Debian 13 または Ubuntu 24.04 の amd64 環境で、ビルド環境に `dpkg-dev` を追加して実行します。

```sh
python3 -m scripts.package_nox
```

`cliJvm/build/distributions/` に [pictsumu-nox](docs/PicTsumuCli.md#cli-専用-deb) を生成します。実行先では APT が OpenJDK 21 Headless をインストールします。

## ローカルでのテスト

共通処理（`:common`）、Compose UI（`:gui`）、CLI（`:cliJvm`）のテストは個別に実行できます。

```sh
./gradlew :common:desktopTest :gui:desktopTest :cliJvm:test
```

## 関連文書

- [開発文書一覧](docs/README.md) · [現行仕様](docs/spec.md) · [開発計画](PLAN.md)
- [配布物の管理](docs/配布物の管理.md)（`./releasePackage 1` で OSS 情報の生成と `check detekt lint` を含むリリースビルド）
  - R2 の指定版を全削除する場合は [`releasePackage {version} --discard`](docs/配布物の管理.md#版単位での削除) を参照
  - Linux では [APK 試験用の Android Emulator](docs/配布物の管理.md#android-の配布試験) と [Debian 版のビルドと DEB 試験用の Podman](docs/配布物の管理.md#deb-の配布試験) が必要
  - Windows では [MSI 試験用の Hyper-V VM](docs/配布物の管理.md#windows-の配布試験) が必要
  - 両 OS で `--upload` には [PostHog CLI と送信先の設定](docs/配布物の管理.md#posthog-の難読化マッピング) が必要
- [コマンドラインでの画像生成](docs/PicTsumuCli.md)
- [自動試験の実行手順](docs/plans/自動試験計画.md#実行手順) · [配布・検証・運用メモ（未整理）](docs/未整理.md)

## 製品サイトの動作確認

プロジェクトルートで次を実行します。サイトの確認には配布ファイルは不要です。[R2 へのリリース追加手順](docs/WebSite.md#リリースの追加)

```sh
python3 -m unittest scripts.test_release_package scripts.test_upload_package scripts.test_check_package scripts.test_generate_oss_info
python3 -m http.server 8000 --bind 127.0.0.1 --directory webSite
```

[トップ](http://127.0.0.1:8000/)と[リリース一覧](http://127.0.0.1:8000/releases.html)をブラウザーで確認できます。
