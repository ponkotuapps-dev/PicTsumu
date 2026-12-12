# 文書
- README.md プロジェクト概要と導入
- HISTORY.md AI作業記録
- IDEA.md 要件定義
- PLAN.md 実装計画
- docs/言語別作業分担.md 言語ごとの役割と描画命令
- docs/renderer.md Rust レンダラーの構成・動作と CLI／JNI 契約への案内
- docs/デザインガイド.md Compose Multiplatform UI の設計・実装・確認方針
- docs/自動試験計画.md 対象環境とリリース前に実施する試験
- docs/Android実機検証.md Pixel 7a の実機検証成果・性能改善候補
- 試験の対象環境と内容は [自動試験計画](docs/自動試験計画.md)、過去の作業結果は [HISTORY.md](HISTORY.md) を参照/記録すること。

# Kotlin/Gradle と Rust/Cargo の用語の差異
|Kotlin/Gradle|Rust/Cargo|概念|
|-|-|-|
|rootProject|Workspace|ルートプロジェクト。複数のビルド単位を管理|
|module/subProject|Package|ビルド・依存関係の管理単位|
|Package|Rust Module (mod)|名前空間によるコードの整理|
|build.gradle.kts, settings.gradle.kts|Cargo.toml|ビルド設定・依存関係の記述|
|JAR/AAR|Library Crate|ビルド済のライブラリ|

# フォルダ構成

## Gradleプロジェクトとモジュール
|フォルダ|kotlinパッケージ|説明|
|-|-|-|
|./|n/a|gradleルートプロジェクト|
|common/|dev.ponkotuapps.picTsumu.common|KMPライブラリ。アーキ非依存コード。そのうち expect/actualでアーキ依存コードを書くかもしれない|
|appAndroid/|dev.ponkotuapps.picTsumu.appAndroid|Androidアプリ|
|appJvm/|dev.ponkotuapps.picTsumu.appJvm|Jvmデスクトップアプリ|
|cliJvm/|dev.ponkotuapps.picTsumu.cliJvm|エクスポート済み表から出力を生成する JVM CLI|

## Rustプロジェクトとモジュール
|フォルダ|パッケージ名|説明|
|-|-|-|
|renderer/|(n/a)|Cargo Workspace (ルートプロジェクト)|
|renderer/core|pictsumu-renderer-core|共通コードのライブラリ|
|renderer/android|pictsumu-renderer-android|Android JNI が呼び出す Rust C ABI の Library Package|
|renderer/cli|pictsumu-renderer-cli|Jvmデスクトップアプリが使うCLIバイナリ|
|renderer/xtask|xtask|事前準備済みネイティブ依存の確認・複数ターゲットビルドを呼ぶ開発用 Cargo Package|

- `codecs` と `render` は `core` の Rust module。描画要求・サムネイル・共通処理は `render/` に置く。C ラッパーは Cargo の `cc`、Linux の依存検出は `pkg-config` を使う。ビルド補助 `xtask` は製品 Package と分けて管理する。
- renderer/target ビルドシステム側で使われる
- ネイティブ依存は利用者が事前準備する。Cargo `xtask` は依存を確認して対象別 Cargo ビルドを実行し、外部ライブラリの取得・構築を行わない。

# 設計上の原則

