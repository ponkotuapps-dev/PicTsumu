# 0005: Compose Preferences 系ライブラリによる設定UIの移行計画

- 日付: 2026-12-01
- 状態: **実装済み（Linux Desktop・Android 17実機検証済み、Windows実機未検証）**
- 移行前基準: `6154217`（アプリUIの操作改善と画面別パッケージ整理）

## 目的

既存の設定UIに散在する選択チップ、設定行、入力欄を、操作の意味に対応する標準的で統一された部品に置き換える。Android と JVM Desktop の共通UIを維持し、設定データ保持・編集トランザクション・描画ロジックは変更しない。双方で既存の Compose Material 3 テーマを利用する。

## 採用候補と依存関係

比較候補は [zhanghai/ComposePreference](https://github.com/zhanghai/ComposePreference) の `me.zhanghai.compose.preference:preference:2.2.0`（Apache 2.0）。カテゴリ、通常の設定行、リスト選択（ドロップダウン／ダイアログ）、ラジオ、スイッチ、テキスト入力が揃い、値と変更コールバックを直接受け取るAPIがある。公開[POM](https://central.sonatype.com/artifact/me.zhanghai.compose.preference/preference)では Kotlin 2.3.10、Compose Resources 1.10.2、Material3 1.9.0、Lifecycle Runtime Compose 2.10.0-beta01 を参照する。現行の Kotlin 2.4.21、Compose 1.12.2、Material3 1.9.0 に対する実際の解決結果は試作で確認する。

[alorma/Compose-Settings](https://github.com/alorma/Compose-Settings) はUI専用のモジュールを持つが、公開されている部品一覧に専用のドロップダウンやテキスト入力部品がないため優先度を下げる。

ユーザー指摘の [MFlisar/ComposePreferences](https://github.com/MFlisar/ComposePreferences)（Apache 2.0）は zhanghai の単数形 ComposePreference とは別のライブラリである。こちらには [PreferenceColor](https://github.com/MFlisar/ComposePreferences/blob/main/documentation/Modules/screen-color.md) があり、値・変更コールバック、アルファ、RGBA直接編集を指定できる。リスト、数値、入力、スイッチ、ボタンもモジュール化されている。現行mainのREADMEに記載された Kotlin 2.4.21／Compose 1.12.2／Material3 1.9.0 は本プロジェクトと一致する（リリース済みアーティファクトの依存は未確認）。

**MFlisar を第一試作候補に変更し、zhanghai を比較・代替候補とする。** MFlisar側の選択リストが希望するドロップダウンを実現できるか、PreferenceScope／PreferenceScreen と既存のスクロール・ダイアログの組み合わせ、推移依存の規模を確認する。必要モジュールは `io.github.mflisar.composepreferences:core`、`screen-bool`、`screen-button`、`screen-list`、`screen-input`、`screen-number`、`screen-color` のうち実際に必要なものだけ。KotPreferences連携モジュールは不要。公開リリースを選び、両プラットフォームで試作が合格したものを採用する。

zhanghaiを採用する場合はカラーピッカーを別途検討し、[skydoves/colorpicker-compose](https://github.com/skydoves/colorpicker-compose) を代替候補とする。MFlisarを採用する場合も、既存の8桁ARGB直接入力、無変換での値の往復、確定・取消が同等になることを確認する。

## 不変条件

- `AppPref`、`PrefStore`、`ProjectTable`、アーカイブ、CLI/JNIプロトコル、Rustを変更しない。ライブラリの既定の永続化、独自の設定キー、DataStore等を使用しない。値・変更イベントだけを接続し、既存の設定値を移行なしで利用する。
- 設定タブの5分類、幅上限500dp・中央寄せ、画面全幅のドラッグスクロールとインジケーター、日英翻訳、ライト／ダークを維持する。特殊タブも同じ設定系の幅・見出し・設定行のスタイルに統一する。Android固有の画像アクセス権限・Desktop固有の言語／表示倍率の位置も維持する。
- 操作の有効／無効条件、保存・プレビュー・編集処理の排他、プレビュー再生成の条件を変更しない。プレビュー中の保存先、ファイル名、形式・品質編集は従来の許可範囲を維持する。
- 設定ダイアログは入力途中の値をローカル状態に保持し、OKでのみ確定し、キャンセルで元の値を保つ。新規画像既定値の変更確認、一括設定の項目選択、サイズ・色の検証を維持する。
- プレビュー画素数上限の数値は正のLong、空セル最低寸法・余白等は非負のLong、サイズ制限の値は指定時正のLong。数値は右揃え・適切な入力キーボードとし、入力途中の不正状態を保存しない。形式ごとの品質既定値と空欄許容は現状の仕様を守る。

## 実装順序と受入条件

### 1. MFlisar / zhanghai の比較・依存解決と最小試作

- MFlisarのリリース済みバージョンを選定し、リスト選択・スイッチ・色入力の最小試作を作る。zhanghaiの同様の試作と比較する。両者を同時に製品へ導入しない。
- `gradle/libs.versions.toml` に選定候補を登録し、`common/build.gradle.kts` のcommonMainに追加する。Gradleの依存解決結果を確認して、意図しないCompose、Material3、Kotlin、Lifecycleの更新や非対応なAndroid/JVMバリアントがないことを確認する。問題があればバージョンを選び直し、安易に既存ライブラリ群を更新しない。
- 既存のMaterial Theme内で `ListPreference` と `SwitchPreference` の値・変更コールバックAPIを使う最小UIをコンパイルし、Android・Desktopで表示、クリック、フォーカス、無効状態とドラッグスクロールの干渉を確認する。必要な場合はUIテーマのみを提供し、`ProvidePreferenceLocals` による既定保存先の生成はしない。
- 新規依存がAndroidとDesktopのOSS情報に含まれ、ライセンス情報・配布パッケージを確認できること。試作が不合格の場合はUI変更に着手しない。

### 2. 設定タブ（最優先）

対象: `ui/settings/SettingsScreen.kt`、`ui/settings/DesktopAppearanceSettings.kt`。以下の部品名は zhanghai のAPI名を例示したもの。MFlisarが合格した場合は同等の `PreferenceSection`、`PreferenceInfo`、`PreferenceList`、`PreferenceBool` 等を使用する。

| 項目 | 変更後 |
| --- | --- |
| 5セクション見出し | `PreferenceCategory` と既存の区切り線（必要なら小さなラッパーで維持） |
| バージョン表示 | 通常の読み取り専用テキストまたはクリック不可の設定行 |
| OSS情報・保存失敗履歴 | `Preference`（既存のダイアログを開く） |
| UI言語・UI表示倍率 | `ListPreference` のドロップダウン、現在値を明示 |
| UIテーマ | `ListPreference` のドロップダウン。現在値を明示 |
| プレビュー画素数上限 | 既存の右揃え数値入力を共通設定行に統合。ライブラリの入力ダイアログを採用する場合は数値の検証・入力挙動を同等にできること |
| 一時データ | 容量表示と明示的な更新・削除操作を維持。削除前の確認を維持 |
| 利用統計 | `SwitchPreference`。ラベル・スイッチ全体で操作可能、状態変更は一度だけ通知 |
| Android画像アクセス権限 | 既存の権限表示・申請・OS設定を開く動作を維持し設定行のスタイルのみ統一 |

- 文言・現在値・補足・選択状態を統一し、狭い画面でラベルと選択肢が切れないこと。画面全体を新しいナビゲーションや設定ストアに置き換えない。
- 設定タブの一時データ削除、OSS情報、保存失敗履歴、統計スイッチ、テーマと言語変更・表示倍率の再起動時反映を回帰試験する。

### 3. 特殊タブ（設定タブと同時にスタイルを統一）

対象: `ui/advanced/DeveloperScreen.kt`。

- 設定タブと同じカテゴリ見出し、設定行、最大500dpの横中央配置、画面全幅のドラッグスクロールとインジケーターを使用する。設定系共通のスタイル・コンテンツ枠を再利用し、専用の見た目を重複実装しない。
- アーカイブ操作は1つのセクションにまとめ、エクスポート／インポートを明示的な操作行（MFlisarのボタン系Preferenceまたは同等の行）にする。説明文・現在の有効条件・処理中無効を維持する。
- アーカイブの選択・検証・復元・上書き確認・取消・エラー通知は既存処理を変更しない。特殊タブでのエクスポート／インポートの既存コールバック、処理中無効、確認ダイアログを回帰試験する。

### 4. 保存タブ

対象: `ui/save/SaveScreen.kt`、`ui/save/FileNameField.kt`。

- 保存形式は単一選択としてラジオ式UIまたは `ListPreference` を使用し、現在値を表示。形式・品質の連動、既定値と空欄、形式ごとの境界を維持する。品質は現在値右寄せの設定行とし、タップで数値入力ダイアログを開く。範囲検証と確定／取消をダイアログ内に閉じる。
- 保存先、保存ファイル名の表示行は `Preference` で統一し、ネイティブの保存先選択や既存の編集ダイアログを使用する。
- プレビュー、固定ツールバー、容量・エラー情報の意味と配置、保存可否およびプレビューの再利用・パン・ピンチは変更しない。

### 5. レイアウト・セル設定ダイアログ

対象: `ui/dialog/OutputLayoutDialog.kt`、`CellSettingsDialog.kt`、`NewImageDefaultsDialog.kt`、`BulkCellSettingsDialog.kt`。

- サイズ制限方式を現在値が分かるドロップダウンに統一。余白、外枠・内枠、間隔、最低寸法、制限値などの数値入力は共通の右揃え数値フィールドを使用。
- 単一選択・一括適用のチェックを適切な部品にする。未選択項目は編集不可で、確定時に変更対象に含めない。プレビュー・元寸法・警告、既存画像への既定値適用確認、スクロールとインジケーターを維持する。
- ファイル名マクロ編集や保存フォルダダイアログ等、通常のフォームが適する場所は無理にPreference化しない。テーブルのセル操作、メニュー、ナビゲーション等の設定項目でないUIは移行対象外。

### 6. 色入力（採否は試作後）

MFlisar採用時は `PreferenceColor` を利用し、親ダイアログのローカル値と接続する。zhanghai採用時のみ独立した色入力ライブラリを評価する。

- 前景サンプルと透過を示す市松模様を備えた色入力行を共通化し、押すとカラーピッカーを開く。8桁ARGBの直接編集も残す。黒・白・完全透過・半透明・任意色で値が丸められないことを確認する。
- 画像背景、出力背景・外枠・内枠、一括設定および新規画像既定値に適用する。カラーピッカー内のドラッグは一時値の更新のみ、色ダイアログのOKで親の編集中値へ反映、親のOKで初めて保存する。取消・無効状態・未選択項目の保護を検証する。
- 対応するCompose/Android/JVMの依存、ライセンスや操作性を検証し、失敗時はARGB入力を利用できる状態を維持する。

## 回帰試験と完了条件

各段階で既存のテストをUIの新しい操作に合わせて修正し、テストの検証内容を減らさない。新規のテストを追加してから次段階へ進む。

- 共通Desktop: 特殊タブの幅・配置・アーカイブ操作の新規UI試験、`SettingsSectionsUiTest`、`DragScrollUiTest`、`ScrollIndicatorUiTest`、`SaveQualityDefaultsUiTest`、`SaveToolbarUiTest`、`PreviewReuseUiTest`、`PreviewOutputMetadataUiTest`、`OutputLayoutMinimumsUiTest`、`NewImageDefaultsUiTest`、`AppPrefTest`。全共通・Desktop・Androidホスト試験とKotlin宣言順も確認。
- Android計測試験: 設定変更、権限、一時データ、統計送信、保存形式・品質、セル既定値の適用確認を実行。環境が利用可能なら実機またはエミュレーターで確認。DesktopはLinux実画面に加え利用可能なWindowsで操作し、未実施環境は明記する。
- 日英、ライト／ダーク、狭幅320dp・広幅800dp、Desktop UI表示倍率、タッチ・マウスドラッグ・ホイール・キーボード・読み上げを確認。表示中の選択値、説明、フォーカス、ドロップダウンと親スクロールの干渉、キャンセルの動作を確認する。
- `./gradlew :common:desktopTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin checkKotlinDeclarationOrder`、必要に応じてAndroid接続試験・ローカルdeployを実行する。
- 変更前の設定ファイル／プロジェクトをそのまま読み、同じ値が表示・保存されること、同じ描画要求を生成できること。配布用依存情報にComposePreference（色入力を採用する場合はその依存も）が含まれること。
- 段階ごとにHISTORY.mdに実測結果と残課題を記録し、IDEA.md、アプリ仕様、デザインガイド、READMEの必要箇所を更新する。

## 実装結果（2026-12-01）

- MFlisar/ComposePreferences **3.0.0** を採用した。安定リリースのJVM POMでは Kotlin 2.4.0／Compose UI 1.11.1／Material3 1.9.0。実際のGradle解決では既存のKotlin 2.4.21／Compose 1.12.2／Material3 1.9.0を維持できた。Spinner・スイッチ・色ピッカーの試作が合格し、zhanghaiの追加試作・依存導入は不要と判断した。
- core、screen-bool、screen-button、screen-list、screen-colorを導入。色ダイアログの明示的な日英OK／取消とタブ名のため、既に推移依存になっているComposeDialogs core/dialog-color 4.0.0を直接参照する。KotPreferencesは導入していない。その他の数値・ファイル名入力は既存の即時入力／確定・取消／Long検証を維持するため標準の入力欄を使用する。
- `ui/preference/PreferencePanel.kt` に共通の設定画面スタイル、区切り線、幅上限、外部スクロールを集約。`PreferenceFields.kt` にARGB色ピッカー・サイズ制限Spinner・数値入力を集約。設定、特殊、保存、セル／全体レイアウト／既定値／一括設定の各UIを移行。既存のモデル、永続化、排他制御、描画要求、確認ダイアログと保存条件は変更しない。
- 設定・特殊タブは同じ最大500dp中央配置。言語・UI倍率・保存形式・サイズ制限方式はSpinner、テーマはラジオ選択ダイアログ、利用統計はPreferenceBool、アーカイブやOSS／履歴・保存先／保存ファイル名は操作行。色は透過を含むピッカーと8桁ARGB直接入力の両方を維持。
- Gradle OSS情報をAndroid・Desktop・CLI向けに再生成し、各製品に新規依存とライセンス情報が含まれることを確認。CLIは既存の共通モジュールに由来する依存も含む。
- 共通Desktop全203件、Desktopホスト112件、Androidホスト37件、宣言順298ファイル、Android計測試験コンパイル、Linuxローカルdeploy成功。Android 17 Pixel 7aで設定・既定値・保存品質・ファイル名・統計・一時データの計測試験9件を実行し、色ピッカーの選択を親ダイアログで取り消す試験も個別に再実行して成功。Desktopの色試験は完全透過（RGB保持）、半透明、白、黒のARGB往復、取消、無効時の操作不発を検証。日本語ライト800×600、英語ダーク360×640のLinux実画面を確認。一部プラットフォーム固有のキーボード／読み上げ操作とWindows実機は未検証。

### 色ピッカーの差し替え（2026-12-01）

ユーザーのデモ評価により、色入力だけを [side-codes/anyColorPicker](https://github.com/side-codes/anyColorPicker) の Material3 2.0.0 に差し替える。MFlisar の core、screen-bool、screen-button、screen-list は維持し、screen-color と ComposeDialogs の色用直接依存は削除する。公開ライブラリの要件（Android minSdk 24、JVM 17、Compose 1.12.1、Kotlin 2.4.20、Material3 1.9.0）は現行構成で満たす。

色設定行は項目名・チェッカーボード付き色見本・選択・クリアで構成する。選択ダイアログでは RGB、Okhsl、OkLCh、HSV、CMYK を切り替え、アルファと既存の8桁AARRGGBB直接入力を編集できる。切替のみでは色を変換せず、確定時に8bit sRGB ARGBに変換する。CMYKは色を指定するためのUIであり、ICCプロファイルやCMYK出力を導入するものではない。クリアは00000000とし、既存の親編集ダイアログの確定／取消、処理中無効条件を保持する。

テーマも他の単一選択項目と同じSpinnerに統一する（2026-12-01）。

### Compose コールバックの契約（2026-12-01）

必須の操作（表の編集、保存、設定、アーカイブ等）のコールバックは非Nullableで呼出し側に指定を要求する。単一項目の表示・有効条件はBooleanとして独立させ、保存先選択、キャンセル、保存後の操作等に適用する。プラットフォーム固有の複数の設定項目は空のデフォルトを持つ非NullableなComposableスロットにする。サムネイルの読取り結果等、データ自体が存在しない可能性は戻り値のNullableで表現する。保存前の読取り・空き容量検査の提供関数も本番APIでは必須とする。試験のための無処理コールバック・仮の検査結果はテスト専用のTestPicTsumuScreenへ隔離し、通常の操作を非表示にしない。

### 数値入力コンポーネントの移行

- 公式デモの入力例と3.0.0配布ソースを確認し、`screen-input` を追加する。プレビュー画素数上限は `PreferenceInputNumber<Long>` のformatterで略記し、正の整数を検証する。保存品質は空欄で既定値を適用するため `PreferenceInputText` を選ぶ。両者のdialogスロットではComposeDialogs 4.0.0標準の `DialogInputNumber`／`DialogInput` を使い、右揃え・数値キーボード・説明文・翻訳済みOK／取消を維持する。独自NumericPreferenceDialogは廃止する。

## 2026-12-05 再評価（移行未着手）

- 色入力は既にanyColorPicker 2.0.0へ分離済みで、MFlisarのscreen-colorを採用する理由はなくなった。ComposePreferences 3.0.0とComposeDialogs 4.0.0の同名JAR衝突はCLI配布側で修正済みだが、依存関係の簡素化は引き続き検討価値がある。
- [zhanghai/ComposePreference 2.2.0](https://github.com/zhanghai/ComposePreference/releases/tag/v2.2.0) を次期候補とする。比較時のGitHub表示は330 Stars対MFlisarの15 Stars。採用数の指標であって、既存の利用環境での互換性・品質を証明するものではない。
- zhanghaiの公開APIは外部の値とイベントを渡せるため、独自PrefStoreを維持する。右側の現在値・ドロップダウンの体裁、数値確定時の範囲検証・不正時OK無効、1.5M等の略記と生の数値入力、品質の空欄許容は試作で確認し、必要なら共通のPreference部品に閉じ込める。anyColorPickerは現行維持。
- 今回は現行MFlisar版をそのままコミットする。次回の移行試作・依存解決・両プラットフォームのUI試験結果で採否を決める。設定値・モデル・描画ロジックは移行しない。

### zhanghaiPreference ブランチでの移行試作

- 2.2.0配布ソースを確認した。標準のListPreferenceは右側の現在値を描画するスロットを持たず、TextFieldPreferenceは不正値を確定しないもののOKを無効にできない。標準PreferenceのwidgetContainerを使って両方を共通部品とする。SwitchPreferenceは外部値とコールバックを直接接続し、ProvidePreferenceThemeのみを利用する。
- MFlisarの6直接依存をzhanghaiの1直接依存に置換。anyColorPicker、設定キー、モデル、描画要求は変更しない。DesktopとAndroidのコンパイルは成功。初回のDesktop関連試験では8/9成功し、タイトル描画幅の問題を修正して全回帰試験中。
- 依存解決の比較ではLifecycle Runtime Compose 2.10.0-beta01への更新が見つかった。配布ソースではLifecycle利用は独自の永続化用rememberPreferenceStateに限られ、本アプリはそのAPIを使わないためzhanghaiからの該当推移依存を除外した。再生成した配布用OSS一覧で既存Lifecycle 2.9.6を維持したことを確認。Desktop/CLIのatomicfuはMFlisarの要求がなくなり既存の他依存の要求する0.28.0へ下がる。Androidの共通依存の版は変更なし。

### 移行試作の判定（2026-12-05）

**zhanghai 2.2.0 への移行は可能。** 次の懸案を解消した。mainへの統合は別途判断する。

| 懸案 | 結果 |
| --- | --- |
| 外部状態・既存設定の維持 | ProvidePreferenceThemeと外部値APIのみを使用。AppPref、PrefStore、ProjectTable、描画処理は変更なし。 |
| 右側の現在値とドロップダウン | PreferenceのwidgetContainerに共通Spinnerを実装。同じbodyLarge、実測幅、狭幅折返し、現在の選択をハイライト。320dp相当と200%の日本語実画面、260/468dpのレイアウト試験で確認。 |
| 数値入力 | PreferenceのwidgetContainerと共通のMaterial3ダイアログで右揃え・入力検証・不正時OK無効・取消時保持を実現。略記1.5Mと生値1500000、最大16Mi、品質の空欄既定値をDesktop・Androidで確認。 |
| スイッチと色入力 | SwitchPreferenceの外部値APIに接続し、anyColorPickerを維持。既存の親ダイアログ確定／取消を確認。 |
| 依存・配布 | MFlisarとComposeDialogsを完全に除去。既存のLifecycleを維持し、OSSライセンス欠落なし。Android 236→189、Desktop 166→134、CLI 174→142の依存メタデータ項目数。CLI実JARは89→73で、install/TAR/ZIPから同一PNGを生成。 |
| テーマ・操作・レイアウト | 5分類・最大500dp・特殊タブ共通化、ドラッグスクロール・インジケーター、3テーマ、日英、無効条件を維持した。 |

- 最終安定版構成で共通Desktop 256件、共通Androidホスト108件、Desktopホスト122件、CLI7件、Androidホスト37件（計530件、すべて成功）、Android 17 Pixel 7a計測12件成功、Kotlin宣言順340ファイル成功。Android計測は移行専用のテーマ・画素数試験、保存品質・セル既定値・ファイル名・統計・一時作業データ・OSS・アーカイブを含む。中間試験のファイル名検索不一致は修正し、セル既定値の再作成時タイムアウトは最終試験で再現しなかった（原因断定はしない）。
- Linuxの実画面は英語ライト800×800、日本語ダーク320×640、日本語シック800×700、幅広200%で確認。最終構成で日本語の長いテーマ名が狭幅で折返し、200%でも省略されないことを確認。ドロップダウン・数値編集の実画面も確認した。画像記録はローカルのtest-reports/zhanghai-preference-finalおよびtest-reports/zhanghai-preference-stable。試験アプリとCLIプロセスは通常終了し、Androidはホーム画面に戻った。Windows実機・OSの読み上げソフトによる操作およびキーボード操作の網羅試験は未実施。
- 使い勝手を維持するため標準ListPreference/TextFieldPreferenceをそのまま使用することはできなかったが、共通部品2つに差異を閉じ込め、設定画面ごとの独自実装を増やさずに解決した。依存削減の利点があり、採用を推奨する。
- 追加検証としてCLI配布に必要だった同名JAR改名・ステージングを廃止し、Gradle標準のApplication配布に戻した。クリーンビルドと独立したruntimeClasspathのSHA-256照合で73 JARすべて一意、TAR/ZIP/installDistの完全一致・両ランチャーの参照一致・Linux実PNG出力一致を確認した。現行依存構成では回避処理は不要。
