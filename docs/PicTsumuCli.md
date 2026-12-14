# PicTsumu CLI

JVM CLI は、アプリからエクスポートした ZIP またはその展開フォルダーを入力とし、出力ファイルの拡張子から PNG・JPEG・WebP を選ぶ。入力形式は [アーカイブ仕様](protocol/archive.md) を参照。

## Windows MSI

`releasePackage` で作成した MSI をインストールすると、GUI と同じフォルダーに `picTsumuCli.exe` が入る。GUI と Java ランタイム、Rust レンダラーを共有するため、Java の追加インストールは不要。

GUI の「特殊」タブでエクスポートした ZIP を使い、PowerShell で PNG を生成する例。入力には実際の ZIP のパスを指定する。

```powershell
& "$env:ProgramFiles\PicTsumu\picTsumuCli.exe" --version
& "$env:ProgramFiles\PicTsumu\picTsumuCli.exe" --inZip .\table.zip .\output.png
```

## CLI 専用 DEB

`pictsumu-nox` は標準版と共存できる。CLI の Fat JAR と Rust レンダラーを `/usr/lib/pictsumu-nox/` に配置し、`/usr/bin/picTsumuCli` から起動する。JRE は同梱せず、OS の `openjdk-21-jre-headless` を使う。X11 や OpenGL は不要。

次は Debian 13 amd64 に版番号 1 をインストールする例。Ubuntu 24.04・26.04 では `PicTsumu-1-ubuntu-amd64-nox.deb` を使う。

```sh
sudo apt install --no-install-recommends ./PicTsumu-1-debian-amd64-nox.deb
picTsumuCli --version
picTsumuCli --inZip table.zip output.png
```

[ビルド環境](../README.md#ビルド環境の準備) に `dpkg-dev` を追加し、プロジェクトルートで `python3 -m scripts.package_nox` を実行する。版番号は `AppVersion.kt` から取得する。成果物は `cliJvm/build/distributions/PicTsumu-{version}-{debian|ubuntu}-amd64-nox.deb`。レンダラーの動的リンク先から `dpkg-shlibdeps` で依存パッケージを決定するため、対象のディストリビューションでビルドする。

[リリースビルド](配布物の管理.md#リリース手順) では Ubuntu PC で Ubuntu 用と Debian 13 用の両方を作成し、Podman でインストールと画像出力を確認する。

## 開発用の起動方法

ローカル開発用の Fat JAR と renderer の生成・配置方法は [Ubuntu でのビルド](BuildOnUbuntu.md#fat-jar-と-renderer-のローカルデプロイ) を参照。実行には対応する JVM が必要。

Linux x64 でのファイル名は `picTsumu-linux-x64.jar`、`picTsumuCli-linux-x64.jar`、`pictsumu-renderer-linux-x64`。Windows は `windows-x64` とし、renderer は `.exe` が付く。Fat JAR は隣の対象 renderer を選択する。各環境に対応する JVM が必要。

プロジェクトルートの `picTsumuCli`（Linux／Windows Bash）または `picTsumuCli.bat`（Windows）は OS・アーキテクチャに対応する隣の Fat JAR を起動する。Desktop 用には同様に `picTsumu` と `picTsumu.bat` がある。JVM が必要。

CLI はルート以外のディレクトリからも起動できる。以下は Linux の例。

```sh
/path/to/PicTsumu/picTsumuCli --inDir /path/to/unpacked /path/to/output.png
/path/to/PicTsumu/picTsumuCli --inZip /path/to/table.zip --quality 90 /path/to/output.webp
```

JPEG／WebP の `--quality` は省略可能。PNG は `--pngCompression 0`〜`9` を指定できる。`--renderer` または `PICTSUMU_ENGINE_CLI` で renderer を明示できる。ZIP は出力先のあるディレクトリの作業領域に展開し、終了時に削除する。引数解析には [Clikt](https://github.com/ajalt/clikt) を使用する。

CLI は画像生成の成功と、引数解析後の検証・描画などで捕捉した例外を計測する。キャンセル例外と I/O 例外は捕捉例外の計測対象から除く。引数解析が完了すると未捕捉例外ハンドラも登録する。`--optOut` はその実行での新しい計測を無効にする。送信待ちのイベントとインストール ID は CLI のデータディレクトリに保存する。CLI は終了時に計測キューを閉じ、送信ジョブの完了を待つ。

この CLI は、描画処理を直接呼び出す [Rust renderer CLI](protocol/cli-jni.md) とは別のプログラムである。

Gradle Applicationプラグインの開発用thin distributionは `./gradlew :cliJvm:distTar :cliJvm:distZip :cliJvm:installDist` で生成できる。zhanghai ComposePreferenceへの移行後は依存JARの同名衝突がなくなったため、Gradle標準のファイル名と起動スクリプトを使用する。同名衝突を黙って除外せず、配布ビルドと全runtime JARの照合試験で検出する。rendererは別途指定する。正式なパッケージ配布やシステムへのインストールは未定。

## プレビュー生成とプロファイリング

`--previewWidth` と `--previewHeight` を両方指定すると、Desktopと同じ `TableLayout.previewPlan` で描画する。単位は物理画素。正の画面寸法を指定し、生成画像の各辺は4096px以下に制限する。`--previewMaxPixels` は1〜16,777,216の整数で、省略時は1,500,000（1.5 MP）。出力はWebP（品質90固定）に限り、`--quality`・`--pngCompression` は併用不可。

`--timing` は描画プロセスのPIDと所要時間（ミリ秒）をstderrの `RENDERER_PID`・`RENDERER_TIME_MS` 行に出力する。ZIP展開・入力画像の寸法取得・JVMの初期化時間は含まない。

Linuxでは外部プロファイラーを利用できる。 `--profile callgrind` はValgrind Callgrind、`--profile perf` はLinux perf record（DWARFコールグラフ）を使用する。両者とも `--profileOut` に存在しないファイルを指定する。通常のrenderer引数の前にプロファイラー引数を付与し、シェルを経由せず起動する。ZIP展開、KMPレイアウト、寸法取得のためのサムネイル生成は計測しない。Callgrindは命令数を測るため通常実行より大幅に遅くなる。perfにはOSの計測許可が必要。

```sh
CARGO_PROFILE_RELEASE_DEBUG=1 cargo build --manifest-path renderer/Cargo.toml --release -p pictsumu-renderer-cli
./gradlew :cliJvm:fatJar
java -jar cliJvm/build/libs/picTsumuCli-fat.jar --optOut \
  --inZip PicTsumu-20261201-191847.zip --previewWidth 3840 --previewHeight 2160 --previewMaxPixels 16777216 \
  --renderer renderer/target/release/pictsumu-renderer-cli --timing \
  --profile callgrind --profileOut /tmp/preview.callgrind /tmp/preview.webp
callgrind_annotate --inclusive=yes --threshold=95 /tmp/preview.callgrind
```

通常実行の所要時間は `--profile` と `--profileOut` を外して計測する。最適化ビルド同士を同じ入力・上限で比較し、出力の一致も確認する。開発用ビルドはopt-level=1（デバッグ情報・検査あり）で、releaseは別の比較対象とする。従来のopt-level=0の開発版との比較が必要なら `CARGO_PROFILE_DEV_OPT_LEVEL=0 cargo build --manifest-path renderer/Cargo.toml -p pictsumu-renderer-cli` を使う。
