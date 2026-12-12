# PicTsumu（仮称）

画像連結アプリ。

**現在は開発の早期段階です。**

仕様は [IDEA.md](IDEA.md)、実装計画は [PLAN.md](PLAN.md)、作業記録は [HISTORY.md](HISTORY.md) を参照。

コマンドラインでの画像生成は [PicTsumu CLI](docs/PicTsumuCli.md) を参照。

---
## ビルド

- [Ubuntu でのビルド](docs/BuildOnUbuntu.md)
- [Windows でのビルド](docs/BuildOnWindows.md)

共通 Kotlin/JVM・Desktop・CLI のコンパイルと JVM テストには JDK 21 の Gradle toolchain を使用する。IDE や Gradle の起動 JDK が異なっても、クラスファイルの対象を Java 21 に統一する。

## 配布パッケージ

### Desktop の配布ディレクトリ

Linux x64 では、[Ubuntu のビルド要件](docs/BuildOnUbuntu.md) を準備したうえで次を実行する。Gradle が Cargo を実行して CLI の最適化版をビルドし、アプリと一緒に配置する。

```sh
./gradlew :appJvm:createDistributable
appJvm/build/compose/binaries/main/app/PicTsumu/bin/PicTsumu
```

配布ディレクトリに CLI が含まれ、アプリはカレントディレクトリに依存せずこれを呼び出す。CLI は Linux のシステムライブラリに動的リンクするため、配布先にも対応する libpng・libjpeg・libwebp・FreeType・zlib などと互換性のある libc が必要。必要な共有ライブラリはビルドした CLI を `ldd` で確認できる。任意の Linux 環境での互換性は未検証。

Windows x64 では、先に Windows 用の Rust レンダラーをビルドし、`-PpictsumuRenderer=<実行ファイルのパス>` で Gradle の `:appJvm:createDistributable` に渡す。Windows 11 x64 実機で配布ディレクトリの作成と Fat JAR のローカル配置を確認済み。ツールの導入、コマンド、確認範囲は [Windows でのビルド](docs/BuildOnWindows.md) を参照。現時点で配布対象として設定したのは Windows／Linux x64 のみ。

C ライブラリは事前に用意する。Cargo は必要な Rust クレートを取得する。`createReleaseDistributable` は Compose の ProGuard 依存が別途必要。Windows ではビルドと起動確認を実施した。 [Windows ビルド手順](docs/BuildOnWindows.md)

`core`・`cli`・`android` は Cargo Package、`codecs`・`render` は `core` 内の Rust module。render・thumbnail の要求処理と共通処理は `render/` に置く。`common`・`appAndroid`・`appJvm` は Gradle モジュール。Android の最低対応は Android 10（API 29）。Android の JNI 入口は `appAndroid/src/main/cpp` にあり、Gradle と NDK／CMake が Rust の静的ライブラリをリンクする。