- Android・Windows・Linux を対象とするオフライン画像連結アプリ。Kotlin Multiplatform と Compose Multiplatform で編集状態と UI を共有する。
- KMP Common が表・画像配置・設定から確定レイアウトと描画コマンドを作る。Rust の `pictsumu-renderer-core` は命令の検証、画像情報と処理状態、サムネイル、合成・出力を担当する。
- Desktop は処理ごとに同梱 CLI を起動し、行位置による進捗と警告を受け取り、その他のテキストを処理ログとして保持する。Android は機能的に同等の処理を JNI で呼び、処理中は Foreground Service を通知領域に表示する。常駐 worker は採用しない。
- 処理は同時に一つとし、処理中はテーブルと設定を編集できない。Desktop アプリ終了時は子プロセスを中止し、終了を確認する。Android のサービス停止・プロセス終了時も、処理を中断として扱う。
- 入出力画像や圧縮ファイルは原則として行・小領域とディスク上の中間データを使う。WebP のデコード時は画像全体に相当する一時メモリを例外的に許容し、同一プロセス内の同時デコードを禁止する。Exif の向き補正、リサイズ、キャッシュとコーデック内部を含む資源を Rust 側で管理・検証する。サムネイルと最終出力は同じ描画機能を使い、Exif Orientation を一度適用して正しい向きにする。手動の画像回転・反転編集は要件ではない。
- 画像別と出力全体のサイズ制限は論理寸法に順に適用し、画素リサンプリングは原則として最終出力に統合する。色処理は Rust 内で行い、色空間を指定する UI は設けない。色値は `0xAARRGGBB`／`#AARRGGBB` とする。
- 入力は OS の選択元からアプリ管理領域へ逐次コピーし、一意なコピー名とレイアウトからの参照で管理する。使用中の入力は処理終了を確認するまで削除しない。SHA-256 による識別・照合や、複数ジョブ用リースを必須としない。ユーザー向けのクロップ編集は設けない。

# フォルダ構成の実装状況

上記の４ Gradle モジュールと `renderer/` workspace を使用する。`codecs` と `render` は core 内の Rust module。旧 worker と回転・クロップ・grid・stack 等の試作用 CLI は削除済み。Desktop UI から単発 CLI への接続は試作済み。Android JNI の C 入口は `appAndroid/src/main/cpp` にあり、CMake から Rust staticlib にリンクする。

共通単体テストを Kotest FreeSpec に統一し、Android の JNI 描画・配置試験を `androidTest` に移行した。Android の Foreground Service は保存 UI・JNI に接続済みで、対象環境ごとの検証には未了の事項がある。試験計画は [自動試験計画](docs/自動試験計画.md)、実施結果と未実施の項目は [HISTORY.md](HISTORY.md) を参照する。

# 実装順序と完了条件

チェック欄の子項目は実装状況を表す。親項目は、実装に加えて [自動試験計画](docs/自動試験計画.md) の対応する受入条件を確認するまで完了にしない。過去の試験結果は [HISTORY.md](HISTORY.md) を参照する。

## P0: Rust レンダリング
ざっくり実装済み。
- docs/protocol/cli-jni.md CLI／JNI の仕様
- docs/renderer.md 現行の設計・実装
- docs/自動試験計画.md 複数環境での自動試験

自動試験は他フェーズ実装後に行う。

- Pixel 7a（Android 17、arm64）で巨大画像・JNI・実保存経路の検証を実施した。結果と次の性能改善候補は [Android実機検証](docs/Android実機検証.md) を参照。横長37.25 GiB出力のメモリ消費は合格とし、処理時間・ディスク I/O・コーデックの処理段階別計測を次の改善対象とする。

## P1: KMP Common での画像レイアウト処理

- サイズ制限は KMP 側で浮動小数点の論理寸法として計算し、整数化は renderer に任せる方針に合わせて、現行の整数寸法を用いた制限・検証を見直す。

ざっくり実装済み。
- docs/layout.md 仕様
- [docs/自動試験計画.md](docs/自動試験計画.md#p1-レイアウトの自動試験) 試験環境・試験項目

## P2: UI実装
ざっくり実装済み。
- 2026-12-07: [レイアウト仕様の改定](docs/layout.md#行列の寸法指定とセル内画像配置) に従い、行列寸法、共通画像余白、セル内拡縮・配置、クリップ描画、四辺 page_info を実装。2026-12-09：行列寸法にウェイトを追加し、同じ軸のウェイト対象の自然寸法を比率で分配する方式へ変更した。既定100、従来の自動も選択可能とする。2026-12-10：基本レイアウトの画像倍率を保った軸別の余白削減を追加する。検証結果は HISTORY.md と自動試験計画に記録する。
- docs/app.md アプリ仕様と実装済み機能
- docs/自動試験計画.md #p2-ui-の検証記録 対象環境ごとの試験結果と未検証項目

- [ ] Android の残るアプリ内 UI テストを Compose UI Test API に移行する。Kotest の JUnit 4 FreeSpec を維持し、OS の権限画面・外部ピッカーは対象画面に合うプラットフォームの操作手段を使う。

共有保存先の一時出力の扱いは [回収設計](docs/decisions/0003-desktop-output-recovery.md)、実機を含む未検証項目は [自動試験計画](docs/自動試験計画.md#desktop-共有保存先の一時出力回収) を参照。Linux の強制終了後の残骸は自動回収の対象としない。

## P3: 製品機能と復旧
ざっくり実装済み。


## P3.5 エクスポート/インポート/ CLI

実装済み。アプリの動作は [app.md](docs/app.md)、アーカイブ形式は [archive.md](docs/protocol/archive.md)、CLI の使い方は [PicTsumuCli.md](docs/PicTsumuCli.md) を参照する。各環境の検証結果と未実施項目は [自動試験計画](docs/自動試験計画.md#p35-エクスポートインポートcli) に記録する。

`picTsumuCli` の配布方法は P4 で検討する。


## P4 多国語化
- 共通 UI と現在の Android／Desktop の画面表示には Compose Resources を使用し、既定の英語と日本語を用意する。今後追加する表示文言も同じリソースに定義する。
- Desktop UI / Android UI は多国語化の仕組みに乗っ取る
- KMP Desktopには標準の多国語化方式がない
- Rustの処理ログは翻訳しない
- 製品名は翻訳しない

## P4.1 設定系 UI の ComposePreferences 移行（実装済み）

- 基準コミット `6154217` から開始。既存のAppPref・PrefStore・保存設定・描画ロジックは維持し、UIだけを移行する。
- MFlisar/ComposePreferences 3.0.0 のSpinner・スイッチ・ARGBカラーピッカーの試作と依存解決が合格したため採用。設定・特殊タブ（共通スタイル）、保存タブ、レイアウト・セル設定ダイアログを移行。既存の数値入力・設定保持・確定条件を維持。保存品質はPreferenceInputText、プレビュー画素数上限はPreferenceInputNumber<Long>の現在値付き設定行から、ComposeDialogsの検証付き標準ダイアログで編集する。色入力はユーザーの評価によりanyColorPicker 2.0.0へ差し替え、RGB／Okhsl／OkLCh／HSV／CMYKとアルファ・直接ARGB入力を提供する。
- 具体的な部品選定、移行範囲、不変条件、受入試験は [ComposePreference UI移行計画](docs/decisions/0005-compose-preference-ui.md) を参照。Linux Desktop・Android 17 Pixel 7aで検証済み。Windows実機は未検証。

## P4.2 ダイアログの非同期待機

- common の ContentRegistry に一時的な Composable を登録し、PicTsumuScreen の共通ホストで登録順に Compose する。ダイアログの suspend 拡張関数は確定値または取消を返し、待機終了・キャンセルで登録を解除する。Android は MainViewModel.viewModelScope の子スコープ、Desktop は DesktopController の UI スコープを使用し、共通CoroutineExceptionHandlerで操作失敗をログ・例外計測・画面通知へ渡す。
- Desktop の DispatcherProvider.main/mainImmediate は kotlinx-coroutines-swing の Swing EDT を明示的に返す。UI 通知、操作・進捗監視、終了処理は DesktopController または処理単位が所有する CoroutineScope に属させる。終了時は操作スコープを中止し、renderer の子プロセスとその入出力・中止通知コルーチン、受付済み設定書込みを回収する。表・設定の I/O は共通キューで直列化して共有 IO ディスパッチャー上で実行する。終了時は共通キューと独立ファイル操作の Job の完了を待ってから入力リースを解放する。専用 IO Executor は設けない。Android の画像プロバイダー中止通知は取込み単位のスコープで IO 上に実行する。
- 共通の PicTsumuController（common.model）を DesktopController と MainViewModel が所有する。共有編集状態・AppPref・DispatcherProvider・ContentRegistry、所有側の Context に従うダイアログスコープを保持する。4つのタブ Controller は親の DispatcherProvider を使う。PicTsumuScreen は PicTsumuController を必須引数として受け取る。TableController は HasPicTsumuController を実装し、親がファクトリー createTableController(this) で遅延生成・所有する。TableScreen は TableController と WindowProgressKind? を受け取り、親の編集・操作状態を参照し、抽象関数を直接呼び出す。操作状態の StateFlow は PicTsumuController から遅延取得する。ファクトリーは AndroidTableController／DesktopTableController の派生インスタンスを返す。表コールバック集合は廃止する。 TableController は editTable と全12種類の表編集操作の共通実装を持つ。派生クラスは排他永続化・画像回収警告の境界と OS 固有操作だけを実装する。表編集エラーのログ・例外計測と共通編集状態への通知も TableController に集約する。既存 Repository の保存・回収ロックと既定値の復旧記録は維持する。Android のプロセス共有編集キューと Desktop の終了順序は変更しない。
- SaveController も HasPicTsumuController を実装し、親の createSaveController(this) で遅延生成する。SaveScreen は SaveController と表示寸法を受け取り、共有編集状態・設定・プレビューと保存先状態を参照する。保存先指定方式は OutputFolderType（Desktop / Android）の排他的な値で表す。保存先は両プラットフォームとも AppPref に保存し、SaveController.outputFolder の StateFlow から参照する。保存タブのコールバック集合は廃止し、AndroidSaveController／DesktopSaveController がプラットフォーム別操作を提供する。SaveController に保存先監視・更新、出力名と出力設定の編集・永続化キュー・例外報告・書込み完了管理、保存要求スナップショット、プレビュー計画・キュー・結果反映を集約する。JvmSaveController は Java のファイル検査・保存先検査フローを共有し、容量取得と実パス解決の差を小さな関数に分離する。SaveJobRequest は出力名の展開と最終描画計画を共有する。既存の出力処理・権限結果処理・永続化の順序は維持する。
- SettingsController は親の createSettingsController(this) で遅延生成・所有する。SettingsScreen は SettingsController と WindowProgressKind? から設定・回収情報を参照し、SettingsScreenCallbacks は廃止する。OSS 情報・画素数上限編集・一時領域削除確認・失敗履歴のダイアログ開始と待機を SettingsController に集約し、親の ContentRegistry と dialogScope を使用する。一時領域の排他・IO・結果反映も共通化する。JvmSettingsController は OSS の JSON 読込みを共有し、各派生はリソース取得、プラットフォーム固有設定・回収処理だけを担当する。独立した回収操作の失敗集約は JVM 共有関数とする。
- AdvancedController は親の createAdvancedController(this) で遅延生成し、AdvancedScreen は AdvancedController と WindowProgressKind? のみ受け取る。アーカイブ検証・復元・エクスポートのキュー、排他予約、状態反映、失敗報告、確認ダイアログの待機を共通化する。JvmAdvancedController は一時領域の生成・回収を共有する。Android の URI コピー・MediaStore と Desktop のファイル選択・公開・終了時回収、リポジトリ固有の処理は派生クラスに残す。特殊タブのコールバック集合および旧 ArchiveController は廃止する。
- DialogController は親の createDialogController(this) で遅延生成し、AppDialogState と SavedImagePresentation の StateFlow、ダイアログの表示・閉じる処理・失敗履歴への遷移を提供する。AppDialogCallbacks と PicTsumuScreen のダイアログ状態引数は廃止する。共通エラーの表示順と消去処理を共有し、Android の権限・保存結果操作、Desktop の保存通知と外部操作は派生クラスに残す。Android の保存済み画像操作は Controller が現在の Activity 弱参照を解決し、CompositionLocal のコールバックを不要にする。
- OperationController は親の createOperationController(this) で遅延生成・所有する。操作可否・画像取込み全体の進捗（準備済み枚数、総枚数、累計コピー量）の共通 ImageImportProgress StateFlow と、ウィンドウ進捗の種類・戻る操作抑止・共通進捗レイヤー表示を管理する。AppOperationCallbacks と PicTsumuScreen の operationCallbacks、imageImport 引数を廃止する。Android と Desktop は各ジョブへの中止要求だけを派生側で接続する。
- DesktopMainContent は DesktopController が提供する読み取り専用 StateFlow を collectAsState し、共通 UI へ State のまま渡す。編集スナップショット・操作可否・通知・保存完了・取込み進捗・保存先・終了状態の組み立ては Controller 側に集約する。DesktopController が PicTsumuUiState とライフサイクルスコープを所有し、派生 Flow・操作キュー・ダイアログ・独立ファイル操作は同スコープの子として管理する。画面コールバックとウィンドウの弱参照を持つファイル選択部品も Controller 配下に置き、言語変更による Composition 再生成と独立させる。DesktopMain は Controller の終了を待つ。 画像取込みは DesktopTableController、画像出力・プレビュー・保存結果は DesktopSaveController、アーカイブは DesktopAdvancedController に統合し、いずれも PicTsumuController が遅延生成・所有する。DesktopDialogController と DesktopOperationController は親から担当 Controller を参照する。各処理の状態・中断・一時ファイル管理は担当 Controller に置き、renderer、操作キューと終了順序は DesktopController が管理する。
- JVM 共通層の common.repository.JvmProjectRepository は、単一ロックでの表の読込み・変更・確定・参照回収、出力設定更新、既定値の復旧、単一画像の確定、アーカイブ復元トランザクションを担当する。ProjectDocument にバージョン1の保存文書の検証・UTF-8・サイズ上限・JSONの読書きを集約する。管理画像の逐次コピー・上限・命名・中断回復候補判定も JVM 共通にする。AndroidProjectRepository／DesktopProjectRepository はサムネイルの JNI／CLI、取込み中断の境界、ファイル回収や Desktop のプロセス間リース制御を担当する。AndroidProjectStore の AtomicFile と旧 sourceId の解決、DesktopProjectStore の atomic move は OS 別に維持する。Desktop のドロップと Android の単一／複数画像選択は共通の配置計画・確認ダイアログ・一括取込み確定処理を使い、保存名・出力設定は最新の永続化済み表へ対象項目だけ適用する。
- Android も MainViewModel が viewModelScope 上で AndroidPresentationState の読み取り専用派生 StateFlow を維持し、MainActivityContent は collectAsState で共通 UI へ渡す。保存済み画像の操作は PicTsumuController 配下の AndroidDialogController が担当し、ViewModel は現在の Activity の弱参照を StateFlow で管理する。onCreate の loadOrRestore で更新し、onDestroy では同一 Activity の参照のみを解除する。強参照は保持しない。 MainViewModel は AndroidImageImportController（画像選択・共有・取込み）、AndroidOutputController（出力設定・プレビュー・保存権限要求）、PicTsumuController 配下の AndroidAdvancedController（アーカイブ）、AndroidProjectController（読込み・表編集・回収）を所有する。各画面の操作は PicTsumuController 配下の Controller に集約する。AndroidScreenCallbacks は廃止し、保存権限が未許可なら AndroidSaveController が共通 dialogConfirm で説明し、同意後にその時点の Activity で権限を要求する。説明中も SAVE_PERMISSION の予約で編集を禁止し、取消・画面破棄で予約を解放する。保存権限の結果は AndroidSaveController へ渡す。OS 操作時だけ弱参照を解決し、Activity の Context とピッカー・権限要求の起動コールバックは同期的な操作関数の引数で渡して保持しない。MainActivity は Launcher の登録と結果通知、ライフサイクル・Compose ホストの接続のみを担当する。プロセス共有の操作キュー・AndroidImportJob・AndroidSaveJob の寿命は変更しない。
- 設定・セルメニュー・編集・削除・移動・結合・アーカイブ確認・Desktop の複数画像ドロップを逐次待機に移行。 単純な通知・確認はDialogSimple.ktのdialogOk/dialogConfirmを直接使用し、個別の表示関数は設けない。保存完了・エラー・進捗など実処理状態を表す表示は引き続き状態から描画する。直列IOキューでユーザー回答を待たない。
- ダイアログの永続化は行わない。画面回転・サイズ変更は Manifest の configChanges と再レイアウトで状態を維持する。画面の Composition 自体が実際に破棄された場合は古い UI 参照を残さないように原則待機を取消する。保存名・Android保存先は ViewModel の結果処理とRegistryのプロセス内の下書きを使い、同じ ViewModel での Activity 再生成時には維持する。全画面進捗中のダイアログ表示はPicTsumuScreenのホストで一括抑止し、登録と編集中の値はRegistryに保持する。確定済みプロジェクト・処理状態の既存の回復処理は維持する。

## P5 利用状況・例外の計測

- 例外メッセージやスタックトレースに含まれるファイル名・パスなどを、例外の発生・送信箇所ごとにレビューし、検証時・リリース後に必要に応じて減らす。
- 未実施の検証は [自動試験計画の P5](docs/自動試験計画.md#p5-利用状況例外計測) を参照する。計測の仕様は [telemetry.md](docs/telemetry.md) にまとめる。

## P5.3 ポータビリティ確認とOSSライセンス情報画面
- 配布パッケージを作る前にJarやrendererバイナリのポータビリティの確認が必要
- Android, Windows は外部の共有ライブラリにリンクしないのが望ましい
- Linux x64 は
  - 共有ライブラリ依存をなくせるならそれがベスト
  - 依存をなくせないなら、配布パッケージもdpkgやrpmの形にしなければならない。Debian/Ubuntuのメジャーリリース別にdpkgを作る煩雑さが残る

- OSSライセンス情報画面を作り、UIの特殊タブから開けるようにする

### OSS 情報の方針と作業途中の状態

- Android・Desktop は共通 Compose の OSS 情報画面を使う。検索機能は不要。ライブラリのタイトル、バージョン、名称、説明、ライセンスと利用可能なリンクを表示する。CLI も依存情報 JSON をリソースに含める。現状の画面への導線は設定タブにあるため、上記の特殊タブへの移動が必要。
- Gradle の runtime 依存は製品ごとに `gradlew dependencies` で列挙する。Gradle プラグインや Gradle 内部 API で依存情報を収集しない。Android は `releaseRuntimeClasspath`、Desktop・CLI は `runtimeClasspath` を使い、POM と親 POM から表示情報を読む。POM の URL ごとの取得結果は `cache/oss-poms/` に保存し、１時間以内は再利用する。配布 JSON に `pomUrl` は不要。Gradle 依存の表示タイトルは `group:artifact` とし、POM の `name` も保持する。
- [generate-oss-info.py](scripts/generate-oss-info.py) が Gradle 依存を収集する。Android の raw リソースは `gradle_dependencies.json`（`R.raw.gradle_dependencies`）、Desktop・CLI は `gradle-dependencies.json`。Android の raw 名にはハイフンを使えない。POM キャッシュと Gradle レポート解釈のテストは `scripts/test_generate_oss_info.py`。
- renderer の Rust・ネイティブ依存は、製品で使う renderer ごとに別の `rust-dependencies.json`・`native-dependencies.json` として生成し、Gradle 依存とともに表示する。Android の raw リソース名はそれぞれ `rust_dependencies.json`・`native_dependencies.json` とする。Android は JNI 用 renderer、Desktop・CLI は renderer CLI を対象とし、Android の arm64-v8a と x86_64、Desktop の OS・アーキテクチャの差を考慮する。
- Rust は `cargo tree` で依存ツリーを表示でき、`cargo metadata --format-version 1 --filter-platform <target>` から解決済みグラフと各クレートのライセンス等を機械的に取得できる。`packages` 全体をそのまま使わず、対象 renderer の実行時依存を解決グラフからたどり、ビルド専用・テスト専用の依存を区別する。
- ネイティブ依存は環境で異なる。Linux の既定ビルドは `pkg-config` とシステムライブラリを使い、Android・Windows のクロスビルドは主に vcpkg のインストール済みライブラリを使う。`vcpkg depend-info --format=tree` で依存ツリーを表示できる。Debian 系では `dpkg-query` でインストール済みパッケージの情報を取得できるが、パッケージ依存と実際にバイナリがリンクするライブラリは同一とは限らない。バイナリの依存は `ldd` 等でも確かめる。
- 現在の Linux debug renderer を `ldd` で調べたところ、libpng・libjpeg・libwebp・FreeType・zlib、間接依存の libsharpyuv・libbz2・Brotli、glibc・libgcc 等に動的リンクしている。Desktop の配布処理は renderer CLI を同梱するが、これらの共有ライブラリを同梱する仕組みはない。Linux の release バイナリと配布先の互換性は未検証。Windows x64 実機で最適化版の実行、PE インポート表とコーデック定義を確認した。クリーンな Windows での動作と Rust・ネイティブのライセンス情報の同梱は [自動試験計画](docs/自動試験計画.md#p55-oss-情報の生成) の残項目を参照。
- **中断中の変更**：`scripts/generate-renderer-oss-info.py` と３種類の JSON を作成し、Android・Desktop の読込みコードも変更したが、ユーザーがポータビリティの確認を求めたため作業を中断した。スクリプト・生成結果・画面の結合は完成や検証済みと扱わない。特に Linux のネイティブ JSON は手元の debug renderer とホストの Debian パッケージに基づき、配布用 renderer に同梱される依存の確定一覧ではない。vcpkg の依存にもビルド時のみのものが混ざり得る。Android の実際の静的リンク内容、Windows の配布用バイナリ、Linux の配布形態と依存、ライセンス本文・表示条件を確認してから生成方法を確定する。
- 続きの作業では、既存の未コミット変更を保持し、各ターゲットの実際のビルド成果物と選択したライブラリの情報が生成 JSON と一致すること、３種類の読み込み・表示・空／失敗時の挙動、Android・Desktop の UI、CLI リソースへの同梱を検証する。旧 SDK／旧ファイル名に関する履歴は当時の記録として扱う。

## P5.5 追加UI
- アプリ情報画面
- プライバシーポリシーと利用統計の許諾を表示する画面を設ける。


## P6 配布パッケージ作成
- 依存関係のバージョン固定
- Google Play 配布時は `dataSync` Foreground Service の用途・中断時の影響・操作動画を申告する。全画像アクセス権限は Photo Picker では不足するコア機能の必要性を確認し、必要な申告と審査に対応する。権限の申告が認められることは未確認。
- Desktop: Rust CLIとJavaランタイムをまとめたインストーラの作成
- Android AABパッケージのビルド

## P7 各環境での自動試験

## P8 作者によるUX試験

## P9 ストア掲載情報準備

## P10 製品サイト作成
- 画像素材の準備
- サイト利用統計

## P11 リリース判定



# 将来の課題
以下は初回リリースの範囲に含めない。調査/実装は要望に応じて進める。

- フォント指定の UX を決め、必要なフォント選択 UI を実装する。
- 現在の検出範囲外にある HDR 拡張を調査し、必要な対応を検討する。MPF の参照先解析は行わない。現行の検出範囲と制限は [Rust レンダラー](docs/renderer.md) に記載する。
- D2B 変換の未対応要素・形式を調査し、sRGB ICC の判定範囲の強化を検討する。現在の対応範囲と判定不能時の警告は [Rust レンダラー](docs/renderer.md) に記載する。
- Undo / Redo 機能はない。
- 削除済み入力の再選択機能はない。
- Android の最低対応は Android 10（API 29）とし、画像・ZIP の共有保存は MediaStore に統一する。
- 色空間による RGB 値の変換は行わない。RGB値は全てsRGBと仮定する。未対応の色空間はサムネイル生成時に検出して警告を表に保持する。