自動試験・静的検査の実行方法と実施状況は [自動試験計画](docs/自動試験計画.md#実行手順) を参照する。

Windows 実機での結果と、大きな画像を全画素照合する Windows 向け試験のコマンドは [Windows 実施記録](docs/自動試験計画.md#windows-11-実機での実施記録) と [Windows の巨大画像試験](docs/自動試験計画.md#windows-の巨大画像試験) を参照する。

`./picTsumu --version` と `./picTsumuCli --version` はバージョンを表示して終了する。JVM のバージョンは `common` の `AppVersion.versionName` で定義し、Android の `versionName` と揃える。

Desktop ではコンソールの Ctrl+C（SIGINT）でも通常のウィンドウ終了経路を使用し、レンダラー、受付済み設定・IO、ウィンドウ状態、Telemetry の終了完了後に JVM が終了する。Linux では配布物生成後に `xvfb-run -a -s '-screen 0 1280x900x24' python3 tests/integration/desktop_shutdown_dialog.py --sigint` で実アプリと終了を遅らせる試験用 renderer の回収を検証できる。

Desktopの終了停止を調査する場合は、端末から `./picTsumu 2>&1 | tee /tmp/pictsumu-exit.log` で起動する。LogTagは標準エラーにPID・日時・初期化段階（UI倍率、データ領域、DI、設定、Telemetry、Compose、プロジェクト読込み）と終了段階（レンダラー、設定書込み、IO、入力ロック、Composeの破棄、共有キュー・Telemetryのクローズ、JVM shutdown hook）を記録する。ウィンドウが閉じた後もプロセスが残る場合は、ログのPIDを指定して `jcmd <PID> Thread.print -l > /tmp/pictsumu-threads.txt` を実行しスレッドダンプを取得する。

Desktop のコルーチン所有権・renderer の中止と回収の回帰試験は `./gradlew :appJvm:test --tests '*DesktopCancellationTest' --tests '*DesktopControllerTest'` で実行できる。Android の画像プロバイダー中止通知は両デバッグ APK の導入後、`adb shell am instrument -w -e class dev.ponkotuapps.picTsumu.appAndroid.AndroidImportControlTest dev.ponkotuapps.picTsumu.appAndroid.test/androidx.test.runner.AndroidJUnitRunner` で確認する。
Controller が所有する操作キュー・派生 StateFlow・コールバックの寿命は `./gradlew :appJvm:test --tests "*DesktopPresentationStateTest"` で確認する。
Android の派生 StateFlow と通知優先順位は `./gradlew :appAndroid:testDebugUnitTest --tests "*AndroidPresentationStateTest"` で仮想時間を使って検証する。 画像選択・保存権限の事前説明・要求の処理オブジェクトと、取消・起動失敗時の予約回収は `./gradlew :appAndroid:testDebugUnitTest --tests "*AndroidImageImportControllerTest" --tests "*AndroidSaveJobStateTest"` で確認できる。 通知権限未許可の端末で説明からOSの権限要求までを検証するには `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.AndroidSavePermissionTest,dev.ponkotuapps.picTsumu.appAndroid.SavePermissionSnapshotTest` を実行する（隔離試験端末を使う）。

Renderer のテストでは TestCoroutineScheduler 由来の RendererTestDispatcherProvider をコンストラクターへ明示注入する。実際の子プロセス・パイプ読み取り・OS の終了待機は実 IO のままとし、仮想時間でプロセスのタイムアウトを省略しない。

JVM終了時にjcmdが応答しない場合は、Linuxで対象PIDのネイティブスタックを `sudo gdb -nx -batch -ex 'set pagination off' -ex 'attach <PID>' -ex 'thread apply all bt 30' -ex detach > /tmp/pictsumu-native.txt 2>&1` で取得し、デタッチを確認する。2026-12-05の実停止ではGLXの終了処理がX11待機、AWTがJVM最終Safepoint待機となっていた。UI描画の回避試験は `SKIKO_RENDER_API=SOFTWARE ./picTsumu` で実行可能。Rustによる画像出力処理とは独立しており、Softwareを既定にする変更はまだ行っていない。


ContentRegistry の結果待機・二重確定・取消時の解除は `./gradlew :common:desktopTest --tests "*ContentRegistryUiTest"` で検証する。Android でレイアウト編集中の回転と入力維持は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.OutputLayoutUiTest` で確認する。 共通の確認・通知ダイアログは `./gradlew :common:desktopTest --tests "*DialogSimpleUiTest"` で確定可否・取消・リソース表示を検証する。 ダイアログ操作の未捕捉例外・通常キャンセル・計測失敗は `./gradlew :common:desktopTest --tests "*DialogCoroutineScopeTest" --tests "*ContentRegistryUiTest" :appJvm:test --tests "*DesktopFailureReportingTest"` で検証する。

セルの右クリック・長押し・通常クリックは `./gradlew :common:desktopTest --tests "*TableCellMenuUiTest"` で検証する。

各保存形式の品質・圧縮レベルの設定行、ダイアログ内の検証・取消・確定と空欄の既定値適用は `./gradlew :common:desktopTest --tests "*SaveQualityDefaultsUiTest" --tests "*RenderWireTest" --tests "*AppPrefTest"` で検証する。

プレビュー画像のタップ／左クリックによるセル設定の呼出しと、ズーム・パン・連結・クロップ・余白のヒット判定は `./gradlew :common:desktopTest --tests "*PreviewCellEditorUiTest" --tests "*PreviewReuseUiTest" --tests "*DragScrollUiTest"` で検証する。

プレビュー画素数上限の略記、入力ダイアログと確定後の再生成は `./gradlew :common:desktopTest --tests "*PreviewPixelLimitFormatTest" --tests "*PreviewReuseUiTest" --tests "*SettingsSectionsUiTest"` で確認する。

設定行の現在値の文字サイズ（項目名と同じbodyLarge）、Spinnerの現在値に合わせた幅と狭幅での折り返しは `./gradlew :common:desktopTest --tests "*PreferenceComponentsUiTest" --tests "*SaveQualityDefaultsUiTest"` で確認する。

ComposePreferenceの選択・anyColorPickerの5色空間切替・色入力（透過を含む）・特殊タブの操作は `./gradlew :common:desktopTest --tests "*PreferenceComponentsUiTest" --tests "*AdvancedPreferencesUiTest" --tests "*SettingsSectionsUiTest"` で確認する。Androidの既定値・カラーピッカーは端末接続後に `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.CellDefaultsUiTest` で確認する。
zhanghai版のテーマ選択・プレビュー画素数の略記・範囲検証・取消は端末接続後に `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.PreferenceMigrationUiTest` で確認する。

取込み・アーカイブ・画像出力の同一ウィンドウ進捗オーバーレイ（背面入力遮断・中止・他ダイアログの抑止）とプレビューの操作は `./gradlew :common:desktopTest --tests "*WindowProgressUiTest" --tests "*PreviewReuseUiTest" --tests "*PreviewOutputMetadataUiTest"` で確認する。Android実機では `MainActivityImportTest` と `SaveProcessLogUiTest` を実行する。

設定タブのセクション順序・設定内容・プラットフォーム固有行と共通行の水平位置・狭い画面での操作は `./gradlew :common:desktopTest --tests "*SettingsSectionsUiTest"` で確認する。

新しい画像の既定値の表ツールバーからの編集と既存画像への適用確認は `./gradlew :common:desktopTest --tests "*NewImageDefaultsUiTest"` で検証する。

空セルの最低幅・最低高さの全体レイアウトダイアログでの確定・取消・入力検証は `./gradlew :common:desktopTest --tests "*OutputLayoutMinimumsUiTest"` で検証する。

出力ファイル名の日時・連番・拡張子マクロと形式不一致の検証は `./gradlew :common:desktopTest --tests "*OutputNameTest" --tests "*FileNameFieldUiTest"` で確認する。Androidのプリセット挿入・永続化は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.FileNameMacroUiTest` で確認する。

保存ツールバーの固定表示・中央寄せ・操作と保存設定行の水平位置は `./gradlew :common:desktopTest --tests "*SaveToolbarUiTest"` で検証する。

高コントラスト／シックそれぞれのライト・ダークの共通配色、明暗ペアのFixed色、テーマ変更時の Material 3 配色および市松模様、ツールバーとスクロールインジケーターの描画は `./gradlew :common:desktopTest --tests "*AppColorsTest" --tests "*TableToolbarUiTest" --tests "*SaveToolbarUiTest" --tests "*ScrollIndicatorUiTest"` で検証する。

表ツールバーのモード別背景・初期化操作・複数選択メニューの操作順と削除直前の区切り線は `./gradlew :common:desktopTest --tests "*TableToolbarUiTest"` で検証する。

共通コントローラーの表処理オブジェクトの遅延生成・親の同一性は `./gradlew :common:desktopTest --tests "*PicTsumuControllerTest"` で確認する。

単一画像の結合先移動、複数セルの目的地からの拡張移動・交換、および選択・プレビュー・確定の2ステップ操作は `./gradlew :common:desktopTest --tests "*TableMovementTest" --tests "*TableImageSwapTest" --tests "*TableImageSwapUiTest" --tests "*TableMoveDestinationUiTest" :appJvm:test --tests "*DesktopProjectRepositoryTest"` で検証する。

表の矩形選択とPan/Rect切替は `./gradlew :common:desktopTest --tests "*TableRectangleSelectionUiTest" --tests "*PicTsumuUiStateTest" --tests "*TableCenteringUiTest" --tests "*MergedTableCellUiTest" --tests "*TableMoveDestinationUiTest" --tests "*ScrollIndicatorUiTest"` で検証する。

結合セルの単一操作領域、全座標選択、代表座標の移動先指定は `./gradlew :common:desktopTest --tests "*MergedTableCellUiTest" --tests "*PicTsumuUiStateTest"` で検証する。

Desktop の表の Ctrl＋ホイールズーム（ポインター位置を維持し、通常のホイールはスクロール）は `./gradlew :common:desktopTest --tests "*TableWheelZoomUiTest"` で検証する。

表の旧1,024行／列・1,000画像の上限、プロジェクトとアーカイブの旧1 MiB上限、描画命令の旧100,000件・1 MiB上限を超えるデータを `./gradlew :common:desktopTest --tests "*ProjectTableTest" --tests "*Table*Test" --tests "*RenderWireTest" --tests "*ArchiveIOTest" --tests "*ProjectRepositoryTest"` で検証する。描画側のファイル・パイプの両経路は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-cli --test desktop_request_pipe large_render_requests_from_pipe_and_file --offline` で確認する。

新レイアウトのウェイト分配比率・軸寸法・画像余白・拡大縮小許可・拡縮比率・クリップ・完全透明の区切り線の実効線幅・アーカイブ往復と四辺の設定操作は `./gradlew :common:desktopTest --tests "*AxisLayoutTest" --tests "*WhitespaceReductionTest" --tests "*TableDividerTest" --tests "*AxisSettingsUiTest" --tests "*CellSettingsValidationUiTest" --tests "*LayoutRequirementsTest" :appJvm:test --tests "*DrawRequestIntegrationTest"` で検証する。Rust の画素試験は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --test draw --offline`、JNI は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.LayoutRenderTest,dev.ponkotuapps.picTsumu.appAndroid.GridEditingUiTest` で確認する。

表の中央揃えとスクロール余白は `./gradlew :common:desktopTest --tests "*TableCenteringUiTest" --tests "*TableVisibleColumnsTest"` で検証する。

設定ダイアログのドラッグ・タイトルのスクロール・固定フッター（nullで非表示）・設定パネルの適用範囲と表・設定系UIの非操作型スクロールインジケーターは `./gradlew :common:desktopTest --tests "*ScrollIndicatorUiTest"` で検証する。

設定・保存・特殊タブのマウスドラッグとプレビューのパン残量・ピンチ操作は `./gradlew :common:desktopTest --tests "*DragScrollUiTest" --tests "*PreviewViewportTest"` で検証する。

Desktop の複数画像ドロップと Android の複数画像選択で共通の折返し・上書き配置、結合セル・空セル交換のテストは `./gradlew :common:desktopTest --tests "*TableDropPlacementTest" --tests "*TableImageSwapUiTest" --tests "*BatchDropDialogUiTest" :appJvm:test --tests "*DesktopBatchDropTest" --tests "*DesktopImageDropTest"`。複数画像全体の進捗・累計コピー量は `./gradlew :common:desktopTest --tests "*ProgressAndAddIconUiTest" :appAndroid:testDebugUnitTest --tests "*AndroidImportJobTest" :appJvm:test --tests "*DesktopBatchDropTest"` で検証する。Android の複数画像結果と chooser の試験は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.MainActivityImportTest,dev.ponkotuapps.picTsumu.appAndroid.ImagePickerPolicyTest`。Linuxの実際のウィンドウ間ドロップは `./gradlew deploy` 後に `xvfb-run -a -s '-screen 0 1280x1024x24' python3 tests/integration/desktop_drag_drop.py` で検証する（Java 17以上、Xvfb、libXtst、ImageMagick、Pillowが必要）。

プレビューの解像度選択・画素数上限・ウィンドウリサイズでの再利用は `./gradlew :common:desktopTest --tests "*PreviewPlanTest" --tests "*PreviewReuseUiTest" --tests "*PreviewViewportTest" --tests "*AppPrefTest"` で検証する。

プレビュー中の保存先・名前・形式の変更は `./gradlew :common:desktopTest --tests "*PreviewOutputMetadataUiTest" --tests "*PreviewPlanTest" :appJvm:test --tests "*DesktopOutputSettingsTest"` で検証する。

表タブの処理中オーバーレイとプレビューの再利用は `./gradlew :common:desktopTest --tests "*PreviewReuseUiTest" --tests "*SavePreviewRaceUiTest" :appJvm:test --tests "*DesktopPreviewTest"` で検証する。

後処理表示・空セルと四辺の追加操作のUIテストは `./gradlew :common:desktopTest --tests "*ProgressAndAddIconUiTest"` で実行する。

Desktopの表示設定の永続化・初期化用倍率の確認は `./gradlew :appJvm:test --tests "*DesktopAppearanceTest"` で実行する。

### Rust レンダラーの検証とドキュメント

ネイティブ依存を準備したホストで、プロジェクトルートから次を実行する。

```sh
cargo fmt --manifest-path renderer/Cargo.toml --all -- --check
cargo clippy --manifest-path renderer/Cargo.toml --workspace --all-targets --locked -- -D warnings
cargo test --manifest-path renderer/Cargo.toml --workspace --locked
cargo doc --manifest-path renderer/Cargo.toml --workspace --no-deps --document-private-items --locked
```

描画開始・完了ログ（成功時のみ）とエラーイベントの共通化は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --test draw render_request_terminal_events --locked`、CLI 互換性は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-cli --test draw_cli --locked` で検証する。Android の JNI と保存タブのログ保持は `NativeRenderTest`、`AndroidSaveServiceTest` で検証する。

サムネイルの画素数上限・固定256px上限の廃止は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --lib respects_thumbnail_pixel_limit --locked`、`./gradlew :appJvm:test --tests "*ImportDefaultsTest" --tests "*DesktopArchiveRestoreTest"` で検証する。Android実機では `AndroidProjectRepositoryTest`、`AndroidArchiveRestoreTest`、`ThumbnailLoaderTest` を実行する。

EXIF方向の合成は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --test orientation --locked` で全64組合せを照合する。

正立済みローダー・色警告の回帰試験は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --test loaded_image --locked`（PNG、Adam7、JPEG、Progressive JPEG、可逆／非可逆WebP、全8方向・両バイト順）。デコーダー内部メタデータ検査は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --lib codecs::inspect --locked`。CLIの描画とサムネイルの方向比較はreleaseビルド後に `python3 tests/integration/orientation_cli.py --renderer renderer/target/release/pictsumu-renderer-cli` を実行する。

正立済みタイルの直接書込みは `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --lib image::tile_cached_image::builder::tests --locked` で、全8方向・端数タイル・帯バッファの上限と分割・I/O失敗を検証できる。

最後のコマンドは内部実装の関数も含む Rustdoc を `renderer/target/doc/` に生成する。モジュール・関数のコメントと型ごとの責務の配置は [Rust レンダラー仕様](docs/renderer.md#23-コードの構成とコメント) を参照。

実際のアーカイブを使ったプレビュー計測とCallgrind/perfは [CLIプロファイリング](docs/PicTsumuCli.md#プレビュー生成とプロファイリング) を参照。開発用Rustビルドはデバッグ情報・検査を維持しつつopt-level=1を使用し、ホスト試験のopt-levelは従来と同じ0とする。

リサイズ性能の比較は、ローカルの `samples/` を準備して `cargo bench --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --features sample-benchmarks --bench resize_samples --locked -- --baseline before-resize-optimization` を実行する。最適化前の基準値作成・入力の条件・計測結果は [ベンチマーク記録](docs/ベンチマーク記録.md) を参照。

最大2タイル行・64 MiB上限のマッピングの境界（帯内分割を含む）・再利用・不正ファイル検証は `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --lib image::tile_cached_image::tests --locked`、2 GiB超の疎ファイルでのマッピングは `cargo test --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --lib sparse_tile_io_beyond_two_gibibytes --locked -- --ignored --nocapture` で行う。

画像のランダム矩形読出しの比較は、`cargo bench --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --bench get_range --locked` を実行する。実画像は不要で、固定シードの4096×4096 RGBA8画像をメモリと製品タイルで比較する。既定で10,000矩形（幅・高さ各1〜64px）を循環し、各画像を5秒計測する。環境変数 `PICTSUMU_GET_RANGE_SECONDS`（秒）、`PICTSUMU_GET_RANGE_MAX_WIDTH`、`PICTSUMU_GET_RANGE_MAX_HEIGHT` で時間・矩形寸法上限を変更できる。両画像を90度回転済みの画素として準備し直接読出しを比較する場合は `PICTSUMU_GET_RANGE_ORIENTATION=90 cargo bench --manifest-path renderer/Cargo.toml -p pictsumu-renderer-core --bench get_range --locked`（回転・生成は計測外）。条件と結果は [ベンチマーク記録](docs/ベンチマーク記録.md) を参照。

Linuxでシステムのlibyuvを参考計測する場合は、`mkdir -p test-reports/orientation-optimization` の後、`cc -std=c11 -O3 -Wall -Wextra -Werror renderer/core/benches/get_range_libyuv.c -l:libyuv.so.0 -o test-reports/orientation-optimization/libyuv-bench` と `test-reports/orientation-optimization/libyuv-bench` を実行する。libyuvはこの任意の比較用プログラムにだけ使用し、製品や通常のRustベンチマークの依存には追加していない。

リサイズの変更前・後の release CLI を別々に保存しておくと、`python3 tests/integration/resize_compare_cli.py --before <変更前CLI> --after <変更後CLI> --report test-reports/resize-compare --pillow` で samples の描画・サムネイル・半透明合成のRGBA完全一致とPillowの参考速度を確認できる。

### ビルド設定の共有

`build-logic` は composite build の Gradle プラグインを提供し、`common/src/buildConfig/java` のソースをビルド設定と `commonMain` で共有する。Android の `versionCode` と `versionName` は `AppVersion.kt` の同名プロパティを参照する。変更後は `./gradlew :appAndroid:tasks :common:compileKotlinDesktop checkKotlinDeclarationOrder` でプラグインの解決と共通コードのコンパイルを確認できる。

### 計測の検証

`./gradlew :common:desktopTest :appJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder` で共通・Desktop・Android ホスト単体テストと Kotlin 宣言順を確認できる。`PostHogTelemetryTest` は送信設定と例外形式を、`PostHogModuleTest` はローカル HTTP サーバーまでの送信を確認する。Android の画面と設定値の反映は端末接続後に `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.TelemetrySettingsUiTest` で確認できる。

Android の前面状態と送信待機は `./gradlew :appAndroid:testDebugUnitTest --tests '*ForegroundComponentsTest'` で確認する。独自送信の Room キューとバッチ制限は `./gradlew :common:desktopTest --tests '*PostHogCaptureApiTest'` で検証する。Android の Room 再読込は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.TelemetryRoomQueueTest` で確認する。

JVM・Android ホストの単体テストでは MockK を利用できる。

共通 Desktop の決定的なコルーチン試験では Kotest の `coroutineTestScope = true` を指定し、テスト本体の `testDispatcherProvider` から同一の `TestCoroutineScheduler` を共有する DispatcherProvider を取得する。時間操作は Kotest の `testScheduler` を使い、テスト用 Scope もこのディスパッチャーを使用する。実際の競合・EDT・実時間測定が目的の試験では `coroutineTestScope = false` と実ディスパッチャーの `testDispatchers` を使う。PostHogCaptureApiTest のように実DB・HTTPを伴っても、待機時間やコルーチンの実行順を検証する場合は仮想時計を使い、ファイル操作・HTTPサーバーの準備と外部I/Oのタイムアウトは実IO上に置く。例と仮想時計共有試験は `./gradlew :common:desktopTest --tests '*UiQueueTest*' --tests '*CoroutineTestDispatcherProviderTest*'` で実行できる。

Gradle ApplicationプラグインのCLI配布物は `./gradlew :cliJvm:build :cliJvm:installDist` で生成する。Linuxの配布物検証は `python3 tests/integration/cli_distribution.py`（Python 3.12以上）で、Gradleの実runtime JARの元ファイル名・SHA-256とTar・Zip・installDist内の全JAR、Linux／Windows両ランチャーのクラスパス、実rendererによる同一PNG出力を照合し、同名衝突も検出する。

CLI の DI と送信設定は `./gradlew :cliJvm:test --tests '*CliModuleTest'` で検証する。

PostHog EU への合成イベント・例外の確認は明示的な指定時のみ行う。Desktop は `PICTSUMU_POSTHOG_PROBE=<識別子> ./gradlew :appJvm:test --tests '*DesktopTelemetryLiveTest'`、Android は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.TelemetryLiveProbeTest -Pandroid.testInstrumentationRunnerArguments.pictsumuPosthogProbe=<識別子>` を使う。実プロジェクトに試験データが記録される。


コントローラーのリファクタリング中に本体とテストコードのコンパイルだけを検証する場合は `./gradlew :appJvm:compileKotlin :appAndroid:compileDebugKotlin :common:compileTestKotlinDesktop :appJvm:compileTestKotlin :appAndroid:compileDebugAndroidTestKotlin :appAndroid:compileDebugUnitTestKotlin --offline --console=plain` を使用する。

アーカイブ設定の変更は `./gradlew :common:desktopTest :appJvm:test :cliJvm:test :appAndroid:compileDebugAndroidTestKotlin checkKotlinDeclarationOrder` で検証できる。Android 端末またはエミュレーター接続時は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.AndroidArchiveRestoreTest` で復元を確認できる。

## OSS 情報の生成

Python 3 で `python3 scripts/generate-oss-info.py` を実行すると、Gradle の依存レポートから Android 製品版・Desktop・CLI の runtime 依存を列挙し、Google Maven と Maven Central の POM を読み取ってAndroid の `res/raw/gradle_dependencies.json` と Desktop・CLI の `gradle-dependencies.json` を更新する。Android では `R.raw.gradle_dependencies` から参照できる。Gradle 依存の表示用 `title` は `group:artifact` とし、POM の名前は `name` に保持する。Gradle の依存解決だけをオフラインで行う場合は `--offline-gradle` を指定する。POM 取得結果は `cache/oss-poms/` に URL ごとに保存し、１時間以内は再利用する。生成テストは `python3 -m unittest discover -s scripts -p 'test_generate_oss_info.py'`。

Desktop だけの OSS 情報は `--target appJvm --output <JSON のパス>` で別ファイルに生成できる。Gradle の `-PpictsumuDesktopOssMetadata=<JSON のパス>` に渡すと、Desktop 配布物と Fat JAR の `gradle-dependencies.json` に同梱される。

Desktop の runtime 依存は Gradle 実行ホストの OS に依存するため、各配布対象で生成してからビルドする。対象は Gradle の runtime 依存であり、Rust・C のネイティブ依存は含まれない。POM に記載されたライセンス名・URL はそのまま収録するため、ライセンス本文や個別の表示・同梱条件は別途確認する。

Android の OSS 情報画面は、端末接続後 `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.OssInfoUiTest` で確認できる。

### Git 管理パスの衝突検査

Windows などの大文字・小文字を区別しないファイルシステムでチェックアウトできるよう、`python3 scripts/check_tracked_path_collisions.py` で Git インデックスのファイルとディレクトリを検査する。新規ファイルや名前変更は `git add` 後に検査する。GitHub Actions でも push と pull request のたびに実行する。Unicode 正規化と casefold を用いた保守的な検査であり、Windows の予約名など他の制約を網羅するものではない。検査自体は `python3 -m unittest discover -s scripts -p "test_check_tracked_path_collisions.py"` でテストできる。

### 開発用 Python の実行

試験に使う Python・Pillow の制限は [自動試験計画](docs/自動試験計画.md#python-と画像試験の依存制限) を参照。以下はプロジェクトルートから実行する例。

```sh
# Linux: OS の Python
python3 scripts/check_tracked_path_collisions.py
```

```powershell
# Windows: プロジェクト内の .venv を使用
.\runPython.bat scripts\check_tracked_path_collisions.py
```

Windows は [開発用 Python の導入手順](docs/BuildOnWindows.md#開発用-python-ハーネス) に従い `.venv` を用意する。`runPython.bat` は指定された引数を Python に渡し、現在の作業ディレクトリを変更しない。Linux の準備は [Ubuntu の手順](docs/BuildOnUbuntu.md#開発用-python-ハーネス) を参照する。

Windows のサムネイル結合試験は `.\runPython.bat tests/integration/thumbnail.py --renderer renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe` で実行できる。

Windows の管理画像回収試験は Windows 用 CLI をビルド後に `.\gradlew.bat --configure-on-demand :appJvm:test --tests '*DesktopInputLeaseTest*'` で実行できる。

Windows の親 JVM 強制終了試験は Windows 用 CLI をビルド後に `.\gradlew.bat --configure-on-demand :appJvm:test --tests '*DesktopParentDeathTest*'` で実行できる。

## 製品サイトのローカル確認

`python3 -m http.server 8000 --bind 127.0.0.1 --directory webSite` を実行し、ブラウザーで `http://127.0.0.1:8000/` を開く。狭い画面と PC 幅でアイコン・製品名・著作権リンクを確認し、ブラウザーの優先言語を変えて「準備中」と「Under construction」を確認する。`/?la=en&example=1#sample` を開き、ヘッダーの「日本語」を押すと `la` が `ja` になり、`example=1#sample` が保持される。仕様と公開構成は [Web サイト](docs/WebSite.md) を参照。

ユーザーヘルプは `webSite/help/index.html` を直接ブラウザーで開くか、上記のローカルサーバーで `http://127.0.0.1:8000/help/index.html?la=ja` を開いて確認する。4ページについて `la=ja` / `la=en` と `theme=system` / `theme=light` / `theme=dark` の表示、ページ内リンク・画像拡大、設定を引き継ぐページ間移動、PC幅とスマートフォン幅を確認する。同一ページで有効なクエリ指定を行った後、クエリなしで再度開き、localStorageが使える環境で設定が復元されることを確認する。システムテーマはブラウザーの明暗設定に追従する。JavaScriptの構文確認は `node --check webSite/help/help.js && node --check webSite/help/preferences.js`。実機で画面例を更新する場合は `./gradlew :appAndroid:assembleDebug` で最新APKを生成して、サンプル画像を取り込んだ端末から `adb exec-out screencap -p > webSite/help/images/<画面名>.png` で日本語、`<画面名>-en.png` で英語を撮影する。アプリ単体の言語を一時変更した場合は撮影後に復元する。

ヘルプは `webSite/help/` を唯一の原本とし、Android APK の `assets/help/` と Desktop JAR の `help/` にビルド時に自動格納する。Android は `./gradlew :appAndroid:mergeDebugAssets :appAndroid:mergeReleaseAssets`、Desktop は `./gradlew :appJvm:jar` で組み込みを確認できる。最終成果物は `./gradlew :appAndroid:assembleDebug :appJvm:packageUberJarForCurrentOS` で確認する。シンボリックリンクは不要。 特殊タブのヘルプ操作・共通ブラウザ起動・同梱資源展開は `./gradlew :common:desktopTest --tests "*AdvancedPreferencesUiTest" --tests "*PicTsumuControllerTest" :appJvm:test --tests "*EmbeddedHelpTest"` で検証する。

Android のランチャーアイコンのリソース検証は `./gradlew :appAndroid:processDebugResources`。図柄と仕様は [アイコン仕様](icons/README.md) を参照。

Android の APK と計測試験 APK は `./gradlew :appAndroid:assembleDebug :appAndroid:assembleDebugAndroidTest` で生成する。 JNI の描画・色空間・中止／失敗試験だけを実行する場合は `./gradlew :appAndroid:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=dev.ponkotuapps.picTsumu.appAndroid.NativeRenderTest,dev.ponkotuapps.picTsumu.appAndroid.NativeRenderColorTest,dev.ponkotuapps.picTsumu.appAndroid.NativeRenderCancellationTest` を使用する。外部 HDR 試験は NativeRenderColorTest の opt-in 引数を指定する。最低対応 API 29 の端末またはエミュレーターで `./gradlew :appAndroid:connectedDebugAndroidTest` を実行し、JNI と MediaStore 保存・アーカイブを確認する。

Android 実機の JNI 資源測定では、`./gradlew -PpictsumuOptimizedDebugRenderer=true :appAndroid:assembleDebug :appAndroid:assembleDebugAndroidTest` で release プロファイルの Rust をリンクしたデバッグ APK を生成し、両 APK を対象端末へ導入してから `python3 tests/stress/android_native_stress.py --serial <端末ID> --report test-reports/android-stress --tile 1024 --columns 4 --rows 10 --memory-mb 512` を実行する。メモリ制限は Android 17 以降用。試験用アプリが停止済みであることを前提とし、専用キャッシュ領域を使用して、ホストで PNG を行単位デコードして全画素照合する。
Android 17 実機のメモリ制限は、実機では `adb shell am memory-limiter manual <PID> 512MB` のように単位付きで指定する。整数だけの `512` が `0MB` と解釈されたため、実際の制限イベントを記録する。単位付き指定の値を cgroup から直接取得できない端末では、OS のログと終了理由で確認し、PSS を cgroup の総消費量と同一視しない。

実保存中のプロセス強制停止と再起動回収は、上記の APK 一式を導入してアプリを停止した状態で `python3 tests/stress/android_process_recovery.py --serial <端末ID> --report test-reports/android-process-recovery` を実行する。試験専用の表・入力・出力を用い、試験が起動したプロセスのみ停止する。既存のアプリデータを消去しない。

同ハーネスの追加モード：`--width W --height H --columns 1 --rows 1 --rotate` は Exif 6 の単画像、`--adam7` は Adam7 PNG、`--progressive --rotate` は固定グレーの Progressive JPEG、`--webp --columns 1 --rows 1` はホストの release CLI で作った可逆 WebP の再エンコード、`--noise` は座標ノイズ、`--distinct-inputs` は各描画命令に別ファイルを使用する。`--foreground` は未回転 PNG の表を KMP でレイアウトし、Activity と Foreground Service・MediaStore を含む保存経路を計測する。`--report` は新規ディレクトリを指定する。通常の PNG 検証は RGB と不透明度を行単位で照合する。WebP の独立検証は libwebp の全画像デコードを許容する。
実保存中の回収ハーネスのオプション `--background-seconds 6 --screen-off-seconds 6` は Home と消灯操作で実機状態を切り替え、進捗の増加を確認後に画面を点灯する。

### 最終保存処理のプロファイリング（Linux）

`CARGO_PROFILE_RELEASE_DEBUG=1 cargo build --manifest-path renderer/Cargo.toml --release -p pictsumu-renderer-cli` でシンボル付きrelease rendererを生成し、cliJvmの`--profile callgrind --profileOut <出力先>`と`--timing`を使う。プレビュー用オプションを指定せず、入力ZIPと最終ファイルの拡張子・品質を固定して比較する。例えば指定アーカイブのPNG圧縮6を測る場合：

```sh
mkdir -p test-reports/save-profile
./picTsumuCli --optOut --inZip PicTsumu-20261201-191847.zip \
  --renderer renderer/target/release/pictsumu-renderer-cli \
  --pngCompression 6 --timing --profile callgrind \
  --profileOut test-reports/save-profile/png.callgrind test-reports/save-profile/output.png
callgrind_annotate --inclusive=yes test-reports/save-profile/png.callgrind
```

実時間比較では`--profile`と`--profileOut`を外し、変更前後のrendererを交互に各3回以上実行する。`--rgba`付きの行デコーダーは寸法と全RGBAの比較用（非インターレースRGBA8 PNG）。JPEG・WebPのファイルSHA-256が一致すればエンコード結果も同一である。

```sh
cc -O2 tests/stress/png_to_ppm_rows.c -lpng -o /tmp/png-to-rows
set -o pipefail
/tmp/png-to-rows before.png --rgba | sha256sum
/tmp/png-to-rows after.png --rgba | sha256sum
cargo test --manifest-path renderer/Cargo.toml --workspace
cargo clippy --manifest-path renderer/Cargo.toml --workspace --all-targets -- -D warnings
cargo fmt --manifest-path renderer/Cargo.toml --all -- --check
```

### Kotlin の全ホスト単体テストと静的解析

```sh
./gradlew :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder detekt --continue
```

Linux のディスプレイを利用できない環境では、上記のコマンドを `xvfb-run -a -s '-screen 0 1920x1080x24'` 経由で実行する。依存取得済みなら `--offline` も指定できる。Android 実機テストはこのコマンドでは実行しない。

### Kotlin 静的解析（Detekt 1.x）

```sh
./gradlew detekt
```

Detekt 1.23.8 の標準ルールに加え、公式の formatting、rules-libraries、rules-ruleauthors を登録し、原則として全ルールを有効にしている。アプリのコード検査に不要な `LibraryEntitiesShouldNotBePublic`、`LibraryCodeMustSpecifyReturnType`、`ForbiddenPublicDataClass` は無効にする。全モジュールのソースセット（試験を含む）、build-logic、tools および手書きの Gradle スクリプトを対象にする。依存取得済みなら `./gradlew detekt --offline` でも実行できる。

全体検査では各 JVM/Android コンパイル単位のクラスパスと JVM target を利用して型解決する。common は Android と Desktop の両ターゲットの main/test、appAndroid は debug/release と debug の JVM/実機試験、appJvm/cliJvm は main/test を解析する。build-logic と tools の Kotlin ファイルも型解決付きで解析する。型解決に必要なコンパイルを先に実行するため、Android SDK を含む通常の開発環境が必要となる。生成コードは検査対象から除外し、コンパイル済みクラスで参照を解決する。

Gradle スクリプト（`.kts`）のみ、Detekt 1.23.8 の型解決で内部例外が発生するため構文検査を行う。現行 Kotlin/Gradle は Detekt 1.x の公式検証済みバージョンより新しく、検査結果の型情報の正しさを完全に保証するものではない。

- 全体 XML: `build/reports/detekt/detekt-all.xml`（ファイル・行・列・ルールが同じ指摘を重複排除）
- 全体 SARIF: `build/reports/detekt/detekt-all.sarif`（ターゲットごとの重複も保持）
- 個別 HTML・Markdown・XML・SARIF・TXT: 各モジュールの `build/reports/detekt/detektCompile*.*`、ルートでは `detektBuildLogic.*`、`detektTools.*` およびスクリプト用 `detekt.*`。

ルートの `detekt` は全検査・レポート統合後、重複を除いた指摘をファイル名・行・列・重大度・メッセージ・ルール名付きでコンソールに出力し、指摘があれば失敗する。個別検査タスクは全体集計のため指摘だけでは失敗しない。自動修正・baseline による既存指摘の除外は行わない。

テストクラスは原則として Kotlin の `internal` にする。JVM 上では public クラスとなるため、Kotest および AndroidJUnitRunner で発見・実行できる。Android の試験発見だけを確認する場合は、両デバッグ APK をインストール後に `adb shell am instrument -w -r -e log true dev.ponkotuapps.picTsumu.appAndroid.test/androidx.test.runner.AndroidJUnitRunner` を実行する。

Detekt の個別設定は `.config/detekt.yaml` に置く。MagicNumber は全ソースセットで無効にする。return/throw の計数では早期のガード節を除外する。Compose の宣言的 UI や明示的なコールバック引数の数を一律に制限しないため、LongParameterList は無効にする。Compose の関数名規約に合わせ、FunctionNaming の ignoreAnnotated に Composable を指定する。通常の関数の命名検査は維持する。

exceptions は、`InstanceOfCheckForException` を無効にする。既知の失敗には具体的な例外型を用いる。処理境界・外部コールバック・回収処理で広い捕捉が必要な場合だけ、該当 catch の引数に `@Suppress("TooGenericExceptionCaught")` と理由を記す。キャンセルは既存の処理結果またはコルーチンの取消として扱い、後始末の失敗によって元の例外が失われないよう `withCleanup` / `addCleanupFailure` を使用する。

complexity は Compose の宣言的UI、プラットフォームのコールバック、リポジトリのまとまったAPIを考慮し、循環的複雑度30・条件数8・関数120行・引数12（コンストラクター16）・ネスト6段・クラス1200行を閾値とする。関数数の閾値もファイル25、クラス40、インタフェース20、object30、enum25に変更する。ルールは無効化せず、極端に大きい処理の指摘を維持する。

入力画像基準の出力サイズとスライダーは `./gradlew :common:desktopTest --tests "*InputSizeLimitTest" --tests "*OutputLayoutMinimumsUiTest"` で検証する。
