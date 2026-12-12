# 現行試作と検証記録

この文書は、実装済みの試作、実施した検証とその限界、次の作業を分けて記録する。
要件と受入条件は [IDEA.md](IDEA.md)、
実装順序と残作業の詳細は [PLAN.md](PLAN.md) を参照。
過去の旧 API による測定は現行経路の合格結果と区別する。

## Windows の未完了項目の照合

- Windows 実機の Desktop パイプ結合試験ログを試験コードと照合し、強制終了後に記録付きの一時出力を回収して完成画像と無関係なファイルを保持したこと、不正な記録を保持したことを自動試験計画に反映した。今回の確認は既存の試験結果に基づく。

- Windows 実機の既存 JVM CLI 試験 XML をコードと照合し、実 renderer を使う ZIP とディレクトリの出力一致などの成功を自動試験計画に反映した。ホスト物理 RAM 68,643,598,336 バイトを超える RGBA 換算 69,696,000,000 バイトの Adam7 回転試験を開始した。

- Desktop アプリと同梱 renderer のワーキングセット、コミット、I/O を同時に採取するため、Job Object で試験プロセスを追跡する計測スクリプトをローカルの .tools/windows-desktop-profile/ に用意した。構文検査と現在プロセスのカウンター取得に加え、配布版ランチャーを `--version` で起動し、２つのランチャープロセスのカウンターと隔離ディレクトリの論理サイズを採取した。試験用ランチャーは両方終了した。製品経路の計測は巨大 Adam7 試験の終了後に実施する。

- 巨大画像試験と並行して Desktop 計測の予行を実施した。Windows の配布版 UI から 8192×8192 PNG を取り込み、サムネイル行数とセルへの反映を確認し、保存タブのプレビュー生成中まで計測した。200 ms 標本で renderer 実行中の同時合計はワーキングセット最大 473,067,520 バイト、コミット最大 577,306,624 バイト。予行は PNG 保存前に通常終了したため、保存時の値と負荷を分離した性能値は未計測。起動したアプリ・子 renderer・試験ウィンドウの非残留を確認した。ログは .tools/windows-desktop-profile/warmup-29560/。

- Windows 11 実機で、展開 RGBA がホスト物理 RAM を超える 132,000×132,000 の Adam7 PNG を90度回転し、全17,424,000,000画素で RGB が一致した。ピークコミットは約38.2 MiB、描画3,611.14秒。測定条件と負荷の重複を自動試験計画に記録した。試験用の一時領域、端末、プロセスの非残留を確認した。

- Windows 配布版の画面で8192×8192 PNG の取り込み、プレビュー、PNG 保存を行い、全画素の RGBA が入力と一致した。PNG 保存の同時標本でアプリと renderer の合計はワーキングセット最大約455.9 MiB、コミット最大約558.3 MiB。既定の JPEG を一度保存してから PNG を選択した１回測定。アプリは通常終了し、レンダラーと試験ウィンドウの非残留を確認した。条件と詳細を自動試験計画に追記した。

- Windows の権限が必要な残試験を再確認した。ホストの実行トークンは管理者ではなく、シンボリックリンク作成権限もない。修正版全ユーザー向け MSI はゲストの UAC 承認が必要。複製 VM は停止中で、元 VM のクリーンチェックポイントは保持され、試験用アプリ・レンダラー・端末・VM 接続画面は残っていない。

- 2026-11-24、Windows ホストで UAC を経由して GNU のビルド済みテストを明示実行し、回収処理がマーカーと親フォルダーのシンボリックリンクをたどらないことを確認した（１件成功）。昇格 PowerShell と試験プロセスは終了し、作業ディレクトリ内に試験用リンクは残っていない。

## Windows MSI 試作

- 2026-11-24、Win11Home-Clean のエクスポートから作った別 VM で、全ユーザー版 1.0.6 を新規導入し、初回起動と Windows 標準のアンインストールを確認した。製品登録とインストール先は削除され、ドキュメントに置いた既存 PNG は残った。ゲストの試験画面を閉じ、VM 停止と接続画面および試験用端末の非残留を確認した。元のチェックポイントは保持した。

- アンインストールは Windows Installer の標準処理を使う方針と、全ユーザー向け 1.0.6 の単独新規インストールおよびアンインストールが未試験であることを Windows ビルド手順に記録した。

- Windows の Compose 配布名を PicTsumu に指定し、通常版と ProGuard 版の配布ディレクトリを再生成した。ProGuard 版の PicTsumu.exe --version は成功。全ユーザー向け MSI 1.0.6 の製品名、配置先、ランチャーと旧全ユーザー版と同じ UpgradeCode を WiX で確認した。成果物は .tools/windows-pictsumu-name-1.0.6/PicTsumu-1.0.6.msi。Windows 11 Home の複製 VM で旧全ユーザー版 1.0.4 からの実更新にも成功し、旧フォルダーと製品登録の除去、新ランチャーの起動、既存画像セルの復元を確認した。複製 VM は通常終了し、接続画面の残留なし。クリーンチェックポイントは保持した。

- 2026-11-24、Windows 11 Home の試験用複製 VM で全ユーザー向け MSI 1.0.4 を実行し、ゲスト UAC 承認後に C:\Program Files\appJvm への配置と `appJvm.exe` からの起動、既存画像セルの復元を確認した。アプリを通常終了し、ゲストのシャットダウンとホストの VM 接続画面の終了を確認した。

- Windows Update 完了後に複製 Home VM へユーザー単位 MSI 1.0.5 を転送し、1.0.4 から更新した。起動時に既存の画像セルを復元し、大画像の取り込みで「サムネイルを生成しています…」と行進捗 `2 / 256` を確認した。途中で中止すると追加セルは作られず既存セルが残った。1.0.4 MSI を起動すると製品登録は実際に 1.0.4 に戻った。1.0.5 へ再更新後は製品登録１件、アンインストール後は登録なしで、保存済み PNG は保持された。ゲストのアプリ・製品一覧・Explorer とホストの接続画面を閉じ、VM 停止と端末・renderer の非残留を確認した。

- 取り込み進捗の修正を含む ProGuard 付き配布版を Windows でビルドし、ユーザー単位 MSI 1.0.5 を生成した。展開した renderer の SHA-256 はウィンドウ非表示修正を含むビルド結果と一致し、1.0.4 と同じ UpgradeCode を確認した。MSI とログは `.tools/windows-home-import-progress-1.0.5/`。試験用 VM の再起動時に Windows Update が適用中で、初回転送は `0x800710DF` で保留した。

- Desktop の画像取り込みで、コピー完了後にサムネイル生成へ表示を切り替え、CLI が行進捗を返したら現在行と総行数を表示するようにした。元画像の読み込み中は行進捗が届かないため不定進捗を表示する。Windows 実機で appJvm の対象19件、共通 Desktop 149件、Kotlin 宣言順243ファイルを検証した。既存の取り込み試験でコピー完了通知の後にサムネイルの最終行 `2/2` が届くことを確認した。試験プロセスと端末の残留なし。新しい MSI の画面確認は未実施。

- MSI 1.0.4 の試験後、複製 VM `PicTsumu-Home-MSI-1.0.4` が停止状態になり、ホストに VM 接続、Windows Terminal、OpenConsole、PicTsumu、renderer のプロセスが残っていないことを再確認した。

- `Win11Home-Clean` の複製 VM に修正版 MSI 1.0.4 をユーザー単位でインストールした。管理者向けの MSI は UAC 承認待ちで導入できなかった。ユーザー単位 MSI の同梱 renderer はリリース版と SHA-256 が一致した。19×13 PNG を画面から取り込み、プレビューと `PicTsumu.png` の保存を確認した。ゲストのフォトで開き、19×13・107バイトと確認した。全画素の照合は未実施。大画像の取込みをキャンセルすると元のセルが維持された。外枠を使った 32019×32013 の PNG 保存では描画途中にキャンセルし、「中止しました」と表示され、出力先に `PicTsumu (2).png` は現れなかった。先行試行の JPEG と 16019×16013 PNG は保存済み。PicTsumu・フォト・Explorer を閉じ、ゲストのデスクトップに端末や試験ウィンドウがなく、ホストの VM 接続画面が消えたことを確認した。
- 取り込みダイアログはファイルコピー時の累積バイトだけを表示し、コピー後に Desktop が待っているサムネイル生成の段階や行進捗を表示しなかった。CLI の行進捗は元画像の読み込み後の縮小出力ループで発行される。

- ウィンドウなしのキャンセル用コンソールを使う修正版 renderer を含む MSI 1.0.4 を作成した。埋め込み EXE の SHA-256 はビルド結果と一致した。`Win11Home-Clean` から別 ID の試験 VM を複製し、MSI と PNG 試料を転送した。MSI の起動後、ゲストの UAC でインストールの承認待ちとなった。

- Desktop 試験に伴い Windows Terminal が起動し、アプリと renderer の終了後にも端末が残った。試験開始時刻とコンソールホストを照合し、該当 Terminal に通常終了を要求してから停止した。試験時間帯の OpenConsole／conhost が終了したことを確認した。対応する Windows では renderer の `--desktop-control` がウィンドウなしで独立コンソールを確保するよう変更した。Windows 実機で最適化版を再ビルドし、親パイプと別プロセスによる Ctrl+C の両方で中止を確認した。いずれも端末・レンダラーは残らなかった。

- Windows の依頼項目を照合した。uv・Python と `runPython.bat` の実機確認、Windows 用ビルド手順、クリーン Home VM の MSI インストール・起動・画像取込み・PNG 保存・更新・アンインストールの結果を記録済み。Hyper-V に初期設定前と完了直後のチェックポイントがあり、ホストにアプリ・renderer・接続コンソールの試験プロセスは残っていなかった。ダウングレードと権限が必要なリンク回収試験は未検証。

- `PICTSUMU_ENGINE_CLI` を設定しない Windows の既定構成で `:appJvm:test :common:desktopTest` を通した。appJvm は107件を再実行して失敗なし。共通 Desktop は前回の149件の結果が最新と判定された。試験プロセスの残留なし。ログは `.tools/windows-default-full-20512/out.log`。

- Desktop プレビュー試験の renderer 指定を Gradle の試験入力と共通化した。Windows 実機で `PICTSUMU_ENGINE_CLI` を外した状態で既定の Windows 用 EXE により３件が成功し、Kotlin 宣言順検査も合格した。ログは `.tools/windows-preview-default-7540/out.log`。

- Windows 実機で ProGuard 付き配布版の同梱 renderer を `PICTSUMU_ENGINE_CLI` に指定し、`:appJvm:test :common:desktopTest` を実行した。XML 上は107件と149件で失敗・エラーなし。OS 条件で本体に入らない試験も件数に含む。アプリ・renderer・試験ランチャーの残留なし。ログは `.tools/windows-bundled-full-3352/out.log`。

- Desktop の透明プレビュー試験も `PICTSUMU_ENGINE_CLI` で renderer を指定できるようにした。Windows 11 実機で ProGuard 付き配布版の同梱 renderer を使い `DesktopPreviewTest` の全３件が成功した。Kotlin 宣言順検査243ファイルが合格し、試験プロセスの残留なし。ログは `.tools/windows-all-bundled-preview-3544/out.log`。

- Windows 実機で `DesktopPreviewTest` の３件が成功した。出力形式が JPEG のときの透明プレビューと指定背景、プレビュー領域のロック、ビューポート上限と一時ファイルの回収を確認した。後者２件に ProGuard 付き配布版の同梱 renderer を指定した。プロセスの残留なし。ログは `.tools/windows-bundled-preview-13800/out.log`。

- Windows 実機で Desktop の取込み制御３件、取込み失敗時の競合２件、保存失敗時の競合２件、保存済みファイルのコピー１件を実行し、全８件が成功した。コピー試験はプロセス内の試験用クリップボードを使用した。試験プロセスの残留なし。ログは `.tools/windows-import-save-6564/out.log`。

- Windows 実機で共通 Desktop の `ArchiveIOTest` ５件が成功した。画像とレイアウトの持ち運び、展開済み形式の読込み、不正パス、欠落や上限超過、重複エントリーと CRC 不一致の拒否を確認した。試験プロセスの残留なし。ログは `.tools/windows-archive-io-13796/out.log`。

- Windows 実機で Desktop のアーカイブ操作・復元４件とプロジェクト永続化16件を GNU リリース版 renderer 指定で実行し、全20件が成功した。appJvm と renderer の試験プロセスは残らなかった。ログは `.tools/windows-desktop-archive-5928/out.log`。

- Windows 実機で `DesktopSaveCancelTest` と `DesktopParentDeathTest` を GNU リリース版 renderer 指定で再実行した。保存直後の取消１件、親 JVM 終了による描画・サムネイルの回収２件がすべて成功した。試験プロセスの残留なし。ログは `.tools/windows-desktop-cancel-3152/out.log`。

- 修正版 MSI ２版の全209ファイルと、ProGuard 付き配布ディレクトリとの共通208ファイルの比較結果を Windows ビルド手順に追記した。

- MSI 1.0.3 の Directory・Component・File テーブルから配置先を復元し、ProGuard 付き配布ディレクトリと照合した。共通208件は相対パスと SHA-256 が一致した。MSI 固有は `app/.package`、配布ディレクトリ固有は `app/.jpackage.xml` の各１件。

- Home VM で試験した MSI 1.0.3 の展開物とホストの ProGuard 付き配布ディレクトリを名前・SHA-256 で照合した。MSI 固有の `.package` を除く208件に同名・同ハッシュの対応があり、ランチャー、同梱 renderer、jvm.dll、JAR も一致した。同内容のライセンス等に複数候補があるため、この照合では配置パスは保証していない。

- 試作 MSI 1.0.2 と 1.0.3 の埋め込み CAB を読み取り専用で抽出した。CAB 自体の SHA-256 は異なったが、展開した両版の209ファイルは名前と SHA-256 がすべて一致した。試験用展開先は `.tools/windows-msi-cab-12152/`。

- 試作 MSI 1.0.2 と 1.0.3 を Windows Installer API で読み取り専用比較した。両版の `File` テーブル209行と `MsiFileHash` テーブル143行は一致した。ハッシュ行を持たないファイルのバイト比較は未実施。

- Windows ホストで試験用ジャンクションを出力先の親に指定した。直接 CLI と Desktop の出力追跡経路の両方で、正規化された実ディレクトリに PNG が作成された。初回保存は親を正規化する実装であり、この試験は既存回収記録の親が差し替えられた場合の拒否を検証していない。試験リンクを削除し、プロセスの非残留を確認した。ログは `.tools/windows-junction-8100/`。

- Windows ホストのリンク作成権限試験で残っていた試験専用ファイルと空ディレクトリを回収した。試験プロセスは終了済みで、エラー1314のログは保持した。

- Windows 実機で WebP 描画中の試験ランチャーを強制終了した。PID と作成時刻で特定した子 renderer が Job Object のクローズで終了し、出力は公開されなかった。出力回収記録を指定していない直接 CLI 経路のため、空の一時出力と所有マーカーが残り、試験領域内の２ファイルとディレクトリを回収した。ログは `.tools/windows-job-interrupt-5020/`。

- コミット上限による WebP の即時失敗で親子の標準エラーが混ざり、PID と作成時刻の行が壊れたため、子を再開する前に識別情報を記録するよう修正した。Windows 実機で終了コード1、識別行、出力・一時領域・関連プロセスの非残留を確認した。ログは `.tools/windows-job-failure-9776/retry.err`。

- Windows のコミット上限試験用 Job Object ランチャーが、実際に起動した renderer の PID と作成時刻を描画ログに記録するようにした。128 MiB上限で2×2タイルの全画素検証が成功し、PID・作成時刻の記録とプロセスの非残留を確認した。ログは `.tools/windows-job-identity-24132/render.log`。

- WebP 入力の128 MiBと512 MiBの上限試験を自動試験計画に反映した。失敗ログ、ピークコミット、上限なしの全画素照合結果と両 PNG のハッシュを照合した。

- Windows 実機で8192×8192の可逆 WebP をレンダラーのコミット上限512 MiBで PNG に描画した。ピークコミット292.48 MiB。全画素を検証した上限なしの PNG と SHA-256 が一致した。ステージングとプロセスの残留なし。計測値は `.tools/windows-webp-decode-limit-12356/counters-512.json`。

- 8192×8192 WebP の上限なし対照試験で保存した PNG を、独立した PNG デコーダーで１行ずつ読み、全67,108,864画素の RGB が期待値と一致することを確認した。検証プロセスの残留なし。ログは `.tools/windows-webp-decode-limit-12356/verify.log`。

- Windows 実機で、8192×8192の可逆 WebP を PNG に描画した。レンダラーのコミット上限128 MiBではデコード失敗を報告して終了コード1を返し、出力とステージングを作らなかった。上限なしでは同じ入力を保存でき、出力寸法と右下の画素は期待値に一致した。試験プロセスの残留なし。ログは `.tools/windows-webp-decode-limit-12356/`。

- WebP の最終行通知後に親パイプを閉じた実機ログを、自動試験計画の中止結果に反映した。

- Windows 実機で8192×8192の WebP 描画の最終行進捗を待ち、150 ms後もレンダラーが稼働中であることを確認して親パイプを閉じた。終了コード4と中止報告を確認し、出力・ステージング・プロセスは残らなかった。libwebp 内部のコールバック到達点は計測していない。ログは `.tools/windows-webp-cancel-final-19328/renderer.log`。

- Windows 実機で8192×8192の WebP 描画を開始し、最初の行進捗を受けて親の制御パイプを閉じた。レンダラーは中止を報告して終了コード4を返し、出力・ステージング・試験プロセスは残らなかった。ログは `.tools/windows-webp-cancel-4480/renderer.log`。描画中の中止を確認した。

- 128 MiB 上限での WebP 成功・失敗のログを照合し、自動試験計画に画素一致、正常なエラー終了、後始末の実績を反映した。

- Windows 実機でコミット上限128 MiBの WebP 対照試験を実施した。1024×1024 は保存に成功し、全1,048,576画素の RGB が期待値と一致した。ピークコミット15.04 MiB。8192×8192 の同条件ではエンコーダー作成に失敗する。両試験でステージングとプロセスの残留なし。対照試験の記録は `.tools/windows-webp-control-6528/`。

- Windows 実機で 8192×8192 の単色 WebP 出力にレンダラーのコミット上限128 MiBを適用した。エンコーダー作成失敗を報告し終了コード１で終了した。WebP、ステージング領域、試験プロセスの残留なし。ログは `.tools/windows-webp-low-commit-10760/`。

- Windows 実機で別ファイル32枚・描画命令128件から32768×4096の PNG をレンダラーのコミット上限128 MiBで生成し、全134,217,728画素が一致した。描画10.92秒、ピークコミット11.66 MiB、一時領域の論理ピーク130.21 MiB。レポートとログを保持し、試験プロセスと作業領域の残留はなかった。

- Windows ビルド手順に、ProGuard 付き配布版を隔離環境から起動した結果と、ウィンドウを所有する子 `appJvm.exe` を含めた終了確認を追記した。

- ProGuard 付き Windows 配布版を、システム PATH・隔離した LOCALAPPDATA・別作業ディレクトリで起動した。親ランチャーが作る子 `appJvm.exe` に `PicTsumu` ウィンドウが表示された。子に通常終了を要求すると親は終了コード0で終了し、ランチャーと renderer の残留はなかった。以前のウィンドウ検出は親だけを確認していた。

- Windows ホストで ProGuard 付き配布ランチャーを、別作業ディレクトリ・隔離した LOCALAPPDATA・システム PATH で起動した。非表示と通常起動の両方で、シェルからは待機上限内にウィンドウハンドルを取得できなかった。通常起動の標準出力・標準エラーは空だった。両試験のプロセスを停止し、ランチャーと renderer が残っていないことを確認した。画面表示の成否は未確定。

- ProGuard 付き Windows 配布ディレクトリに同梱された renderer を、Windows のシステムディレクトリだけを PATH に入れた状態で別ディレクトリから実行した。PNG のゲインマップ・XMP の描画とサムネイル46件で警告と画素が期待値に一致した。試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-bundled-render-6680/result.log`。

- Windows のシステムディレクトリ２件だけを PATH に指定し、隔離した作業ディレクトリからリリース版 CLI の Exif 描画・サムネイル192件を再実行した。全件で寸法と画素が期待条件を満たし、試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-path-isolated-20652/result.log`。

- Windows 実機の現行チェックアウトで `runPython.bat` を再確認した。Python 3.12.16 が起動し、追跡パスの大文字小文字衝突はなく、Python の終了コード37が PowerShell に伝播した。Home VM のインストール直後と初期設定完了直後のチェックポイントは両方現存する。

- Windows 実機のリリース版 CLI で `icc_overlap_cli.py` の３件を再実行した。短いプロファイルと同一範囲への重複参照では警告がなく、異なる範囲の重複では警告が１件出た。３件ともサムネイルの RGB 画素が期待値に一致し、試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-icc-overlap-10880/result.log`。

- Windows 実機のリリース版 CLI で `png_gainmap_cli.py` を再実行した。計46件の描画・サムネイルで、ゲインマップ、正常・不正 XMP、ICC・HDR・XMP の複合警告と RGB 画素の期待値を確認した。試験プロセスと一時ディレクトリは残らなかった。ログは `.tools/windows-gainmap-current-15620/result.log`。

- Windows 実機のリリース版 CLI で `orientation_cli.py` を実行し、通常・Adam7 PNG、Baseline・Progressive JPEG、可逆・非可逆 WebP の Exif ８方向と両バイト順を確認した。描画・サムネイルの全192件で寸法・画素が期待条件を満たした。試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-exif-552/result.log`。

- Windows 実機のリリース版 CLI で `arguments` の Windows 対象２件が成功した。ヘルプ・バージョン、未知のコマンド、引数の不足・余分を検証した。試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-arguments-13452/out.log`。

- ダウングレード再試験に使う MSI の ProductCode を確認した。1.0.2 は `{A1E23E25-C841-3F6A-80C3-B5C247BAD256}`、1.0.3 は `{5D4964D2-AFC9-3180-BB88-12531EC54DEF}`。ホスト側の両 MSI ログは空で、既存のゲスト PowerShell セッションもなかった。実際のダウングレードは未実施。

- Windows Installer API で試作 MSI 1.0.2 と 1.0.3 のデータベースを読み取り専用で確認した。両方の `Upgrade` テーブルは同じ UpgradeCode を持ち、それぞれの製品版を境界に `JP_UPGRADABLE_FOUND` と `JP_DOWNGRADABLE_FOUND` を設定する。実行シーケンスに `FindRelatedProducts` と `JpFindRelatedProducts` がある。1.0.3 が入った状態で 1.0.2 を起動する試験は未実施。

- Windows 実機のリリース版 CLI で `recover_work` 結合試験が成功した。所有マーカーの形式が既知でロックされていない作業ディレクトリだけを回収し、ロック中と未知マーカーのディレクトリを保持した。試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-render-recovery-24488/out.log`。

- Windows ホストの通常権限でシンボリックリンクを使う出力回収試験を明示実行した。試験用ファイルリンクの作成が Windows エラー1314で拒否され、回収処理の検査には未到達。試験プロセスは終了した。ログと隔離試験データは `.tools/windows-link-permission-11100/` にある。

- Windows 11 実機のリリース版 CLI で、ICC の D2B1 と A2B1 の優先順位を確認した。対照、A2B1 の CLUT をゼロ化した試料、同じ A2B1 を残したまま sRGB 相当の D2B1 を追加した試料を描画・サムネイルで実行した。変更した A2B1 を使う場合だけ警告し、全６件で出力の全 RGB 画素が期待値に一致した。プロセスと一時領域の残留なし。ログは `.tools/windows-icc-priority-7360/result.log`。

- Windows 実機の ICC core 試験ログをアサーションと照合し、16次元 CLUT の原点での分岐訪問上限と、使用する A2B1 を変更した場合の sRGB 判定を自動試験計画に反映した。今回の確認は既存の単体試験結果に基づく。

- Windows 実機の ICC ログ186件を試料生成コードと照合し、中間チャンネル、同一分岐点の標本・数式区間、混合曲線、フォールバック、Lab PCS の６項目に試料名と CLI 確認結果を追記した。今回は既存ログの照合を行った。

- Windows 11 x64 実機のリリース版 CLI で、ICC D2B の１〜16次元を含む合成 PNG 30画像を描画とサムネイルの両経路で検証した。60件すべてで警告の有無と2×2の全 RGB 画素が期待値に一致した。試験プロセスと一時ディレクトリの残留なし。ログは `.tools/windows-d2b-11632/result.log`。

- Windows 11 x64 実機で既存の GNU core テストバイナリから ICC MPE の15件を実行し、全件成功した。Little CMS の参照値との照合、５〜15次元の独立した多項式との比較、16入力の CLUT 補間途中の中止を確認した。ログは `.tools/windows-icc-core-15664/out.log`。１〜16次元を含む合成 PNG の Windows 実機 CLI 試験は別途必要。

- Windows 実機で既存の GNU 統合テスト `text_bounds` と `text_cli` をリリース版 CLI で実行し、計４件が成功した。文字計測と描画の一致、折り返し、配置、描画範囲の切り詰め、不正フォントの拒否を確認した。隔離した一時領域に試験ディレクトリは残らず、関連プロセスも終了した。ログは `.tools/windows-text-14236/`。

- Windows 実機で現行の `:common:desktopTest` を再ビルドして実行し、`SavePreviewRaceUiTest` １件と `OssInfoDesktopUiTest` ２件が成功した。初回は Android SDK の場所が未設定で Gradle の構成時に停止し、既存 SDK を `ANDROID_HOME` で指定すると実行できた。ログは `.tools/windows-current-ui-12740/out.log`。

- Hyper-V の試験 VM に `Win11Home-Installed-BeforeAccountSetup` と `Win11Home-Clean` が現存することを確認した。Windows ビルド手順の確認状況を、Home VM で実施済みの MSI からの PNG 保存とクリーン状態の保存記録に合わせた。

- Windows 11 x64 実機の最適化版 CLI で、透明・半透明・不透明を含む64×16 PNG の JPEG 背景合成を確認した。既定の白と指定した青系の背景で、それぞれ Pillow の独立合成・品質100／4:2:0符号化の復号結果に全1024画素が一致した。一時ファイルと試験プロセスの残留なし。ログは `.tools/windows-jpeg-matte-20212/result.log`。

- 前回の16×16色勾配の JPEG 出力は4:2:0だった。元の入力を Pillow で品質100・4:2:0に再符号化して比較すると、元画像との差は両方とも各チャンネル最大７で、両 JPEG の復号画素は完全一致した。比較ログは `.tools/windows-output-formats-24364/jpeg-comparison.log`。

- Windows 11 x64 実機の最適化版 CLI で16×16の出力３形式を検証した。PNG と品質100の可逆 WebP は半透明 RGBA が全画素一致し、WebP の VP8L を確認した。品質100の JPEG はグレースケール勾配で全画素一致した。色勾配の初回 JPEG 試験は最大差７で仮の許容差３を超えた。ログは `.tools/windows-output-formats-20928/result.log` と `.tools/windows-output-formats-24364/result.log`。試験プロセスの残留なし。

- Windows 11 x64 実機の最適化版 CLI で、日本語・空白・補助平面の絵文字を含む入力、要求、作業領域、出力のパスを検証した。4×3 の PNG／JPEG／可逆 WebP を対象とした描画・サムネイル計６件で、Pillow のデコード結果と全画素が完全一致した。一時ファイル・プロセスの残留なし。ログは `.tools/windows-unicode-16936/result.log`。

- Windows 11 x64 実機の最適化版 CLI で同名出力の保護を確認した。既存ファイルがある場合は Windows エラー183で失敗し、既存バイト列を保持した。異なる単色の1024×1024画像を同じ出力先に並行描画すると１プロセスだけが成功し、全画素が成功した側の色と一致した。一時領域・試験プロセスの残留なし。ログは `.tools/windows-output-collision-11840/result.log`。

- Windows 11 x64 実機の最適化版 GNU CLI で、独自の2×2 JPEG の走査ヘッダーに未定義の Huffman 表を指定した試料を検証した。描画とサムネイルの両方が診断を標準出力、失敗概要を標準エラーに出し、終了コード１を返した。出力・一時ファイル・試験プロセスの残留なし。ログは `.tools/windows-jpeg-error-22672/result.log`。

- Windows 11 x64 実機で GNU CLI の `preview_recovery` ２件が成功した。既知の所有マーカー付き領域だけを回収し、未知ファイル・旧形式・保持中の所有マーカーは保護し、ロック解放後は回収した。試験プロセスの残留なし。ログは `.tools/windows-preview-recovery-18140/out.log`。

- Windows 11 x64 実機で GNU の `work::windows_directory::tests` を再実行した。親・staging の名前変更拒否と空 staging のハンドル経由削除の２件が成功し、シンボリックリンク権限が必要な１件はスキップされた。試験プロセスは残らなかった。ログは `.tools/windows-directory-guard-11488/out.log`。

- Windows 11 x64 実機の最適化版 GNU CLI で破損 PNG を描画・サムネイルに渡した。両方で IDAT 診断を標準出力、失敗の要約を標準エラーに出して終了コード１を返した。出力・一時ファイル・renderer の残留なし。ログは `.tools/windows-codec-error-19300/result.log`。

- Windows 11 x64、Zulu JDK 21.0.5、Gradle 9.9.1、GNU 最適化版 CLI で `:appJvm:test :common:desktopTest` を再実行した。XML は appJvm 107件、Common Desktop 149件で失敗・エラーなし。OS 条件で本体に入らない項目はこの件数に含まれる。レンダラーとアプリの残留なし。

- Windows 11 x64 の DesktopParentDeathTest にサムネイル経路を追加した。描画で生成した2048×8192 PNG を入力にし、進捗を確認して試験用親 JVM を強制終了すると、renderer が終了し未完成画像も試験領域の一時ファイルも残らなかった。描画・サムネイルの２試験と Kotlin 宣言順検査が成功した。サムネイルの段階ログは `test-reports/desktop-parent-death-12854995334761446686.log`。

- DesktopParentDeathTest を Windows に対応させた。Windows 11 x64、Zulu JDK 21、GNU 最適化版 renderer で、2048×8192 の描画中に試験用 JVM を強制終了し、renderer の終了と出力・一時ファイルの非残留を確認した。段階ログは `test-reports/desktop-parent-death-4524755103132178708.log`。Kotlin 宣言順は243ファイルで合格した。

- DesktopInputLeaseTest の削除延期・再回収試験を Windows に対応させた。子 renderer を先に起動し、排他ロックの競合を確認してから Controller を起動することで、Linux の /proc/locks 参照を取り除いた。Windows 11 x64 と GNU 最適化版 CLI で５件すべて成功し、Kotlin 宣言順は243ファイルが合格した。

- Windows 実機で GNU CLI の `desktop_input_lock` が成功した。JVM の `DesktopInputLeaseTest` の起動時回収試験を Windows でも実行し、子の共有ロック中は回収されず、終了後に回収されることを確認した。Windows の既定の試験用 CLI に GNU 最適化版を指定した。Linux 専用の UI 削除延期を除き４件の試験本体が成功し、Kotlin 宣言順は243ファイルが合格した。

- Windows 11 x64 実機で既存の GNU CLI 結合テスト `desktop_parent_pipe` ２件と `desktop_request_pipe` ６件を実行し全件成功した。親パイプ切断時の中止と未完成出力の非公開、描画・サムネイルのフレーム要求、不正な長さの拒否、出力の回収記録を確認した。ログは `.tools/windows-pipes-9232/` に保存し、関連プロセスの残留がないことを確認した。

- Windows 11 x64 の最適化版 GNU CLI でサムネイル試験を実行した。試験の旧最近傍参照を仕様 R-40 の Lanczos 3 に合わせ、Pillow との JPEG 比較は丸め差を各チャンネル２まで許容した。観測差は最大１。透過 PNG は完全一致し、不正な寸法と旧要求フィールドでは出力が公開されないことを確認した。

- Windows 11 x64 実機の最適化版 GNU CLI（SHA-256 B3160881C818202334B997815D47D833DCDFF27CFFC6D4CF977F09A9921F260A）で既存 ICC／ゲインマップの93画像を描画とサムネイルで検証し、全186ケースで既存マニフェストの警告の有無・寸法・画素条件を満たした。renderer プロセスの残留はなかった。

- Windows 11 x64 実機で既存の GNU renderer core テストバイナリの出力回収試験を再実行した。別プロセス保持中の保護と終了後の再回収など７件が成功し、特定のファイルシステムを要する１件はスキップされた。試験プロセスの残留はなかった。

- 自動試験計画に Windows 11 Home VM の MSI・OSS 画面の実績を反映した。マーカーと親のシンボリックリンク拒否試験を同 VM の通常権限で実行し、試験用リンクの作成時に Windows エラー1314で失敗した。コンソールを閉じ、権限を付けての再試験は未実施。

- Windows 11 Home x64 の Hyper-V VM で、修正版 MSI 1.0.2 のインストール・起動・画像取り込み・プレビュー・PNG 保存を確認した。出力は19×13で、独立した画素式との照合で全247画素が一致した。同一アプリ本体の 1.0.3 へ更新すると製品登録は１件に置き換わり、起動後に画像セルと保存先を復元した。実データの OSS 情報を開き、属性・リンク表示とスクロール・閉じる操作を確認した。アンインストール後に製品登録とランチャーが消え、PNG は保持され、アプリとレンダラーのプロセスは残っていなかった。

- Okio の最適化を抑止した配布イメージのビルドが成功した。Windows ホストで配布 JAR と同じクラスパスを Zulu JDK 21 から実行し、PicTsumu のメインウィンドウが表示され、標準エラー出力が空で、終了したことを確認した。新しい試験用 MSI 1.0.2／1.0.3 と画素検証用スクリプトを Home VM に転送した。

- SQLite JNI 保持設定を加えた最適化配布版のビルドは成功した。ホストで同じ配布イメージを再起動すると、SQLite の名前不一致の代わりに Okio の戻り値型で JVM VerifyError が出た。Okio を ProGuard の最適化対象から外し、再ビルドに着手した。画像取込みと PNG 保存は未検証。

- クリーンな Windows 11 Home VM で MSI 1.0.0 をインストールし、製品登録とインストール先を確認した。1.0.1 への更新後は登録が１件でバージョンが 1.0.1 となり、アンインストール後は一覧から消えた。1.0.0 のランチャーは終了コード１で終了し、ホストで同じ配布イメージの標準エラーを採取すると SQLite JNI の nativeThreadSafeMode の名前またはシグネチャが一致しなかった。ProGuard で同梱 SQLite が登録するネイティブメソッドの名前・クラス・シグネチャを保持する設定を追加した。

- Windows 11 Home（26300.9457）の初期設定を試験用ローカルアカウントで完了した。初回デスクトップを確認し、アプリや開発ツールを追加する前に Hyper-V の標準チェックポイント Win11Home-Clean を作成して一覧で確認した。

- 試験 VM への Windows 11 Home のインストールが完了し、初期設定のサインイン画面まで進んだ。２つの「詳細情報」は説明画面を開き、ローカルアカウント作成には進まなかった。アカウント設定前の状態を Hyper-V チェックポイント Win11Home-Installed-BeforeAccountSetup として保存し、一覧で確認した。

- 再ログイン後に Hyper-V 管理権限を確認し、Windows 11 Home 試験用の第２世代 VM を作成した。仮想 CPU ４基、RAM ６ GiB、仮想ディスク 80 GiB、Secure Boot と仮想 TPM を設定した。Microsoft 公式の日本語 x64 ISO の SHA-256 を公開値と照合して接続した。初回の仮想マシン接続画面の取得がタイムアウトしたため、コンソールを閉じ、VM が停止中であることを確認した。

- 修正後の `:appJvm:createReleaseDistributable` が成功し、両 Room データベースの型と生成実装の４ファイルを配布 JAR で確認した。同一配布イメージからインストール／更新試験用 MSI 1.0.0／1.0.1 を作成した。MSI の Property テーブルでバージョンと ProductCode が異なり、UpgradeCode が一致することを確認した。Windows 11 Home ゲストでの実行は Hyper-V 管理権限が反映されるまで未着手。

- Windows 11 Home のクリーン VM を試験対象に選定した。ホストの Hyper-V は稼働しているが、現セッションの `Get-VM` は権限不足で拒否された。前回の最適化版起動ログにあった Room の実装クラス未検出に対し、Desktop の ProGuard 設定に両データベースの反射生成に必要な名前とコンストラクターの保持を追加した。

- WiX `dark.exe -x` で MSI を展開し、共通する208件の相対パスと SHA-256 の一致、およびパッケージメタデータの差分１件ずつを確認した。制限付き環境の `msiexec /a` はサービス接続時のアクセス拒否で終了した。試験のプロセスは残っていない。

- Windows 11 x64 で ProGuard 付き配布イメージから JDK 21 と WiX 3.11.2 で MSI を生成した。File テーブル209件にランチャー、レンダラー、JVM があることを確認した。ICE61 警告と実インストールの残項目を Windows ビルド手順に記録した。

- Windows のリリース版レンダラーで WebP の寸法境界を確認した。16383×2 と 2×16383 は保存でき、各32766画素が期待値と一致した。16384×2 と 2×16384 は終了コード1で拒否され、出力を作成しなかった。全４件で試験プロセスと一時出力が残っていないことを確認した。

## OS 別 Python 開発環境

- ビルド文書の Python 手順を、Linux は OS の Python 3.9 以降と必要に応じた Ubuntu の Pillow、Windows は uv で用意した `.venv` と `runPython.bat` を使う方針に整理した。Windows の構築・実行は未検証。

## Windows 用 Python 起動スクリプト

- Python を起動する Gradle タスクと build-logic の実装を削除し、引数を Windows の `.venv` に渡す `runPython.bat` に置き換えた。Linux では通常の Python 呼び出しを使う。Windows でのバッチ実行は未検証。

## Python 試験の環境依存

- 自動試験計画に Python 3.9 以降を必要とする具体例、Pillow・画像コーデックを使う試験、試験画像の再生成時に記録・確認する事項と未検証の環境差を記載した。

## パス衝突検査の利用箇所

- `scripts/check_tracked_path_collisions.py` の冒頭に GitHub Actions とローカルでの利用文脈、Git インデックスを検査すること、Git フックではないことを記載した。

## Gradle からの Python ハーネス実行

- build-logic に OS 別の `.venv` 内 Python を起動する `RunPython` タスク型を追加し、ルートに `runPython` を登録した。繰り返し指定した引数または JSON 配列をシェルを介さず順に渡し、失敗を Gradle に伝える。
- Linux の仮テスト用 Python で起動、空白・空文字・オプションを含む引数、終了コード 7 の失敗伝播と Kotlin 宣言順を検証した。Windows での動作と uv で用意した環境は未検証。

## 開発用 Python 環境の手順

- Windows と Ubuntu のビルド文書に、uv・Python 本体・仮想環境をプロジェクト内に用意する開発用ハーネスの手順と、必要に応じた Pillow の導入方法を記載した。ローカルの `.tools/` を Git の除外対象に追加した。
- Linux で隔離した一時ディレクトリへの Python 導入を試したが、ネットワークの DNS 解決に失敗しダウンロードできなかった。導入から Pillow の試験までの一連の手順と Windows での実行は未検証。

## Windows のチェックアウト時のパス衝突

- gainmap 試験画像８件の名前を PNG チャンク名の ASCII バイトの16進数に変更し、manifest と生成スクリプトを更新した。画像データと４種類のチャンクは維持する。
- Git インデックスのパスとディレクトリの大文字・小文字等の衝突を検出する Python スクリプトと単体テストを追加し、GitHub Actions の push／pull request で実行する。Windows の全ファイル名制約を検査するものではない。
- Linux で検出器の単体テスト、変更後の一時 Git インデックス全体の衝突検査、既存の debug renderer を使う gainmap・XMP の CLI 結合試験が成功した。Windows 上の clone・ビルド・実行と GitHub Actions 上の実行は未検証。

## 管理ファイル一覧の点検

- `tracked-files.txt` を除外設定および生成物・ローカル設定の候補と照合した。Gradle Wrapper、試験用画像、生成済み OSS 情報は用途を確認し、Cloudflare のアカウント ID と過去の Web 試作は公開範囲・管理方針の確認候補とした。現在の Git インデックスは空である。

## Python キャッシュの除外

- 以前の Git 管理ファイル一覧 `tracked-files.txt` から `.pyc` 3 件を除外し、`__pycache__/` に加えて `*.pyc` も Git の除外対象にした。現在の Git インデックスは空であり、一覧は過去のスナップショットである。

## Git メタデータの削除

- ユーザーの指示により、作業ツリーの `.git` を削除し、コミット履歴とリポジトリ設定を取り除いた。

## Git 管理ファイルの一覧

- Git のインデックスに登録されているファイルの一覧をプロジェクトルートの `tracked-files.txt` に出力した。

## Room スキーマの配置

- Room のスキーマ履歴を `common/schemas/` から `common/src/schemas/` に移し、Room Gradle 設定のスキーマ出力先を変更した。既存の DB スキーマをソースとして保持する。Android・Desktop の KSP を再実行し、共通コードと Android のコンパイル、Kotlin 宣言順検査が成功した。

## P5.3 引継ぎ

- renderer のポータビリティと OSS 依存収集に関する決定、現行スクリプト、作業途中の変更、未検証事項を PLAN の P5.3 に記録した。Linux の debug renderer が共有ライブラリに動的リンクすることを確認し、配布用バイナリの依存は未確定と明記した。

## OSS 情報画面

- 設定タブに Android・Desktop 共通の Compose ダイアログを追加し、各製品のリソースから読み込んだ OSS のタイトル・バージョン・名称・説明とライセンスを表示する。URL は外部で開ける。検索機能は設けない。
- 共通パーサー試験、Android・Desktop コンパイル、Android 計測テストのコンパイルと Kotlin 宣言順検査が成功。Android 16 の小型エミュレーターで設定からの開閉と実データ表示をテストし、英語・ライトテーマの画面を目視確認した。Desktop の実画面と Android 実機、他のテーマ・言語は未確認。

## OSS 情報の表示名

- Gradle 依存の OSS 情報 JSON に `group:artifact` を `title` として追加した。POM の `name` は保持し、Android・Desktop・CLI のデータに反映した。Gradle 以外の依存への対応は今後の課題。

## OSS 情報 JSON の整理

- 配布する OSS 情報 JSON から表示に使用しない `pomUrl` を削除し、生成スクリプトと Android・Desktop・CLI の生成済みデータに反映した。

## Android の OSS 情報リソース

- OSS 情報 JSON の Android 生成先を `res/raw/oss_dependencies.json` に変更し、`R.raw.oss_dependencies` から参照できるようにした。生成スクリプトと関連文書も更新した。

## Android の利用統計送信と前面状態

- 開始中の Activity と前面化した保存 Service を集合で追跡し、最後の要素が消えてから１秒後にバックグラウンドとする。送信ループはバックグラウンド中、DB 読み出し前に待機し、前面復帰で再開する。開始済みの API 呼び出しは完了させる。
- Android ホスト単体テストで前面状態の切り替え、共通 JVM テストで待機中の DB 読み出し抑止と再開を確認する。実機でのライフサイクル検証は未実施。

## P5 計測文書の整理

- P5 の確定方針と現行実装の仕様を `docs/telemetry.md` にまとめ、試験項目と実施・未実施の状況を `docs/自動試験計画.md` に整理した。PLAN の P5 は未完了作業と参照先のみとした。旧 SDK の検討記録は現行仕様ではない旨を明示して保持した。
- 文書と現行コード・既存の検証履歴を照合した。コード変更や新たな実機試験は行っていない。

## OSS 情報リソースの生成

- Gradle の dependencies レポートで製品版 Android・Desktop・CLI の runtime 依存を列挙し、Google Maven と Maven Central の POM・親 POM から名称、URL、ライセンスを収集する Python スクリプトを追加した。URL ごとの取得結果は `cache/oss-poms/` に保存し、１時間以内は再利用する。Gradle プラグインは追加しない。
- Linux で各リソースを生成し、Android 179、Desktop 124、CLI 132 件にライセンス情報があることを確認した。依存解決と１時間キャッシュの Python テスト、Android の release assets、Desktop のリソース処理と CLI Fat JAR のビルドが成功。ネイティブ依存とライセンス本文・個別条件、Windows での生成は未検証。

## JVM のバージョン表示

- Desktop と JVM CLI の `--version` を追加した。JVM 共通の `APP_VERSION` を Android の `versionName` と同じ `0.1.0` とし、Desktop は初期化前に終了する。CLI は既存の Clikt を使用する。
- Linux x64 で両 Fat JAR をビルドし、起動スクリプトから表示・正常終了を確認した。ディスプレイなしで Desktop のデータディレクトリが作られないこと、CLI の既存テストと Kotlin 宣言順検査も確認した。Windows は未検証。

## Android Compose UI テストへの移行（作業中）

- Compose UI Test の JUnit 4 依存関係を追加し、Kotest の JUnit 4 `FreeSpec` を `PlatformFreeSpec` として維持した。出力名・マクロ、品質、警告、セル既定値、セル操作、複数選択・結合・移動、欠落画像、処理ログ、表のアクセシビリティの13クラスを Compose セマンティクスによる操作・検証に移行した。
- 残るアプリ内 UI 操作の Compose UI Test への移行と、OS の権限画面・外部ピッカーの既存の操作手段の維持は [PLAN.md](PLAN.md#p2-ui実装) に記載。検証結果と未了の試験は [自動試験計画](docs/自動試験計画.md#p2-ui-の検証記録) に集約した。

## P3.5 JVM CLI の試作

- `cliJvm` を追加し、指定された kotlinx-cli で入力ディレクトリ／ZIP・出力拡張子・品質を扱い、共通レイアウトから Rust renderer を実行する。ZIP は出力先の一時ディレクトリに展開し、終了時に回収する。`-inDir` の内容は変更しない。
- Linux の実 renderer を使い、ZIP と展開済み入力から同じ PNG を生成し、入力保持と一時領域の回収を確認した。品質指定の WebP 出力も手動確認。Windows・Android と UI 接続、異常系の網羅は未検証。ZIP 共通処理と設定の復元は引き続き実装中。

## P3.5 共通アーカイブの試作

- 出力先・ファイル名・形式・品質を含まない表・設定の共通マニフェストと、Android／JVM 共有の逐次 ZIP 入出力を追加した。エントリ名・重複・CRC・マニフェストサイズを検査し、展開は１画像 16 GiB・合計 64 GiB に制限する。設定のスナップショット・復元も出力先と形式・品質を除外する。
- 共通コードは Android／Desktop でコンパイルできた。Desktop の小規模 ZIP 往復・出力設定の除外と不正パス拒否は成功。UI・設定復元の接続、CLI と他の入力異常・各環境の試験は未了。`kotlinx-cli` は公式リポジトリで保守終了扱いとされているが、現時点の計画では指定されている。

## P3.5 インポート失敗時の扱い

- 表データは確認で「はい」を押した後にクリアする。インポートは表データ、サムネイル、設定タブの順に復元し、失敗時は表を空にして設定をなるべく保持する。エクスポート対象外の出力設定は上書きしない。

## P3 コーデック診断のログ通知

- libpng・libjpeg の診断を専用コールバックとスレッド別の bounded な収集領域で取得し、描画・サムネイルの完了時に処理ログとして CLI／JNI に通知する。診断が長い・多い場合は省略を明示し、プロセス共通の標準エラーを切り替えない。
- Linux の Rust workspace テストは成功（既定で無視する試験あり）。現行の Linux 匿名一時出力を許容するよう、記録ファイルの有無を検査する既存テストを修正した。CLI の描画・サムネイルと Android 14／16 x86_64 JNI で破損 PNG のログと出力非公開を確認した。Windows 向けクロスビルドと Wine でのサムネイルのログも確認した。Android arm64・Windows の実機はリリース前の自動試験計画へ残した。

## 公開用パッケージ名への変更

- Kotlin／Java の名前空間と Android の applicationId を `dev.ponkotuapps.picTsumu` 以下に統一し、ソースのディレクトリ、JNI エントリ、Room スキーマ、設定、テストと文書を合わせた。
- 共通 Desktop・JVM アプリの単体テスト、Android デバッグ APK、Android 計測テストのコンパイル、Kotlin 宣言順検査が成功。Android 14・16 x86_64 エミュレーターで JNI のサムネイル・中止ハンドルを呼ぶ試験が成功した。Android arm64 の APK ビルドは成功したが、実機実行は未検証。
- 管理対象のソースと文書を旧名で検索し、残存しないことを確認した。旧名を含む過去の試験ログと実行時クラッシュログは、リリース前に再試験する方針に従い削除した。過去の記録に記載したログファイルは現在存在しない場合がある。

## P3 の未実装項目の整理

- P3 から実装済みのログ・通知、OS 別保存と後片付け、管理コピーの保護、Desktop の子プロセス停止の説明を除き、未実装のコーデック診断の処理ログ取込みを残した。現行仕様と環境別の未検証項目はアプリ仕様・CLI／JNI 仕様・自動試験計画を参照する。

## P2 の検証項目の移動

- Android の Compose UI Test の実施結果、失敗の切り分けと再試験、実機・外部プロバイダーの未検証事項を自動試験計画に集約した。未完了のテスト移行作業は P2 の実装計画に残した。

## テストディレクトリの Git 除外設定

- `tests/.gitignore` に Python のバイトコード、テストキャッシュ、カバレッジ生成物を追加した。テストコードや画像フィクスチャは追跡対象として残す。
- `git check-ignore` でキャッシュが除外され、テストコードと画像フィクスチャが除外されないことを確認した。

## Kotlin 宣言順チェッカーの Kotlin 化

- 宣言順チェッカーを Java から Kotlin に移し、Gradle からプロジェクトの Kotlin コンパイラで独立してコンパイルするよう変更した。既存の `checkKotlinDeclarationOrder` と各モジュールの `check` との依存関係は維持した。
- 同タスクで Kotlin 198 ファイルの検査が成功。関数の後にプロパティを置いた一時ソースを使い、違反行を検出して失敗することを確認した。一時ソースは削除した。

## 未追跡ファイルの整理方針

- `test-reports/` は試験結果・作業領域、`.wrangler/` は Cloudflare のローカルキャッシュとして Git の除外対象にした。どちらも削除していない。
- `icons/generate.py` の出力先 `icons/generated/` は従来どおり除外し、旧範囲の確認画像 `icons/preview-1024.png` も除外した。手作業で更新する派生 SVG `icons/icon.svg` は除外せず追跡候補とする。
- `renderer/core/profiles/` の ICC ファイルは Rust のビルド時に埋め込むため、同梱条件を記載した README とともに追跡が必要。Kotlin 宣言順チェッカーの `.kt` も追跡が必要で、ステージ済みの旧 `.java` の削除と併せて反映する。

## Linux の共有保存先に関する判断

- Linux Desktop の共有保存先では、強制終了後に残った一時出力を自動回収しない。通常の中止・失敗時の後片付けと、Windows の既存の回収処理は維持する。不要になった Linux の隔離・移動用試作とその試験を削除し、未回収記録の通知は維持した。
- `PLAN.md`、`IDEA.md`、アプリ仕様、回収設計と自動試験計画に判断を反映した。Desktop 単体試験の結果 XML は 101 件、失敗・エラー・スキップは各 0 件。ただし今回の Gradle プロセスの終了コードは取得できなかった。Windows 実機と Android arm64 実機の検証は引き続き未了。
- Linux の Rust work 関連単体試験は 25 件成功、匿名出力公開の環境依存試験１件は除外。CLI の Desktop 要求・出力記録の統合試験６件が成功した。途中、回収記録の試験データが現在の整合性検査に合っていないことが分かり、旧形式の再現を修正して再試験した。
- Windows GNU 向け Desktop CLI 統合試験はクロスコンパイル成功。Rust core・CLI の全ターゲット・全 feature を対象とする Clippy と rustfmt の検査も成功した。Windows 実機での実行は未検証。

## Android 計測試験の一括実行

- API 36 x86_64 の小画面エミュレーターで一括試験を試み、不正な共有の試験がプロセス共通のエラーを残して後続画面を妨げることを確認した。試験の終了処理でエラーを解除し、共有画像とセル既定値の試験を連続実行して５件成功した。
- セルメニューの試験は子のテキストではなく操作可能なボタンの有効状態を確認するよう修正し、単独実行で成功した。ファイル名ダイアログも単独で成功し、画像ピッカー方針の個別試験は１件成功・１件スキップした。
- 一括実行は別の失敗が連鎖したため途中で停止した。復旧試験の単独再実行は 180 秒でタイムアウトし、今回の環境では未検証。Android の全計測試験の一括成功、スキップされた権限・ピッカー試験、Android arm64 実機と Windows 実機は引き続き未了。
- Android ビルド中に検出した Rust の未使用 `mut` 警告を除去した。試験後にエミュレーターを停止した。
- 新規起動した API 36 x86_64 エミュレーターでは、前回タイムアウトした復旧試験４件が成功した。一括試験も最後まで実行し、結果 XML は 161 件中６件失敗・６件スキップだった。結果は `test-reports/android-p2-full-api36.xml` に保存した。
- 回収失敗の警告を確認する試験は現行のエラー文に合わせて修正し、関連クラスの再試験で成功した。同クラスの長文エラー詳細のスクロール試験は単独でも失敗。飛び地移動は単独で成功したが、警告バッジと四辺のアクセシビリティ試験は単独でも失敗した。Activity 終了待ちの失敗とともに原因の切り分け・再試験が必要。個別結果は `test-reports/android-p2-followup-api36.log` に保存した。
- 警告バッジ試験が表示用文字列ではなく読み上げ用文字列を参照するよう修正した。表のセル選択に英語・日本語の読み上げ用状態説明を追加し、Android のアクセシビリティツリーで説明を持つ子と操作可能な親をたどって状態を確認するよう試験を修正した。API 36 x86_64 で警告バッジ・四辺と選択状態の２試験、共通 Desktop の単体試験が成功。API 26 などの旧 Android での読み上げと Android 実機は未検証。長文エラーのスクロール、Activity 終了待ち、一括試験の再実行は残る。
- Android 試験のスクロール操作を非同期の反映待ちに合わせ、ActivityScenario の終了監視に必要な起動 Intent を試験後に復元した。取込み試験 22 件、作業領域・エラー表示試験５件は個別に成功。一括実行で発見したマクロ一覧のスクロール方向と表の操作可能状態の待機も修正し、対象２件の連続実行が成功した。
- API 36 x86_64 小画面の Android 計測試験を一括実行し、結果 XML は 161 件中失敗・エラー０、６件スキップ（`test-reports/android-p2-full-api36-success.xml`）。全画像アクセス、権限要求・拒否、Photo Picker、保存権限待ちに関するスキップは未検証として残す。Android arm64 実機と Windows 実機も未検証。
- 上記６件は API 36 x86_64 小画面エミュレーターで条件を切り替えて追加実行した。画像権限の拒否と実 Photo Picker からの取込み、画像権限の許可、全画像アクセス時の chooser 発行と模擬結果の管理コピー、通知権限待ちの保存要求の画面再生成は成功。全画像アクセス時のコピーは模擬結果であり、実際の外部プロバイダの検証ではない。エミュレーター停止後も、Android 実機・他 API と Windows 実機は未検証。
- Android 14 x86_64 の一括試験は結果 XML で 161 件中１件失敗・６件スキップ（`test-reports/android-p2-full-api34.xml`）。ピンチ試験の移動量が高密度端末のタッチスロップに近かったため、しきい値を超えた後にも十分な指移動を与えるよう試験を修正し、Android 14 と 16 の両エミュレーターで拡大と斜め移動が成功した。Android 14 でスキップされた権限・実 Photo Picker・chooser・通知権限待ちの６項目は条件を指定した個別実行で成功。修正後の一括再実行と、実機・外部プロバイダは未検証。
- Linux の Xvfb（1280×900）で `:common:desktopTest :appJvm:test --rerun` を実行し、結果 XML は共通 114 件・Desktop アプリ 101 件、失敗・エラー・スキップは各０件。Windows 実機での UI 操作と配布物の検証には代用しない。
- Android 14 の一括再試験では 161 件中４件失敗・６件スキップ（`test-reports/android-p2-full-api34-rerun.xml`）。ファイル名試験は保存先ダイアログが出る前の入力欄を拾う競合を修正して単独成功。移動試験は画面上の相対位置ではなく行・列のアクセシビリティ名で移動先を指定し、結合・飛び地移動と出力設定の３件は連続実行で成功した。
- その後の Android 14 一括試験は 161 件中２件失敗・６件スキップ（`test-reports/android-p2-full-api34-rerun2.xml`）。結合操作の選択モード遷移と結合セルの移動結果が単独実行と一致せず、原因は未確定。試験の状態共有・非同期処理と実装の両面を調べる必要がある。失敗を合格扱いにしない。

## 現行試作の説明

### 構成・ビルド

- Gradle は `common`、`appAndroid`、`appJvm` の３モジュール。
- 共通 UI は Compose、共通・Desktop の単体テストと Android の計測テストは Kotest FreeSpec を使用する。
- Rust workspace は `pictsumu-renderer-core`、`pictsumu-renderer-cli`、`pictsumu-renderer-android` と開発用 `xtask`。
- `codecs` と `protocol` は core の Rust module。
- プロジェクトの C ソースは Cargo の build script がコンパイルする。外部ライブラリは事前準備し、`xtask` は前提条件の確認と対象別 Cargo ビルドを担当する。
- 実行例は [README.md](README.md) に記載した。
- Android の JNI 入口は `appAndroid/src/main/cpp` にあり、Gradle・NDK・CMake で Rust staticlib とリンクする。
- Rust 側の Android ABI は描画、サムネイル生成、キャンセルに必要な５関数で、C ヘッダーに宣言している。
- Gradle のバージョンはバージョンカタログで管理し、Rust はプロジェクト固有の固定なしで rustup の stable を使用する。

### レンダラーと呼出し

- Rust は位置確定済みの矩形塗り・矩形枠・画像命令を受け取り、PNG を行単位で描画する。
- Builder は行入力を最大 64×64 のタイルごとに連続したディスク配置へ書き、一時ファイルを回収対象に登録する。PNG／JPEG デコーダは Builder を使用し、読み出し時は画像の長辺をタイル数に切り上げた容量の LRU を使う。PixelStore は削除済み。
- 最大 64×64 のタイルキャッシュと Exif Orientation の８方向ビューを使い、描画・サムネイル・画像リサイズで Lanczos 3 を共有する。PNG／JPEG／WebP の入力をタイル画像経路に接続している。巨大画像の性能と総資源量は未検証。
- CLI と JNI は描画の要求解析・実行を共有し、進捗・警告・ログ・エラーを出力／コールバックで返す。キャンセルレジストリは core にあり、CLI の現行描画・取込みコマンドはシグナルを中止要求に変換する。
- サムネイル専用操作は正立後の元画像寸法とサムネイル寸法を構造化結果で返し、アルファを保持した可逆 WebP を出力する。色空間警告はセルに保持し、セルの警告表示とダイアログに表示する。専用のセル設定ダイアログは未了。
- Rust 内部には中間画素・JPEG 係数の合計 1 TiB と行バッファ 64 MiB の部分上限がある。空き容量、コーデック内部、同時保持分を含む総資源予算を保証するものではない。

### 共通モデルと Desktop

- 共通モデルは表・セル参照・画像のフルパスと寸法、追加・削除後の最小矩形への正規化、画像設定、ファイル名マクロを扱う。表から寸法と描画命令を作るレイアウト、画像別・全体のサイズ制限を試作している。
- Desktop は画像選択、管理コピーとサムネイル、表の永続化、保存先選択、共通レイアウトから単発 CLI への描画を画面へ接続した。進捗・警告・ログの表示、中止と終了時の子プロセス停止を実装。Linux の管理経路は試験済みで、実 UI の操作、Windows 実行、配布用 CLI の同梱や異常終了後の回収は未了。
- 旧常駐 worker と所有台帳の Desktop 試作、旧 renderer の grid・crop 等の試作用 CLI を削除した。

### Android と共通 UI

- 共通 Compose 画面に設定・テーブル・保存の３タブ、表の表示、四辺・空セルへの画像追加、画像削除とファイル名編集を試作した。製品としての設定編集・保存、セル連結操作、処理中の編集禁止などは完成していない。
- Android は Photo Picker の結果をアプリ管理領域へコピーし、サムネイル作成後に画像の絶対パスと正立後寸法を表に保存する。コピー名は日時と連番を使い、サムネイルは隣接する `.thum` に置く。旧保存データの ID を管理領域のパスへ移行する処理もある。
- 表と設定は版付き JSON と `AtomicFile` で保存・復元する試作を持つ。参照されない管理コピーの削除や異常終了後の回収には未接続・未検証の部分がある。Foreground Service による製品ジョブ管理、通知、ログ保持と表示は未完成。

## 検証結果

以下は記録時点の結果であり、今回の文書整理で再実行した結果ではない。特に巨大画像試験は現行の描画 API や製品全体を検証したものではない。

### 現行に近いコードのビルド・自動テスト

- Builder で完了・Linux 検証済みの範囲と、デコーダー接続・LRU・対象 OS での未了を PLAN.md のチェックリストに分けて反映した。文書のみの追記のためテストは再実行していない。

- Builder と PNG の 67×67 画像で部分タイル、境界をまたぐ読出し、使用中の回収抑止と終了時の削除を確認。LRU の再利用・追い出し・読取失敗と 2 GiB を超えるオフセット計算を Linux で確認。さらに 2 GiB 超の疎ファイルへ実際に書き込み、タイル読出しと回収を確認。Rust workspace テストおよび Android arm64／x86_64 のクロスビルドは成功。Windows ビルドは zlib ソースの取得がネットワーク制限でできず、Android Gradle ビルドは既存キャッシュが読取専用で、別キャッシュ・直接起動でもネットワーク／ソケット制限により実行できなかった。実機と巨大画像の実行は未検証。

- タイル読出し LRU の容量を固定８個から、画像の長辺を 64 ピクセルで割り切り上げたタイル数に変更した。タイルは読出し時に確保する。Linux で縦長・横長・端数付き・小画像の容量と、10 タイルの保持・LRU 追い出し・読取失敗を検証。大画像や複数画像を同時に扱う場合の総メモリ・性能は未測定。

- Linux で Rust workspace のテストと CLI の描画・サムネイル検証が成功。小画像の描画順、寸法・画素、進捗、Exif、透明、失敗時の未完成出力の非公開を確認した。既定で実行しない 2 GiB 超のテストがある。
- Linux JVM で共通テスト 20 件、Desktop 単体テスト９件が成功。表の追加・削除・正規化、寸法制限、ファイル名、CLI との小画像の画素、試作セッションの編集禁止・中止などを検証した。
- Android API 34 x86_64 エミュレーターの通常アプリ UID で計測テスト23件が成功。JNI 描画・進捗・中止、サムネイル、画像取込み、表保存・復元、旧データ移行などを含む。JNI コールバックの例外時に出力を公開しない検証も実施した。実際のシステムピッカー操作や製品 Service の検証ではない。
- Linux から Windows の CLI・テストと Android arm64-v8a／x86_64 をクロスビルドした。Android arm64 と Windows 11 の実機実行は未検証。Wine の成功は Windows 実機の代わりにはならない。
- Linux で CLI に SIGINT／SIGTERM を送り、未確定出力が公開されないことを確認した。Windows コンソールイベントの実行と、製品 UI からの協調中止は未検証。

### 旧 API による巨大画像・コーデックの参考測定

旧回転・部分領域 API や削除済みの専用試験 APK で実施したものであり、現行 CLI／JNI・Service の受入結果ではない。生成・検査器の条件も含めて再現と現行経路での再検証が必要。

| 条件 | 記録された結果と制約 |
|---|---|
| Linux、100,000×100,000 RGB8 PNG、90度回転 | 仮想アドレス空間上限 128 MiB、raw ストア上限 30,000,000,000 バイト。改善後の release CLI は 7分44.72秒、最大 RSS 13,076 KiB。独立 PNG デコード後の全画素照合は成功したが、入力パターンが256画素周期のため同周期の位置ずれを検出できない。 |
| Linux、1,000,000×10,000 RGB8 PNG、90度回転 | 同じ仮想アドレス空間・raw ストア上限で完了し、独立デコード後に全画素照合。改善前の release CLI は 5分9.52秒、最大 RSS 18,396 KiB。座標色に衝突の可能性がある。 |
| Linux、32,768×32,784 Progressive グレースケール JPEG | 係数 2,148,532,224 バイトと raw RGB 3,222,798,336 バイトを使用。回転・全画素照合は 27.68秒、最大 RSS 11,676 KiB。両者の合計ちょうどの予算で部分出力に成功し、１バイト不足で拒否した。周期的なパターンであり、生成側は製品の係数退避実装を再利用した。 |
| Android API 34 x86_64 エミュレーター、8192×8192 Progressive グレースケール JPEG | 旧 JNI による部分出力で画素一致。シェル UID の測定は 17.59秒、最大 RSS 112,348 KiB（ART 等を含む）。別の旧試験 APK でも確認したが、製品 Service、arm64、2 GiB 超係数の検証ではない。 |
| Windows クロスビルドを Wine で実行 | 小画像の PNG・JPEG、透明、文字を含むパス等を確認。2 GiB 超の係数を必要とする上記 JPEG の部分出力も確認した。Windows 11 実機の動作・資源測定ではない。 |

Linux の旧試作では 4096×4096 画像２枚の縦・横配置も独立デコード後に全画素比較した。37 GiB 相当の出力、Android／Windows 実機、現行描画経路全体の資源予算を満たすことは確認していない。I/O 測定値にはページキャッシュ等の影響があり、物理ディスク転送量と同一視しない。

## 文書の整備

- `image::Rect` を `left`・`top`・`right`・`bottom` の半開区間に変更し、幅・高さをメソッドから求めるよう読込み・回転・リサイズ・描画・テストを更新。逆転・空範囲を拒否し、端と最大値を検証した。作業途中の `Size` 移動も接続し、既存の `orientation::Size` 参照を維持。Linux の Rust workspace テスト、Windows クロスビルド、Android 両 ABI のデバッグ APK ビルドが成功。端末での実行は未実施。

- Rust の `ExifOrientation` 型を `Orientation` に改名し、画像読込み・座標変換とテストの参照を更新した。列挙値と外部データ表現は変更していない。Linux の Rust workspace テスト・rustdoc、Windows クロスビルド、Android 両 ABI のデバッグ APK ビルドが成功。端末での実行は未実施。

- `loaded_image.rs` を `image/` から `codecs/` へ移し、既存の `image::LoadedImage` と `image::load_any_image` を再公開して参照を接続した。Linux の Rust workspace テストが成功。端末での実行は未実施。

- 画像読込みの `load_jpeg.rs`・`load_png.rs`・`load_webp.rs` を `codecs/` に移し、画像ストア・EXIF ビューと接続し直した。既存の `image::load_*` 公開 API は再公開して維持。Linux の Rust workspace テスト・非公開項目を含む rustdoc、Windows クロスビルド、Android 両 ABI のデバッグ APK ビルドが成功。端末での実行は未実施。

- `codecs::ImageEncoder` を追加し、共通の RGBA 行入力から PNG（圧縮レベル）、JPEG（品質・不透明背景）、WebP（品質・可逆）を出力する。JPEG は baseline で透明を背景に合成し、WebP 可逆は透明画素の RGB も保持。CLI・JNI 共通要求と KMP の出力形式・品質を接続した。Linux の Rust workspace・CLI 画素試験、KMP Desktop・JVM テスト、Windows クロスビルドと Android 両 ABI のリンク、API 34 x86_64 エミュレーターの JNI ８試験が成功。WebP エンコードの大画像ピークメモリ、Windows・Android arm64 実機、保存 UI からの出力接続は未検証または未実装。

- `codecs/` の利用箇所を調査。`png_rotate.c` は現在の画像ビューには不要だが、旧 CLI の rotate・crop・grid・stack と worker の一部から参照されている。`jpeg_to_rgba` と `normalized_png_to_rgba_cancelable` の Rust 公開関数は呼出しが見つからない。PNG 行デコード・エンコード、JPEG／WebP 行デコード、一時ファイル・原子的公開は現行経路で使用中。旧 CLI 契約と関連テストの整理が次の作業であり、調査ではコードを削除していない。

- `codecs` をデコード・PNG・出力確定に分割し、旧 PNG 回転、不要な JPEG／PNG 中間変換、SHA-256 照合と旧 worker・grid・stack・crop CLI および専用試験を削除。PNG 行入出力、一時ファイルと既存出力の非上書き確定は保持。現行出力も回収可能な staging を使用し、活動中・異常終了後の一時出力の回収を単体試験した。Linux の Rust workspace テスト・サムネイル CLI 試験、Windows クロスビルド、Android 両 ABI を含むデバッグ APK ビルド、API 34 エミュレーターの androidTest 23 件が成功。最終修正後に JNI の７試験も再実行し成功。Windows 実機・Android arm64 実機、および回収 API をアプリのライフサイクルから呼ぶ接続は未了。

- `CachedTile::pixels` のコメントに、端タイルを含む行ストライド、パディング、有効範囲とオフセットの計算方法を明記した。動作変更はない。
- `CachedTile::pixels` の全アクセスとタイルファイルへの書込み位置を確認し、実幅を使う行ストライドと有効範囲に一致することを確認。67×67 の全画素・ファイル配置、部分タイルをまたぐ読出し、バッチ境界、LRU 再利用の Linux テストが成功。コード変更はない。

- タイル配置を端も含めて 64×64 RGBA の固定長に変更し、ディスクとキャッシュの行ストライドを 256 バイトに統一。中間画像サイズはパディング込みで計算し、複数画像の合計と JPEG 係数用の予算にも反映。固定配置の全画素・パディング、予算境界、既存の画像・描画テストを Linux で確認。巨大画像・対象端末の性能は未測定。

- `renderer/core/src/image/` の各モジュールと画像契約・デコーダー・タイルストア・回転・リサイズにドキュメントを追加し、所有権、領域・画素形式、予算、エラー・中止と WebP のメモリ制約を明記。非公開項目を含む rustdoc 生成、リンク検査、フォーマット検査と doc test が成功（doc test の実行例は 0 件）。

- `renderer/core/src/image/` の移動・分割に合わせ、モジュール宣言、公開する型・読込関数、画像ストアとタイル実装の参照を接続した。Linux の Rust workspace テストとフォーマット検査、Windows クロスビルド、Android 両 ABI を含むデバッグ APK ビルドが成功。端末での実行は未検証。

- `tile_image/view.rs` を `rotate.rs` に改名し、モジュール参照を更新。公開 API と回転処理の動作は変更しない。

- README に Linux・Windows クロスビルド・Android の事前準備と対象別ライブラリの指定方法を記載した。`xtask` による外部依存の取得・展開・ビルドを削除し、必要なファイルがなければエラーを表示するようにした。Linux と、事前準備したライブラリを使う Windows／Android 両 ABI のクロスビルドが成功。依存未設定・ファイル不足での停止テストも成功。Android Gradle 実行と実機は未検証。

## ビルド環境の前提条件の確認

- Linux の `xtask build linux` は環境変数の追加なしで成功。Windows は `PICTSUMU_WINDOWS_PREFIX` が未設定で停止したが、既存の `/tmp/pictsumu-win-script/prefix` を指定するとクロスビルドが成功した。`/tmp` の成果物は恒久的な依存配置ではない。
- Android の直接ビルドは `ANDROID_NDK_HOME` 未設定で停止した。既存の NDK 29 と ABI ごとの `renderer/target/android-native-*/prefix` を指定すると arm64・x86_64 の両方が成功した。
- `./gradlew :appAndroid:assembleDebug --offline` は Android arm64 prefix 未設定で停止。２ prefix 指定での再試行は Gradle Wrapper のロックファイルが読取専用となり、APK の成否は確認できなかった。実機・エミュレーターでの実行は未検証。

- README の Windows 向け手順に `PICTSUMU_WINDOWS_PREFIX` の意味と必要なディレクトリ構成を追記。クリーン環境でのライブラリ準備手順は未整備であることと、検証に使った `/tmp` が一時領域であることを明記した。文書のみの変更のためテストは再実行していない。

- README に vcpkg の `x64-mingw-static` を使う Windows 向け依存の準備例と prefix の指定・確認方法を追記。vcpkg の取得からリンクまでの実行は未検証で、リビジョンは未固定。

- WebP を後回しにしていた問題を受け、libwebp を Linux・Android・Windows のネイティブ依存とし、必要なヘッダー・ライブラリの検査とビルド設定に追加。Linux では encoder／decoder のリンクと Rust workspace テストが成功。WebP サムネイル出力は未実装。

- ユーザーが準備した `vcpkg/installed/x64-mingw-static` の libpng・libjpeg・libwebp を使用。WebP の静的リンクで追加の `libsharpyuv.a` が必要と分かり、依存検査・リンク設定を修正した。Windows CLI と WebP の encoder／decoder を参照するテストバイナリのクロスビルド、Linux の Rust workspace テストが成功。Windows 実行と Android 向け libwebp／libsharpyuv は未検証。

- `load_any_image` から libwebp 増分デコーダーを呼び、行単位でタイルストアへ渡し、Exif ビューを適用する。WebP の画像全体相当の一時メモリを許容し、プロセス内 mutex でデコードを直列化、待機中の中止にも対応。圧縮入力は 1 GiB 以下に制限するが、出力・内部バッファ等を含む総メモリが 1 GiB 以下という保証ではない。Linux で小画像の可逆・非可逆・透明・Exif・異常入力・待機中の中止・後始末と Rust workspace テストが成功。Windows クロスビルド成功、Windows 実行・Android と大画像のピークメモリは未検証。Android 両 ABI のビルドは vcpkg の対象 prefix に png.h がなく開始できなかった。描画・サムネイルへの接続と色空間の警告は次の作業。

- WebP の既存 EXIF 読取りと座標変換について、非正方形画像の Orientation 全８方向、TIFF 両バイト順、`Exif` 接頭辞の有無を Linux で全画素照合し、不正な Orientation の拒否も確認。方向 6 はサムネイル生成と位置指定描画の出力寸法・画素も確認した。Android・Windows 実行、残りの方向の出力経路は未検証。

- Android の前提ファイルを追加調査。vcpkg の既定 prefix には `png.h` がない一方、`renderer/target/android-native-arm64-v8a/prefix` と `renderer/target/android-native-x86_64/prefix` には `png.h` と libpng・libjpeg が存在する。両 prefix を明示して再試行すると、どちらも `include/webp/decode.h` 不足で停止し、`libwebp.a` と `libsharpyuv.a` も見つからなかった。前回は既存 prefix を探さず既定 prefix の失敗だけを報告した。

- README の vcpkg Android 準備例を Linux・NDK 29.0.14206865 で実行し、既存のソースキャッシュから両 ABI の libpng・libjpeg-turbo・libwebp をインストールした。`xtask` が既定の vcpkg prefix を検出し、両 ABI の Rust クロスビルドが成功。`./gradlew :appAndroid:assembleDebug --offline` は Gradle 選択の NDK 28.2.13676358 で JNI の CMake リンクを含めて成功。API 26 での実行は未検証。vcpkg の外部バイナリキャッシュ保存には失敗の警告が出た。

- README に Android ABI ごとの prefix の意味・ファイル構成と、vcpkg の API 26 overlay triplet を使う準備例を追記。既定 triplet は API 28 のためそのまま使用しない。準備例のビルド・リンク・API 26 実行は未検証。

- `xtask` はプロジェクト内 `vcpkg/installed/` の対象別ライブラリと SDK 設定内の NDK を自動検出し、指定された環境変数を優先する。Windows は環境変数なしでクロスビルド成功。Android は NDK を検出後、未準備の Android 向け vcpkg ライブラリを理由に停止。Rust workspace と NDK 検出テストは成功。Gradle の設定確認は Wrapper ロックが読取専用のため未実施。

- README の旧画像回転・常駐 worker 等の試作説明と古いモジュール名・検証コマンドを整理し、現行の準備手順・ビルド／テスト・未完成の機能へ集約した。文書のみの変更のためテストは再実行していない。

- README の状態説明を冒頭の「開発の早期段階」にまとめ、詳細な進捗は PLAN.md と HISTORY.md の参照に整理した。文書のみの変更のためテストは実行していない。

- TileCachedImage の Builder に最大 4 MiB の行バッファを設け、タイルごとに書込みをまとめた。4096×64 の Linux 試験で書込みシステムコールは70回以下、部分タイル・バンド境界・失敗時の回収を確認。テスト専用の矩形・三角形・四角形を描く `mock_image` も追加し、入力順の画素を検証した。
- Linux ext4 の `/tmp` で 100,000×10,000 RGBA（中間画素 4,000,000,000 バイト）を行生成して書き込み、５地点の画素と終了時の削除を確認。デバッグ試験バイナリ単体の `/usr/bin/time -v` は 28.98 秒、最大 RSS 6,600 KiB。全画素比較・コーデック・総資源量・RAM 超・他 OS の受入検証ではない。Rust workspace テストと Windows 向けテストバイナリのクロスビルドは成功。Android は vcpkg の対象 ABI 向けライブラリが未準備で実行できなかった。

- 非インターレース PNG の行デコードを拡張し、低ビット深度グレースケール・パレット透過・グレースケールアルファ・16 bit RGB／RGBA とグレースケールを RGBA8 タイルへ変換する。小画像の期待画素を Linux で検証。Adam7、色空間警告、巨大画像・他 OS は未検証または未対応。

- `ImageLike` に画像寸法・RGBA 領域読出しをまとめ、タイル画像と Exif／回転ビューに実装。回転は参照元の座標変換として遅延評価し、回転画像の追加ファイルは作らない。Linux で３方向・Exif ８方向・任意実装に対するビューの合成・ファイル非作成と Rust workspace テストが成功。Windows 向けクロスビルドは成功し、Android は対象 ABI の vcpkg ライブラリ不足で未ビルド。ビューの巨大画像性能と実機は未検証。

- `resized` に Lanczos 3 を導入し、縮小時の支持幅拡大とアルファ乗算による補間、等倍画素の保持を実装。Linux で Pillow 10.2.0 の独立参照との比較、透明色のにじみ・タイル境界・中止を検証。Rust workspace テストと Windows クロスビルドは成功。Android は ABI 向けライブラリ不足、Windows 実行・巨大画像性能・現行描画／サムネイルへの接続は未検証または未実装。

- `tile_image.rs` を `tile_image/` の画像契約・タイル保存・座標変換ビュー・入力デコード・Lanczos リサイズへ分割し、外部に公開する名前を維持した。Linux の Rust workspace テストと Windows 向けクロスビルドが成功。Android は対象 ABI 向けの vcpkg ライブラリ不足で未ビルド。

- タイル画像の Builder と読出し側の ImageStore を別ファイルに分割し、タイルのオフセット計算を共有モジュールに移した。Linux の Rust workspace テストと Windows 向けクロスビルドは成功。Android 実行は未検証。

- PNG／JPEG の正立済み画像は `LoadedImage::Original` から元のタイル画像へ直接領域読出しし、それ以外の Exif 方向だけ座標変換ビューを使用する。８方向の選択と画素・回収、PNG／JPEG の入口を Linux で確認し、Rust workspace テストと Windows クロスビルドは成功。Android は ABI 向け vcpkg ライブラリ不足で未検証。

- 画像領域と向き変換で重複していた `Rect` を `image::Rect` に統合し、半開区間の端と不正な矩形の検査を共有した。Linux の Rust workspace テストが成功（巨大ファイルを必要とする２件は除外）。

- `Rect` の座標を符号付き 64 bit に変更し、符号なし座標からの変換時に範囲を検査する。画像内読出しでは負座標を拒否し、Linux の Rust workspace テストで上限・負座標・回転を確認した（大容量ファイル試験２件は除外）。Windows・Android 実行は未検証。

- 描画コマンドの範囲を `left`・`top`・`right`・`bottom`（右・下は含まない）に統一。KMP のレイアウト・JSON、Rust の解析・クリッピング・画像描画、CLI／Android の試験要求を更新した。Linux の Rust workspace テストと KMP／Desktop テスト、Android の両 ABI を含む試験 APK ビルド、および Android 14 エミュレーターでの androidTest 24 件が成功。

- 描画要求の入力検証に項目別エラーを追加し、出力サイズは生成時に検証して必要時に再計算する。WebP は品質 100 を可逆、100 未満を非可逆ととした。Linux の Rust workspace・KMP／Desktop テストと Android 14 エミュレーターの関連 androidTest 12 件が成功。

- 旧 WebP 可逆フラグの移行処理を削除し、Android の保存 JSON は未知フィールドを無視する設定に変更。既知項目の不正値と文書バージョンの検証は維持する。Android 14 エミュレーターの保存データ試験４件が成功。

- OutputName のマクロ展開を正規表現置換に戻し、連番の衝突処理を検証した。共通 Desktop テストと Android 14 エミュレーターでの画像取込みテスト４件が成功。

- OutputName は空でない `${name}` だけをマクロ展開し、単独の `$` や空の `${}` は展開せず、残る波括弧をサニタイズする。`$$` の特別扱いを廃止し、共通 Desktop テストで確認した。

- 未知のファイル名マクロのエラーメッセージにマクロ名を含め、共通 Desktop テストで確認した。

- OutputName の日時を kotlinx-datetime の LocalDateTime に移行し、Windows 禁止文字・波括弧を `-` に置換して連続ハイフンをまとめる。ファイル名検証エラーには対象名を含め、共通・Desktop テストと Android 14 エミュレーターでの画像取込みテスト４件が成功。

- FreeType の存在検査・リンクと各対象の準備手順を追加した。text は Box と行ごとの start／center／end 揃えを指定し、Rust が文字範囲を計測して出力寸法を決める。KMP の outputSize は text を含む場合は未確定。Linux の Rust workspace・KMP／CLI 結合試験、Windows 向けクロスビルド、Android 14 x86_64 エミュレーターで JNI テスト９件を確認。複雑な文字組版、RTL、フォント選択 UI は未対応、Windows と Android arm64 の実機実行は未検証。

- README の FreeType 前提条件を整理し、Linux の pkg-config、Windows・Android 向け vcpkg の準備と確認方法を記載した。この環境で Linux の検出と３対象のヘッダー・ライブラリの存在を確認した。

- image 配下へ移動した Orientation・Affine・Transform・GeometryError の参照を接続し、ユーザー指定の回転・反転を Transform から除去した。EXIF ８方向の座標・画素テストと実際に EXIF を付けた PNG の描画テスト、Rust workspace と KMP／Desktop 単体テスト、Windows クロスビルド、Android 両 ABI を含む APK ビルドが成功。Windows・Android 実機での実行は未検証。

- render・thumbnail の要求実行、文字描画、画像検査、中止、資源制限、作業領域と関連描画コードを core の `render/` に移動し、CLI・JNI とテストの参照を更新した。Rust workspace・KMP／Desktop テスト、Windows クロスビルド、Android 両 ABI を含む APK ビルド、Android 14 x86_64 エミュレーターの JNI テスト９件が成功。

- Argb 型を scene から image/argb.rs に移し、描画・旧シーンとテストの参照を更新した。Linux の Rust workspace テストが成功（大容量ファイル試験２件は除外）。

- 現行コマンドが使わない Rust の旧テーブル、レイアウト、サイズ制限、シーン、コンポジターと専用テストを削除した。現行描画の色合成、一時領域回収の上限、PNG の透過・色メタデータ検査は残した。Linux の Rust workspace・KMP／Desktop テスト、Windows クロスビルド、Android 両 ABI の APK ビルドが成功。実機実行は未検証。

- Rust workspace のフォルダ・ファイル配置をレビューし、画像メタデータ検査と一時領域管理の依存方向、Builder の分離、文字描画とネイティブ境界、リサイズ処理の重複を整理した。レビューのみでコード変更・ビルドは行っていない。

- 上記レビューを PLAN に反映し、画像情報検査を codecs、作業領域・中止・出力確定を work、FreeType の境界を font に整理した。タイル画像の書込み・読出し・配置計算、サムネイルの要求処理、形式別 FFI を分離した。描画とサムネイルの縮小を共通の Lanczos 3 に変更し、独立参照画素、透明境界と中止を検証した。Linux の Rust workspace・KMP／Desktop テストと Windows クロスビルド、Android 両 ABI のビルド、Android 14 x86_64 エミュレーターの JNI テスト９件が成功。大容量ストレス試験２件、巨大画像の性能・総資源量、Windows と Android arm64 の実機実行は未検証。

- Rust workspace に Clippy を適用し、画素処理・テストの指摘と Android ABI の安全性ドキュメントを修正した。引数が多い２関数は用途をコメントして個別に lint を抑制した。Linux ホストで全 Cargo ターゲット・全 feature の Clippy（警告をエラー化）、rustfmt 検査、workspace テストが成功。大容量ストレス試験２件は除外され、Windows／Android 向け Clippy は実行していない。検査コマンドを README に追記した。

- サムネイルを PNG からアルファを保持する可逆 WebP に変更し、共通エンコーダーを使用する。Linux の Rust workspace テストで WebP の署名、Exif、Lanczos 画素、透明と CLI の結果寸法を確認。Windows クロスビルド、Android 両 ABI のビルド、Android 14 x86_64 エミュレーターの JNI テスト９件が成功。Clippy も成功。Windows・Android arm64 実機と大画像の資源量は未検証。既存のタイル・リサイズ実装と自動テストを照合し、確認済みの PLAN チェック項目を更新した。

- P0 のチェックリストを整理し、実製品で使わない JNI 試験条件と巨大画像試験の重複を除いた。エンコーダーとキャンセルの書きかけを具体的な検証・調査項目に置き換え、WebP の全画像相当メモリ使用を巨大画像の条件に明記した。文書のみの変更で、新たな実行試験は行っていない。次は未完了の検証と実装を進める。

- `json5` を追加し、render／thumbnail の共通要求読込みを JSON5 対応にした。通常の JSON との互換性、コメント・末尾カンマ・単一引用符・16 進数、不正構文・非有限値・サイズ上限・入れ子上限を検証した。Linux の Rust workspace テスト・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI テスト10件が成功。大容量ストレス試験２件と Windows・Android arm64 実機は未検証。次は残る P0 の画像形式・資源量・各対象の検証を進める。

- PLAN の試験・検証項目を [自動試験計画](docs/自動試験計画.md) に移し、Linux・Windows・Android の実行環境、各層の試験、巨大画像の資源計測とリリース前の再実行を整理した。実装チェックと受入完了を区別し、実機・手動試験や未作成の自動試験も明記した。文書変更のみで実行試験はしていない。次は計画に沿って未実装の機能と試験を整備する。

- PLAN の render 項目を Rust core の共通処理と CLI 接続に分け、KMP の形式・品質、保存 UI・フォント指定 UX、総資源予算をそれぞれの責務に移した。サムネイルも共通処理と CLI 接続を区別した。文書変更のみで実行試験はしていない。次は各責務の未完了項目を進める。

- Adam7 PNG を行単位でデコードし、パス間は作業ディレクトリ上の一時ファイルに退避、最後のパスをタイル Builder に渡す。パディング済みタイルと退避画素の合計をディスクの部分上限に含め、中止・失敗時に一時ファイルを解放する。Linux で独立生成の RGB・RGBA・4 bit パレット透過・1 bit グレースケール・16 bit RGBA の全画素、上限の境界とパス途中の中止を確認し、Rust workspace テスト・Clippy・rustfmt が成功。Windows クロスビルド、Android 両 ABI のビルドと Android 14 x86_64 エミュレーターの JNI 11件も成功。巨大 Adam7 の資源量・性能と Windows／Android arm64 実機は未検証。共通 render とキャンセルの実装済み項目を照合して PLAN を更新し、親項目は受入試験まで未完了とした。

- PLAN の appDesktop／appAndroid の進捗表示と協調中止のチェック項目を P2 に移した。Windows CLI のイベント受信と Rust 側のキャンセル対応は P0 に残し、呼出し側と処理側の責務を分けた。文書のみの変更で実行試験は行っていない。次は各チェック項目を実装し、自動試験計画に従って確認する。

- PNG の未対応色指定を拒否せず、RGB 値を変換せずに処理して render／thumbnail の CLI・JNI へ警告を返すようにした。サムネイルのイベント API を一本化し、警告を無視する旧インタフェースを削除した。Linux で gAMA 指定画像の画素と両 CLI コマンドの警告、Rust workspace・Clippy・rustfmt を確認し、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI テスト12件が成功。その後の JPEG／WebP 対応と残課題は次項に記録する。

- JPEG の最初のスキャン前の APP2 と WebP の ICCP の埋込み ICC プロファイルを検出し、内容は展開・判定せずに警告するようにした。sRGB ICC も判定不能として警告する。Linux の CLI 描画・サムネイルで両形式の警告と画素の維持、Rust workspace・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI テスト13件が成功。Android は試験素材を重複配置した初回ビルドが失敗したため重複を削除し、再試験した。その後の EXIF 色空間対応と残課題は次項に記録する。

- PNG／JPEG／WebP の EXIF ColorSpace を ExifIFD から読み、sRGB 以外と解析不能な指定を警告する。参照先の範囲・型・重複を検査し、ICC と EXIF が共存する場合も両方の警告を返す。Linux で両エンディアン、sRGB、非 sRGB、不正ポインタ・型・重複、ICC との同時警告を確認した。PNG の cICP の PQ／HLG、および mDCV／cLLI を HDR 関連メタデータとして警告し、Linux で警告、CRC エラーと RGB 値を確認した。JPEG の最初のスキャン前の標準 XMP または ISO 21496-1 APP2 識別子を検出した場合、gain map がある可能性と HDR を再現できないことを警告する。合成メタデータで ICC・EXIF 警告と同時に通知されることを Linux で確認した。Rust workspace・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI テスト16件が成功。実 gain map データの検証や再現は行っていない。拡張 XMP やスキャン後のメタデータ、表・UI への警告保持、Windows と Android arm64 実機は未完了または未検証。

- 描画の矩形塗り・枠の画素ループと多数の命令の走査中に定期的なキャンセル確認を追加した。Linux の `thumbnail` CLI に SIGINT／SIGTERM を送る試験を追加し、未完了出力を公開せず一時領域が回収されることを確認した。Windows のコンソールイベントと各コーデック内部の中止対応の調査は引き続き未完了。

- 厳密な総メモリ・ディスク・I/O 予算の実装項目を PLAN から外し、[自動試験計画](docs/自動試験計画.md) に対象ごとのプロファイリング条件、指標、入力・同時保持の比較、失敗時の確認と判定方法を記載した。IDEA と AGENTS も、部分的な上限・失敗処理を残しつつ、全アロケーションの統合管理を必須としない方針へ整理した。文書変更のみで新たな実行試験は行っていない。次は試験計画に従って各対象で測定する。


- PNG・JPEG・WebP のメタデータ走査と色警告の検出にキャンセル確認を追加し、中断を不正画像エラーに変換せず CLI／JNI 共通処理へ返すようにした。Linux の Rust workspace テスト、走査途中の中断テスト、Clippy が成功（大容量試験２件は除外）。OS の I/O やコーデック内部の単一呼出しを即時中断できる保証はなく、残りの中止経路と Windows・Android での実行は引き続き確認が必要。

- 描画・サムネイル要求の読込みと JSON5 の深さ走査、タイル画像のバッチ書込み・最終確定で中止を確認し、出力確定前の同期に入る際も中止を確認する。中止済み要求と未完成タイルの回収を Linux で確認し、Rust workspace テスト・Clippy が成功（大容量試験２件は除外）。Windows と Android 両 ABI のクロスビルドが成功。JSON5 パーサーやコーデック内部、OS の各単一呼出しは協調的に中断できない区間が残る。Android 14 x86_64 エミュレーターでは、進捗コールバックから render／thumbnail を中止して出力を公開しない試験を含む全34件が成功した。試験開始後に加えた変更を含めた JNI 試験17件も再実行して成功。

- JPEG 色警告の検査を後続スキャン・EOI まで拡張し、標準 XMP、ICC、ISO 21496-1 識別子を検出する。圧縮データを展開せず追加で逐次走査し、FF00・再開マーカーとバッファ境界を扱う。拡張 XMP は GUID ごとに最大合計 4 MiB・1024 断片をオフセット順に走査し、gain map 名前空間を検出する。欠落・不正・上限超過は判定不能と警告し、未参照 GUID も保守的に走査する。Linux の CLI・Rust workspace・Clippy と Windows クロスビルドが成功（大容量試験２件は除外）。Android 両 ABI ビルドと Android 14 x86_64 エミュレーターの JNI 試験18件も成功した。実 gain map 画像、その他の HDR 拡張、巨大 JPEG の追加 I/O・性能、Windows／Android arm64 実機は未検証。

- KMP の保存画像全体のサイズ制限を修正し、極端に細長い画像でも短辺を最低 1 px とする。長辺・短辺の固定／以内と面積以内を丸め後に検査し、Float 座標への変換によって意図した出力寸法を保てない場合はエラーにする。Linux の共通・Desktop 試験と、10,000×1 の PNG を KMP レイアウトから CLI で 10×1 に描画する統合試験が成功。appJvm に Kotest の試験依存を追加した。空表では 1×1 の画像を出力せず、描画要求の作成を拒否する。JPEG／WebP の形式別寸法上限も KMP 側で検査する。空表・細長い画像・WebP 上限の Android 14 x86_64 エミュレーター試験３件が成功。Windows と Android arm64 実機、全境界の網羅は未検証。

- Linux の DesktopRender の中止を SIGTERM による協調中止へ変更し、２秒以内に応答しない子プロセスだけを強制終了する。実 CLI の描画中に中止し、キャンセルログ・未公開の出力・一時領域の回収を確認した。SIGTERM を無視する子の時間切れ停止を含む Desktop テストが成功。Windows のコンソールイベントと製品 UI への接続は未了。JPEG 色警告の説明を実装に合わせた。

- Desktop の画像ピッカー、アプリ管理領域へのコピー、CLI のサムネイルと元寸法、表の原子的な永続化・復元、画像削除を接続した。保存先フォルダを選び、名前マクロと共通レイアウトから CLI の描画要求を作成する。処理中の編集禁止・行進捗・ログ・中止、ウィンドウ終了時のプロセス停止も接続した。Linux の Desktop 単体・実 CLI 統合試験で取込み・復元・保存画素・削除失敗・破損プロジェクトの保護・処理中終了と回収が成功し、Android debug APK のビルドも成功。Xvfb でアプリの起動を試したが GL フォールバック警告があり、画面操作は確認していない。Windows 実行、CLI の同梱、色警告のセル保持、異常終了後のコピー回収は未了。

- Android の JNI と Desktop の CLI がサムネイル生成時に返す警告を画像セルへ保存し、再起動後も復元する。共通 UI に警告表示とセルダイアログの説明を追加し、件数と長さを制限する。Linux の共通・Desktop テストで PNG の色警告の保存・復元とデータ分離を確認。Android では JNI の警告保存・復元を確認した。実画面試験は Pixel Launcher・Process system・System UI の応答停止ダイアログが最前面を覆い失敗した。画面検査サービス停止後も再発したため、警告表示の操作は未確認。専用のセル設定ダイアログ、Desktop 実 UI と Windows・Android arm64 実機は未検証。

- CLI の手動引数解析を clap derive に変更し、`render`・`thumbnail`・`inspect` の既存位置引数、処理結果とシグナル中止を維持した。`--help`・`--version`、引数の不足・過剰・不正、Unix の非 Unicode パスを確認。Linux の Rust workspace テスト、Clippy、rustfmt、Desktop テストと Windows クロスビルドが成功。大容量試験２件と Windows 実行は未検証。

- CLI の `inspect` を削除し、既存の `thumbnail` で EXIF 正立後の元画像寸法を取得する形に Windows 用試験を更新した。Rust 内部のヘッダー・EXIF 検査はデコード用に維持。Linux の Rust workspace・Clippy・Desktop テストと Windows クロスビルド、Windows 用試験の Python 構文検査が成功。大容量試験２件は除外し、Wine と Windows 実機での実行は未検証。

- `textBounds` を追加し、フォント・ピクセル単位のサイズ・文字列から描画と同じグリフ矩形を CLI と Android JNI で返す。結果は start 揃え基準・ベースライン原点の半開矩形で、描画画素がなければ空矩形。Linux の CLI で描画画素との対応・空白・不正値を確認し、Rust workspace テストと Clippy が成功。Windows クロスビルドと Android 両 ABI のビルドが成功。Android 14 x86_64 エミュレーターでは CLI と同じ境界値と中止を含む JNI 試験19件が成功。Windows・Android arm64 実機での実行は未検証。

- `textBounds` に任意の最大幅、Unicode 拡張書記素クラスタ単位の折返し、行高・最終ベースライン・行別 X 座標を追加し、CLI と JNI で共通の結果を返す。Linux の Rust workspace テスト（大容量試験は除外）、結合文字を含む CLI 試験、Clippy、rustfmt と Android 両 ABI の試験 APK ビルドが成功。改行を含む入力や複雑な組版は未対応。Android 14 x86_64 エミュレーターの JNI 試験19件も成功。Windows と Android arm64 実機での実行は未検証。

- `render` の text に描画 Box を追加し、`textBounds` と共通の拡張書記素クラスタ境界で折り返す。行ごとの start／center／end 揃えと Box 外のクリップを実装した。Linux の CLI 画像試験で折返し・各揃え・小さい Box のクリップ・不正な指定を確認し、Rust workspace テスト、Clippy、rustfmt が成功（大容量試験は除外）。Android 両 ABI の試験 APK はビルド成功。Windows 実行は未検証。

- `text` の要求を Box 指定に統一し、旧 x・y パラメータを Rust と KMP から削除した。KMP の JSON 生成、Desktop・CLI・Android の試験と仕様書を更新。Linux の Rust workspace・KMP／Desktop 試験、Clippy、rustfmt と Android 両 ABI のビルドが成功。旧形式を拒否することを CLI で確認。Android 14 x86_64 エミュレーターでは Box 指定の文字描画を含む JNI 試験19件が成功。Windows と Android arm64 実機は未検証。

- P0 の現行設計を [Rust レンダラー](docs/renderer.md)、呼出し・イベント・中止を [CLI／JNI](docs/protocol/cli-jni.md) に整理し、描画要求とサムネイルの仕様を補った。削除済みのクロップ・FD 取込み API の説明を現行の Android 契約へ更新。PLAN は完了済みの実装詳細を除き、未完了の実装・受入を残した。Markdown の相対ファイルリンクと、Linux CLI の render／thumbnail／textBounds の要求例を確認した。文書整理のため各対象の受入試験は新たに実施していない。

- [Rust レンダラー仕様](docs/renderer.md) を P0 の項目と現行コードに照らして章分けし、入力条件・期待動作・失敗時の扱い・未検証項目を参照 ID 付きで記載した。タイル、各コーデック、色警告、描画・文字、サムネイル、エンコード、中止と資源を分離し、[自動試験計画](docs/自動試験計画.md) に ID 対応と文字の試験観点を追加した。文書整理であり、新たな製品機能の受入完了は意味しない。

- Windows の `ctrlc` 実装が `CTRL_C_EVENT`／`CTRL_BREAK_EVENT` のハンドラーを登録することを確認し、描画・サムネイルの実行中に CTRL_BREAK を送って一時ファイルと未公開出力を確認する Windows 専用試験を追加した。Linux から Windows CLI と試験のクロスビルド、Windows ターゲットの Clippy が成功。Windows 実機と Wine は利用できず試験の実行は未検証。Unix 専用の可変束縛を分け、Windows のビルド警告を解消した。
- Android の Ultra HDR 仕様と Apple の HDR gain map 説明、および現行の JPEG／WebP 走査を比較し、一次 JPEG の EOI 後・Apple の補助画像や MakerNote・WebP XMP の HDR 検出を保証できないことを仕様に明記した。実画像による確認と HDR 拡張の網羅は未了。

- Linux x86_64（kernel 7.0.0-42、HEAD `0d48c51` と未コミット変更）で、通常は除外される 100,000×10,000 のタイル書込み・ランダム読取りと 2 GiB 超の疎ファイルオフセット試験が成功。タイル試験バイナリ単独の `/usr/bin/time -v` は 10.61 秒、最大 RSS 6,600 KiB、ファイル出力 7,815,024 ブロック（OS 報告）だった。全画素照合ではなく５地点の検査。
- 同じ Linux で 8,192×12,288 の座標パターン PNG に Exif Orientation 6 を付け、仮想メモリ上限 128 MiB で release CLI の等倍描画を実行。12,288×8,192 PNG を生成し、独立した `pngtopnm` と C 検査器で全画素の90度回転を照合して成功。CLI 単独の経過 7.27 秒、最大 RSS 7,900 KiB。約 384 MiB の RGBA 画素量はプロセスの上限より大きいが、搭載 RAM より大きい画像の受入ではなく、ピーク一時ディスク・総 I/O の時系列は未測定。Windows／Android 実行も未検証。

- `PLAN.md` の対象環境での受入確認・UI 操作検証を [自動試験計画](docs/自動試験計画.md) に整理し、P0 の実装・調査として残る HDR 拡張と中止処理は計画に残した。各対象の未実施・未検証は合格扱いにしない。文書の整理であり、新たな受入試験は行っていない。
- 直前に開始した Android 14 x86_64 の JNI 試験は19件成功。130,000×130,000 PNG の生成はゴールの一時停止に伴って中断し、巨大画像の描画・検証は未実施。

- WebP の XMP チャンクを固定長バッファで走査し、Adobe HDR gain map 名前空間があれば ICC と別に警告する。入力の 1 GiB 上限を色検査前にも適用し、読取り境界をまたぐ識別子と走査中の中止を確認した。JPEG の拡張 XMP 再結合にも中止確認を追加。Linux の Rust workspace テストと Clippy・rustfmt、CLI の render／thumbnail で警告と画素一致が成功し、Windows クロスビルドが成功。実 gain map の有無や XML の妥当性は検査せず、Apple 独自形式など他の HDR は未対応。Android 14 x86_64 エミュレーターで WebP の HDR と ICC の警告を含む JNI 試験20件が成功。

- Apple が公開する HDR gain map 補助画像識別子についても、JPEG 一次画像の標準・拡張 XMP および WebP XMP 内で検出すると警告するようにした。分割・走査バッファ境界をまたぐ識別子と、JPEG の ICC・Exif 警告との共存を合成メタデータで確認した。補助画像自体や JPEG 一次画像 EOI 後の解析は行わず、実際の Apple HDR ファイルでの検出は未検証。

- Linux 用の Exif 90 度回転・PNG 全画素照合ツール `tests/stress/rotated_png_render.py` を追加した。行単位の独立生成・検査器を使い、CLI の RSS、作業領域の論理／確保サイズ、I/O を0.5秒間隔で記録する。8,192×12,288、仮想メモリ上限128 MiB の補助試験では全画素一致、標本ピーク RSS 8,302,592 バイト、一時ファイルの確保量 404,357,120 バイト、経過 7.52 秒だった。OS の読取りバイトはページキャッシュのため 0 と観測され、標本間のピークも保証しない。搭載 RAM を超える入力の受入とは区別する。
- Android 14 x86_64 エミュレーターで、Adobe と Apple の合成 XMP 識別子による WebP 警告を含む JNI 試験20件が成功。Apple 実画像・Windows／Android arm64 実機は未検証。

- 色空間情報がない PNG／JPEG／WebP を警告せず sRGB として扱い、ICC の行列とトーンカーブが sRGB に一致する場合は警告を出さない。PNG の iCCP は zlib 展開を 4 MiB に制限し、JPEG の分割 ICC は順序を復元して欠落・重複・上限超過を判定不能とする。WebP の ICCP と PNG の sRGB cICP も判別する。非 sRGB・不正・判定不能な ICC は警告し、色変換は行わない。
- Linux の Rust workspace・Clippy・rustfmt、KMP／Desktop テスト、CLI の各形式の色情報なし／sRGB／非 sRGB の render・thumbnail と画素一致、JPEG 分割 ICC 試験が成功。Windows クロスビルドと Android 両 ABI のビルド、Android 14 x86_64 の JNI 試験21件が成功。LUT 型などは sRGB でも現状判定不能として警告し得るため未完了。Windows と Android arm64 実機は未検証。
- 一時停止後も残っていた巨大 PNG 試験の子レンダラーへ SIGTERM を送り、終了と一時作業領域の回収を確認した。巨大画像の結果は未取得。

- MPF の参照先を解析する案は過剰との判断を反映し、実装対象から外した。参照先解析のコードは追加されていない。JPEG は引き続き一次画像の既存のメタデータ走査範囲で警告する。文書変更のみで新たな実行試験は行っていない。

- ICC が配布する sRGB v4 preference と display-class の LUT 型プロファイルを、プロファイル全体の SHA-256 を既知値と比較して判別する。埋込まれた名前や自己申告の ID だけは信用しない。このダイジェストは既知の色プロファイルの識別専用で、入力画像の所有・ファイル名管理には使わない。ICC 公開の無改変サンプルを試験用に保存し、改ざん時の拒否と PNG／JPEG／WebP の CLI render／thumbnail で警告が出ないことを確認した。任意の LUT 型 sRGB ICC は引き続き未対応。
- この変更を含む Linux の Rust workspace テスト・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI のビルドと Android 14 x86_64 エミュレーターの JNI 試験21件が成功。Windows と Android arm64 実機は未検証。
- ICC 公開の LUT 型 sRGB プロファイルは色変換に関係するタグも照合し、説明文や著作権表示の変更で誤って警告しないようにした。色変換タグや PCS の基準値、説明文の構造が不正な場合は認識しない。Linux の Rust workspace テスト・Clippy・rustfmt は成功。その他の LUT 型の一般的な判定と各対象環境での検証は未完了。
- ICC 検査にも中止を伝播し、WebP のプロファイル読取り、JPEG 断片連結、長いトーンカーブの判定、PNG メタデータの CRC 計算中に確認する。PNG の zlib 展開は最大 4 MiB で、ネイティブ呼出しの前後で確認する。中止済みの場合の伝播を試験し、Linux の Rust workspace テスト・Clippy・rustfmt、Windows と Android 両 ABI のクロスビルド、Android 14 x86_64 エミュレーターの JNI 試験21件が成功。ICC 検査の処理途中の中止と Windows／Android arm64 実機の検証は残る。
- Linux CLI で公開 Ultra HDR JPEG の実画像２点を一時取得して確認した。[libultrahdr の mountains.jpg](https://github.com/imazen/codec-corpus/blob/main/ultrahdr-conformance/valid/jpeg/libultrahdr-benchmark/mountains.jpg) は 4080×3072 から 128×96、[gain map グレーチャート](https://github.com/imazen/codec-corpus/blob/main/ultrahdr-conformance/valid/jpeg/awesome-gain-maps/gain_mapped-test_chart-gray_51.jpg) は 600×600 から 32×32 のサムネイルを生成し、いずれも HDR 警告を返した。後者は等倍 PNG 描画の全画素が Pillow の通常 JPEG デコードと一致した。両ファイルとも Adobe の gain map 名前空間を含み、ISO のみの実画像や Android／Windows での実行は未検証。
- [公開 Apple HDR JPEG サンプル](https://github.com/grapeot/AppleJPEGGainMap/blob/master/HDR.jpg) を Linux CLI で確認した。このサンプルの Apple gain map 識別子は一次 JPEG の EOI より後にあり、現行の走査範囲では HDR 警告は出ず、525×361 から 16×11 のサムネイルを生成した。これは現仕様の検出限界であり、MPF 参照先を解析していない。他の Apple 実画像や Android／Windows の結果は未検証。
- [ICC 4.4 仕様](https://www.color.org/specifications/ICC.1-2022-05.pdf) の `cicp` が HDR を指定できることを確認し、sRGB の行列・トーンカーブと矛盾する PQ／HLG や不正な `cicp` を無視しないようにした。ICC の未対応・判定不能として警告する。合成 ICC の単体試験と、PNG／JPEG／WebP の CLI 描画・サムネイルで PQ 指定の警告と画素維持を確認した。Linux の Rust workspace テスト・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI 試験21件が成功。Windows と Android arm64 の実機は未検証。
- ICC 公開の別の LUT 型 [sRGB v4 Appearance](https://registry.color.org/rgb-registry/srgb_appearance) を判別対象に追加し、PNG／JPEG／WebP の CLI 描画・サムネイルで警告なしと画素維持を確認した。Linux の Rust workspace テスト・Clippy・rustfmt、Windows クロスビルド、Android 両 ABI ビルド、Android 14 x86_64 エミュレーターの JNI 試験21件が成功。一般的な LUT の判定方法も調査したが、moxcms と Pillow／LittleCMS による試行では公式 sRGB v4 preference を sRGB v2 に変換した場合も大きな RGB 差が出た。ICC 自身も [v4 と v2 のレンダリング意図と黒点の差](https://www.color.org/ICC_White_Paper_26_Using_the_V4_sRGB_ICC_profile.pdf)を説明しているため、少数の色を変換して同一と見なす方法は採用していない。一般の LUT 型と Windows／Android arm64 実機での検証は引き続き未完了。
- RGB LUT の判定に `moxcms` を追加し、公式 sRGB v4 の２種と行列型 sRGB を参照して、３つのレンダリング意図における全 8-bit RGB 入力の変換結果を比較する。成分差 2/255 以下を量子化誤差として許容し、D2B の前向き変換や矛盾した CICP は警告する。比較は画素の変換に使わない。LUT の一部を変えた入力で微小差の許容と局所的な大きい差の拒否を Linux の単体試験で、微小差の許容を CLI サムネイルで確認。Linux の Rust workspace・Clippy・rustfmt、Windows クロスビルドと Android 両 ABI のビルドが成功。Linux の該当単体試験は release 0.73 秒、デバッグ版は色管理ライブラリの最適化前 25.35 秒・最適化後 3.56 秒だった。Android エミュレーターの初回試験は最適化前に長時間かかったため中断し、同じケースを最適化後の版で再実行した。Android 14 x86_64 エミュレーターでは JNI 試験22件が成功し、Gradle 実行全体は7分9秒だった。連続値の同一性・全 ICC 形式・実機性能は保証しない。
- LUT 数値比較の根拠と制限、採用した依存関係を [設計判断](docs/decisions/0002-icc-lut-comparison.md) に記録した。
- LUT 全色比較の途中で中止された場合、次の中止確認で `Interrupted` を返すことを決定的な単体試験で確認した。Linux CLI のサムネイルへ SIGTERM を送る試験でも、失敗終了し未完成の出力と一時ファイルを残さないことを確認。Linux の Rust workspace テスト・Clippy・rustfmt が成功。Android 14 x86_64 エミュレーターでは JNI を別スレッドから中止するケースを含む22件が成功し、未完成出力がないことを確認した。JNI 試験は後述の許容差変更より前の結果。
- 独立した Little CMS の sRGB→XYZ 変換から 33³ の LUT を生成したところ、sRGB であるにもかかわらず参照との差が全 8-bit 値で最大約 0.00579 となり、以前の 1/255 の閾値では誤警告した。生成器と生成済み ICC を試験データに加え、閾値を 2/255 に変更して Linux の単体・CLI 試験と Android 14 x86_64 エミュレーターの JNI 試験22件で認識を確認した。Gradle 実行全体は22分20秒で、一部は他の測定と同時に走った。小さな実際の差も許容されるため、判定の限界として記録する。
- Android の CMake が release APK にも Rust debug 静的ライブラリをリンクしていたため、Gradle の debug／release に応じた Rust ビルドとリンク先に変更した。Linux 上の Android debug／release APK ビルドは両 ABI とも成功し、生成された Ninja 定義でそれぞれのアーカイブへのリンクを確認した。release APK の署名・実機実行と性能は未検証。
- Android 14 x86_64 エミュレーターで、最適化済み Rust 静的ライブラリの C ABI を一時プログラムから直接呼び、独立生成 LUT 入力の 2×2 サムネイルが警告なしで成功した。処理時間は 478.418 秒で、同じエミュレーター上で JNI 試験が同時実行されていた。これは JNI や実機の性能測定ではなく、エミュレーターと負荷の影響を含む。release 版の実機性能と資源使用は未検証。
- 巨大回転画像の処理に向け、タイル LRU の線形検索を HashMap と連結リストに変える試作を比較した。Linux の 2,048×130,000、Exif 90 度回転では両方とも独立検証で全画素が一致し、同時実行時のレンダリング時間は元の実装 25.05 秒、試作 28.58 秒だった。負荷が重なる参考値だが改善を確認できず、試作は戻した。より大きな画像の試験は別途継続する。
- 等倍・整数位置の描画で、除算と乗算の丸めによって整数画素が Lanczos の経路へ入り、透明画素の RGB が失われる場合を修正した。幅 130,000 の座標 63 と透明画素で直接読取と画素維持を確認し、幅 11 の透明 RGB を Linux CLI と Android 14 x86_64 エミュレーターの JNI サムネイル経由でも確認した。Linux の Rust workspace テスト・Clippy・rustfmt、Windows release クロスビルドと Android 両 ABI の debug／release ビルドが成功。Linux の 2,048×130,000、Exif 90 度回転では修正前後とも独立検証で全画素が一致し、同時実行時のレンダリング時間は修正前 25.56 秒、修正後 22.05 秒だった。負荷が重なる参考値であり、巨大画像と他対象の受入は継続中。
- 130,000×130,000 の巨大 PNG 試験は作業ターンの割込み後に試験プロセスの終了を確認した。修正前の描画済み PNG を使って全画素照合を再開し、修正後は 60,038 行までの未完成一時領域を回収して同じ入力から再実行した。いずれも完了結果はまだない。
- 巨大画像試験の進捗を、最終結果だけでなく実行中も report 隣の `*.logs/` に保存するようにした。生成・描画・照合の行数、作業領域、子プロセスの RSS／I/O、PC 全体の空きメモリ・ページキャッシュ・スワップ・pressure、空きディスクを約５秒ごとに記録し、状態とログを同期する。小画像の正常完了、疑似レンダラー実行中の SIGKILL 後のログ読取り、SIGTERM 時の中断記録と回収を確認した。C の警告チェックと Python の構文検査も成功。フリーズ時の正確な停止点・瞬間的なピークや、大きい画像の試験完了を保証するものではない。
- JPEG の baseline／progressive と WebP の可逆／非可逆について、デコーダーが１行を呼び出し側へ渡した後の中止を検査し、中止結果と一時ファイルの回収を Linux で確認した。各対象環境での検証は引き続き必要。

- Linux x86_64 で 130,000×130,000 PNG の Exif Orientation 6 描画を、試験用 cgroup のメモリ上限 2 GiB・スワップ禁止・CPU 上限１コア、renderer の仮想メモリ上限 128 MiB の下で再試験した。描画 1,591 秒、全 130,000 行の独立した画素照合に成功。５秒間隔の観測値は renderer RSS 最大 40,968,192 bytes、一時領域の割当最大 67,949,572,096 bytes、読み取り 122,701,496,320 bytes、書込み 72,513,429,504 bytes。測定値は瞬間的ピークを保証せず、この条件や Linux 以外を代表しない。詳細は `test-reports/rotated-130k-retest2.json` と同名の `.logs/` に保存した。
- その直前の試験は描画完了後、照合用 `pngtopnm` が画像全体相当のメモリを確保しようとして試験用 cgroup の OOM に遭い、照合が中断した。カーネルログで対象が `pngtopnm` と確認できたため、libpng の行単位デコーダーに変更し、小画像の正常・強制終了・中断に関する試験３件と C の警告チェックを通した上で再実行した。前回 PC がフリーズした原因そのものは確定していない。
- 追加調査で、この環境の `pngtopnm` は `pngtopam` へのシンボリックリンクであり、既定では画像全体をメモリに展開すると公式マニュアルで確認した。130,000×130,000 の RGBA は約 63 GiB で、制限なしで行った過去の巨大画像の照合が PC のフリーズを招いた可能性は非常に高い。ただし当時の直接測定はない。`-byrow` で行単位の読取りが可能だが、インターレース画像には制約がある。

- R-61／R-62 を現行実装と試験計画に照合し、未認識の sRGB ICC は判定不能の警告として扱う現状と、sRGB に警告しない目標に対する未達を区別して記録した。CLI と Android JNI の ICC 試験に、独立した既知の画素値による色変換なしの確認を追加した。Linux では ICC 単体試験10件、３形式の CLI 描画／サムネイル試験、Exif 色指定試験、PNG メタデータ試験２件、rustfmt が成功した。Android の試験 APK はビルド成功したが、端末が接続されず `/dev/kvm` もないため、追加した JNI 試験の実行は未確認。Windows と Android arm64 実機、認識できない sRGB ICC は引き続き未検証・未達。

- PNG の描画／サムネイルで、警告取得後のデコードが同じ ICC の LUT 全色比較をもう一度実行していた。デコード時は色チャンクの構造を検査し、ICC の分類は警告取得時の１回だけにした。構造検査でも IDAT 後の不正な色チャンクを拒否することを単体試験で確認し、Linux CLI の PNG／JPEG／WebP の ICC・Exif 等の描画／サムネイル試験は成功。対象 CLI 試験の経過は変更前 11.97 秒、変更後 5.02 秒だが、厳密に統制した性能測定ではない。Android／Windows 上で変更後の実行時間と挙動は未検証。
- 上記変更後の Windows GNU クロスビルドと Android 両 ABI の debug ネイティブビルドが成功し、Android 14 x86_64 エミュレーターの JNI 22 試験が成功した。追加した既知画素の試験は、当初異なる画素パターンの試料にも同じ期待値を適用して失敗し、CLI 側では検査を別の試験へ誤配置して実際には実行していなかった。対象試料と配置を修正し、CLI と JNI の試験を再実行して成功した。Windows 実機と Android arm64 実機、release の実機性能は未検証。
- PNG エンコードの完了処理が JPEG／WebP と異なり、完了処理の実行中に受けた中止を検査せずに戻る経路を修正した。完了処理を模した関数内で中止を発生させる単体試験、Linux のエンコーダー試験５件と rustfmt が成功。実際の libpng 完了処理の途中での中止を決定的に再現する試験と、変更後の各対象環境の検証は未実施。
- 実際の libpng の PNG 完了処理を呼んだ直後、共通の完了後中止確認の前に中止を発生させる単体試験が Linux で成功した。libpng の関数内で中止する試験ではない。変更後の Windows GNU クロスビルドと Android 両 ABI の debug ビルド、Android 14 x86_64 の JNI 23 試験も成功。Windows と Android arm64 の実機実行は未検証。
- JPEG 標準 XMP の `HasExtendedXMP` が指す断片が全く存在しない、または別 GUID しかない場合を判定不能として警告する。属性・要素、GUID の大小文字、不正参照や参照なし断片を扱い、名前空間の完全な XML 解析は行わない。Linux の XMP 単体試験５件と CLI 描画／サムネイル、Clippy・rustfmt が成功。Android 14 x86_64 の JNI 描画／サムネイルを含む23件と Windows GNU クロスビルドも成功。Windows と Android arm64 実機は未検証。

- ICC の LUT 比較を、従来の全 8-bit RGB 点から、赤・緑・青・グレー各16段階の64パターンへ変更した。0、17、…、255 を３つのレンダリング意図で比較し、許容差 2/255 は維持する。標本外の局所的な色差は見逃し得ることを実例の単体試験で確認した。比較が短くなり 200 ms 待って実行中を前提とする CLI／JNI 中止試験は削除し、比較直後の決定的な中止試験を残した。Linux の LUT 単体６件・ICC 関連 CLI７件・Clippy・rustfmt、Windows GNU クロスビルドが成功。Android 14 x86_64 の JNI 23 件は比較ロジック変更後、標本生成部分の同等な関数抽出前に成功。Windows と Android arm64 実機は未検証。

- 64パターンの標本生成を関数に分けた最終状態を含め、Linux Rust workspace の非 ignore 試験を cgroup メモリ上限 3 GiB・単一試験スレッドで実行し成功した。4 GB タイル負荷試験などの ignore 試験は実行していない。
- WebP エンコードでは libwebp の進捗に加え、出力コールバックでも中止を確認するようにした。ネイティブエンコードの完了処理中に中止コールバックを発火させる Linux 単体試験とエンコーダー試験５件、Clippy、Windows GNU クロスビルドが成功。Android 両 ABI の debug ビルドと Android 14 x86_64 の JNI 23 件も成功したが、この JNI 試験で WebP の出力コールバック中止そのものは再現していない。Windows・Android arm64 実機は未検証。

- 巨大画像ログの一時ディスク計測に、Linux procfs 経由で子プロセスが保持する unlink 済みの係数・Adam7 用ファイルを追加した。重複 FD を１回だけ数える小規模試験を含むログ試験５件が成功。５秒標本のため短時間のピークや終了済みプロセスの値は得られない。
- Progressive JPEG 用の記録付き試験を追加し、小画像と 8,192×12,288 で生成・Exif Orientation 6 描画・独立した PNG 行デコードによる全画素照合を確認した。65,000×65,000 のグレースケール Progressive JPEG でも Linux x86_64 release CLI の回転描画と全画素照合が成功。renderer の仮想メモリ上限 128 MiB、試験全体の cgroup 上限 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度で、描画 374.78 秒。５秒標本で renderer RSS 最大 23,351,296 bytes、一時ファイル割当最大 23,785,119,744 bytes、読み取り 67,483,828,224 bytes、書込み 67,995,656,192 bytes。生成器は製品の係数退避コードを再利用するため独立した入力生成ではない。入力の展開 RGBA は約 15.7 GiB で、この PC の物理 RAM を超える試験ではない。Windows・Android の巨大 Progressive JPEG は未検証。詳細は `test-reports/progressive-jpeg-65000.json` とその `.logs/` に保存した。

- 記録付き PNG 試験に行単位の Adam7 生成を追加し、17×19 と 8,192×12,288 の Exif 90 度回転と全画素照合を確認。Linux x86_64 release CLI では 65,000×65,000 Adam7 も同条件で全画素が一致した。renderer 仮想メモリ上限 128 MiB、試験 cgroup メモリ上限 2 GiB・スワップ禁止、低 I/O 優先度。ディスク待ちが上がった読み戻し中は CPU 上限を１コアから 25% に下げ、描画時に１コアへ戻した。I/O 帯域上限の設定は試みたがホストで I/O コントローラーが有効でなく、適用されていない。描画経過 618.86 秒、５秒標本で RSS 最大 23,121,920 bytes、一時ファイル割当最大 33,762,635,776 bytes、読み取り 123,600,048,128 bytes、書込み 119,571,349,504 bytes。CPU 制限が途中で変わったため性能比較には使えず、標本は瞬間的なピークを保証しない。展開 RGBA は約 15.7 GiB でこの PC の RAM は超えず、Windows・Android の巨大 Adam7 は未検証。詳細は `test-reports/adam7-png-65000.json` とその `.logs/`。
- Adam7 生成・回転の小規模試験を含む試験ログ関連６件、PNG 生成器の C 警告チェック、Python 構文検査が成功した。

- 固定 seed の座標ノイズを Progressive JPEG の試験に追加した。JPEG 品質100でも不可逆誤差があるため各成分３以内を許容し、照合器が誤差４を拒否する小規模試験も行った。Linux x86_64 の 32,768×32,768、入力 JPEG 1,139,026,702 bytes の Exif 90 度回転・全画素照合は最大成分誤差２で成功。renderer 仮想メモリ上限 128 MiB、cgroup メモリ上限 2 GiB・スワップ禁止・低 I/O 優先度。CPU 上限は当初 50%、ディスク待ちが増えた係数処理中に 25%、描画中に１コアへ変更した。描画 201.71 秒、５秒標本で RSS 最大 14,557,184 bytes、一時領域割当最大 5,996,990,464 bytes、物理読書き 18,024,656,896／18,840,125,440 bytes、キャッシュを含む論理読書き 21,597,148,820／18,839,997,366 bytes。これらは描画全体で、JPEG メタデータ走査単独の I/O ではない。生成器は製品の係数退避コードを再利用する。結果は `test-reports/progressive-jpeg-noise-32768.json` とその `.logs/`。Windows・Android 実機は未検証。
- 資源ログに procfs の論理読書きカウンターも追加し、ページキャッシュのため物理読取りが０と記録される場合を区別できるようにした。ログ関連試験８件と C の警告チェックが成功。

- JPEG の追加メタデータ走査が入力バッファを読み進めた後に中止を検出することを決定的な Linux 単体試験で確認した。さらに CLI で 512 MiB の疎ファイルを用い、`/proc/<pid>/io` の読み込み量が 8 MiB を超えた後に SIGTERM を送り、失敗終了・出力非公開・一時領域の回収を確認した。これは走査中止のための人工データで、画像デコードの成功を確認する試験ではない。JNI と Windows 実機での同段階の中止は未検証。

- Android 14 x86_64 エミュレーターの JNI で、JPEG の追加メタデータ走査中の中止を確認した。512 MiB の疎ファイルを使い、通常の開始ログコールバックでスレッドを同期し、JNI 実行スレッドの procfs 読込み量が 8 MiB 以上増えてから中止を要求した。中止結果、出力非公開と一時領域の回収を確認し、既存を含む JNI 試験24件が成功。画像としてデコード可能な JPEG の試験ではなく、Android arm64／Windows 実機と他 Android バージョンは未検証。

- Android 14 x86_64 JNI の JPEG 追加走査中止試験を描画に加えてサムネイルにも拡張した。JNI 実行スレッドの読み込みが 8 MiB 以上進んでから中止し、両経路の中止結果・出力非公開・一時ファイル回収と、サムネイル成功結果を通知しないことを確認。JNI 試験24件が成功。Android arm64 と Windows の実機では引き続き未検証。

- JPEG 追加走査中の中止試験を Linux CLI と Android 14 x86_64 JNI の描画・サムネイル両方に拡張した。読み込みが 8 MiB 以上進んだ後に中止し、失敗／中止結果、成功結果・出力が公開されないことと作業領域の回収を確認。CLI の対象試験と Android JNI 24件が成功した。疎ファイルによる人工データであり、実機または画像としてのデコード成功は未検証。

- Linux CLI の JPEG 追加走査中止を描画・サムネイル両方で確認し、成功結果と出力を公開しないことを検査した。Android 14 x86_64 JNI も同２経路で確認し、加えて PNG／JPEG／WebP 描画と WebP サムネイルの最終行進捗から中止して、出力・サムネイル結果を公開せず一時ファイルを回収することを確認した。JNI 24件が成功。最終行の中止は libwebp 圧縮中の中止を証明せず、Android arm64・Windows 実機は未検証。

- Linux x86_64 で、固定 seed ノイズによる 32,768×32,768 Progressive JPEG（1,139,026,702 bytes）のメタデータ追加走査を描画と分離して測定した。release の試験専用バイナリ、仮想メモリ上限 128 MiB、cgroup メモリ上限 2 GiB・スワップ禁止・CPU 上限 50%・低 I/O 優先度。走査 1.002 秒、論理読み取り 1,139,135,311 bytes、物理読み取り 91,230,208 bytes、書込み０、試験プロセス起動からの RSS 最大 4,415,488 bytes。キャッシュ状態や CPU 制限に依存する一例であり、描画・画素照合はこの測定では行っていない。同じ生成条件の描画・照合結果は別途記録済み。Windows・Android の実機は未検証。結果は `test-reports/jpeg-metadata-scan-32768-v2.json` とその `.logs/`。
- 上記走査用の `--profile-metadata`／`--metadata-only` と、測定のみを描画成功と混同しない小規模試験を追加。関連するログ試験９件、Clippy、rustfmt が成功。通常の API・コマンドへ測定専用入口は追加していない。

- Linux x86_64 release CLI で 1,560×1,560 の座標識別 PNG を 64×64 枚（4,096 画像命令）配置し、99,840×99,840 の出力を独立した PNG 行デコードと座標計算で全画素照合した。RGBA 換算 39,872,102,400 bytes（約 37.1 GiB）、圧縮 PNG 175,524,114 bytes。renderer 仮想メモリ上限 128 MiB、cgroup メモリ上限 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度で描画 528.33 秒。５秒標本で RSS 最大 35,971,072 bytes、一時領域割当最大 817,565,696 bytes、論理読書き 41,909,645,158／41,071,431,894 bytes、物理読書き 0／41,303,748,608 bytes。物理読み取り０はキャッシュの影響を含み、瞬間ピークは標本に含まれない場合がある。入力は１枚を多数の命令で参照するため、異なるファイルを多数配置する試験ではない。Windows・Android 実機は未検証。結果は `test-reports/tiled-output-37g.json` とその `.logs/`。
- 多数の画像命令による出力と行単位の独立した画素照合を行う記録付き試験を追加し、小画像の正常・意図的な画素不一致の検査２件、C 警告チェックと 6,400×6,400 出力も確認した。

- sRGB の LUT 判定が赤・緑・青・グレー各16段階の64パターンになっていることを再確認した。Linux の対象単体試験６件が成功し、標本外の差を検出できない場合があることも確認した。次は対象 OS・実機での検証を進める。

- Linux の WebP 入出力の重なりを release CLI で測定し、可逆出力を独立した libwebp 増分デコーダーと座標計算で全画素照合した。8,192×8,192 の圧縮しやすい模様では入力 25,668 bytes、レンダラーの観測 RSS 高水位 547,684,352 bytes。6,144×6,144 の固定 seed ノイズでは入力 113,264,592 bytes、観測 RSS 高水位 1,289,547,776 bytes、描画 37.11 秒。これはデコード単独ではなく、出力・圧縮入力などを含むプロセス全体の値。cgroup メモリ上限 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度、renderer 仮想メモリ上限 1,536 MiB で実行した。結果は `test-reports/webp-overlap-8192-v2.json` と `test-reports/webp-noise-overlap-6144.json`。Windows・Android 実機や最大寸法は未検証。
- WebP の記録付き試験を追加し、照合用デコーダーを含む RSS を記録するようにした。ピークは約１秒ごとの標本、永続ログは約５秒ごとであり、終了直前のピークやページキャッシュは含まれない場合がある。4,096×4,096 ノイズで照合用デコーダーの観測高水位 216,035,328 bytes と全画素一致を確認した。結果 `test-reports/webp-noise-overlap-4096-v2.json` の描画段階の `combined_rss_bytes` は当時の記録処理の不備で 0 であり、代わりに同段階の `rss_bytes` を参照する。その後記録処理を修正した。ログ関連の小規模試験13件、WebP 小規模試験２件、C の警告チェックが成功。

- WebP ネイティブデコーダーの増分入力途中の中止を、小さな画像データの前に大きな補助チャンクを置いた合成ファイルで確認した。正常時に67行すべてをデコードできることと、最初の入力ブロックの後・画像データ到達前に中止すると行を返さず中止結果になることを Linux で確認。圧縮画像データ自体の読取り途中や CLI／JNI の伝播をこの試験で証明するものではない。Rust core ライブラリ試験53件成功・２件除外、Clippy と rustfmt 確認成功。次は各プラットフォームの処理途中の中止と後片付けを検証する。

- 続けて固定 seed のノイズで生成した可逆 WebP の画像データを含む最初の 16 KiB を libwebp に渡した後、中止結果となり行が公開されないことを Linux のネイティブデコーダー単体試験で確認した。最初の中止確認を通過してから２回目で中止し、入力が 16 KiB を超えることを確認している。CLI／JNI、非可逆画像の同段階と一時ファイルの回収はこの試験では確認していない。Rust core ライブラリ試験54件成功・２件除外、Clippy と rustfmt が成功。次は上位経路と対象環境を検証する。

- WebP 画像データの最初の入力ブロック処理後の中止試験を非可逆にも拡張した。可逆・非可逆の双方について、先に中止なしで 256 行の正常デコードを確認し、その後の試験で画像データ処理直後の中止と行未公開を確認した。Linux の Rust core ライブラリ試験54件成功・２件除外、Clippy と rustfmt が成功。CLI／JNI、対象実機での処理途中の中止と一時ファイル回収は引き続き必要。

- Linux CLI の描画・サムネイルで、可逆・非可逆 WebP のデコード途中の中止試験を追加した。1,024×1,024 の固定 seed ノイズ画像の入力 FD 位置を `/proc` で監視し、画像データの最初と末尾を除いた位置に到達後 SIGTERM を送る。４組合せすべてについて、失敗終了、進捗・成功結果・出力が公開されないことと一時領域の回収を確認した。対象テストは計６回成功し、CLI の Clippy と rustfmt も成功。監視と送信の間には競合があり、特定のネイティブ命令内での中止を保証しない。Android JNI、Windows 実機での同段階は未検証。次は JNI と対象実機の検証を進める。

- Android JNI の WebP デコード中止試験を追加し、Android 14 x86_64 エミュレーターの描画・サムネイル、可逆・非可逆の４組合せで中止結果、進捗・成功結果・出力の非公開と一時領域の回収を確認した。対象スレッドの `/proc` 読取り量が 512 KiB 増えた時点で中止するため、監視と中止要求の間の競合は残る。API 29 以下では Bitmap で非可逆のみ生成する。互換性修正後の JNI 25件はすべて成功、試験 APK のビルド成功。初回は AVD がゲスト RAM を 4 GiB に引き上げたため cgroup 4 GiB に達してエミュレーターが終了し、試験開始前に失敗した。再試験は cgroup 最大 8 GiB・スワップ禁止・CPU ２コアで成功し、終了後にエミュレーターを停止した。Windows・Android arm64 実機と API 29 以下の可逆入力は未検証。次は残る対象環境と中止経路を検証する。

- ICC の既知 LUT プロファイルで長い `mluc` 説明文や重複参照を検証する途中にも中止を確認し、色変換タグのハッシュも 16 KiB ごとに中止を確認するようにした。8,192 文字の説明文を途中で決定的に中止する単体試験を追加。Linux の ICC 関連単体13件・CLI 関連６件、Clippy と rustfmt、Windows GNU と Android 両 ABI のクロスビルドが成功。JPEG 断片連結・WebP プロファイル読取り・トーンカーブ評価の実行途中の中止、JNI と Windows／Android 実機で今回の変更を通した試験は未検証。次はこれらを確認する。

- JPEG の ICC 断片連結、WebP の ICC 読取り、8,192 点のトーンカーブ評価のそれぞれの途中から中止が `Interrupted` として伝播する決定的な Linux 単体試験を追加した。WebP の読取りは最後のブロック直後にも中止を確認する。Rust core ライブラリ試験58件成功・２件除外、ICC 関連 CLI 試験６件、Clippy と rustfmt、Windows GNU と Android 両 ABI のクロスビルドが成功。これらは内部処理の中止を確認する試験であり、CLI／JNI の各形式で同じ途中段階を再現したものではない。Windows・Android 実機でも未検証。次は各経路と対象環境での伝播を確認する。

- ICC の中止確認変更後、既知 LUT の説明文を有効な別の内容へ変更した JPEG を Android JNI の描画試験に追加した。プロファイル全体の一致ではなく `mluc` 検証と色変換タグの照合を通り、警告なしで描画されることを確認。Android 14 x86_64 エミュレーターで NativeRenderTest 25件が成功し、debug と androidTest APK のビルドも成功した。試験中のエミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コア、終了後に停止した。JNI での ICC 検査途中の中止、Android arm64 と Windows 実機は未検証。次は残る中止経路と対象環境を検証する。

- 既知 ICC LUT の `mluc` 説明文について、同じ範囲への参照は一度だけ検証し、異なる重複範囲の検証量はタグサイズの８倍までとした。大量に重複する参照によるタグ照合の処理量を抑える。上限到達時は既知タグ照合で認識せず、通常の LUT 数値比較へ進むため、ICC 判定全体の処理時間の上限ではない。Linux の ICC 関連単体16件・CLI 試験６件、Clippy、rustfmt、Windows GNU と Android 両 ABI のクロスビルドが成功。今回の変更後の JNI と実機での試験、数値比較側を含む処理量の測定は未実施。次は対象経路と実機を検証する。

- 重複する `mluc` 文字列範囲を含む JPEG の ICC を生成する `tests/stress/generate_icc_overlap.py` を追加した。説明文 145,424 bytes に 1,024 個の異なる重複範囲（論理参照合計 134,217,728 bytes）を作り、Linux x86_64 の debug CLI サムネイルでタグ照合から後続の判定まで実行した。ICC は判定不能として警告され、出力は成功。cgroup 512 MiB・スワップ禁止・CPU １コア、15 秒の時間上限、低 I/O 優先度で `/usr/bin/time -v` の経過 0.02 秒・最大 RSS 8,176 KiB。時間の表示分解能や入力条件に依存する一例で、すべての ICC への上限を保証しない。生成器の出力を元の試行入力とバイト一致で確認し、Python の構文確認も成功した。詳細は `test-reports/icc-overlap-resource.txt`。JNI・Windows・リリース版では未測定。次は各対象の色警告と中止を検証する。

- ICC 処理と中止試験の変更後に Linux x86_64 で Rust workspace の既定テストを再実行し、139件成功・３件除外・失敗なし。除外は入力指定の巨大 JPEG プロファイル、2 GiB 超疎ファイル、4 GB タイル試験であり合格に含めない。`cargo fmt --all -- --check` と workspace 全ターゲット・全 feature の Clippy（警告をエラー）が成功。cgroup 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度、テストは単一スレッドで実行し、出力は `test-reports/p0-workspace-regression.log` に保存した。Windows・Android 実機での受入、除外した試験と直近変更後の JNI 実行は別途必要。次は残る対象環境の検証を進める。

- 既定テストから除外されていた 2 GiB 超位置のタイル読書きを Linux の ext4 上で別途実行し成功した。疎ファイルの対象位置へ１画素を書き、同位置を読み、作業領域の回収を確認する試験。cgroup 512 MiB・スワップ禁止・CPU １コア・低 I/O 優先度で実行した。4 GB の全書込み試験と巨大 JPEG の入力指定プロファイルはこの実行では行っていない。次は他環境と残る除外試験を確認する。

- 既定では除外される横長タイル試験を Linux x86_64 の release ビルドで実行した。100,000×10,000 画素をタイル配置に書き込み、パディング込み 4,020,486,144 bytes のファイルについてタイル境界と離れた位置の５画素を照合し、作業領域の回収を確認。全画素の読戻し試験ではない。ext4、cgroup 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度、試験時間 5.55 秒。256行ごとの進捗を `test-reports/p0-wide-tile.log` に記録した。rustfmt 確認成功。Windows・Android 実機の同条件、全画素の独立照合、今回の試験における厳密なピーク資源は未測定。次は対象環境の受入を進める。

- PNG・JPEG・可逆 WebP の非正方形 3×2 入力に Exif Orientation 1〜8 を付けた独自試験画像24個を Pillow で生成した。独立した文字配置表と JPEG 別デコーダーの期待画素を用い、Linux x86_64 CLI と Android 14 x86_64 JNI の描画・サムネイルで、正立後の元画像寸法・出力寸法・全画素を確認した。PNG／可逆 WebP は完全一致、JPEG は各成分差３以内。CLI の48組合せ、JNI を含む NativeRenderTest 26件が成功し、24画像の Exif 値も独立確認した。Android エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コアで実行し、終了後に停止した。Windows・Android arm64 実機、非可逆 WebP と巨大画像の全方向は未検証。次は残る対象環境を確認する。

- Exif ８方向の試験に非可逆 WebP を追加した。3×2 の独自画像を Pillow で生成し、別デコーダーで展開した期待画素と比較。Linux CLI の描画・サムネイルは PNG／JPEG／可逆・非可逆 WebP の計64組合せが成功し、Android 14 x86_64 JNI の NativeRenderTest 26件も成功した。非可逆 WebP と JPEG は成分差３以内、PNG と可逆 WebP は完全一致。32画像の寸法と Exif 値を確認し、Android エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コアで実行後に停止した。Windows・Android arm64 実機と巨大画像の全方向は未検証。次は残る対象環境を確認する。

- Exif ８方向の試験にリトルエンディアンの TIFF を追加し、PNG・JPEG・可逆／非可逆 WebP の両バイト順、描画・サムネイルについて Linux CLI 128組合せの寸法・全画素が成功した。Android 14 x86_64 JNI の NativeRenderTest 26件も成功し、64入力の Exif 値を独立確認した。エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コアで実行し、試験後に停止した。Windows・Android arm64 実機、巨大画像の全方向は未検証。Wine は現在 PATH 上に存在せず補助試験も未実行。次は残る対象環境の確認を進める。

- Exif ８方向・両バイト順の試験に Adam7 PNG と progressive JPEG を追加した。独自生成の 3×2 入力について、Linux CLI の描画・サムネイル計192組合せで寸法と全画素を照合し、Android 14 x86_64 JNI の NativeRenderTest 26件も成功。96画像の寸法・Exif 値と Adam7／progressive 指定を独立確認した。入力生成には Pillow と ImageMagick を使用。エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コアで実行し終了後に停止した。Windows・Android arm64 実機および巨大画像の全方向は未検証。次は残る対象環境を確認する。

- ICC 説明文の重複測定に対照を追加した。Linux CLI サムネイルで短い説明文と同一範囲を1,024回参照する分割 ICC は警告なしで認識し、異なる重複範囲の入力は警告し、３ケースとも期待画素を維持した。同一範囲のケースを cgroup 512 MiB・スワップ禁止・CPU １コア・15 秒上限で測定し、経過 0.01 秒、最大 RSS 7,920 KiB。初回は前の出力が残っていたため `File exists` で失敗し、出力を削除して再試験した。Python の CLI 回帰試験と構文確認が成功。これは一組の合成データであり、すべての ICC の正当性や処理時間は保証しない。JNI・Windows・Android arm64 実機は未検証。次は対象環境の確認を進める。

- 短い説明文・同一範囲の反復・異なる重複範囲を含む JPEG ICC の３ケースを Android JNI の描画・サムネイル試験に追加した。Android 14 x86_64 エミュレーターで前２者は警告なし、異なる重複範囲は警告し、サムネイルの寸法と両経路の画素を確認。NativeRenderTest 26件と試験 APK ビルドが成功した。エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コアで実行し、終了後に停止した。Windows・Android arm64 実機と今回の入力での JNI 処理途中の中止・厳密な資源測定は未検証。次は対象実機と残る中止経路を検証する。

- PATH 上には Wine がなかったが、既存の Steam Proton Experimental に同梱された Wine 11.0 で Windows GNU debug CLI を補助実行できた。既存の Unicode パス・描画・サムネイル試験、PNG／JPEG／可逆・非可逆 WebP の Exif 両バイト順・８方向の描画／サムネイル計192組合せ、ICC 重複参照３ケースの警告と画素が成功した。Exif の各ケースは `test-reports/p0-wine-exif.log` に記録。cgroup 1 GiB・スワップ禁止・CPU １コア、試験別の時間上限、一時 Wine prefix で実行し、終了後にプロセス不在を確認して prefix を削除した。試験スクリプトに Wine 引数を追加後、Linux ネイティブでも同じ Exif と ICC の回帰が成功。Wine は Windows 実機ではなく、Windows 11 実機、Windows 固有の中止、Android arm64 実機は未検証。次は実機と残る中止経路を確認する。

- Windows 協調中止テストがクロスコンパイル時にビルドホストの CLI パスを埋め込む問題を修正し、テスト実行ファイルの親ディレクトリから Windows CLI を探すようにした。Windows GNU テストのクロスビルドと rustfmt が成功。Proton 付属 Wine 11.0 で CTRL_BREAK_EVENT の補助試験を２回実行したところ、送信は成功したが描画が30秒以内に中止せず、テストは失敗し強制終了したため、サムネイル側は実行されていない。ログは `test-reports/wine-windows-cancel.log`。独立した Windows API の小プログラムでも送信成功後に子が登録ハンドラーによる正常終了をせず終了コード１となった。端末なしでは AllocConsole 自体がエラー５となった。独立プログラムの MinGW 警告チェックは成功、ログは `test-reports/wine-console-probe-tty.log` と `test-reports/wine-console-probe.log`。Wine の特性か CLI の実機上の問題かは未確定で、Windows 11 実機での CTRL_BREAK_EVENT／CTRL_C_EVENT と両経路の回収は未検証。cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限を設定し、試験プロセス不在を確認して一時 Wine prefix を削除した。次は実機で原因を切り分ける。

- Wine 11.0 の Windows コンソール中止失敗を、仮想ディスプレイと独立した Windows API プログラムで追加切り分けした。端末なしでは `AllocConsole` がエラー５、端末付きでは `GenerateConsoleCtrlEvent` が成功を返したが、子がハンドラー内で通知する独立イベントは６秒でタイムアウトし、子の終了コードは１だった。結果は `test-reports/wine-console-delivery.log`。これは今回の Wine と仮想コンソール条件で独立試験も期待どおり動かなかった証拠であり、Windows 実機で CLI が正常と証明するものではない。独立検査プログラムの MinGW 警告チェックが成功。cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行し、一時 Wine prefix を削除した。次は Windows 実機の CTRL_BREAK_EVENT／CTRL_C_EVENT と出力回収を確認する。

- Windows CLI の `CTRL_C_EVENT` 試験を追加した。子専用コンソールへテスト側を接続して自身は Ctrl+C を無視し、描画・サムネイルそれぞれの中止・出力非公開・一時ファイル回収を確認する。Windows GNU のクロスビルド、対象テストの Clippy、rustfmt が成功。Proton Wine 11.0 と仮想ディスプレイで２回成功した。共通化後の `CTRL_BREAK_EVENT` は同条件で再び描画の中止を待って30秒で失敗し、サムネイルに到達しなかった。ログは `test-reports/wine-windows-control-c.log`、`test-reports/wine-windows-control-c-repeat.log`、`test-reports/wine-windows-control-break-xvfb.log`。cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行し、一時 Wine prefix を回収した。Wine は実機ではないため、両イベントの Windows 11 実機検証は引き続き必要。次は実機で `CTRL_BREAK_EVENT` を切り分ける。

- Wine 11.0 の `CTRL_BREAK_EVENT` を独立した Windows API プログラムで、子プロセスグループ指定と子専用コンソールへのブロードキャストの両方で追加調査した。グループ指定では親の送信呼出しは戻ったが子ハンドラーの通知はなく、ブロードキャストでは親が送信直前まで進んだ後に終了し、親・子のハンドラー実行は記録されなかった。到達点はそれぞれ `test-reports/wine-break-group.parent`／`.child`、`test-reports/wine-break-broadcast.parent`／`.child`。初回の親子共通ファイルではログが競合したため、再試験は親子別に記録した。仮想ディスプレイ、cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限付きで実行し、MinGW 警告チェックが成功。Wine 環境での独立試験の結果であり、原因の断定や Windows 実機での CLI の合否はできない。試験プロセス不在を確認して一時 prefix を削除した。次は Windows 実機で検証する。

- Windows GNU 向け Rust core 単体試験をクロスビルドし、Proton Wine 11.0 で既定59件が成功、疎ファイル試験１件は既定では除外された。除外された 2 GiB 超位置の疎タイル読書きは ext4 上で別途実行し、１画素の読戻しと作業領域の回収が成功。各試験は cgroup 1 GiB・スワップ禁止・CPU １コア・低 I/O 優先度・120秒上限で実行し、`test-reports/wine-core-tests.log` と `test-reports/wine-sparse-tile.log` に記録した。試験後に Wine プロセス不在を確認し一時 prefix を削除。Wine は Windows 実機ではなく、Windows 11 実機の巨大画像・協調中止や Android arm64 実機は未検証。次は残る対象実機と CLI 境界を確認する。

- Windows GNU 向け Rust core の統合テストをクロスビルドし、Proton Wine 11.0 で12スイート45件が成功、4 GB 書込み試験１件は既定で除外された。除外された 100,000×10,000 の横長タイル試験を release バイナリで別途実行し、パディング込み 4,020,486,144 bytes の書込み、５箇所の読戻し、一時領域の回収が 6.09 秒で成功。全画素読戻しや厳密な資源ピークの測定ではない。cgroup 1 GiB・スワップ禁止・CPU １コア・低 I/O 優先度、時間上限付きで実行し、`test-reports/wine-core-integration.log` と進捗を含む `test-reports/wine-wide-tile.log` に記録した。Wine プロセスの終了を確認して一時 prefix を削除。Windows 11・Android arm64 実機は未検証。次は実機の受入と残る CLI 境界を確認する。

- Windows 向け CLI 統合テストが Linux ビルドホストの埋込みパスを使わず、テスト実行ファイルから CLI とリポジトリを探せるようにした。Wine で初回実行すると文字計測・文字描画の２件が、試験コード内でタイル画像を保持したまま一時ディレクトリを削除して失敗したため、画像を先に解放するよう修正。再試験では失敗時のディレクトリと Wine 内 PID 再利用による衝突が順に発生し、それぞれ回収してから再実行した。最終的に Wine 11.0 で引数・描画・文字計測・文字描画の４スイート23件が成功。既知の Wine `CTRL_BREAK_EVENT` 失敗を含む `windows_cancel` は一括実行から除外し、別途の結果を維持する。ログは `test-reports/wine-cli-integration.log` と `-v2`／`-v3`／`-v4`。Linux CLI の28件、Linux／Windows 対象 Clippy、rustfmt、Windows クロスビルドも成功した。Wine は cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限、Linux は 2 GiB で実行し、一時 Wine prefix を削除。Windows 11 実機と Android arm64 実機は未検証。次は実機の受入と残る中止経路を確認する。

- Linux x86_64 でプロジェクト内の C コーデック・フォント・ファイル操作８オブジェクトを GCC AddressSanitizer で計装し、Rust core の既定単体・統合テスト107件が成功、３件は大容量・計測用として除外された。ASan／LeakSanitizer のエラー報告なし。計装オブジェクトの確認結果は `test-reports/asan-instrumented-objects.txt`、試験出力は `test-reports/asan-core.log`。初回は Rust の `-nodefaultlibs` により ASan ランタイムがリンクされず失敗し、`-lasan` と対象テストの `LD_PRELOAD` を明示して再試験した。ext4 の独立ターゲット、cgroup 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度・時間上限で実行し、試験後に一時ビルド領域を削除した。Rust 本体とシステムの libpng／libjpeg／libwebp／FreeType は ASan 計装していないため、依存ライブラリを含む全体のサニタイザー受入には不足する。Windows・Android のサニタイザーと実機も未検証。次は依存ライブラリを含む計装方法と対象環境の確認を進める。

- ローカルの vcpkg 作業領域に既にあった zlib v1.4・libpng 1.6.59・libjpeg-turbo 3.2.1・libwebp 1.6.0・FreeType 2.15.0 のソースを、追加ダウンロードせず一時領域へ ASan 計装の静的ライブラリとして構築した。プロジェクト C コードと共にリンクし、Linux x86_64 の core 単体・統合107件、文字計測・描画 CLI ４件が成功、ASan／LeakSanitizer のエラー報告なし。core の３件は大容量・計測用として除外。各 C アーカイブの ASan シンボルと、テスト実行ファイルがシステムの画像ライブラリを動的リンクしていないことを `test-reports/asan-deps-instrumentation.txt` に確認した。JPEG SIMD と FreeType の bzip2・PNG・HarfBuzz・Brotli は無効、Rust 自体は未計装のため、配布構成全体や実機の受入を証明しない。構築と試験は ext4・cgroup 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度・時間上限で実行。詳細は `test-reports/asan-deps-build.log`、`asan-deps-core.log`、`asan-deps-text.log`、再現手順は `docs/asan-c-dependencies.md`。次は配布構成と対象実機での検証を進める。

- Linux のシステム C ライブラリを使い、Valgrind Memcheck で core の106件と文字計測・描画 CLI の４件を確認した。core は大容量試験３件を既定で除外し、書込み回数の１件を別途除外した。CLI は子プロセスを含む25件のログでメモリエラー０件・確定的リーク０件だったが、Rust のテストスレッド由来の64 bytes と CLI のシグナル処理スレッドの TLS に関係する320 bytes がそれぞれ `possibly lost` と報告されており、リークがないことを証明するものではない。初回の書込み回数試験は Valgrind 下で134回となり上限70回を超えたため、除外して再実行し、通常実行では成功した。`test-reports/valgrind-core.log`、`valgrind-core-v2.log`、`valgrind-text-v3.log` と `valgrind-text-processes/` に結果を保存。cgroup 2 GiB・スワップ禁止・CPU １コア・低 I/O 優先度・時間上限で実行した。Windows・Android の実機は未検証で、次は残る対象環境と未確認の資源・中止条件を確認する。

- Progressive JPEG の係数退避に初めてアクセスした時点で中止を返す決定的な単体試験を追加した。最初の画素行を通知せず中止コードを返し、作業ファイルを回収することを Linux の小画像で確認した。対象単体試験、core の全ターゲット Clippy、rustfmt が成功。CLI／JNI と巨大 Progressive JPEG の同じ段階、Windows・Android 実機は未検証。次はそれぞれの経路と対象環境を確認する。

- Linux CLI の Progressive JPEG 中止試験 `tests/integration/progressive_cancel_cli.py` を追加した。Pillow で生成した 4096×4096 の単色画像を使い、unlink 済みの係数退避ファイルを `/proc/<pid>/fd` で観測後、描画・サムネイルそれぞれに SIGTERM を送り、中止メッセージ、進捗・成功結果と出力の非公開、一時領域の回収を確認した。cgroup 1 GiB・スワップ禁止・CPU １コア・90秒上限・低 CPU 優先度で２回成功。観測と送信の間に競合があり、係数処理中の特定命令で中止した保証ではない。巨大画像、JNI と Windows・Android 実機は未検証。次は残る対象経路と実機を確認する。

- Android JNI の Progressive JPEG 中止試験を追加した。4096×4096 の単色試験画像で、描画・サムネイルの係数退避ファイルを観測後に中止し、進捗・成功結果・出力の非公開と作業領域の回収を確認する。初回はファイルを観測できなかった。アプリ領域のパス別名を考慮して共通部分で判定するよう修正後、Android 14 x86_64 エミュレーターの NativeRenderTest 27件と試験 APK ビルドが成功したが、初回失敗の原因は断定できない。ログは `test-reports/android-progressive-coeff.log`。エミュレーターは cgroup 8 GiB・スワップ禁止・CPU ２コア、Gradle は 3 GiB・CPU １コア・時間上限で実行し、終了後に停止した。観測と中止の間には競合があり、特定命令中の中止を保証しない。巨大画像と Android arm64 実機は未検証。次は残る対象環境を確認する。

- Progressive JPEG の係数退避への初回アクセス中止を、システムの JPEG ライブラリをリンクした Linux core 単体試験として Valgrind Memcheck でも実行した。試験１件成功、メモリエラーと確定的リークは０件。Rust テストハーネスのスレッド関連に `possibly lost` 64 bytes の報告が残る。結果は `test-reports/valgrind-progressive-cancel.log`。cgroup 2 GiB・スワップ禁止・CPU １コア・時間上限で実行。ローカルには JPEG SIMD の再ビルド用 nasm／yasm が見つからず、SIMD を含む ASan 構成や実機の検証は引き続き未完了。次はそれらの準備と対象環境の受入を進める。

- Ubuntu の nasm 2.16.01 パッケージを明示的に一時領域へ取得・展開し、システムにインストールせず libjpeg-turbo 3.2.1 を SIMD 有効・C 部分を ASan 計装して構築した。初回は JPEG 62 のヘッダーとシステムの JPEG 8 ライブラリが混在して２件失敗したため、JPEG 8 ABI に揃えて再構築し、`ldd` で試験用ライブラリと ASan を確認した。再試験では Linux core の108件が成功、３件は大容量等のため除外、ASan のエラー報告なし。GDB で画像デコード時の `jsimd_idct_islow_avx2` 到達も確認した。ビルド、初回・再試験と GDB のログは `test-reports/asan-jpeg-simd-build.log`、`asan-jpeg-simd-core.log`、`asan-jpeg-simd-core-v2.log`、`asan-jpeg-simd-gdb.log`。メモリ 2 GiB・スワップ禁止・CPU １コア・時間上限を設定。手書き SIMD アセンブリと Rust は ASan 計装されず、他の C 依存はシステムの非計装ライブラリであり、全体や実機の完全なメモリ安全性を証明しない。次は残る対象環境を確認する。

- 4096×4096 の単色 Adam7 PNG を試験用に生成し、Linux CLI と Android JNI の描画・サムネイルで退避ファイルを観測後に中止した。両経路で進捗・成功結果・出力が公開されず、一時領域が回収された。CLI の試験を Progressive JPEG と共通化し両形式で成功、Android 14 x86_64 エミュレーターの NativeRenderTest 28件が成功。結果は `test-reports/linux-adam7-cancel.log`、`linux-progressive-cancel-regression.log`、`android-adam7-cancel.log`。画像生成はメモリ 512 MiB、CLI は 1 GiB、エミュレーターは 8 GiB、Gradle は 3 GiB の cgroup 上限を設け、スワップ禁止・CPU 上限・時間制限を設定して実行し、エミュレーターは試験後に停止した。観測と中止の間の競合はあり、巨大画像や Android arm64・Windows 実機は未検証。次は残る対象環境を確認する。

- ローカルにある実 ICC を指定して CLI の描画・サムネイルを確認する `tests/integration/icc_real_profiles_cli.py` を追加した。Ubuntu の colord-data 1.4.7 の sRGB、Adobe RGB、ProPhoto RGB、Rec.709、赤緑入替と libgs-common 10.02.1 の sRGB を、Pillow 10.2.0 で生成した PNG／JPEG／WebP に埋め込み、Linux の36組合せで期待どおりの警告と、Pillow の色変換なしデコードに対し成分差２以下の画素を確認した。ログは `test-reports/linux-real-icc-profiles.log`。メモリ 512 MiB・スワップ禁止・CPU １コア・時間上限で実行。対象は６プロファイルと小画像であり、他の ICC、JNI、Windows・Android 実機の受入は未検証。次は残る対象環境とプロファイルを確認する。

- colord-data 由来の sRGB １種・非 sRGB ４種を埋め込んだ PNG／JPEG／WebP の小画像と、Pillow の色変換なしデコードによる期待画素を試験用に用意した。Android JNI の描画・サムネイルで30組合せについて警告、寸法と成分差２以下の画素を確認し、Android 14 x86_64 エミュレーターの NativeRenderTest 29件が成功。入力のライセンス・生成方法は `tests/fixtures/real-icc/README.md`、ログは `test-reports/android-real-icc.log`。エミュレーターはメモリ 8 GiB・CPU ２コア、Gradle は 3 GiB・CPU １コアの cgroup 上限とスワップ禁止・時間制限で実行し、終了後にエミュレーターを停止した。Android arm64・Windows 実機や全 ICC 形式は未検証。次は残る対象環境を確認する。

- 実 ICC の CLI 試験に Wine 対応を追加し、Windows GNU debug CLI を Proton Wine 11.0 で補助確認した。Linux と同じ colord と Ghostscript 由来の sRGB ２種・非 sRGB ４種について、PNG／JPEG／WebP の描画・サムネイル計36組合せで警告、寸法と成分差２以下の画素が期待どおりだった。Wine 対応追加後の Linux 回帰も sRGB・Adobe RGB の12組合せで成功。ログは `test-reports/wine-real-icc-profiles.log` と `linux-real-icc-wine-option-regression.log`。Wine は隔離 prefix、cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行し、終了後に wineserver と prefix を回収した。Wine は Windows 実機ではなく、他の ICC・Windows 11 実機・Android arm64 実機は未検証。次は対象実機を確認する。

- 公開の [Ultra HDR グレーチャート](https://github.com/imazen/codec-corpus/blob/main/ultrahdr-conformance/valid/jpeg/awesome-gain-maps/gain_mapped-test_chart-gray_51.jpg) と [Apple HDR サンプル](https://github.com/grapeot/AppleJPEGGainMap/blob/master/HDR.jpg) を使い、Linux CLI と Windows GNU CLI の Wine 補助試験で描画・サムネイルを確認した。前者は HDR 警告あり、後者は一次画像 EOI 後に識別子があるため警告なしで、どちらも等倍出力の標準画像部分は Pillow の色変換なしデコードと成分差２以下だった。試験 `tests/integration/hdr_real_cli.py` の初回は Pillow が前者を MPO と識別することに未対応で失敗し、対応後の再試験が成功。ログは `test-reports/linux-real-hdr-cli.log`、`linux-real-hdr-cli-v2.log`、`wine-real-hdr-cli.log`。Linux は cgroup 512 MiB、Wine は 1 GiB、共にスワップ禁止・CPU １コア・時間上限で実行し、隔離 Wine prefix を回収した。これは２画像の範囲であり、HDR の再現、Apple HDR の一般的検出、Android JNI や実機での検証ではない。次は残る実画像と対象環境を確認する。

- 公開 Ultra HDR グレーチャートと Apple HDR サンプルをリポジトリへ追加せず、Pillow による色変換なし期待 RGB と共に Android の試験用アプリ領域へ一時配置した。明示オプションで実行する JNI 試験を追加し、Android 14 x86_64 エミュレーターで両サンプルの描画・サムネイルを確認。Ultra HDR は警告あり、Apple は現行走査範囲で警告なし、等倍描画の全画素は期待値と成分差２以下だった。外部サンプル試験を含む NativeRenderTest 30件と APK ビルドが成功し、`test-reports/android-real-hdr.log` と `android-real-hdr-build.log` に記録した。エミュレーターは cgroup 8 GiB・CPU ２コア、Gradle は 3 GiB・CPU １コア、スワップ禁止・時間上限で実行。Gradle の試験終了時にアプリがアンインストールされ、追加のアプリ内データ削除は対象パッケージなしとなった。エミュレーターは停止し、ホストの期待 RGB 一時ファイルも削除した。２画像に限定した確認であり、Android arm64 実機と HDR 再現は未検証。次は残る対象環境を確認する。

- 巨大画像試験の共通監視に任意の `--min-available-mib` と `--max-io-full-avg10` を追加した。子プロセス実行中と PNG／JPEG の入力コピー中に空きメモリ・I/O pressure を確認し、閾値到達または監視値取得失敗時は理由を永続記録して子プロセスを終了する。主・補助プロセスの終了、低メモリ、既存の中断・記録を含む小規模テスト15件が成功。小画像で意図的に閾値を超えた実行でも `guard_triggered` と理由を記録し失敗として終了した。ログは `test-reports/stress-guard-tests.log` と `guard-e2e.json.logs/`。いずれも cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行。監視は約１秒間隔、I/O 指標は10秒平均であり、急激な負荷や I/O の停止を防ぐ保証はない。現在のユーザー cgroup では I/O 帯域制限を設定できないため、物理 RAM 約58.5 GiB を超える巨大 PNG の再試験は今回実行していない。次は十分な I/O 制御と対象実機を確保して受入を進める。

- Windows GNU 向け core の現行単体テストをクロスビルドし、Proton Wine 11.0 で `codecs::decode::tests` の６件が成功した。通常 PNG の行間、Adam7 のパス、baseline／progressive JPEG の行出力と progressive JPEG の係数アクセス、WebP の入力ブロック・出力行での中止を含み、該当テストの一時ファイル回収も確認した。`test-reports/windows-core-cancel-build.log` と `wine-native-codec-cancel.log` に記録。隔離 Wine prefix、cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行し、終了後に prefix と wineserver を回収した。Wine は実機ではなく、CLI の CTRL_BREAK_EVENT や Windows 11 実機での中止は未検証。次は対象実機を確認する。

- 行列／トーンカーブ方式の sRGB ICC で、色判定に直接使わないタグが範囲外でも sRGB と判定され得る問題を修正した。行列型・LUT 型の共通検査で全タグの範囲、最小８バイト、タグ表への重なりと署名重複を検査し、異なる署名の同一データ共有は許可する。範囲外・表内参照・短いタグ・署名重複を単体試験に追加し、説明タグを壊した実 sRGB を PNG／JPEG／WebP に埋め込んで描画・サムネイルの警告と画素を確認した。Linux core 単体61件成功・２件除外、Rust workspace Clippy・rustfmt、Linux CLI、Windows クロスビルドと Wine 補助試験、Android 14 x86_64 エミュレーターの JNI 29件が成功。ログは `test-reports/linux-invalid-icc-tag.log`、`wine-invalid-icc-tag.log`、`android-invalid-icc-tag.log`。CLI は cgroup 512 MiB、Wine は 1 GiB、エミュレーターは 8 GiB、Gradle は 3 GiB、スワップ禁止・CPU 上限・時間上限で実行し、Wine とエミュレーターを停止した。Android arm64 と Windows 実機、全種類の不正 ICC は未検証。次は対象環境の受入を進める。

- 行列型 ICC がヘッダーの主バージョンとプロファイルクラスを検査せず、デバイスリンクなどを sRGB と誤認し得る問題を修正した。主バージョン２／４と入力・表示・出力・色空間クラスを対象とし、デバイスリンク、抽象、名前付き色、未知クラスや未対応バージョンは警告する。Linux core 単体62件成功・２件除外、Clippy・rustfmt が成功。実 sRGB のクラスまたはバージョンを変更した PNG／JPEG／WebP の描画・サムネイルで警告と画素を確認し、Linux CLI、Windows 向け CLI の Wine 補助試験、Android 14 x86_64 JNI 29件が成功。ログは `test-reports/linux-icc-header.log`、`wine-icc-header.log`、`android-icc-header.log`。cgroup のメモリ・CPU 上限、スワップ禁止と時間上限を設定し、Wine とエミュレーターを停止した。Windows・Android arm64 実機は未検証。次は残る対象環境を確認する。

- Android 16／API 36 の x86_64 エミュレーターで NativeRenderTest の既定29件が成功した。ICC・合成 HDR・各形式、Exif、描画、サムネイル、中止などを含む。外部実 HDR サンプルは別途明示指定が必要で今回の29件には含まれない。ログは `test-reports/android-api36-native.log` と `android-api36-emulator.log`。エミュレーターは cgroup 8 GiB・CPU ２コア、Gradle は 3 GiB・CPU １コア、スワップ禁止・時間上限で実行し、試験後にエミュレーターを停止した。x86_64 エミュレーターは Android arm64 実機の代替ではなく、Windows 実機も未検証。次は対象実機の受入を進める。

- 最小対応 Android 8.0／API 26 の Google APIs x86_64 システムイメージを既存の承認済み SDK ライセンスを使って ext4 の一時 SDK に取得し、隔離 AVD で NativeRenderTest の既定29件が成功した。ICC・HDR 警告、各形式、Exif、描画・サムネイルと中止を含む。API 29 以下の Bitmap API に可逆 WebP エンコード指定がないため、該当するデコード途中中止試験の入力は非可逆 WebP のみ。最初は AVD が既存 SDK を参照して起動できず、一時 AVD のパスを修正して再起動した。ログは `test-reports/android-api26-emulator.log`、`android-api26-emulator-v2.log`、`android-api26-native.log`。エミュレーターは cgroup 6 GiB・CPU ２コア、Gradle は 3 GiB・CPU １コア、スワップ禁止・時間上限で実行し、終了後に一時 SDK と AVD を削除した。x86_64 エミュレーターは Android arm64 実機や Windows 実機の代替ではない。次は対象実機と API 29 以下の可逆 WebP 中止入力を確認する。

- API 29 以下の WebP デコード途中中止試験に可逆入力を追加した。Bitmap の PNG から製品 renderer の品質100で可逆 WebP を生成し、非可逆入力と共に RIFF の画像チャンクで方式を確認した上で、描画・サムネイルの中止、出力非公開と作業領域回収を検査する。Android 8.0／API 26 と Android 14／API 34 の x86_64 エミュレーターで NativeRenderTest 各29件が成功。API 34 の初回は先頭40バイトに画像チャンクがあると仮定した試験側の判定が失敗し、チャンクを順に読むよう修正して両 API で再試験した。ログは `test-reports/android-api26-lossless.log`、`android-api26-lossless-v2.log`、`android-webp-lossless-api34.log`、`android-webp-lossless-api34-v2.log`。エミュレーターと Gradle はメモリ・CPU 上限、スワップ禁止・時間上限で実行し、一時 SDK と AVD を回収した。可逆入力は製品側で生成したものであり独立エンコーダーによる大画像試験ではない。Android arm64 実機は未検証。次は実機を含む残る受入を確認する。

- Windows の協調中止試験で、CLI が最初の進捗を出さない場合に無期限待ちとなる問題を修正した。進捗待ちを30秒に制限し、タイムアウト時に子を終了・回収する。進捗を出さない子のタイムアウトテストと既存の CTRL_C 描画・サムネイル試験は Proton Wine 11.0 で成功し、Windows クロスビルド、対象 Clippy、rustfmt も成功。ログは `test-reports/wine-progress-timeout.log`。Wine は隔離 prefix、cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行した。Windows 実機で再現するための実行手順を README に追加したが、CTRL_BREAK_EVENT と CTRL_C_EVENT の Windows 11 実機受入は未実施。次は実機で実行する。

- ICC 検査と Windows 協調中止試験の変更後、Linux の Rust workspace 既定テストを再実行し、23スイート142件成功・失敗０件・大容量／計測用３件除外となった。workspace の全ターゲット・全 feature Clippy と rustfmt の確認も成功。ログは `test-reports/rust-workspace-current.log` と `rust-clippy-current.log`。試験は cgroup 3 GiB、Clippy は 2 GiB、いずれもスワップ禁止・CPU １コア・時間上限で実行した。除外項目と Windows・Android 実機の受入はこの結果に含まれない。次は対象実機と残る巨大画像条件を確認する。

- 最新の ICC 検査を含む Windows GNU 向け Rust core と CLI のテストを再クロスビルドし、Proton Wine 11.0 で core 13スイート107件と CLI 統合４スイート23件が成功した。core の大容量２件は既定で除外。CLI の `windows_cancel` は既知の Wine 上の CTRL_BREAK_EVENT 失敗を含むため一括試験から除外し、別に記録した CTRL_C と進捗待ちの結果を維持する。ログは `test-reports/wine-core-current.log` と `wine-cli-current.log`、成果物一覧は `windows-core-current-artifacts.jsonl` と `windows-cli-current-artifacts.jsonl`。隔離 Wine prefix、cgroup 1 GiB・スワップ禁止・CPU １コア・時間上限で実行し、終了後に prefix と wineserver を回収した。Windows 実機受入や除外テストの代替にはならない。次は対象実機を確認する。

- ICC v4 の D2B 検出範囲を調査した。ICC.1:2022 §8.10.2 は対応する D2B を A2B や行列より優先する一方、現在使用する moxcms 0.9.2 は D2B を評価しないため、単に無視すると色空間の誤認につながる。Little CMS 2.18 の sRGB→XYZ 変換を17³の D2B0／1／2 浮動小数点 CLUT に格納する独自試験入力と生成器を追加し、Pillow の Little CMS 2.14 で３意図の64標本が８ビット値では完全一致することを確認した。D2B1 の CLUT をゼロ化すると、元の行列がそのままでも赤が黒となり D2B 優先を確認。renderer はこの入力を PNG／JPEG／WebP の描画・サムネイルで警告し、標本上 sRGB 相当の入力を無警告にできないことを確認した。最初の33³版は Pillow の PNG ICC 展開上限を超え、17³版で再試験した。`test-reports/linux-srgb-d2b-limit.log` と `linux-srgb-d2b-limit-v2.log` に記録。対象単体試験・core Clippy・rustfmt が成功。D2B の実装・安全な資源制限・中止・Android／Windows への配布と各対象での検証は未完了。次はこの未達の解消方法を実装・検証する。

- D2B 対応の土台として、ICC MPE の３入力・３出力、単一浮動小数点 CLUT の検査・補間をテスト専用コードに追加した。長さ・オフセット・格子サイズ・有限値・4 MiB 上限を検査し、CLUT 読取中の中止も確認する。Little CMS 生成試料の64標本を独立計算の sRGB→D50 XYZ と比較し、切詰め・不正形状・NaN・事前中止も確認した。対象２試験、core Clippy、rustfmt が成功。Clippy 初回は固定長 chunks の警告で失敗し修正後に再実行した。これは単一 CLUT の検証だけで、曲線・行列・複数要素、D2B の意図ごとの優先順位、色判定への接続と対象環境の検証は未完了。製品では D2B を引き続き警告する。次は残りの MPE 処理と比較・中止の接続を進める。

- D2B のうち ICC v4・XYZ PCS で３意図すべてが単一の３入力３出力浮動小数点 CLUT となる構成を、製品の sRGB 判定に接続した。CLUT の有限値・範囲・4 MiB 上限を検査し、四面体補間した D50 XYZ を sRGB に換算して各意図の64標本を比較する。D2B1 の変換をゼロ化した試料、意図の欠落、未対応要素、NaN、切詰めと中止は拒否または中断する。Linux CLI、Android 14 x86_64 JNI、Windows CLI の Wine 補助試験で、試料の警告なしと変換を変えた試料の警告、PNG／JPEG／WebP の画素を確認。Linux workspace 既定146件成功・３件除外、Clippy・rustfmt、Android JNI 29件、Windows クロスビルドが成功。ログは `test-reports/linux-d2b-clut.log`、`android-d2b-clut.log`、`wine-d2b-clut.log`、`rust-workspace-d2b-clut.log`。cgroup のメモリ・CPU 上限、スワップ禁止・時間上限を使用しエミュレーターと Wine を停止した。D2B の曲線・行列・複数要素、代替タグ、Lab PCS や Windows・Android arm64 実機は未対応・未検証。次は残る D2B の構造と対象環境を進める。

- D2B の MPE 評価を、３入力３出力の浮動小数点 CLUT と行列を組み合わせた複数要素へ拡張した。各意図につき要素数50・合計4 MiB を上限とし、オフセット、サイズ、行列の有限値と中止を確認する。Little CMS で CLUT 後に単位行列を持つ sRGB 試料を生成し、別バージョンの Little CMS で64標本と D2B 優先を確認。行列の変更、NaN と範囲外オフセットは警告する。Linux CLI と Windows CLI の Wine 補助試験で各12組合せ、Android 14 x86_64 JNI 29件、ICC 単体23件、Clippy・rustfmt が成功。ログは `test-reports/linux-d2b-matrix.log`、`wine-d2b-matrix.log`、`android-d2b-matrix.log`。cgroup のメモリ・CPU 上限、スワップ禁止・時間上限を使い、一時エミュレーターと Wine を停止した。曲線・代替タグ・Lab PCS と Android arm64・Windows 実機は未対応または未検証。次は残る要素と対象環境を進める。

- sRGB の LUT 判定について、赤・緑・青・グレー各16段階（0、17、…、255）の64パターンを使う既存実装と仕様を再確認した。黒は重複し、標本外の色差は見逃し得る。Linux で ICC 関連単体試験23件が成功。次は未対応 ICC 形式と対象環境の検証を進める。

- D2B の曲線集合について、数式３種類と標本区間を順に評価する処理を追加。１曲線256区間、要素合計4 MiBの上限、不正値と中止を検査する。Little CMS で生成済み CLUT に独立生成した曲線を追加し、Little CMS による64標本・３意図と D2B 優先を確認。Linux core ライブラリ試験70件成功・２件除外（ICC 関連26件を含む）、曲線を含む CLI の PNG／JPEG／WebP 描画・サムネイル12件、core Clippy と rustfmt が成功。Windows クロスビルドは成功したが、Wine の補助試験は資源制限用 `systemd-run --user` がユーザーバスへのアクセスを拒否され開始できなかった。Android・Windows の実行と実機は未検証。次は対象別試験と意図代替・Lab PCS を進める。

- ICC.1:2022 §8.10.2 の優先順位に従い、一部の D2B がない場合も残りの D2B と下位 A2B／行列を比較するようにした。下位変換の全意図を保守的に検査するため、D2B に上書きされる A2B が異なる場合は警告し得る。D2B1 を除いた試料で Little CMS が行列にフォールバックし、行列変更により赤が変化することを確認。Linux の ICC 関連単体26件と PNG／JPEG／WebP の描画・サムネイル12件が成功。Android／Windows の検証、Lab PCS は未了。次はそれらの検証と未対応形式に進む。

- ICC.1:2022 の浮動小数点 Lab PCS を D50 XYZ に変換して D2B を判定する処理を追加した。既存の sRGB→XYZ CLUT の節点を Lab に変換した独自試料は、Little CMS の３意図・64標本で最大１階調差。改変試料と共に Linux CLI の PNG／JPEG／WebP 描画・サムネイル12件、ICC 単体27件、core Clippy・rustfmt が成功。Windows クロスビルドと Wine 補助試験の同じ12件も成功。Wine はメモリ 1 GiB・スワップ禁止・CPU １コア・時間120秒の上限で実行し、試験用プロセスとプロファイルを回収した。Android・Windows 実機は未検証。次は各対象と未対応要素を検証する。

- 曲線集合・Lab PCS・D2B 欠落時の行列フォールバックを含む ICC の正常／改変６種類を PNG／JPEG／WebP の小画像18点に埋め込み、既存の Android JNI 描画・サムネイル試験へ追加した。Android 14 x86_64 エミュレーターで NativeRenderTest 29件が成功し、追加分36組合せの警告と画素を確認した。Windows クロスビルドの Wine 補助試験でも曲線・フォールバックの24組合せが成功。エミュレーターは 8 GiB・CPU２コア、Gradle は 3 GiB・CPU１コア、Wine は 1 GiB・CPU１コア、各スワップ禁止と時間上限で実行し、エミュレーターと Wine を停止した。Android arm64・Windows 実機は未検証。次は残る実機検証と未対応 ICC 要素を進める。

- D2B のない意図だけで下位 A2B を比較するよう変更した。意図０・２の D2B が異なる A2B0 を上書きし、意図１は A2B1 を使う試料を追加。Little CMS の３意図・64標本と、A2B1 改変が意図１のみを変えることを確認し、Linux CLI の３形式・描画／サムネイル12組合せ、ICC 関連28件、core Clippy が成功。Android・Windows は未検証。次は各対象で確認する。

- 意図別 D2B／A2B 混在の正常・改変 ICC を各３形式の試験画像へ追加した。Android 14 x86_64 の NativeRenderTest 29件が成功し、両試料の描画・サムネイル12組合せの警告と画素を確認。Windows クロスビルドと Wine 補助試験の12組合せも成功した。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し、エミュレーターと Wine を停止した。Android arm64・Windows 実機は未検証。次は残る実機と未対応要素を進める。

- PNG の HDR 拡張を調査し、Skia の私有 `gmAP`／`gdAT` と PNG WG が提案中の `gMAP`／`gDAT` を IDAT の前後で検出し警告するようにした。内容は読み込まずチャンクを範囲確認して飛ばす。Linux の色メタデータ単体試験２件（４識別子の前後配置とサムネイル警告・画素を含む）と core Clippy が成功。CLI／JNI・各対象と実画像は未検証。次はそれらを検証する。

- PNG gain map の４識別子を IDAT の前後に置いた８画像と通常 PNG の対照を追加。Linux CLI と Windows Wine で各18組合せ、Android 14 x86_64 JNI の描画・サムネイルを含む NativeRenderTest 29件が成功し、警告文と画素を確認した。エミュレーターは 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し、エミュレーターと Wine を停止した。合成チャンクは実 gain map ではなく、実画像と Android arm64・Windows 実機は未検証。次はそれらを確認する。

- Skia 公開の実 PNG gain map（128×128、1,059 bytes、`gmAP` と PNG 内包 `gdAT` を含む）を取得し、Linux CLI・Windows Wine・Android 14 x86_64 JNI の描画とサムネイルで HDR 警告と基底画像を確認した。描画の全画素は Pillow の色変換なし値と成分差２以内。Android の実画像試験を任意指定で再実行できるようにし、NativeRenderTest 30件が成功。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し停止した。実画像１点のみで HDR 再現、Android arm64・Windows 実機は未検証。次は残る実機と他の実画像を検証する。

- ICC と PNG HDR の変更後、Linux で Rust workspace の既定テストを再実行し、23スイート152件成功・３件除外。除外は指定 JPEG の大規模走査、2 GiB 超の疎ファイル、4 GB タイル書込み。workspace 全対象・全 feature の Clippy と rustfmt も成功。テスト・Clippy は各 3 GiB・CPU１コア・スワップ禁止・時間上限で実行し、`test-reports/rust-workspace-post-hdr.log` と `test-reports/rust-clippy-post-hdr.log` に記録した。巨大画像と Windows／Android 実機の受入は未検証。次は残る対象環境と大容量受入を確認する。

- Linux ext4 の疎タイル試験を実行し、論理サイズ 2,147,500,032 bytes・実割当 4,096 bytes で 2 GiB 超位置の４バイト読書きと作業ファイルの回収を確認した。試験に確保量の表示と 1 MiB 未満の検査を追加し、512 MiB・CPU１コア・スワップ禁止・時間上限で実行した。ログは `test-reports/sparse-tile-post-hdr.log`。core Clippy と rustfmt も成功。この試験は全画素を持つ巨大画像の描画ではない。次は実機と残る巨大画像の受入を確認する。

- ICC の曲線分岐点が同値でもよいという仕様に合わせ、到達しない幅ゼロの数式区間を許容した。幅ゼロの標本区間は引き続き判定不能とする。同値分岐点を持つ試料は Little CMS の３意図・64標本で完全一致し、使用される数式の改変例と合わせ Linux CLI の PNG／JPEG／WebP 描画・サムネイル12件、ICC 関連30件、core Clippy・rustfmt が成功。Android・Windows は未検証。次は各対象で確認する。

- 同値分岐点を持つ D2B の正常・改変 ICC を３形式へ埋め込み、Android 14 x86_64 の NativeRenderTest 29件と Windows 向け CLI の Wine 補助試験12組合せで警告・画素を確認した。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し、エミュレーターと Wine を停止した。Android arm64・Windows 実機は未検証。次は残る実機と未対応の曲線形式を確認する。

- D2B の行列と曲線集合を最大16中間チャンネルに拡張し、各要素の入出力数と最終３チャンネルを検査するようにした。３→４行列・４曲線・４→３行列・CLUT の独自試料は Little CMS の３意図・64標本で完全一致。改変行列と接続不正も検査し、Linux CLI ３形式の描画／サムネイル12件、ICC 単体31件、core Clippy・rustfmt が成功。CLUT 自体は３入力３出力に限定され、Android・Windows は未検証。次は残る CLUT 次元と各対象を確認する。

- D2B の CLUT を最大16入力・16出力に拡張し、３次元は四面体、他の次元は線形で補間するようにした。１・２次元の線形補間と、４次元の非線形試料を検査。独自４次元 sRGB CLUT は Little CMS の３意図・64標本で一致し、改変試料は Linux CLI の３形式・描画／サムネイルで警告された。関連単体試験、core Clippy・rustfmt が成功。５〜16次元、最悪時の資源と中止、Android・Windows は未検証。次はこれらを確認する。

- 多次元 CLUT の補間再帰中にも中止を確認し、中止を呼出し元へ伝播するようにした。16入力・15出力、約 3.75 MiB の表で２入力の積の補間値と257回目の再帰での中止を単体検証。Linux の 512 MiB・CPU１コア・スワップ禁止下で１標本約54.6 ms、試験コマンド全体の最大 RSS 25,856 KiB、ICC 単体34件・core Clippy・rustfmt が成功。ログは `test-reports/icc-16d-clut-v2.log`。１標本の値で全プロファイル・対象機器の性能を代表せず、５〜15次元と Android・Windows は未検証。次は残る次元と各対象を確認する。

- 多次元 CLUT の５〜15入力について、先頭と末尾の積・末尾３次元の四面体補間を独立した式と照合した。４次元 CLUT と中間４チャンネルの正常・改変４試料を PNG／JPEG／WebP に埋め込み、Android 14 x86_64 JNI の NativeRenderTest 29件と Windows Wine の描画・サムネイル24組合せが成功。core Clippy も成功。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し停止した。全ての格子や Android arm64・Windows 実機は未検証。次は残る実機受入を確認する。

- Apple 公開資料と Skia の XMP 実装を再確認し、一次画像に現れる HDR 名前空間と補助画像識別子は検出済みと確認。補助画像だけにある場合は MPF 参照先を解析しないため未検出のまま。多次元 CLUT では重み０の枝を省き、16次元の全ゼロ格子点は14回の再帰訪問で評価できるようにした。Linux で ICC 単体35件、４次元 ICC の CLI 12組合せ、core Clippy が成功。512 MiB・CPU１コアの16次元試験では中点１標本約56 ms、ログ `test-reports/icc-16d-endpoint.log`。Android・Windows での最終変更と実機は未検証。次は各対象を確認する。

- 多次元 CLUT の重み０の枝の省略後、Android 14 x86_64 JNI の NativeRenderTest 29件と、Windows CLI の Wine 補助試験12組合せで正常・改変 ICC の警告と画素を再確認した。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し停止した。Android arm64・Windows 実機は未検証。次は残る実機と巨大画像受入を確認する。

- 同一分岐点による幅ゼロの標本区間を許容し、次の標本区間の暗黙点に境界を含む最初の区間の値を使うよう修正した。空の標本区間と次の標本区間を持つ試料は Little CMS の３意図・64標本で一致。改変試料と Linux CLI の PNG／JPEG／WebP 描画・サムネイル12組合せ、ICC 単体37件、core Clippy・rustfmt が成功。Android・Windows は未検証。次は各対象を確認する。

- 同値分岐点を持つ標本曲線の正常・改変 ICC を３形式へ埋め込み、Android 14 x86_64 JNI の NativeRenderTest 29件と Windows Wine の描画・サムネイル12組合せで警告と画素を確認した。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、Wine 1 GiB・CPU１コア、スワップ禁止・時間上限で実行し停止した。Android arm64・Windows 実機は未検証。次は残る実機と巨大画像の受入を確認する。

- ICC 多次元補間・同値分岐点の最終変更後、Linux の Rust workspace 既定試験を再実行し、23スイート161件成功・３件除外。除外は指定 JPEG の大規模走査、2 GiB 超疎タイル、4 GB タイル書込み。全ターゲット・全 feature の Clippy と rustfmt も成功。テスト・Clippy は各 3 GiB・CPU１コア・スワップ禁止・時間上限で実行し、`test-reports/rust-workspace-final-icc.log` と `test-reports/rust-clippy-final-icc.log` に記録した。大容量試験と Android arm64・Windows 実機はこの再試験に含まれない。次は残る対象環境と大容量受入を確認する。

- Little CMS 2.14 の独立した浮動小数点 CLUT 評価で、１・２・３・４・５・８・12・15入力それぞれ４点、合計32点の期待値を生成し、Linux の Rust 補間と照合した。端点と範囲外入力も含む。Windows クロスビルドの core 単体を Wine で補助実行し、同照合を含む多次元 CLUT ４件が成功。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止した。core Clippy と rustfmt も成功。Little CMS 2.14 は16入力を実装しないため別の期待式で検査しており、Android arm64・Windows 実機は未検証。次は残る対象環境の受入を確認する。

- 多次元 D2B と PNG gain map 検出の変更後、Android 16／API 36 x86_64 エミュレーターで NativeRenderTest の既定29件を再実行し成功した。ICC、HDR、描画・サムネイル、中止を含む。エミュレーター 8 GiB・CPU２コア、Gradle 3 GiB・CPU１コア、スワップ禁止・時間上限を設定し、試験後に停止した。外部の実 HDR 試料はこの既定試験に含まれず、Android arm64 実機は未検証。次は実機と残る P0 の受入を確認する。

- P0 の実機受入環境を再確認したが、`adb devices -l` に Android 端末はなく、`virsh list --all` に利用可能な仮想マシンもなかった。後者は仮想マシンが実機を代替できることを意味しない。Windows 11 実機の CTRL_C／CTRL_BREAK と巨大画像、Android arm64 実機の JNI と巨大画像は未実施のまま。次は対象実機に接続し、自動試験計画の条件・ログ・資源測定を実行する。

- 最新の Windows 向け Rust core 単体テストをクロスビルドし、Wine で82件成功・疎ファイル１件除外を確認した。D2B の多次元・同値分岐点などを含む。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止した。ログは `test-reports/wine-core-final.log`。Windows 実機と CLI の協調中止、Android arm64 実機の受入は未検証。次は実機で自動試験計画を実行する。

- 最新の Windows 向け CLI 統合試験をクロスビルドし、Wine で引数・描画・文字境界・文字描画の４スイート23件が成功した。既知の実機検証が必要なコンソール中止スイートは除外した。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止。ログは `test-reports/wine-cli-final.log`。Windows 実機、Android arm64 実機の P0 受入は未検証。次は実機で指定された中止・巨大画像などを確認する。

- 最新 Windows CLI の CTRL_C_EVENT による描画・サムネイル中止を Wine で再確認した。非端末での２回は終了コード101となりテスト結果を出力しなかった。疑似端末 `script -e` を使用した再試験では１件成功、未完成出力の非公開と回収を確認。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止した。ログは `test-reports/wine-ctrl-c-final.log` と `test-reports/wine-ctrl-c-final-pty.log`。非端末での失敗原因と Windows 実機での CTRL_C／CTRL_BREAK は未確認。次は Windows 実機で各コンソール条件を検証する。

- Windows 中止試験に任意の永続トレースを追加し、Wine 非端末の失敗が描画後のコンソール切離しに続くサムネイル子プロセス起動時の無効ハンドルと判明。子の標準入力を NUL に指定したところ、非端末・疑似端末とも CTRL_C による描画／サムネイル中止と回収が成功した。非端末では通常の試験結果表示は消えるが終了コード０とトレースで両処理の成功を確認。Windows 向け Clippy と rustfmt が成功。ログは `test-reports/wine-no-tty-trace.log`、`wine-no-tty-trace-v2.log`、`wine-tty-run-v2.log`。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行した。Windows 実機と CTRL_BREAK は未検証。次は非端末の結果表示と実機を確認する。

- Windows 中止試験のコンソール切替で、非端末のリダイレクト済み標準ハンドルを復元するようにした。元がコンソールのハンドルは切離し後に無効となるため復元せず、再接続時のものを使う。Wine の非端末と疑似端末それぞれで CTRL_C による描画・サムネイル中止と試験結果表示が成功。非端末の結果・詳細は `test-reports/wine-no-tty-final-output.log` と `wine-no-tty-final-trace.log`、疑似端末は `wine-tty-restore-v2-output.log`。各 1 GiB・CPU１コア・スワップ禁止・時間上限、Windows 向け Clippy と rustfmt も成功。Windows 実機と CTRL_BREAK は未検証。次は実機で確認する。

- Wine の CTRL_BREAK 補助試験を永続トレース付きで再実行。描画の進捗と送信 API 成功後、30秒以内に停止せず失敗した。独立 Windows API 試験でも子ハンドラーが通知されなかった既存結果と一致するが、Windows 実機での原因や合否は未確定。失敗時に試験用ディレクトリが残らないよう後片付けガードを追加し、疑似失敗時の回収と CTRL_C 正常試験を Wine で確認。Windows 向け Clippy・rustfmt が成功。診断ログは `test-reports/wine-break-diagnostic-trace.log` と `wine-break-diagnostic-output.log`。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止した。次は Windows 実機で両イベントと回収を確認する。

- Wine の CTRL_BREAK 補助試験を後片付けガード追加後に再実行し、送信後30秒で停止せず失敗する実際のケースで、試験が作成したディレクトリを回収することをトレースとファイル一覧で確認した。中止自体は失敗であり、製品の Windows 実機挙動は未確認。テストに回収成功のトレースを追加し、Windows 向け Clippy・rustfmt が成功。Wine は 1 GiB・CPU１コア・スワップ禁止・時間上限で実行し停止。ログは `test-reports/wine-break-cleanup-trace.log` と `wine-break-cleanup-output.log`。次は Windows 実機で中止と回収を検証する。

## 未完了・次の作業

- `docs/自動試験項目.md` の P1 試験項目を `docs/自動試験計画.md` の P1 節へ統合し、旧ファイルを削除して PLAN.md の参照を更新した。過去の作業記録にある旧ファイル名は当時の記録として残した。文書のみの変更で試験は行っていない。
- PLAN.md の P1 から、`docs/layout.md` と `docs/自動試験項目.md` に記載済みの仕様・試験説明と実装済みの記述を整理し、設定 UI、Android 保存、保存先の排他確保、プレビュー品質の未完了作業を残した。文書のみの変更で試験は行っていない。
- Android 計測テストのアセット追加を非推奨の `srcDir` から `directories.add` に変更した。Gradle のタスク設定とアセット結合が成功し、共有の試験画像が結合先に含まれることと対象の警告が出ないことを確認した。
- P1 の再確認として、全体サイズ制限による縮小時に二重外枠・セル余白・画像が同じ倍率で描かれることを、Linux CLI で独立した８画素の期待値と照合した。JUnit 4 に切り替えた Android ホスト共通試験と Desktop 共通試験、および CLI 描画結合試験が成功した。
- AGP のホスト・計測テストを JUnit 4 に統一した。Kotest の `io.kotest.runner.junit4.FreeSpec` が Runner 指定を継承するため、Android 計測テストから `@RunWith` と JUnit の import を除去した。共通テストはプラットフォーム別の FreeSpec 基底クラスで Android では JUnit 4、Desktop では従来の Kotest を使う。Android ホスト43件、Android アプリのホスト１件、Desktop 44件が成功。Android 14 x86_64 エミュレーターで `@RunWith` のない計測テスト４件が自動検出され成功した。エミュレーターは読み取り専用・メモリ 7 GiB 上限・スワップ禁止・CPU２コア相当で実行し停止した。
- common の Android ターゲットで `withHostTest` を有効にし、Kotest の JUnit 5 ランナーを設定した。Android ホスト JVM で共通テスト43件が成功し、ホストテスト未有効の警告が出ないことを確認した。実行コマンドを README.md に追加した。
- P1 レイアウトエンジンの最終確認として、共通の単体試験44件と Desktop の CLI・取込み結合試験９件が成功した。最新コードの Android 14 x86_64 JNI 計測試験２件も成功。決定済み仕様を `docs/layout.md`、追加試験を `docs/自動試験項目.md` に記載した。設定 UI・Android 保存経路・Windows／Android arm64 実機受入は後続フェーズの未完了項目として保持する。
- 描画要求の 1 MiB 上限とパスの UTF-8 4096 バイト上限を KMP 側でも検査するようにし、非 ASCII・JSON エスケープ時の上限試験を追加した。共通全単体試験、Linux CLI の PNG／JPEG／WebP 小画像試験が成功。最新 APK で Android 14 x86_64 エミュレーターのレイアウト・取込み設定試験２件を再実行し成功、読み取り専用・スワップ禁止・メモリ 7 GiB 上限・CPU２コア相当の端末は停止した。
- Desktop の実際の保存経路で空行・空列の最低寸法とセル内中央配置を画素まで確認し、サイズ制限の異なる縦横比・目標値の組合せを共通試験で確認した。Linux CLI を経由する PNG／JPEG／WebP の出力形式・品質指定も小画像で試験した。Desktop の保存経路試験はメモリ上限 3 GiB・スワップ禁止・CPU 1.5 コア相当で実行。
- 保存済み表がない場合の出力形式・品質を `AppPref` のスナップショットから作り、既存表は保存済み値を保持するよう Android／Desktop に接続した。共通単体試験と Desktop の画像取込み・再読込、CLI 小画像の結合試験が成功し、Android 14 x86_64 エミュレーターで変更後の JNI・取込み試験２件を再実行して成功した。エミュレーターは読み取り専用、スワップ禁止、メモリ上限 7 GiB・CPU２コア相当で実行し、終了した。
- Android 14 x86_64 の読み取り専用エミュレーターで `LayoutRenderTest` の２件が成功した。共通レイアウトから JNI へ渡した半透明・二重外枠と画像の画素、画像取込み時の既定設定コピーと再読込を確認した。APK は Gradle １ワーカー・メモリ 3 GiB でビルド。エミュレーターは最初の 4 GiB 上限で起動後に終了し、再試験はスワップ禁止・CPU２コア相当・メモリ上限を 6 GiB から 7 GiB に変更して実行し、試験後に停止した。Android arm64 および Windows 実機は未検証。
- P1 の描画要求を kotlinx.serialization の型付きプロトコルデータへ変換して JSON 化した。レイアウトの設定コピー・保存復元、複数結合の順序不変性、空行列・２枠、サイズ制限の縦横比組合せを共通試験で確認した。Linux CLI の小画像で不透明な２枠と半透明枠の合成を画素比較し、Desktop で取込み既定値のコピーと再読込を確認。Android JNI の同等の計測試験はコンパイル済みだが端末では未実行。後日 Android／Windows 実機と Android 保存への接続後に自動試験を行う。
- P1 レイアウトに結合セルの独立した等分と各行・列の最大値、空行／空列の最低寸法、セル余白の内側での中央配置、二重外枠、Float の論理座標を実装した。画像別制限後の寸法は小数を保持する。両アプリの画像取込み時に新規セル設定をコピーし、Desktop の保存に空行列の設定を渡す。`docs/layout.md` と自動試験計画を追加・更新し、共通全単体試験、Android／Desktop の Kotlin コンパイル、Linux CLI の小画像結合試験が成功。既存セルへの確認付き反映、Android 保存接続、他環境の描画・画素試験は未了。
- Android／Desktop の Koin に `AppPref` をシングルトン登録し、共通の `app` ストア名で各環境の `PrefStoreFactory` から取得するようにした。分離された `PrefStoreFactory` 型と Desktop の `DispatcherProvider` 引数にも起動設定・試験を合わせた。Desktop の DI 試験が成功し、Android アプリと計測試験の Kotlin コンパイルが成功。接続済み Android 端末がないため計測試験の実行は未了。
- 行高・列幅を個別に指定する設定は要件ではないと確認し、IDEA.md から当該記述と派生した「収める／埋める」等の配置提案を削除した。PLAN.md に、画像サイズ・画像ごとのサイズ制限・余白・結合と空行／空列の最低寸法から計算する方針を明記した。文書のみの変更で試験は行っていない。
- レイアウトの `Float` による丸め誤差が見た目の問題になる場合は、ユーザーが余白を調整する方針を PLAN.md に記載した。文書のみの変更で試験は行っていない。
- P1 のレイアウト計算は Kotlin の `Float` を使用し、巨大な座標での丸め誤差を許容する方針を確認した。PLAN.md の記述を揃えた。文書のみの変更で試験は行っていない。
- P1 の結合セルの寸法計算は、結合セルごとに独立して要求寸法を等分し、各行・列で空行列、非結合セル、各結合セルの要求値の最大を取る方針を確認した。既存寸法に対する不足分を配分する `IDEA.md` の記述を修正し、`PLAN.md` に処理順序に依存しないことを明記した。文書のみの変更で試験は行っていない。
- common の非推奨 Compose 依存アクセサーをバージョンカタログの直接指定に変更した。変更前の解決結果に合わせ foundation・resources は 1.12.2、Material 3 は 1.9.0 とした。Android 共通コードのコンパイルと Desktop の設定単体試験が成功し、対象の警告は出なくなった。別の Android Gradle 設定および `TabRow` の非推奨警告は残る。
- `AppPref` に言語・テーマ・プレビュー品質・空行列・利用統計、新規セルの余白・背景・サイズ制限、および出力形式・品質の既定項目を定義し、英語／日本語のタイトルと説明を追加した。設定の文言 ID は Compose の `StringResource` 型にした。移動済み `commonMain/java` と `commonTest/java` を Gradle の対象に接続し、設定の Desktop 単体試験と Android 共通コードのコンパイルが成功、両言語のリソースキーも一致した。プレビュー品質の選択肢・空行列サイズの初期値は暫定で、設定 UI・機能への接続、新規セルへのコピー、既存セルへの確認付き反映は未実装。
- `LogTag.Printer` を Android では Logcat、Desktop では日時付きの標準エラーに出力するよう実装し、各アプリの起動時に Koin 登録した。ログレベル・タグ・カテゴリ・例外の独立試験と Koin の取得確認が成功。本体の Android／Desktop 試験は編集中の `AppPref.kt` の `titleId` 引数不足でコンパイルできず、Android 実機／エミュレーターでの Logcat 出力と各アプリの DI 試験は未実施。設定コード完成後に再試験する。
- Compose Resources を common に導入し、現在の画面・画像選択・エラー表示に英語の既定文言と日本語訳を追加した。Rust の処理ログは原文のまま表示する。Desktop で英語フォールバック・日本語・引数付き文字列の試験が成功し、common の Android／Desktop、Android アプリと Android 計測試験の Kotlin コンパイルが成功。Desktop アプリのコンパイルは、編集中の `JvmPrefStore.kt` の未完成コードで停止した。Android の実機・エミュレーターでの言語表示と Desktop アプリの実行確認は未実施で、該当コードの完成後に再確認する。
- `PrefItemEnum` と `PrefItemNullableEnum` を追加し、enum 名で保存・復元する。列挙値は `enumEntries<T>()` で取得する。独立した一時プロジェクトでコンパイルと読み書き・null の動作を確認した。本体の Desktop 対象試験と Android コンパイルは、編集中の `AppPref.kt` の未完成コードにより実行できておらず、完成後に再試験する。
- Android と Desktop の起動時に `DispatcherProviderImpl` を `DispatcherProvider` として Koin に登録し、Desktop の起動クラス名も現在のパッケージに合わせた。Desktop の `Dispatchers.Main` 用に `kotlinx-coroutines-swing`、Android 用に `kotlinx-coroutines-android` を明示した。一時プロジェクトで共通実装の Koin 取得と Swing Main／Main.immediate／IO を確認した。プロジェクト本体のコンパイル・計測試験は、編集中の `PrefDelegate.kt` に同名クラスが２つあるため実行できていない。Desktop の `JvmPrefStore.kt` にも編集中の未完成コードがあるため、完了後に両アプリの試験を再実行する。
- Android アプリに `koin-android` を追加し、`App1` で `androidLogger`・`androidContext` と `PrefStore.Factory` のモジュールを登録した。`AndroidPrefStoreFactory` は渡された Context をそのまま保持し、適切な寿命の Context は呼び出し側が用意する。Android 14 x86_64 エミュレーターの計測テスト２件で、`applicationContext` の取得を許さない Context の利用と Koin 登録を確認した（`test-reports/android-pref-store-context.log`）。
- `PrefStore` の名前別ストアを Android の SharedPreferences と Desktop のストア別 JSON で実装し、各アプリ起動時に Koin の `PrefStore.Factory` を登録した。同名ストアの共有、監視、更新・削除・全消去、保存後の復元、同時更新と更新中例外を対象とする試験を追加した。`update` のブロックは `suspend set` を呼べるように変更した。両ターゲットのコンパイル、Desktop の対象試験２件、Android 14 x86_64 エミュレーターの計測試験１件が成功。Windows・Android arm64 実機は未検証。設定項目・画面への接続は今後行う。
- `commonMain` に Koin Core 4.2.2 を導入し、バージョンを Gradle カタログで管理する。Android／Desktop の compile classpath で依存解決を確認した。両ターゲットのコンパイルは既存の `SettingStore.kt` の `expect getSettingStore` に対応する `actual` がないため失敗しており、次にストアの実装と接続を行う。
- P1 の全体外枠は、全体背景の上に外枠１、さらにその内側に外枠２を描く順序と決め、PLAN.md に反映した。設定の具体的な保持方法は引き続き検討する。文書のみの変更で試験は実行していない。
- P0 を概ね実装済みとして整理し、複数環境での自動試験を他フェーズの実装後に行う方針に合わせて、次の着手単位と自動試験計画を更新した。実機やリリース候補の受入は未実施のまま保持する。文書のみの変更で試験は実行していない。
- P0 の実装済み仕様を [Rust レンダラー](docs/renderer.md) に補い、個別の検証項目と実施状況を [自動試験計画](docs/自動試験計画.md#p0-の試験と実施状況) に移した。PLAN.md には当時、Windows／Android 実機向け巨大画像試験環境の未完了作業を残した。チェック済み試験はリリース候補・実機の合格を意味しない。文書のみの変更で試験は実行していない。
- D2B の未対応要素・形式への対応範囲の強化を初回リリースの目標から外し、[PLAN.md の将来の課題](PLAN.md#将来の課題) に移した。現行対応の検証と判定不能時の警告は引き続き必要とし、[自動試験計画](docs/自動試験計画.md) も修正した。文書のみの変更で試験は実行していない。
- 現在の検出範囲外にある HDR 拡張の追加調査は初回リリースの目標から外し、[PLAN.md の将来の課題](PLAN.md#将来の課題) に移した。実装済みの検出範囲の試験と未検証の実機受入は引き続き必要とし、[自動試験計画](docs/自動試験計画.md) も修正した。文書のみの変更で試験は実行していない。
- Windows 11 と Android arm64 の実機は後日用意できるとの回答を受け、未実施の描画・ICC／HDR・中止・巨大画像・資源測定を [自動試験計画](docs/自動試験計画.md#後日実施する実機試験) に整理した。実機を用意できた時点で実行し、結果に基づき P0 の受入を判断する。今回の変更は文書のみで試験は実行していない。
- 実機受入の準備状況を再確認した。`adb devices -l` は接続なし、`virsh list --all` に利用可能な仮想マシンはなく、Windows 11 および Android arm64 実機での試験は実施できていない。次は実機へのアクセスが得られ次第、Windows の中止・各画像試験と Android JNI・巨大画像の受入を行う。
- D2B の中間 CLUT １〜16次元を持つ合成 PNG と CLI／JNI 試験を追加した。１・２次元は色の欠落を警告し、それ以上は追加の各次元が赤へ寄与する sRGB 変換と D2B1 の行列を変えた試料の警告を確認する。Linux CLI、Windows CLI の Wine 補助試験、Android 8／14／16 x86_64 JNI で各30試料の描画・サムネイルの警告と画素が一致し、JNI は各31件成功した（`test-reports/linux-d2b-dimensions.log`、`test-reports/wine-d2b-dimensions.log`、`test-reports/android-d2b-dimensions.log`、`test-reports/android-api26-d2b.log`、`test-reports/android36-d2b-dimensions.log`）。CLI 試験はメモリ 1 GiB・スワップ禁止・CPU １コア・時間制限付き。API 26 と API 36 のエミュレーターは 6 GiB・２コア、Gradle は 3 GiB・１コア、いずれもスワップ禁止・時間制限付きで実行し、API 26 の一時 SDK と AVD を回収した。最新の Linux Rust workspace 既定試験も 3 GiB・単一試験スレッド・スワップ禁止で成功し、workspace 全体の Clippy と rustfmt も成功した（`test-reports/rust-workspace-current.log`、`test-reports/rust-clippy-current.log`）。Windows／Android arm64 実機での受入は未了。
- PNG の未対応 ICC・HDR・判定不能 XMP が共存する場合に ICC や XMP の警告が隠れる問題を修正した。３警告と画素保持を Linux CLI、Android 14 x86_64 JNI、Wine の Windows CLI の描画・サムネイルで確認した（`test-reports/android-png-combined-warnings.log`、`test-reports/wine-png-combined-warnings.log`）。さらに未対応 `gAMA` や非 HDR `cICP` と gain map の共存で色警告が隠れる問題を修正し、Linux CLI と Wine の描画・サムネイルで両方を、Android 14 JNI で `gAMA` を確認した（`test-reports/wine-png-color-hdr.log`、`test-reports/android-png-color-hdr.log`）。Linux の core 単体84件・画像メタデータ統合２件、Clippy、rustfmt が成功し、Windows と Android 両 ABI のビルドも成功。実機での再確認は未了。
- PNG の XMP `iTXt` から Adobe／Apple gain map 識別子を検出するようにした。IDAT 前後の圧縮・非圧縮に対応し、入力と展開結果の累計を 4 MiB に制限する。破損・上限超過は判定不能として警告する。Linux の core 単体83件と CLI の描画・サムネイル、Android 14／16 x86_64 JNI の各30件が成功（Android 16 は `test-reports/android36-png-xmp.log`）。Windows CLI と Android 両 ABI のクロスビルドも成功した。Windows CLI の描画・サムネイルを Wine で補助確認し、XMP の圧縮有無・IDAT 前後・識別子の有無の全16組合せで警告と画素が一致した（`test-reports/wine-png-xmp.log`）。CRC 不正・不正圧縮・展開後上限超過の警告と画素も Linux CLI・Wine の Windows CLI・Android 14 JNI の描画とサムネイルで確認した（`test-reports/wine-png-xmp-errors.log`、`test-reports/android-png-xmp-errors.log`）。Wine はメモリ 1 GiB・スワップ禁止・CPU １コア・時間制限付きで実行し、一時環境を終了・削除した。Apple の２識別子、圧縮 XMP の展開上限と複数チャンクの累計上限は Linux の単体試験で追加確認し、Clippy・rustfmt も成功。Windows と Android arm64 実機は未検証。
- sRGB の RGB LUT 比較について、赤・緑・青・グレー各16段階の64パターンと許容差 2/255 が実装・仕様に反映済みであることを確認した。Linux の ICC 関連単体試験38件が成功した。標本外の色差は見逃し得るため、引き続き対象環境で検証する。
- [PLAN.md](PLAN.md) の P0〜P4 に従い、Exif ８方向、PNG／JPEG／WebP、透明、色空間警告、サイズ制限を対象経路ごとに検証する。色空間の検出範囲とセル表示の全対象での確認は未完了。
- 単発 CLI と Android JNI／Foreground Service を製品 UI に接続し、単一処理、編集禁止、進捗・警告・ログ、中止、終了・強制終了後の回収を検証する。
- 画像コピーの参照管理、削除失敗・異常終了後の回収、Desktop の取込み・保存、Android の代替ボリュームを仕上げる。システムピッカーやセル操作は実 UI でも確認する。
- タイル書込みの I/O 効率と、複数画像の LRU を含む総メモリ・ディスク予算を検証する。
- 現行 API で巨大画像を再試験し、コーデック内部を含むピークメモリ・一時ディスク・I/O を計測する。Windows 11・Android arm64 実機を含む全対象で、実施環境と未検証項目を記録する。
- Firebase 計測とプライバシー設定は仕様に記載された段階で、実装・オフライン動作・送信停止の検証は未了。
- 本文書は時系列の作業日誌から、現行試作・検証結果・未完了事項の章に整理した。今回の変更は文書のみで、ビルド・実行テストは行っていない。今後の作業結果も該当章に追記する。
- P2 の空行・空列の寸法設定を、行・列ごとの指定ではなく空セルの最低幅・最低高さの共通設定として IDEA.md、PLAN.md、docs/layout.md に明記した。文書のみの変更のためビルド・テストは未実施。次は P2 の設定 UI に接続する。
- フォント指定 UX とフォント選択 UI を P2 から PLAN.md の将来の課題へ移動した。文書のみの変更で試験は行っていない。次は初回リリース対象の P2 項目を進める。
- 保存プレビューは UI 指定サイズで生成し WebP 品質 90 に固定する方針を IDEA.md と PLAN.md に記載し、未使用のプレビュー品質設定と文言を削除した。`:common:compileKotlinDesktop --offline` は成功（既存の TabRow 非推奨警告あり）。プレビュー生成への接続は P2 で実施する。
- 保存ボタンの無効条件をプレビュー処理中・処理エラーとピッカー画像の取込み処理中として IDEA.md と PLAN.md に明記した。取込みエラー自体は保存を妨げない。文書のみの変更のため試験は未実施。次は P2 の UI に状態を接続する。
- Android の通知権限が拒否された場合は設定画面への導線を表示して保存操作を終了し、設定変更後は保存ボタンの再操作が必要であることを IDEA.md と PLAN.md に明記した。文書のみの変更で試験は未実施。次は P2 の権限確認と保存 UI に反映する。
- Room KMP 2.8.5、KSP と BundledSQLiteDriver を導入し、自動採番 ID・epoch milliseconds・エラー詳細を持つ保存失敗履歴 DB と DAO を追加。Android／Desktop の Koin に単一 DB を登録し、Room スキーマを生成した。Desktop の Koin・DB 永続化／再オープン／削除試験と Android／Desktop のコンパイル、Android 試験コードのコンパイルは成功。Android は接続端末がなく実行未検証。保存失敗時の記録と履歴画面への接続は P2 の残作業。
- P2 の検討結果を文書に整理し、複数選択モードへの TopBar からの移行と選択数 0 の維持、通常時の長押しメニューを明記した。解消した長押しの未決事項を削除し、セル操作・プレビュー・通知権限・失敗履歴の試験項目を追加した。文書のみの変更で実行試験は未実施。次は P2 の UI と試験を実装する。
- Desktop の画像ドラッグ移動という未指定の仕様を削除し、単一セルはセルメニュー、複数セルは複数選択メニューから移動する方針を IDEA.md・PLAN.md・自動試験計画に反映した。文書のみの変更で試験は未実施。次は P2 の移動 UI と試験を実装する。
- 複数選択の移動は移動先セルを上書きするという方針に合わせ、IDEA.md と自動試験計画の上書き禁止を修正した。文書のみの変更で試験は未実施。飛び地・重なり・結合セルの詳細を整理して移動 UI を実装する。
- セル移動時、移動先の上書き対象に選択範囲外の画像入りセルがある場合は直前に確認し、キャンセルでは表を変更しない仕様と試験項目を追加した。文書のみの変更で試験は未実施。次は P2 の移動操作と確認ダイアログを実装する。
- Android・Windows・Linux 向け Compose Multiplatform UI のデザイン、画面ごとの操作、アクセシビリティ、実装と実画面確認の指針を docs/デザインガイド.md に追加し、PLAN.md から参照した。文書のみの変更で実行試験は未実施。次は P2 の UI 実装と実画面確認に適用する。
- Android・JVM Desktop の Compose UI 設計、実装、視覚確認に使う `compose-multiplatform-design` Skill をユーザー用 Codex skills に作成した。Skill の形式検証は成功。次は P2 の UI 作業でプロジェクトのデザインガイドとともに適用する。
- P2 の共通セル移動モデルを追加。飛び地の相対配置、重なった移動の元データ保持、選択範囲外の上書き画像検出と、結合セルへの影響を避ける暫定拒否を実装した。共通 UI に複数選択の開始・選択・解除を追加し、選択数 0 を維持する。Desktop の対象単体試験と Android 共通コードのコンパイルは成功。移動 UI・永続化と結合セル対応は未接続。実画面・Android 実行・Windows 実機は未検証。
- Desktop の保存失敗を Room 失敗履歴へ日時・例外スタックトレース付きで記録するよう接続した。中止は失敗履歴に記録しない。存在しない保存先による失敗から DB 記録までの統合試験は成功。Android の保存サービスと履歴画面の接続は未了。
- 設定画面に空セルの最低幅・最低高さを追加し、非負整数の検証と Android／Desktop の共通設定ストアに接続した。両アプリの Kotlin コンパイルは成功。Compose リソース生成物不足で一度失敗したが、生成タスクを再実行後に成功した。Android 保存側の設定接続と実画面での確認は未了。
- セルメニュー／複数選択からの移動先選択、選択範囲外の画像上書き確認とキャンセル、通常セルの長押しメニューを共通 UI に追加し、Android／Desktop の表の永続化に接続した。保存直前に確認時のセル・結合が変わっていないことを検査する。Desktop の表保存・再読込と古い確認の拒否の試験、Android 試験のコンパイル、両アプリの Kotlin コンパイルが成功。結合セル移動、上書きで参照されなくなった管理コピーの回収、実画面・Android 端末での検証は未了。
- 結合セルの一部を選択すると結合全体を選択・移動し、移動先の結合を完全に覆う上書きは確認対象として処理し、部分的に壊す移動は拒否するよう変更した。空の結合セルへの画像追加も代表セルで受け付ける。共通モデルの試験と Android／Desktop の Kotlin コンパイルは成功。独立した Xvfb で Desktop の空表を撮影し、空セルの文字の余白と中央揃えを修正して再撮影・確認した。結合の実画面操作・上書き後の管理コピー回収・Android 実機は未検証。
- セル移動で上書きされた画像について、表の保存後に未参照の管理コピーとサムネイルを削除し、残る参照があれば保持する処理を両アプリに接続した。後片付けの失敗は表の保存失敗として扱わず警告する。Desktop の削除・共有参照保持と古い表の拒否の試験が成功し、Android 試験はコンパイル済み。Android 実行・異常終了後の回収は未検証。
- 保存プレビュー用に、最終レイアウトを UI 指定範囲内へ縮小して WebP 品質 90 の描画要求に変換する共通処理を追加した。縦横比、拡大しない場合、細長い画像の最低 1px を Desktop 単体試験で確認。CLI／JNI 生成、UI 表示、他対象での検証は未了。
- 保存タブの表示領域に合わせたプレビューを Desktop CLI と Android JNI に接続し、更新中表示・エラー表示・保存ボタンの抑止・処理開始時の表と設定のコピーを追加した。Desktop の小画像 CLI 描画・画像化・一時ファイル回収、Android 16 x86_64 エミュレーターで JNI プレビュー 1 件、取込み／保存タブからの自動プレビューを含む Activity 試験 5 件、および移動を含む repository 試験 6 件が成功した。Android arm64 と Windows 実機、広範な画素・UI 状態の試験は未了。
- Android Activity 試験で Compose Resources が APK に入らず起動時に失敗する問題を検出し、KMP Android ターゲットで androidResources を有効にして再試験を成功させた。仮想画面・エミュレーターで空表を確認し、Android の旧アクションバーによるタブの被覆とシステムバーの文字色を修正、再撮影して確認した。ダークテーマへの追従は未実装。
- Android 保存先アダプタに Pictures 相対パスの検証、MediaStore の pending 公開、中止時の削除、確定後の実際の名前・保存先取得を追加した。Android 16 x86_64 エミュレーターで小ファイルの公開、中止、同名衝突を試験。公開前に取得した名前が公開時の自動改名を反映しないことを試験で発見し、公開後に再取得して再試験に成功した。API 26–28 の公開方式、Service・保存 UI への接続は未検証・未実装。
- Android に単一ジョブを保持する Foreground Service を追加し、JNI 描画・進捗・協調中止・失敗履歴・MediaStore 公開の経路を実装した。Android 16 x86_64 エミュレーターで小画像の Service 経由の描画・公開と開始直後の中止・非公開を試験し成功。Service は保存 UI・権限確認への接続、画面再生成、失敗履歴・タイムアウト・Android arm64／API 26–28 の検証が未了。
- Android 保存 UI に Pictures 以下の相対フォルダ入力・保存・通知権限要求を接続し、処理中の進捗ダイアログと Service 中止を追加した。保存設定は表に保持する。Android 16 x86_64 エミュレーターで、取込み・プレビューから指定フォルダへの保存、権限拒否後は自動保存しないことと手動再保存、Service の成功・開始直後の中止・失敗時の Room 記録を試験して成功。API 26–28、Android arm64、Activity 再生成・長時間処理と履歴画面は未了。
- 保存画面に PNG／JPEG／WebP と品質・PNG 圧縮レベル、Android の Pictures 相対フォルダを追加し、保存時に表設定を使用するよう接続した。出力名・フォルダ・品質だけの変更ではプレビューを再描画しない。Android 16 x86_64 エミュレーターで WebP 保存と Activity 再生成後の形式・品質・フォルダ復元を確認。Desktop の UI 操作と Android arm64／API 26–28 は未検証。残りの保存設定と失敗履歴画面は未接続。
- Room の保存失敗履歴を共通 UI に表示し、詳細表示・削除、設定画面と保存失敗からの導線を追加した。Android 16 エミュレーターで失敗通知生成と履歴起動 Intent の試験に成功し、通知から表示された履歴ダイアログもスクリーンショットで確認した。通知を直接送る ActivityScenario 試験は履歴表示後の close が PAUSED のままタイムアウトしたため、通知生成と Intent 処理を分けて試験した。Desktop のスナックバー操作は未検証。
- Desktop を Gradle 実行時に正しい renderer を探索するよう修正し、保存ボタンを画面下に固定。小画像付き保存タブを Xvfb で再撮影し、プレビューと操作を確認した。Android／Desktop のライト・ダークテーマ切替と、Android のシステムバー色の追従を追加し、Android エミュレーターの明暗と設定画面を撮影して確認した。
- 管理サムネイルを両アプリで非同期に読み込んで共通の表に表示し、Desktop の試験画像で見た目を確認した。Android 実画面と結合セルの一体表示は引き続き未検証・未完成。

- 矩形セルの結合・解除と確認後の画像削除を共通モデル、UI、Android／Desktop の永続化に接続した。結合済みセルも範囲として扱い、保存後に未参照画像を回収する。共通モデル試験と Android 16 x86_64 repository 試験が成功。結合セルの一体表示と UI 操作の検証は未了。
- Desktop の保存進捗・中止ダイアログと開始直後の中止、結果のスナックバーを追加し、中止と失敗記録の試験が成功。Android の関連計測試験はまとめて 23 件中 22 件成功・権限試験 1 件スキップし、権限拒否の試験は別途単独でスキップなしの成功を確認した。Windows・Android arm64 実機は未検証。
- 設定画面に新規画像セルの四辺の余白を追加した。既定値は画像の取込み時にコピーし、既存セルを自動変更しない。Desktop 共通コードと Android アプリのコンパイルが成功。画面上の操作試験は未了。
- 直前に追加した新規セル余白の設定 UI は、既存セルへの反映確認が IDEA.md の必須仕様であることを再確認し、確認を実装するまで取り除いた。
- 結合セルのサムネイルを結合範囲全体の同じ座標で描画し、画像を行・列の区切りで分割して表示する。各表示行では結合画像の読込みを共有する。Desktop の Xvfb で 2×2 の４色画像と選択枠を確認し、Android 16 x86_64 エミュレーターでも同じ画素配置の計測試験が成功。横方向の仮想化、結合操作そのものの UI 試験、Windows と Android arm64 実機は未了。
- 表の初期化を確認付きで追加し、確認時の表が変わっていないことを検査してから画像・結合を消す。保存設定は保持し、未参照の管理コピーとサムネイルを回収する。Desktop の repository 試験と Xvfb での取消・確定・保存結果の確認が成功。Android の同等試験はコンパイル済みで実行は未了。
- セルごとの設定ダイアログと両アプリの保存経路を追加した。四辺余白、AARRGGBB 背景色、画像サイズ制限を検証して対象セルのみ変更し、警告と拡大可能なサムネイルを表示する。Desktop の repository 試験と Xvfb での余白編集・永続化、Android 16 x86_64 の repository 試験９件（初期化を含む）が成功。Android のダイアログ・ピンチ操作、既定値に戻す操作と一括編集は未検証・未実装。
- セルメニューと複数選択メニューに既定値へのリセットを追加した。確認時に既定値と表をコピーし、選択された画像セルの余白・背景色・サイズ制限を一括更新する。共通モデルと Desktop の保存試験、Desktop 仮想画面の単一セル操作、Android 16 x86_64 の repository 試験10件が成功。最初の Android 試験は表の内容が元に戻った場合も古いと判定する誤った期待で失敗し、内容が異なるスナップショットを使う試験に修正して再実行した。Android の UI 操作、複数選択画面操作と既定値自体の編集は未了。
- 複数選択メニューに確認付き画像一括除去を追加した。元の座標で対象画像をまとめて消して一度だけ正規化し、参照の残る画像は保持する。共通モデルの結合セル・一括正規化試験、Desktop の共有コピー保持・古い確認の拒否と Xvfb での飛び地選択・取消・確定、Android 16 x86_64 repository 試験11件が成功。Android の UI 操作と実機は未検証。
- 複数選択した画像セルの一括設定を追加した。余白の各辺、背景色、画像サイズ制限を個別に選び、選択した項目のみを変更する。共通モデルの対象外維持・不正値試験、Desktop の保存・古い確認の拒否と Xvfb での飛び地選択と項目別変更、Android 16 x86_64 の repository 試験12件が成功。Desktop の入力操作では 7 を設定するつもりが 70 が入力されたが、保存内容を読み直して選択した２セルだけに同値が反映されたことを確認した。Android のダイアログ操作と実機は未検証。
- 画像セルの既定値と表を一貫して更新する前提として、設定ストアに保存完了を待ち失敗を返す更新 API を追加し、セル既定値を一括検証・保存できるようにした。Desktop の非同期書込みは呼出し順にキューへ入れ、後の同期更新はそれ以前の書込みも待つ。共通設定の試験、Desktop の連続更新・再読込・書込み失敗試験、Android 16 x86_64 の設定ストア試験３件が成功。表と設定の間の中断回復、既定値編集・既存セルへの反映 UI は未実装。Android の保存失敗時の実ストレージ状態と実機は未検証。
- セル既定値の編集と既存画像への反映確認を追加した。変更項目と対象数を表示し、既存画像にも適用・既定値のみ・取消を選ぶ。変更項目のみを既存セルに反映し、先に表と復旧用の既定値を保存してから設定ストアを同期更新、途中失敗時は次の読込みで復旧する。Desktop の保存失敗注入、既定値のみ更新、古い既定値の拒否、および Xvfb で既存３画像へ変更項目だけ適用する操作が成功。Android 16 x86_64 の repository 試験13件も成功。Android 画面操作、実際の強制終了・実機、継続的な保存失敗後の画面状態は未検証。
- 保存タブに全体背景、二重外枠の四辺と色、画像間隔、全体サイズ制限の編集ダイアログを追加した。入力を検証し、確定時に表の保存設定をまとめて更新する。Desktop の Xvfb で外枠幅の編集、永続化、プレビュー更新を確認し、Desktop の設定再読込試験と Android 16 x86_64 の Activity 試験６件が成功。Android のダイアログ操作、各設定の描画・実機および狭い画面での確認は未了。
- 保存タブで実レイアウトから出力寸法と総画素数を非同期計算し、ファイル名の展開例と不正理由を表示する。寸法計算中・失敗時や不正名では保存できない。一致する PNG／JPEG／WebP 拡張子は重複させず、不一致は拒否する。共通の名前試験と Android／Desktop のコンパイル、Desktop Xvfb で寸法・名前の表示と拡張子不一致時の保存無効を確認。Android UI、同名衝突後の名前・参照切れ・容量の事前確認は未了。
- 保存名に日時マクロのプリセットを追加し、選択範囲を置換またはカーソル位置へ挿入する。共通の絵文字・逆方向選択・文字数上限の試験と Android／Desktop のコンパイルが成功。Desktop Xvfb ではメニューへのフォーカス移動で選択範囲が失われる問題を発見し、マウスと Tab キーの移動前に範囲を保持して再試験した。マウス・キーボードで置換と永続化を確認。Android のタッチ・選択操作は未検証。
- 保存プレビューに拡大・縮小・全体表示ボタンとピンチ／ドラッグによるパンを追加した。拡大中心と画像端でのパン制限、余白のある画像を共通単体試験で検証し、Desktop Xvfb で拡大とマウスドラッグを確認した。最初の試験では負のゼロが比較上残ったため、パン範囲がゼロの場合を正規化して再試験した。Android のピンチ、狭い画面と実機は未検証。
- セルメニューに内部の行・列挿入と空行・空列の削除を追加し、両アプリへ保存する。結合内への挿入は範囲を拡張し、結合参照がある行・列の削除を拒否する。共通モデルの座標・結合試験、Desktop の保存・古い表の拒否と Xvfb での列挿入・空列削除、Android 16 x86_64 repository 試験14件が成功。Android の UI 操作、行操作の画面確認と実機は未了。
- テーブルを縦の遅延行と横の可視列に限定し、全幅の巨大な Compose 要素を作らず画面内へ配置するよう変更した。Desktop Xvfb で20列の先頭・末尾への Shift＋ホイールとマウスドラッグ、Android 16 x86_64 の３倍密度・1024列での表示とスワイプ、標準密度で結合画像の４象限を確認した。初版は３倍密度で Compose の幅上限を超えて落ちたため配置方法を変更し再試験した。３倍密度の結合画像試験は全画像が画面内に入る前提を満たさず失敗し、標準密度で再確認した。Android の斜めスクロール・ピンチ、Desktop の斜めドラッグ、最大行列同時・実機は未検証。空の結合セルのタップは代表セルの画像選択へ接続した。
- 表にタッチのピンチ拡大・斜め移動を追加し、Android 16 x86_64 エミュレーターで２本指の拡大と１本指の斜め移動を画素位置で確認した。1024 列の横移動試験も標準密度で成功し、画面密度によって可視面積が変わっても位置の変化で判定するよう修正した。試験中、画像の画面端での切れと指種別を指定しない疑似イベントで判定できなかったため、画面内のセルと指イベントで再試験した。Desktop の斜めドラッグ、Android 実機、縮小や各画面密度の追加確認は未了。
- 表操作の変更後、共通 Desktop と Desktop アプリの単体試験、および Android 16 x86_64 エミュレーターの Activity・取込み・結合セル表示・表操作の計10件が成功した。最初に存在しない `:common:jvmTest` を指定したため実行されず、README の `:common:desktopTest` に直して再実行した。
- Android の画面操作試験を追加し、２画像を複数選択して連結確認を取り消しても表が変わらないこと、確定すると先頭画像のみを保持した結合表が保存されること、セルメニューから連結を解除できることを Android 16 x86_64 エミュレーターで確認した。解除試験の初回は結合後も選択モードが続くと誤認してタイムアウトし、実際の自動終了に合わせて再試験した。非矩形のエラーと Desktop・実機での操作は引き続き未検証。
- 上記の Android 画面試験に飛び地を含む非矩形選択を追加し、連結が拒否され表が保持されることを確認した。Desktop と実機での同操作は未検証。
- Desktop を Xvfb の 800×600 ウィンドウで起動し、20×20 の表をマウスで斜めにドラッグした。画像と格子が横・縦の両方に移動することを前後の画面で確認した。Android 実機と最大行列同時の試験は未了。
- Desktop の Xvfb で２画像を選択し、確認ダイアログを経て連結、セルメニューから解除し、それぞれの保存結果を確認した。最初にセル上の追加ボタンを押してピッカーが開いたため取り消し、セルを正しく選んで解除した。Windows 実機の画面操作は未検証。
- 次の作業は P2 の残る保存前確認、Windows の協調中止、保存・設定画面の環境別確認を進めること。`git diff --check` の対象ファイルは成功したが、全体では既存の README.md 末尾の空行を指摘している。Android／Windows 実機の試験は後日実施する。
- 保存画面の形式別寸法上限を再調査した。JPEG／WebP は共通の描画要求で検査済みで、PNG も全形式共通の出力幅上限がコーデックの１行上限より厳しいため検査漏れはなかった。重複して追加しかけた判定は取り除いた。Desktop の Xvfb で幅 20000 の WebP のエラー表示と保存無効を確認した。ディスク容量・参照切れの事前確認と Android UI は引き続き未了。
- Android 16 x86_64 エミュレーターで表初期化の画面操作を追加検証した。確認の取消では表を維持し、確定すると画像がなく 1×1 になり、保存ファイル名の設定は維持された。実機は未検証。
- Android 16 x86_64 の画面試験に、複数選択モードで１画像を選び、削除確認の取消と確定を追加した。取消時は２画像が残り、確定後は選択外の画像だけが表に残ることを確認した。複数画像を同時削除する画面操作と実機は未検証。
- Android の結合・削除・初期化とジェスチャーの３試験をまとめて実行した際、画像の座標取得と選択モードへの切替のタイミングが合わず、選択待ちが２回失敗した。入力イベントを同期し、選択モードの反映と表示の安定を待つよう試験を修正した後、同じ３試験が２回連続で成功した。
- 保存画面を開く際、参照する管理画像の存在と読取可否をバックグラウンドで確認し、失敗時に理由を表示して保存を無効化するようにした。Desktop の Xvfb で参照切れと画像復元後の画面、Android 16 x86_64 の参照切れ表示・保存無効と既存の取込み・保存を含む７試験、共通・Desktop の単体試験と Android のコンパイルが成功した。Android は初回に起動前の APK インストールが失敗し、別の初回試験では表示済み文言を検索 API が見つけなかったため階層を直接確認する試験に直して再試験した。外部での変更は保存画面を開き直した時に再確認し、確認後の消失は保存時のエラーとして扱う。実機は未検証。
- Android 8 x86_64 の一時エミュレーターを用意して旧保存方式を試験した。起動前に外部ストレージ権限を付与した標準 androidTest で、Pictures 内のハードリンク作成が `AccessDeniedException` となり保存失敗を再現した。独立した小さなネイティブ試験でも同じ共有領域の `renameat2(RENAME_NOREPLACE)` は `EINVAL` を返した。初回試験の権限付与は API 非対応とプロセス起動後の権限付与により失敗し、`adb install -g` で付与してから再試験した。既存ファイルを競合から守ることと、未完成ファイルを外部から見せないことを両立する代替方式を検討中。
- Android 8 x86_64 エミュレーターで表のピンチ・斜め移動・最大列表示、結合画像の表示、選択・連結・解除・削除・初期化、および参照切れ表示の５試験が成功した。ピンチ試験は密度ごとの操作開始閾値で拡大量が異なるため、観測された15%の拡大を検証できる閾値に修正した。結合試験は Android 8 でダイアログを閉じた後にアクティブなアクセシビリティルートが一時取得できず失敗したが、画面が表示されていることを確認し、対話可能な全ウィンドウを検索して再試験した。旧保存方式は未修正で、Android 8 実機も未検証。
- 上記の UI 試験側の修正後、Android 16 x86_64 エミュレーターでも同じ５試験を再実行して成功した。両エミュレーターを停止し、今回作成した一時 Android 8 SDK と仮想端末を回収した。
- 保存画面の表示後に管理画像が消える場合に備え、保存ボタンを押した直後にも読取可否を非同期確認するようにした。確認中の二重操作を防ぎ、確認中に表・名前・フォルダ・品質が変われば古い内容を保存しない。Desktop の Xvfb で画像消失後は保存先選択を開かず警告することと、画像復元後は保存先選択へ進めることを確認。Android 16 x86_64 の画面からプレビュー後に画像を消して保存を押す試験と通常の取込み・保存を含む８試験、共通・Desktop の単体試験、Android コンパイルが成功した。確認直後のファイル消失は別途検証する。
- Desktop の Xvfb でプレビューには実 renderer、最終保存には試験用の失敗を使用し、スナックバーのエラーと履歴ボタン、履歴一覧、例外スタックトレースの詳細表示を確認した。DB を再読込し、自動採番 ID、epoch milliseconds、例外詳細が残ることを確認した。Windows 実機と Android 実機の同画面は未検証。
- Desktop の Xvfb でプレビューは実 renderer、最終保存は行進捗を出す試験用プロセスとし、モーダルに行位置と総行数、進捗バー、中止ボタンが表示されることを確認した。中止後は表が残り、試験用出力も失敗履歴も増えなかった。実 renderer の画面からの中止と Windows の協調中止は未検証。
- Desktop の Xvfb から実 renderer で 60×60 PNG を保存し、出力画素と保存先・実ファイル名の成功通知を確認した。同名保存を繰り返し、内容の異なる既存の `PicTsumu (2).png` を保持したまま `PicTsumu (3).png` が作られ、通知にもその名前が表示された。Windows 実機での確認は未了。
- 保存画面に作業領域の空き容量を追加した。Desktop はアプリの作業ディレクトリ、Android はキャッシュ領域を非同期で取得し、保存操作の直前にも再確認する。計測中とゼロでは保存を開始せず、取得失敗は不明と表示する。容量は B・MiB・GiB・TiB で表示し、保存先が別領域になり得ることを明示した。共通の単位境界・ゼロ・取得失敗の試験、Desktop の画面と実保存、Android 16 x86_64 の容量表示を含む８試験が成功した。圧縮後の必要容量は推定しておらず、別ボリュームの保存先・実際の容量不足・実機は未検証。
- Desktop の保存先を保存タブで事前に選択・表示し、設定に保持して再起動時に復元するようにした。保存先の空き容量と同名衝突を考慮した候補名を非同期で表示し、保存直前に保存先を再確認する。Linux の Xvfb で別ボリュームの容量表示、保存先復元・消失、PNG／JPEG／WebP の実保存と画素、候補名の保存後更新を確認。共通・Desktop の単体試験、Android ビルドと Android 16 x86_64 の保存・表編集を含む10試験が成功した。適応プレビューの初版は処理中表示の高さに反応して再生成が繰り返されたため、ウィンドウ高さを基準にして修正・再確認した。Android の同名候補、実際の容量不足と実機は未検証。
- 保存・プレビューなどの処理完了後にも作業領域と保存先の空き容量を再取得するようにした。最後の変更後に共通・Desktop の単体試験、Android ビルド、および Android 16 x86_64 の保存・参照切れ・表編集を含む10試験が成功した。
- Android の権限確認前に保存要求をコピーし、通知権限の確認中も編集・二重要求を禁止するようにした。プロセス内で保留して Activity 再生成後の結果を受け取り、許可時は元の要求で Service を開始し、拒否・画面終了時は保留を破棄する。Android 16 x86_64 で再生成・許可・要求の独立コピー・二重要求・画面終了の２試験、拒否後の手動再保存の既存試験、Service・取込み・保存など13試験が成功した。共通・Desktop の単体試験と Android コンパイルも成功。修正前は権限待ちの編集禁止試験が失敗し、再生成試験の初版は権限ダイアログ中に `ActivityScenario.recreate()` が RESUMED を待って失敗したため、Activity の再生成を要求してからダイアログを操作する方式で再試験した。プロセス破棄と実機は未検証。
- Android の保存画面にも、MediaStore の保存先であるプライマリ共有領域の空き容量を作業領域と別に表示し、保存直前にも再確認するようにした。空き容量ゼロ・未マウント時は保存を無効にし、必要量や代替ボリュームについては推測しない。Android 16 x86_64 エミュレーターで両容量の表示・保存ボタン経由の実保存・取込みと参照切れを含む９試験、共通・Desktop の単体試験、Android ビルドが成功。Desktop の Xvfb でも無効な保存先の表示と選択し直した後の実保存を再確認した。空き容量ゼロ・未マウントの実環境、代替ボリュームと実機は未検証。
- Android の保存 Service 試験に、実 renderer の描画進捗開始後の Activity 再生成を追加した。処理中状態への再接続、Foreground 通知、画面の中止ボタンと中止後に画像が公開されないことを Android 16 x86_64 エミュレーターで確認し、同クラス６試験が成功した。長時間処理と実機は未検証。次は他の UI 操作や Android 8〜9 の公開方式を検討する。
- Android の起動時に、正常に復元された保存済み表から参照されない管理画像・サムネイルと取込み途中ファイルを回収する。アプリが生成する名前だけを対象とし、表ファイルがない場合、読込み失敗時や保存中・権限待ちは実行しない。プロセス内の初回に限定し、保存開始とも同期して競合を防ぐ。Android 16 x86_64 の回収・Service・取込み14試験、最終版の回収・Service 10試験が成功。保存中の延期は状態を模擬している。最初の実行はエミュレーター起動前でストレージを開けず失敗し、起動とストレージの準備後に再試験した。初回の表保存前に中断したコピー、実際の強制終了、実行中 Service と同時の復旧、他ボリューム・作業領域と実機は未検証・未対応。次は Desktop 側の同等の安全な回収と残る一時ファイルを検討する。
- Android 16 x86_64 の狭いエミュレーター画面で保存レイアウトを開き、外枠左幅の不正値で確定が無効になること、有効値の保存、実 renderer のプレビューが 2×2 から 14×2 に更新されること、Activity 再生成後の復元を確認した。初回試験はダイアログ表示前に背後の欄を操作して失敗したため、ダイアログの欄の表示を待つよう修正して再試験した。入力はアクセシビリティのテキスト設定を使用し、タッチキーボード、他の項目と実機は未検証。次は残る保存設定と他の画面操作を検証する。
- Windows Desktop の renderer に専用コンソールを割り当て、ハンドラー準備後に別プロセスから CTRL_C_EVENT を送る協調中止を接続した。対象 PID と開始時刻を照合し、失敗・時間切れ時はログを残して強制終了する。Linux の Desktop 単体試験、Windows GNU クロスビルドと対象 Clippy が成功。メモリ１ GiB・スワップ禁止・CPU１コアの Wine 補助試験で描画中止、開始時刻不一致の拒否、出力非公開と一時ファイル回収を確認した。Windows JVM からの全経路、開始直後・サムネイル・Windows 実機は未検証。次は実機で Desktop 画面からの中止と終了を確認する。
- Desktop の Windows 向け中止制御を Linux 上の模擬プロセスで試験した。準備通知前に中止しても通知を待って要求すること、補助プロセス失敗時と準備通知が来ない場合にログを残して時間切れで終了することを確認し、既存の Linux 協調中止を含む５試験が成功した。これは Windows のコンソールイベントや JVM 実行の代替ではない。Windows JVM と実機での全経路、サムネイルの中止は引き続き未検証。
- Desktop 配布ディレクトリに事前ビルドした renderer CLI を含め、配布時のリソースディレクトリから起動するようにした。CLI 不在時は生成を拒否する。Linux x64 で配布物を生成し、リポジトリ外・環境変数なしの Xvfb 画面でプレビューと PNG 保存を実行、19×13 の全画素が入力と一致した。Compose による配置後に実行権限が落ちる問題を検出し、配布ディレクトリ生成後に設定して再確認した。最初の Gradle 接続はタスク登録前の参照で失敗したため遅延設定へ修正した。Linux の共有ライブラリは別途必要。`createReleaseDistributable --offline` は ProGuard が未取得で実行できず、Windows・他の Linux 環境と release タスクは未検証。次はそれらの配布環境と異常終了後の回収を確認する。
- Android 起動時に、保存・プレビューのアプリ作成済み作業ディレクトリも回収するようにした。名前を限定し、配下のリンクをたどらず、保存中・権限待ちは延期する。Android 16 x86_64 で中間ファイルの削除、外部リンクと未知のディレクトリの保持、表不在時の作業領域回収、保存中を模擬した延期を確認した。関連する回収・Service・取込み16試験と、追加の回収４試験が成功。実際の強制終了と稼働中 Service、実機は未検証。次は Desktop の回収と残る Android 作業領域を検討する。
- Android 16 x86_64 エミュレーターで 19×13 の入力から 4096×2803 の保存を開始し、実 renderer が一時出力と画素タイルを作成した直後に `am force-stop` した。停止後に残った作業ファイルが再起動で回収され、元画像のバイトと保存済み表が保持され、対象の未完成画像が MediaStore にないことを確認した。進行と結果は `test-reports/android-process-death.log`。これは公開前の描画中に限る試験で、公開中・他ボリューム・実機、実行中 Service と Activity の再接続時の回収保護は未検証。次はそれらと Desktop の回収を確認する。
- Android 16 x86_64 の実 renderer／Foreground Service で、描画中の Activity 再生成前後に作業ディレクトリと要求ファイル、入力画像が保持され、画面から中止した後は作業ディレクトリが回収されることを追加確認した。Service と中断後の回収を含む10試験が成功。実機、公開処理中の強制終了と他ボリュームは未検証。次は Desktop の異常終了後の回収を進める。
- Desktop 起動時に、アプリ作業ルート直下の描画タイルを Rust の既存の所有マーカー・ロック検査付き回収処理へ渡すようにした。回収失敗時は表を開いたまま警告する。Linux の CLI 統合・Desktop 単体試験と対象 Clippy、Windows GNU クロスビルドと Wine 補助試験が成功し、使用中と不明な領域を保持した。実際の強制終了、Windows JVM・実機、プレビュー入れ子領域・管理画像・保存先の一時出力は未検証・未対応。次は残りの所有権と安全な回収を進める。
- Desktop が起動する単発 CLI で親からの標準入力パイプを監視し、EOF または読取り失敗を既存の協調中止へ変換するようにした。Linux の CLI パイプ切断試験と、描画中の親 JVM を実際に強制終了する Desktop 試験で、子の終了・未完成出力の非公開・一時ファイル回収を確認した。試験段階は `test-reports/desktop-parent-death-*.log` に逐次同期する。Windows GNU クロスビルド、Linux／Windows 対象 Clippy、Windows CLI の Wine パイプ切断試験と Desktop 単体試験が成功。通常の CLI はパイプを監視しない。実アプリ UI・サムネイル、Windows JVM・実機での親終了は未検証。次は残る作業領域の回収と実環境の確認を進める。
- Linux x64 の配布アプリを隔離した Xvfb で起動し、実画面から 4096×2803 の保存を開始、描画タイルを確認した直後にアプリを強制終了した。子 renderer の終了、未完成出力とタイルの回収、元画像・表の保持と、再起動後のプレビューを確認した。試験は `tests/integration/desktop_ui_parent_death.py`、段階ログと再起動画面は `test-reports/desktop-ui-death-*.log`／`*-restart.png`。メモリ２ GiB・スワップ禁止・CPU２コアに制限した。親が作った `.render-*.json` は残り、安全な回収が必要と分かった。次は実行中の子や別インスタンスを保護しながら要求ファイルなどを回収する。Windows JVM・実機とサムネイル中の終了は未検証。
- Desktop の描画・サムネイル要求を最大 1 MiB の長さ付きパイプ送信に変更し、一時要求ファイルを作らないようにした。既存のファイル指定 CLI／JNI と同じ JSON5 検査を使用し、途中切断とサイズ超過を拒否する。送信先が読まない場合でも中止できるよう非同期で送る。Linux の core 単体84試験（２件除外）・CLI・Desktop 単体試験、Linux と Windows 向け Clippy、Windows CLI の Wine 補助試験、Android 16 x86_64 の JNI 32試験が成功。Linux の配布アプリの保存中に実際に強制終了する試験では要求 JSON が残らず、子終了・入力保持・再起動後のプレビューを確認した。最初のコンパイルはコールバックの寿命指定不足、最初の Clippy 実行は余分な unit 式で失敗し、それぞれ修正後に成功した。以前の試作が残した要求ファイルの回収と Windows JVM・実機は未検証・未対応。
- Desktop の新しいプレビュー作業領域に親 JVM と renderer の共有ロックを導入し、起動時は排他ロックと所有マーカーを確認して既知のファイルのみ回収する。Linux の Desktop 全単体試験・CLI 試験と Clippy、Windows クロスビルドと Wine の CLI 補助試験で使用中領域の保持と終了後の回収を確認した。Windows では最初の試験で削除済みマーカーのハンドルが残る間ディレクトリ削除に失敗したため、ハンドルを閉じてから削除するよう修正し再試験した。マーカーのない旧領域は保持する。次は実際のプレビュー処理中の強制終了、Windows JVM・実機、未参照画像や保存先一時ファイルの安全な回収を確認する。
- Android 16 x86_64 の小画面エミュレーターで、保存画面のプレビューをピンチ拡大し全体表示に戻す試験を追加し成功した。初回は端末の起動完了前の APK 導入に失敗し、次は 4 GiB に制限したエミュレーターの System UI が応答しなくなった。メモリ上限を 6 GiB、CPU を４コア相当に変更し、Compose の親ノードにある有効状態を試験側で確認するよう修正して成功した。パン操作と実機は未検証。
- Linux の隔離 Xvfb 上で実際の Desktop 配布アプリを起動し、プレビュー中の renderer が共有ロックを保持した状態で停止して親を強制終了した。再起動時に使用中の領域を保持し、renderer も強制終了した後の再起動で領域を回収すること、元画像が変化しないことを確認した。試験は `tests/integration/desktop_preview_death.py`、同期した段階ログは `test-reports/desktop-preview-death-*.log`。メモリ２ GiB・スワップ禁止・CPU２コア相当に制限した。Linux の CLI 全試験も成功。Windows JVM・実機での同じ経路は未検証。
- Android 16 x86_64 小画面エミュレーターで２画像を複数選択し、削除確認の取消で３画像が残り、確定すると選択外の画像だけが正規化され保存されることを `MultipleRemoveInteractionTest` で確認した。実機は未検証。
- `OutputLayoutUiTest` にプレビューのパン操作を追加し、拡大後のドラッグ前後で画面上の画像が変化することを Android 16 x86_64 小画面エミュレーターで確認した。Android 実機は未検証。
- `PLAN.md` の構成説明に残っていた Android Service 未接続の古い記述を、現在の接続状況と未検証事項に合わせて修正した。
- `IDEA.md` の画像コピー中の進捗・中止が UI に未接続であることを確認し、P2 と自動試験計画に残作業を追加した。Android と Desktop のコピー処理に累積バイト数の通知と中止判定を追加し、64 KiB のコピー後に中止して一時ファイルを回収し、Desktop では表を変更しない試験を実施した。Desktop repository 試験と Android 16 x86_64 の `ManagedImageImportTest` ５件が成功。画面接続、サムネイル生成中の中止、ブロックする入力の中断と Activity 再生成は未対応・未検証。次は取込みの状態とキャンセル経路を UI・両プラットフォームに接続する。
- Desktop の画像取込みにコピー済みバイト数と中止ダイアログを接続し、中止要求をサムネイル renderer にも伝える。表の保存確定開始と中止の競合を同期し、確定開始後は中止を受理しない。複数ブロックのコピー完了時の表示値、試験用 renderer の中止、表と選択元の保持・管理コピーの回収、開始前後の中止と確定の競合を単体試験した。Desktop 全単体試験、共通 Desktop 単体試験、Android のコンパイルが成功。実画面・Windows 実機、Android の画面接続・サムネイル中止、ブロックする入力は未検証・未対応。
- Android の取込み進捗と中止を共通ダイアログに接続し、処理状態を Activity 再生成をまたいで保持する。JNI のサムネイル中止ハンドルの寿命と表の確定開始を中止要求と同期する。Android 16 x86_64 小画面エミュレーターで、FIFO を用いたコピー中の再生成・ダイアログからの中止・表と管理領域の保持、コピー直後の中止時の回収を含む22試験が成功した。JNI サムネイル進捗時に中止要求を送る試験など２件も成功。FIFO の読込みがブロック中は書込み側を閉じてから中止が完了した。Android 取込みの全経路でサムネイル中に画面から中止する試験、実機と Desktop 実画面は未検証。
- Linux の Desktop 配布アプリを隔離 Xvfb で起動し、ファイル選択、取込み中の試験用 renderer の中止、入力と空表の保持、一時コピーの回収、実 renderer による再取込みを確認した。最初の画面確認でピッカー表示中にセルメニューが背後に残ることが分かり、ピッカー起動をイベント処理後に遅延して再試験した。進捗文とバーの余白も調整してスクリーンショットを再確認した。`tests/integration/desktop_import_ui.py` は段階ログと画面を `test-reports/` に保存し、メモリ２ GiB・スワップ禁止・CPU２コア相当で実行した。Desktop と共通 Desktop の単体試験および Android のコンパイルも成功した。Windows 実機、取込み中の読込みブロックへの対処は未検証・未対応。
- Android 16 x86_64 小画面エミュレーターで、4096×4096 の Progressive JPEG を取り込み、実 JNI の中間デコードを観測して画面の中止ボタンを押し、入力・表の保持と一時領域の回収を確認した。試験画像は 65 KiB、エミュレーターのデータはディスク上、メモリ６ GiB・スワップ禁止・CPU４コア相当に制限した。初回は JNI の開始がダイアログ表示より早く試験が失敗し、残った処理が同クラスの後続試験にも影響したためテスト用アプリを停止した。FIFO で画面表示後に入力を完了させるよう修正し、失敗時にも中止・終了を待つ後片付けを追加した後、全８試験を２回実行して成功した。ファイル観測から中止までの競合と実機・巨大画像との差は残る。
- ブロック中の入力では中止要求から完了まで待つ間があるため、取込みダイアログに「中止しています」を表示するようにした。Android 16 x86_64 の FIFO 試験で待機中の表示を確認し、同じ取込み画面の８試験と共通 Desktop 単体試験が成功した。ブロックした読込みそのものの即時中断は未対応。
- Android の取込み失敗が Activity 再生成中に旧画面へ送られて失われる問題を FIFO 試験で再現した。失敗をプロセス内に保持して再開済み画面で受け取り、表示済みエラーは保存状態から復元するよう修正した。Android 16 x86_64 で失敗前と表示後の２回の再生成、失敗ダイアログ・空表・一時ファイル回収を確認し、取込み画面の９試験が成功した。プロセス破棄と実機は未検証。
- Android の初回起動で表ファイルがない場合も、未完の `.import-*.tmp` だけを回収するようにした。完成済み形式の管理画像と外部へのリンクは保持し、表が破損した場合は未完ファイルも含めて回収しない。Android 16 x86_64 エミュレーターで起動時回収の４試験と、取込み・再生成・中止の９試験が成功した。初回コピー中の実際の強制終了と実機は未検証。
- 仕様にある Android の共有受信と Desktop の D&D が未実装であることを確認し、P2 に追加した。Android では１画像の共有先を登録し、`EXTRA_STREAM`／`ClipData` を受け、空セルや追加位置を選んで既存の取込みへ渡す。配置待ちは再生成時に復元し、次の共有で上書きせず通知する。Android 16 x86_64 の３試験で共有先登録・再生成・配置・元画像保持・取消・不正入力・重複を確認し、小画面の案内と配置ボタンを画像で確認した（`test-reports/android-shared-image-final.png`）。既存取込みとの計11試験も成功。複数共有、別アプリの URI 権限と実機、Desktop D&D は未検証・未対応。Desktop 単体試験は最初、共通文字列アクセサーの生成物が XML を参照して失敗したため、リソース生成とコンパイルを強制再実行した後に全試験が成功した。生成物の不整合が起きた原因は未特定。
- Desktop の空セルと四方向の追加位置にファイルドロップを接続し、既存の取込み処理でコピーする。元画像の移動を防ぐためコピー操作だけを受け付け、移動操作には Ctrl の案内を表示する。複数ファイルは拒否して１枚ずつ操作するよう案内し、画像入りセル・処理中も拒否する。Linux の隔離 Xvfb で別ウィンドウから実際にドラッグし、全方向の配置・拒否・入力保持・取込み中の二重ドロップ拒否と中止後の回収を確認した。試験は `tests/integration/desktop_drag_drop.py`、別プロセスの試験用ドラッグ元は `tests/integration/DesktopDragSource.java`。メモリ２ GiB・スワップ禁止・CPU２コア相当で実行し、段階ログと拒否画面を `test-reports/` に記録した。初回は `javac` と `java` のバージョン差、次に拒否ダイアログを試験が閉じられない問題で失敗し、試験を修正後に成功した。Desktop・共通 Desktop 全単体試験と Android コンパイルも成功。スクロール・結合セル・実ファイルマネージャーと Windows は未検証。
- Linux の隔離 Xvfb で13列の表を横スクロールし、空の結合セルの右半分へ別ウィンドウからドロップした。代表セルへの配置、既存セルと元画像の保持を確認した。試験は `tests/integration/desktop_drag_scroll.py`、段階ログとスクロール後の画面は `test-reports/desktop-drag-scroll-*`。メモリ２ GiB・スワップ禁止・CPU２コア相当で実行した。Nemo を独立した X11・DBus セッションで起動する確認も試みたが、ファイル一覧ウィンドウが開かず実ファイルマネージャー経由は未検証。Windows と他のスクロール・結合条件も未検証。
- Android 16 x86_64 エミュレーターで、別 UID のシェルが作成した画像の共有を `AndroidSharedGrantTest` で確認した。アプリが共有前に読めないこと、`ACTION_SEND` と URI 読取権限の付与後に指定セルへコピーできること、コピーと元画像が一致することを確認し、試験画像を削除した。最初は MediaStore の行だけを作って実ファイルを作れず失敗し、シェルの実ファイルを登録する方法へ修正した。また別 UID の Intent 後に `ActivityScenario.close` が対象を待ち続けたため、通常の Activity 起動と終了を使う試験に変更した。実際の他アプリ・実機と複数画像共有は未検証。
# 保存形式選択の狭い画面への対応

- 保存画面の PNG／JPEG／WebP 選択肢を折り返し可能にし、画面幅が狭い場合も選択肢を表示できるようにした。
- `./gradlew :common:desktopTest :appJvm:test :appAndroid:compileDebugKotlin` は成功。狭い画面・文字拡大時の実表示、Android 実機と Windows は未確認。
- Desktop の中断後の管理画像回収は、別のアプリプロセスが同じ領域で取込み中の可能性があるため、プロセス間の排他を含めて検討が必要。
- Linux Desktop の配布物をメモリ２ GiB・スワップ禁止・CPU２コア相当の Xvfb で起動し、幅 320 ピクセルで保存画面を表示、幅 200 ピクセルで形式が２行に折り返されることを確認した。折り返された WebP をクリックすると選択状態、品質欄とファイル名の拡張子が更新された。画面は `test-reports/save-format-narrow-save.png` と `test-reports/save-format-narrow-webp.png`。幅 200 ピクセルでは上部の Settings／Table が単語途中で折り返されており改善が必要。Android・Windows、文字拡大は未確認。
- 幅と文字倍率に対してタブの領域が狭いときは、等幅タブから横スクロール可能なタブへ切り替えるようにした。Linux の幅 200 ピクセルの画面で保存タブをクリックすると選択中のタブが表示範囲に移り、ラベルが単語途中で折り返されないことを確認した。選択外の端のタブは一部が表示範囲外になる。Android のコンパイル、Desktop／共通の単体試験と配布物の生成は成功。Android・Windows と文字拡大時の操作確認は未了。
- Desktop の保存成功スナックバーに「開く」を追加し、実際に保存された画像のパスを既定アプリへ渡す。起動の失敗は画面に表示する。実 renderer による保存後、正しいパスを開く処理に渡し、起動失敗を表示する Desktop 単体試験を追加した。`./gradlew :appJvm:test :common:desktopTest :appAndroid:compileDebugKotlin` は成功。実画面のスナックバー操作と OS の画像ビューア起動、Android の開く・共有と Desktop の共有は未検証・未接続。
- Android の保存完了ダイアログに保存先と「開く」「共有」を追加した。公開 URI を外部アプリへ渡す際、MIME と読取許可を設定し、旧方式のファイル URI は Pictures の FileProvider 経由に変換する。Android 16 x86_64 エミュレーターで実保存後の両ボタン表示、開く／共有 Intent の URI・権限・MIME と旧方式 URI 変換の３試験が成功。`./gradlew :appAndroid:compileDebugAndroidTestKotlin :appJvm:test :common:desktopTest`、両 Android APK のビルドも成功した。別アプリへの実際の受け渡し、ボタンを押した後の画面、Android 8–9・実機は未検証。エミュレーターはメモリ６ GiB・スワップ禁止・CPU４コア相当で実行後に終了した。
- Android 16 x86_64 で実保存後に「開く」「共有」をそれぞれ操作し、選択した別 UID の androidTest 専用 Activity が PNG を読み取ることを確認した。受信前は当該 UID に読取権限がないことも確認した。最初の試験は受信 Activity が別プロセスで Kotlin ランタイムを読めず失敗し、次は Android の選択画面で受信先が既に選択された状態に試験が対応できなかったため失敗した。試験用 Activity と選択操作を修正して成功した。一般の画像アプリ、Android 8–9・実機は未確認。制限付きエミュレーターは試験後に終了した。
- Android の画像取込みはファイル記述子を poll し、入力待ち中も中止要求を検出するようにした。Android 16 x86_64 で FIFO の書込み側を開いたまま Activity 再生成後の中止が完了し、表と一時ファイルが保持・回収されることを確認した。通常の取込み・共有 URI を含む13試験と両 APK のビルドが成功。入力を開く処理、開始済みの read、poll 非対応記述子や Desktop のブロック読込みは中止が遅れる場合があり、実機は未確認。制限付きエミュレーターは試験後に終了した。
- Android の画像プロバイダーを開く処理に `CancellationSignal` を渡し、中止通知は画面スレッドとは別に実行する。Android 16 x86_64 の `AndroidImportControlTest` で通知待ちによって呼出しが塞がれないことと、開く前の中止を確認した。取込み・共有 URI を含む13試験と両 APK のビルドが成功。実際に open 中の別プロセスのプロバイダーが中止に応じるか、無視した場合の実挙動、実機は未検証。制限付きエミュレーターは試験後に終了した。
- Desktop のアプリと renderer が管理画像の共有ロックを持ち、起動時には排他ロックが取れ、表が正常に復元できた場合だけ既知の未参照画像・サムネイルと中断コピーを回収する。表がない場合は中断コピーのみを回収し、未知名・リンクは保持する。マーカー作成初回の起動では回収しない。Linux の JVM・CLI 試験、CLI の Clippy・フォーマット検査が成功。実画面の `desktop_preview_death.py` では停止中 renderer の入力ロックを確認して親を強制終了し、再起動時の入力保持と、子終了後の次の起動での回収・参照画像保持を確認した。小さい画像では子の捕捉に２回失敗し、失敗画面を保存して 4096×4096 progressive JPEG に変更後、メモリ２ GiB・スワップ禁止・CPU２コア相当で成功した。通常の編集時の即時削除と別アプリの競合、旧版 renderer、Windows JVM・実機は未検証・未対応。
- Desktop でセル削除・移動・結合後に管理コピーを回収する際も排他ロックを要求する。別プロセスが使用中なら削除を延期して通知し、バックグラウンドで再試行する。削除直前に保存済み表を再読込し、再参照された画像を保持する。Linux の controller と実 renderer のプロセス間試験で、使用中の保持と子終了後の自動回収を確認し、再参照の単体試験も成功した。`./gradlew :appJvm:test :common:desktopTest :appAndroid:compileDebugKotlin` は成功。実画面での競合、旧版 renderer、Windows JVM・実機は未検証。
- `tests/integration/desktop_cleanup_in_use.py` で Linux Desktop の実画面から確認付きで表を初期化し、別 renderer の入力ロック保持中は画像・サムネイルが残って延期理由が表示され、終了後に自動回収されることを確認した。初回は確認ボタンの試験座標が外れて失敗し、画面を確認して修正後に成功。試験は隔離 Xvfb、メモリ２ GiB・スワップ禁止・CPU２コア相当で実行し、段階ログと画面を `test-reports/` に保存した。旧版 renderer と Windows JVM・実機は未検証。
- Windows 向け renderer と入力ロック試験のクロスビルドが成功し、Wine 11.0 の専用ディスク領域・メモリ１ GiB・スワップ禁止・CPU１コア相当で、renderer の共有ロック中は別プロセスの排他ロックが失敗し、終了後に成功することを補助確認した。初回は試験側の Rust 標準 `unlock` が Wine で余分な解除の戻り値をエラーと扱って失敗し、試験側を Windows API の単一解除に変更して成功した。Linux の同試験、Windows 向け対象 Clippy と rustfmt も成功。Windows JVM・実機は未検証。試験用 Wine 環境は終了・削除した。
- Desktop の保存成功通知から「開く」または「ファイルをコピー」を選べるようにし、コピーしたファイルを他アプリへ貼り付けられるようにした。`DesktopFileClipboardTest` と Linux の隔離 Xvfb での実保存・UI 操作を確認し、別の `xclip` プロセスがスペースを含むファイル名の URI を取得できた。`./gradlew :appJvm:test :common:desktopTest :appAndroid:compileDebugKotlin` と Android APK ビルドが成功し、共通ダイアログ変更後の Android 16 x86_64 の保存・外部受信３試験も成功。一般アプリへの貼り付け、画像ビューアの起動、Windows と Android 実機は未検証。Desktop 試験はメモリ２ GiB・スワップ禁止・CPU２コア相当、Android エミュレーターは６ GiB・スワップ禁止・CPU４コア相当で実行し終了した。
- 保存中の進捗モーダルに警告・処理ログを追加した。Android は完了状態やダイアログを閉じてもログを保持し、次の保存開始時に消去する。Desktop は保存のログを別に保持し、後の画像取込みによる進捗の初期化で消さない。Desktop の実 renderer の警告・取込み後の保持と、Android 16 x86_64 の実 JNI 警告・保存後保持、モーダル表示を試験した。Linux の隔離 Xvfb で試験用 renderer の進捗・警告・ログ・中止ボタンを表示し、`test-reports/desktop-saved-clipboard-_7ry2boh-progress-log.png` に記録した。Desktop・共通単体試験、Android の７試験と両 APK のビルドが成功。Windows・Android 実機、プロセス終了後のログ保持は未検証・未対応。Desktop は２ GiB・CPU２コア、Android は６ GiB・CPU４コア、各スワップ禁止で実行し終了した。
- `GridEditingUiTest` を追加し、Android 16 x86_64 の小画面でセルメニューからの行・列の挿入、空セル長押しによる空行・空列の削除、２画像の保持・座標・永続化と Activity 再生成後の復元を確認した。Android APK のビルドと試験が成功。試験計画の旧「行・列ごとのユーザー指定」を、現仕様の共通の空セル最低寸法に修正した。エミュレーターは６ GiB・スワップ禁止・CPU４コア相当に制限して実行後に終了した。Desktop の行操作、結合途中の挿入の画面操作と実機は未検証。
- `MoveOverwriteUiTest` を追加し、Android 16 x86_64 の画面で画像入りセルを別の画像へ移動する際の上書き確認・取消・確定を操作した。取消時の表と両管理画像の保持、確定後の移動元画像の保持・移動先コピーとサムネイルの回収、永続化と Activity 再生成後の復元を確認した。最初は移動モードで配置が変わることを試験側が考慮せず移動先を押せなかったため、ボタンの実際の位置を取得して再試験し成功した。エミュレーターは６ GiB・スワップ禁止・CPU４コア相当で実行後に終了した。複数選択・結合セルの画面操作と実機は未検証。
- `SparseMoveUiTest` を追加し、Android 16 x86_64 で飛び地の２画像を選んで移動し、上書き確認の取消時の保持、確定後の２画像の回収と隙間の画像の保持、Activity 再生成後の復元を確認した。単独試験は成功したが３試験連続時に移動先ボタンの座標分類が揺れて失敗したため、画面上の最下段を距離で判別するよう試験を修正した。修正後は３試験連続と当該試験の再実行が成功。エミュレーターは６ GiB・スワップ禁止・CPU４コア相当で実行後に終了した。結合セル移動の画面操作と実機は未検証。
- 設定タブに保存・プレビューの作業領域の容量、更新と確認付き削除を追加した。Android は保存中を避けて既存の回収処理を使い、Desktop は renderer の所有マーカーとロックを確認する既存処理を使う。Desktop の単体試験で使用中・未知・リンク・管理入力の保持を、Android 16 x86_64 の画面試験で処理中の保護、取消・削除と外部リンク先の保持を確認した。Linux Xvfb の設定画面は `test-reports/temporary-work-settings.png`。最初の Desktop 試験は期待容量の計算が１バイト不足して失敗し修正後に成功。Desktop・共通の単体試験、Android APK ビルドと Android の２試験が成功。取込み途中、旧作業形式、保存先の一時出力は容量表示・削除の対象外で、Desktop の削除画面操作と Windows／Android 実機は未検証。Android Service のログ保持について古い PLAN の記述も修正した。
- 設定の一時データに取込み途中のコピーを加え、Android ではサムネイル要求ファイルも対象にした。Desktop は入力の排他ロックを得られないときはファイルを保持して再操作を案内する。Linux の単体・別 renderer を使う試験で使用中の保持と終了後の削除を確認した。Android 16 x86_64 の画面で取消・削除、未知ファイルの保持と通常・中止時の取込みを含む10試験が成功。Desktop・共通の全単体試験と Android APK ビルドも成功した。Android サムネイルの中間画素、旧作業形式、保存先の一時出力は対象外で、実機は未検証。エミュレーターは６ GiB・スワップ禁止・CPU４コア相当で実行後に終了した。

- Android の設定画面でサムネイル中間画素の容量表示と回収を追加した。画像ディレクトリの回収は JNI から Rust の既存の所有マーカー・排他ロック検査に委ね、形式不明や使用中の領域を残す。Android 14 x86_64 画面試験で取消、回収、形式不明の領域と外部リンク先の保持を確認し、両 ABI の APK ビルドと Rust Android パッケージの試験が成功した。エミュレーターは 6 GiB・CPU ４コア相当・スワップ禁止で実行後に終了した。実際にロック中の領域の JNI 経由の確認と Android 実機は未検証。次は残る P2 の UI と保存先、実機試験を進める。
- Linux の Desktop 配布アプリを隔離 Xvfb で操作し、設定画面に取込み途中の容量を表示し、削除確認の取消で保持、確定で対象のみを削除して対象外ファイルを保持することを確認した。試験は `tests/integration/desktop_temporary_work_ui.py`、段階ログと画面は `test-reports/desktop-work-ui-*`。メモリ２ GiB・CPU２コア相当・スワップ禁止で実行した。Windows と Android 実機は未検証。次は P2 の残項目と対象環境の試験を進める。
- Android 起動時にもサムネイル中間画素を JNI 経由で回収し、回収失敗は表の読込みを妨げず警告するようにした。Android 14 x86_64 で起動時の既知領域回収・未知領域保持と、設定画面での回収を２試験で確認。最初の連続試験は削除確認ダイアログの表示前に確定を押すタイミング依存で失敗したため、表示・消去を待つよう修正して再試験した。回収失敗時の表示と実機は未検証。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了した。次は P2 の未実装・未検証を進める。
- Android 14 x86_64 でサムネイル回収先の読取り権限を外し、回収失敗後も表が開き詳細付き警告が表示されることを画面試験で確認した。初回はアクセシビリティ検索が長い文の途中に一致せず失敗し、画面ツリーの文字列を確認する判定へ直して３試験が成功した。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で終了した。実機は未検証。次は残る P2 項目を進める。
- セル設定に画像の正立後の元寸法と画像サイズ制限後の論理寸法を追加した。制限値の編集中に共通レイアウトと同じ計算を使い、不正な値では寸法を表示できない旨を示す。共通 Desktop 単体試験と Desktop 配布アプリ・Android APK のビルドが成功した。実画面の表示、Android・Windows 実機は未検証。次は狭い画面での表示と操作を確認する。
- セル設定の寸法表示を Linux Xvfb と Android 14 x86_64 で確認した。Desktop は元寸法と制限後寸法、Android はスクロール後の元寸法を確認。Android 試験は当初アクセシビリティ説明の検索と、セルメニューから設定へ進む操作が不足して失敗したため修正し成功した。共通 Desktop 単体試験・両 APK ビルドも成功。各制限モードの画面操作と Android・Windows 実機は未検証。次はそれらと P2 の残りを進める。
- Android 14 x86_64 のセル設定で長辺固定 100 を入力し、画像制限後の寸法が更新されることを確認した。入力欄の追加で表示が画面外へ移るため最初の試験は失敗し、スクロールして確認するよう修正した。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了した。その他のモード・実機は未検証。次は P2 の残りを進める。
- Android 14 x86_64 の設定画面でセル既定値の変更を操作し、取消、既定値のみ、既存画像への変更項目だけの適用、他の個別設定の保持と Activity 再生成後の復元を確認した。既存の失敗注入を含む repository 試験と連続して計16試験が成功。初回はダイアログの表示前に背後の空セル幅を誤編集したため値を元の 0 に復元し、ダイアログと入力反映を待つよう試験を修正した。試験は `CellDefaultsUiTest`。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了した。実際の強制終了・失敗時の画面と実機は未検証。次は結合セルの移動や残る P2 項目を進める。
- Android 14 x86_64 の画面で結合セルを選び、２画像の上への移動について上書き確認の取消・確定、上書き画像の回収、結合範囲と表の保存・Activity 再生成後の復元を確認した。`MergedMoveUiTest` と飛び地・単一移動の試験を連続実行して３試験が成功。最初は結合が代表セル１点として選択されることを試験側が想定せず失敗し、次は完了条件の待機で失敗したため、選択表現と表の更新完了を確認する条件に修正した。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了した。実機と異常終了後の回収は未検証。次は P2 の残項目を進める。
- Android 14 x86_64 の保存画面で、アクセシビリティ操作によってファイル名の選択範囲を日時マクロに置換し、永続化と Activity 再生成後の復元を確認した。`FileNameMacroUiTest`、既定値と結合移動を含む画面試験の連続実行３件が成功。指による選択ハンドルと実機は未検証。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了した。次は P2 の残項目を進める。
- Android の画像ピッカーを仕様に合わせて分岐した。設定画面で全画像権限を任意に要求でき、アプリ権限設定への導線と現在の状態を示す。Android 13 は画像権限、旧 OS は外部ストレージ読取権限、Android 14 以降は画像権限と選択画像権限を一緒に要求し、選択画像だけなら Photo Picker を使用する。全権限があれば画像アプリのシステム chooser とファイル選択を提示し、選択結果は既存の取込みに渡す。権限は画面復帰時・選択直前に再確認し、選択ダイアログを Activity 再生成後も復元する。Android 14 x86_64 で権限ダイアログの全許可・拒否、選択画像のみの権限、chooser／ファイル経路の模擬結果を介した元画像の保持・コピー・サムネイル生成と、既存取込みを確認した。全許可後の両権限同時付与を最初は誤って限定と判定したため、明示的に両権限を要求する場合の全権限優先に修正して再試験した。拒否・Photo Picker・取込みの連続12試験と全権限の経路・取込み３試験、共通 Desktop 試験と両アプリのビルドが成功。説明文追加前のライト権限画面と最終版のダーク選択画面は `test-reports/android-image-access-limited.png` と `android-image-access-choice-dark.png`。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に終了し、検証用権限を戻した。OS ダイアログでの限定画像選択、実際のギャラリーやクラウド、Android 8–13・実機は未検証。Android 8–9 の保存方式も引き続き未解決。次は残る対象環境と P2 の機能を確認する。
- Android 14・16 x86_64 の実 Photo Picker で独自の小画像を選び、コピー・サムネイル生成と元画像保持を確認した。Android 16 では全画像権限を OS ダイアログから許可し、実ファイル選択画面の Downloads からも取込みを確認した。試験は `SystemPhotoPickerUiTest` と `SystemDocumentPickerUiTest`、実ピッカー試験と分岐・取込み試験の連続実行が成功した。初回は別 UID への通常の入力注入が拒否され、Android 16 は画像のスクリーンショットの色が一致せず、ファイル選択は一覧表示やタッチ方法の試験側の前提が合わなかったため、それぞれシステム画面に対応する操作へ修正した。Android 16 の AVD は一時ディレクトリ上で６ GiB・CPU４コア相当・スワップ禁止で実行し、停止・削除した。実際のギャラリー・クラウド、Android 8–13 と実機、権限ダイアログからの限定画像選択は未検証。次は P2 の残る環境・操作を進める。
- Android の画像アクセス権限がある場合の選択を確認し、画像アプリには `ACTION_GET_CONTENT` のシステム chooser、ファイルには `ACTION_OPEN_DOCUMENT` を明示的に発行するよう揃えた。どちらも `CATEGORY_OPENABLE` と `image/*` を指定し、選択結果を既存の画像取込みへ渡す。Android 14 x86_64 で両 Intent の内容と模擬結果からの取込みを含む３試験、両 APK のビルドが成功した。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行後に権限を戻して停止した。実際のギャラリーアプリ・クラウドプロバイダと実機は未検証。
- Android の画像選択から、アプリ独自の「画像アプリ／ファイル」選択画面を削除した。広い画像アクセス権限がある場合は `ACTION_GET_CONTENT` のシステム chooser を直接起動し、権限なし・限定アクセスの場合は Photo Picker を直接起動する。対応アプリやプロバイダの選択は OS に委ねる。Android 14 x86_64 で権限ありの chooser 発行・模擬結果の取込み３試験、権限なしの Photo Picker と実画像取込み３試験、共通 Desktop 試験と Android APK ビルドが成功した。試験用エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で実行し、権限を戻して停止した。実際のギャラリーやクラウドプロバイダ、Android 8–13 と実機は未検証。
- 保存プレビューの表示部品に市松模様を追加した。PNG／JPEG／WebP にかかわらずプレビュー画像の透明を保持し、不透明な出力背景の指定は画像に反映する。JPEG の保存時の白合成は変更していない。Android 14 x86_64 では透明・白黒画像の画面色、JPEG 選択時の透明と不透明な背景色、既存のピンチ・パンを２試験で確認した。共通 Desktop 試験、Android APK・Desktop 配布物のビルドが成功。Linux Desktop の実画面は `test-reports/desktop-saved-clipboard-kquhpgxg-checker.png`。初回は配布物に古い renderer が残ってプレビューが失敗したため、最新の debug renderer を明示して画面を確認した。Windows・Android 実機は未検証。エミュレーターは６ GiB・CPU４コア相当・スワップ禁止で停止した。次は配布物の renderer 更新を確認する。
- Android の画像アクセス権限名について、実行時 API レベルで分岐する２関数に `NewApi` の警告抑止を追加した。Android debug ビルドは成功。Android Lint は対象ファイルの警告を報告しなかったが、既存の `styles.xml` にある `windowLightNavigationBar`（API 27）で失敗した。次は必要に応じてスタイルの API 別定義を確認する。
- Desktop の Gradle 設定を修正し、開発用起動時は debug、配布物作成時は release の renderer を Cargo オフラインビルドに接続した。明示的に別の実行ファイルを指定した場合はビルドを省略する。配布リソースを Gradle の入力に加え、同じパスの実行ファイルが更新された場合も配布ディレクトリを更新する。Linux で両ビルド、配布 CLI の実行、指定ファイルの２回の変更と既定ファイルへの復帰を確認し、同梱内容の一致を検証した。Windows と `createReleaseDistributable` は未検証。次は対象環境で配布と起動を検証する。
- Android のナビゲーションバーの明色指定を API 27 以上のテーマへ移し、API 26 のテーマから未対応属性を除いた。`:appAndroid:lintDebug --offline` と共通 Desktop・Desktop・Android ホスト単体テストは成功した（共通 Desktop は UP-TO-DATE）。API 26・27 での実画面は未検証。今回の環境では adb がローカル接続を開けず端末を確認できなかった。Android 8–9 の保存は共有ストレージ上での安全な公開方式が引き続き未解決。
- adb を制限外で再確認し、接続中の Android 端末・エミュレーターがないことを確認した。SDK にあるシステムイメージは API 30 以上で、旧保存方式を直接再試験する API 26–28 はない。既存の API 26 試験ではハードリンクと排他的 rename が使えず、未完成出力の非公開・既存ファイルの保護の両方を維持できる代替が未決のため、旧保存方式は修正済み扱いにしない。次は対応方式を検討し、API 26–28 で同名競合・中止・公開を再検証する。
- Android の保存状態について、進捗・ログの更新と完了・ダイアログ閉鎖を同じロックで同期し、並行更新時の状態の上書きを防いだ。Android ホスト単体試験で200回の進捗／ログ同時更新と完了後の更新拒否を確認した。実 JNI・端末での並行動作は未検証。次は Android 8–9 の保存方式と対象端末での P2 検証を進める。
- Android の保存 Service を起動できない場合と foreground 化に失敗した場合も、保存エラーのスタックトレースを失敗履歴に記録してから失敗状態を表示するようにした。履歴記録は画面スレッドを塞がず、foreground 化失敗時も通知を試みる。失敗情報の生成と DB 記録失敗時の扱いはホスト単体試験で確認し、アプリと計測試験の APK ビルドが成功した。Service 起動失敗を注入する androidTest は追加したが端末がないため未実行。foreground 化失敗と実機での通知も未検証。次は端末でこれらの失敗経路を確認する。
- Android 14 x86_64 の隔離エミュレーターで `AndroidSaveServiceTest` 全７件が成功した。Service 起動失敗を注入した履歴記録・失敗表示に加え、実 JNI の保存、直後の中止、renderer 失敗履歴、Activity 再生成、保存中の再接続と中止、失敗履歴への遷移を確認した。一時 AVD は `/tmp` のディスク領域を使用し、CPU２コア相当・スワップ禁止・メモリ６ GiB 上限で実行後に停止・削除した。エミュレーターは起動時に要求メモリを４ GiB へ引き上げたため、当初の４ GiB 上限を６ GiB に変更した。foreground 化失敗と Android 実機は未検証。次はこの失敗経路と Android 8–9 の保存方式を確認する。
- Android Manifest の不正な `TODO` アイコンを仮のベクター画像に置き換えた。従来のバックアップ無効方針に合わせ、旧 OS の `fullBackupContent` と Android 12 以降のクラウド・端末間転送の除外ルールを明示した。Android debug APK と lint は成功し、Manifest の対象警告は lint レポートにない。実際の復元・端末間転送は未検証。`dataSync` の種別と権限は既存のままで、Play Console の申告と広い画像権限の適格性はリリース時の未確認事項として PLAN に記録した。次はバックアップ動作と配布ポリシーを確認する。
- Desktop 配布物を Gradle から再生成し、Linux の隔離 Xvfb で実 renderer による PNG 保存、実ファイル名の通知、別 X11 クライアントからのファイル URI 取得を再確認した。メモリ２ GiB・CPU２コア相当・スワップ禁止・90秒上限で実行し、保存画面 `test-reports/desktop-saved-clipboard-c1ek6v8c-saved.png` のプレビューと通知も確認した。Windows・実際の外部画像ビューアでの動作は未検証。次は Desktop の行操作や結合範囲への挿入と、未検証の対象環境を確認する。
- Desktop の結合セルに隣接する空セルを長押しし、メニューから結合途中に行を挿入する画面試験を追加した。Linux の隔離 Xvfb で結合範囲の拡張、下の画像の座標変更、入力ファイルの保持、表の永続化を確認した。段階ログと画面は `test-reports/desktop-grid-insert-jftb9jad.log` と同名の PNG、試験は `tests/integration/desktop_grid_merge_insert.py`。メモリ２ GiB・CPU２コア相当・スワップ禁止・60秒上限で実行。Desktop の空行削除、結合途中への列挿入、Windows は未検証。次はそれらの操作を確認する。
- Desktop の画面試験に `--remove-row` を追加し、画像に挟まれた空セルの長押しから空行を削除した。Linux の隔離 Xvfb で下の画像の座標更新、両入力の保持と表の保存を確認した。既存の結合途中への行挿入も変更後に再試験して成功した。段階ログ・画面は `test-reports/desktop-grid-remove-c_ugfcbc.log` と同名の PNG。各試験はメモリ２ GiB・CPU２コア相当・スワップ禁止・60秒上限で実行。結合途中への列挿入、Windows は未検証。次はこれらを確認する。
- Android と Desktop で共通の `PicTsumuUiState` を Koin 供給し、編集・プレビュー・保存進捗／ログ／結果を共有型に移した。Android の `MainViewModel` は共有状態と画面固有状態を保持し、Service の保存処理は共有状態を更新する。Android 固有の URI は境界で変換し、画面再生成時も同じ編集状態を使う。Android ホスト・Desktop 単体試験、Android APK・計測試験 APK・Desktop 配布物のビルド、Linux Xvfb の実保存とコピーが成功。Android 14 x86_64 の隔離エミュレーターで画面再生成・保存ログ３件と Service の保存・失敗・再接続・中止７件が成功した。初回 Service 連続試験は低速環境で待機期限が再生成前に尽き、後続にも影響したため、各段階の期限と進捗確認を修正して再試験した。エミュレーターは CPU２コア・スワップ禁止・メモリ６ GiB 上限で起動し、上限到達後７ GiB に変更、終了後に停止・削除した。Windows、Android 実機、プロセス破棄後の新しい状態復元は未検証。次はこれらと P2 の残項目を確認する。
- Android の `onCreate` で履歴表示 Intent を初回起動時だけ読み、画面再生成時は未処理の要求を保存済み状態から復元するようにした。`onNewIntent` の新規要求は引き続き処理する。Android 14 x86_64 エミュレーターで履歴要求の再処理防止・編集状態復元と共有画像の再生成・重複・不正入力を含む６試験、Android ホスト単体試験と APK ビルドが成功した。エミュレーターはメモリ７ GiB・CPU２コア相当・スワップ禁止で実行後に停止・削除した。プロセス破棄後の履歴要求の復元と実機は未検証。
- 共通の `BusyReason` と `EditorState.busyReason` に画像選択・取込み・編集・プレビュー・保存・権限待ち・一時領域操作の排他状態を集約し、Android ViewModel の `choosing`／`importing` と Desktop の選択中フラグを削除した。完了時は当該理由だけを解除し、先行操作の完了が別の操作を解除しないようにした。ピッカー結果がエディター読込み前に届いた場合は読込み後に処理する。共通 Desktop／Android ホスト・Desktop・Android 単体試験、両 APK と Desktop 配布物のビルドが成功。Android 14 x86_64 で画面再生成・共有６試験、実 Photo Picker１試験、取込み／プレビュー／保存９試験、通知権限拒否１試験、最終版の再生成３試験が成功した。Linux Desktop の隔離 Xvfb で画像選択・サムネイル中止・再取込みを確認した。エミュレーターはメモリ７ GiB・CPU２コア相当・スワップ禁止で停止・削除。プロセス破棄後のピッカー結果が読込みより先に届く経路、Windows・Android 実機は未検証。
- `EditorState` を廃止し、表・画面・選択・`BusyReason` と編集操作を `PicTsumuUiState` に統合した。読込み中／成功／失敗を `LoadStatus` で明示し、読込み中・失敗時の編集を拒否する。Android と Desktop は同じ状態オブジェクトへ読込み結果を反映し、Android の画面再生成時にもインスタンスを維持する。共通 Desktop／Android ホスト・Desktop・Android 単体試験と両 APK・Desktop 配布物ビルドが成功。Android 14 x86_64 の計測19試験で再生成、取込み中止、保存、Service 再接続と破損表の拒否を確認。Linux の隔離 Xvfb で取込み中止・再取込みと実保存・ファイルコピーも成功した。エミュレーターはメモリ７ GiB・CPU２コア相当・スワップ禁止で実行後に停止・削除。Windows・Android 実機とプロセス破棄後の復元は未検証。
- Android の `MainActivity` の I/O 直列化を `PicTsumuUiState` 内の共通 Channel へ移す案を検討した。Android はプロセス共通状態にキューを置けるが、Activity 再生成と再起動時の順序、Compose 状態のメインスレッド更新、Service の保存・中止をキュー外で扱うこと、処理例外と終了時の扱いが必要。Desktop は独自の終了・中止処理を持つため一括移行せず、順序と終了契約を確認してから接続する。コード変更・実行検証はまだ行っていない。
- `PicTsumuUiState` の表・選択・編集・プレビュー・読込みを不変の `EditorSnapshot` と `StateFlow` に移行し、Compose 側で購読する。保存進捗は別 Flow を維持。状態内に種別付き Channel と遅延開始の `EmptyScope` Job を追加し、Desktop の main 終了時にキャンセルする。キューの中断を挟む順序、失敗後の継続、停止後の投入拒否を Desktop 単体試験で確認した。共通 Desktop／Android ホスト、Android／Desktop 単体試験と両 Android APK・Desktop 配布物のビルドが成功。既存の Android 計測試験の古い Activity 上のプレビュー参照は共有状態への参照に修正した。Linux Xvfb では取込み中止・再取込みを確認した。接続 Android 端末がないため計測試験の実行は未了。既存の各プラットフォームの Executor は引き続き使用しており、新しい Channel への接続が次の作業。
- Android の表読込み、画像取込み、編集、プレビュー、出力設定保存、一時領域操作を `MainActivity` から `MainViewModel` へ移し、`PicTsumuUiState` の Channel で直列化した。I/O は IO dispatcher で行い、画面状態の反映を待ってから次の処理へ進む。ViewModel 消滅後の古い画面への結果反映を抑え、Activity 再生成では同じ ViewModel の読込みを重複実行しない。Android 14 x86_64 の一時エミュレーターで、取込み中止・失敗・JNI プレビュー・保存・画面再生成・保存 Service 再接続に加え、取込み中の Activity 終了後に再起動して先行取込み完了を待つ試験を含む20試験が成功。エミュレーターは当初メモリ 7 GiB、上限到達後 8 GiB、CPU 2 コア相当、スワップ無効で実行し、停止・削除した。Android 実機とプロセス破棄後の復元は未検証。Desktop の独立 Executor は未移行。
- Android のキュー処理から ViewModel の破棄による共有状態更新の抑止を除き、I/O の範囲だけ `dispatcherProvider.io` へ切り替えるようにした。表の再読込み開始を先行操作の後へ並べ、待機中の新画面には読込み状態を示す。操作失敗・回収警告・一時領域エラーを共有 `EditorSnapshot` に保持する。`runCatching`／`Result.fold` は必要な箇所で `try`／`catch`／`finally` へ変更し、キューのキャンセルは受信ループの `isActive` で区別する。初回 Android 試験では取込み状態の解除と Compose 側の再設定が競合したため、Activity から重複する取込み状態更新を除き、ジョブ完了後に BusyReason を解除するよう修正した。Android 14 x86_64 の一時エミュレーターで、Activity 終了後の取込み完了・編集失敗と再表示、取込み中止、画面再生成、プレビュー、保存 Service を含む22試験が最終的に成功。共通 Desktop・Android ホスト、Android ホスト単体試験と両 APK ビルドも成功し、個別操作とキュー全体のキャンセルを単体試験で確認した。エミュレーターはメモリ 8 GiB・CPU 2 コア相当・スワップ無効で実行後に停止・削除。Android 実機とプロセス破棄後の復元は未検証。
- `PicTsumuUiState.enqueueBusy` を追加し、ビジー状態の予約・重複拒否・完了時の解除を共通化した。チャネル投入失敗と未実行のまま破棄された操作も予約を解除し、並行投入を原子的に制御する。Android の画像取込み・表編集・プレビュー・一時領域操作を移行し、編集結果はビジー状態のまま表と名前の下書きを更新する。共通単体試験で待機中・同時投入・例外・キュー停止・投入失敗と下書き保持を確認し、共通 Desktop／Android ホスト、Android／Desktop 単体試験と両 Android APK が成功。Android 14 x86_64 の取込み・中止・画面再生成・プレビュー・保存 Service の22試験が成功した。一時領域試験は前の試験の共有警告が残り１件失敗したため、試験間で警告を初期化して３件すべて成功。エミュレーターはメモリ 8 GiB・CPU 2 コア相当・スワップ無効で実行後に停止・削除した。Android 実機と Windows は未検証。
- 共通キューの終了を `closeQueue` に整理した。Channel を閉じて処理 Job をキャンセル・完了待ちし、受信側の `finally` で残りを非中断の `tryReceive` で読み切って未実行のビジー予約を解除する。遅延開始前に Job がキャンセルされた場合は未配送コールバックでも解除する。Desktop の main はアプリ終了後に完了まで待つ。共通単体試験で実行中の後片付けの完了待ち、待機中の破棄・予約解除、起動前終了を確認。共通 Desktop／Android ホスト、Android／Desktop 単体試験と Desktop 配布物のビルドが成功。Linux Xvfb のメモリ 2 GiB・CPU 2 コア相当・スワップ無効の環境でウィンドウを通常終了し、プロセスの正常終了を確認した。Windows と Android 実機は未検証。
- キューの未実行項目を読み切る `discardRemaining` の呼出しを Job 完了ハンドラーの１か所に集約した。`closeQueue` は Channel を閉じて Job をキャンセル・待機し、完了ハンドラーの破棄終了も待つ。受信コルーチンの開始前に親スコープがキャンセルされた場合の予約解除を単体試験に追加し、既存の実行中後片付け・待機中破棄の試験も成功した。共通 Desktop／Android ホスト、Android／Desktop 単体試験と Desktop 配布物のビルドが成功。Linux Xvfb でウィンドウの通常終了も確認した。Windows と Android 実機は未検証。
- Android の `loadStarted`／`awaitingLoad` と ViewModel 単位の再読込みを廃止した。同一プロジェクトは同じプロセス内では共有状態を再利用し、取込みや保存の進行中に Activity を開き直しても再読込みしない。初期読込みは受付時に `BusyReason.LOADING` を予約し、キュー待ちから編集を禁止する。失敗・未実行での破棄後も予約を解除し、ロード中に届いたピッカー結果は完了後に処理する。Desktop の初期読込みも LOADING のビジー状態とし、保存状態との整合を確認した。共通 Desktop／Android ホスト、Android／Desktop 単体試験と Android の両 APK ビルドが成功。Android 14 x86_64 で取込み・再生成・共有画像・保存 Service の25試験、および初期ロード待ち・選択結果保留を追加した取込み14試験が成功した。一時エミュレーターはメモリ 8 GiB・CPU 2 コア相当・スワップ無効で実行後に停止・削除。実際のプロセス破棄後の復元、Android 実機、Windows は未検証。
- Kotlin のクラス内宣言順を全 167 ソースファイルで検査し、companion・入れ子型・プロパティ・関数・init の順に整理した。プロパティ同士の初期化順を維持し、init 移動の影響を確認した。Kotlin PSI を使う `checkKotlinDeclarationOrder` を Gradle の各 `check` に接続し、意図的な順序違反を検出して失敗することを確認した。共有 UI 状態、Android ViewModel、設定項目などに KDoc を追加し、既存の説明コメントの一部を KDoc に移行した。共通 Desktop／Android ホスト、Android／Desktop 単体試験、Android 計測試験のコンパイルは成功。KDoc は全宣言にまだ行き渡っていないため、残るクラス・プロパティ・関数を実装と照合して記述する必要がある。
- KDoc の整備を継続し、共通の表・描画要求・サムネイル・セル設定・保存失敗履歴、Desktop の画像取込み・ドラッグ＆ドロップ・renderer、Android の画像アクセスと取込み中止・進捗を追記した。共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査は成功。KDoc 未記述はまだ残るため、残る宣言を実装と照合して追記する。
- `beginLoading` は IDLE または既に予約済みの LOADING からのみ開始し、他の busy 状態なら表や画面を変更せず例外にするよう修正した。保存中に読込みを重ねる旧試験を廃止し、他の全 busy 理由の拒否と状態保持、既存の LOADING 予約からの開始を試験した。共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。Android 計測試験の実行と実機確認は行っていない。次は未記述の KDoc を整備する。
- Android のキュー操作で例外捕獲後の共有 UI 状態更新を `isActive` で抑止しないよう変更した。初期読込み、一時領域、設定保存、画像取込み、表編集、プレビューの後処理をキャンセル時にも行い、画像取込みのユーザー中止を失敗通知しない判定は維持した。共通キューのキャンセル時にプレビュー結果と終了状態を更新し、busy を解除できる単体試験を追加した。共通 Desktop／Android ホストと Android 単体試験、Android 計測試験のコンパイル、Kotlin 定義順検査が成功。Android 計測試験の実行は未実施。次は未記述の KDoc を整備する。
- Android の共有キュー操作の例外捕獲箇所に `LogTag` のエラーログを追加し、読込み、設定保存、取込み、表編集、プレビュー、一時領域処理の例外とスタックトレースを Logcat に記録するようにした。キャンセル後の状態更新とユーザー中止時の通知判定は維持する。Crashlytics は現在 DI 実装がなくフォールバックは無処理。共通 Desktop／Android ホスト、Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。実機での Logcat 出力は未確認。次は未記述の KDoc を整備する。
- Android のキュー処理で捕捉した例外を `LogTag` に加えて `crashlytics.record` に渡すようにした。計測実装を後から DI 登録すれば同じ呼出しを利用でき、計測側が例外を投げた場合もログに記録して UI の後処理を続ける。共通 Desktop／Android ホスト、Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。実際の計測実装と端末での動作は未検証。次は未記述の KDoc を整備する。
- `reportFailure` のメッセージを省略可能にし、各呼出しの固定文言を削除した。例外計測側が失敗した場合は追加のログを出さず処理を継続する。Android のログ出力を行単位かつ本文 3800 バイト以下に分割し、modified UTF-8 のバイト数とサロゲート対を考慮して長い日本語・絵文字・スタックトレースを保持する。Android ホスト単体試験で長文、絵文字、空行と例外の分割を検証し、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。端末 Logcat の実出力は未確認。次は未記述の KDoc を整備する。
- `AppendRecorderStack.kt` と `LogTag`・例外計測の呼出し経路をレビューした。同じ例外への繰り返し追加と並行更新、書換え禁止のスタックトレースに対する契約、ログ出力による元例外の改変と後続計測への影響を確認した。実装変更・実機検証は行っていない。次はレビュー結果に基づいて方針を決める。
- 例外スタックの処理を `mergeStackTrace` と `replaceStackTrace` に分離し、再記録時は以前の区切り以降を新しい記録箇所に置き換える。除外プレフィックスは元と記録側の両方に適用し、生成に失敗しても元の例外を返す。設定が例外を投げた場合は元を cause に持つラッパーを試し、書き換え無効で黙って無視される場合は元の例外をそのまま返す。共通 Desktop 単体試験で両経路・結合・繰返し・除外を確認し、共通 Android ホスト、Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。実際の Crashlytics は未接続。次は未記述の KDoc を整備する。
- 例外スタックの結合時、除外プレフィックスの適用を記録箇所のスタックだけに変更し、元の発生箇所はそのまま保持するようにした。同じ除外対象が両方にある場合の保持・除外と再記録時の置換を単体試験で確認。共通 Desktop・Android ホストの単体試験が成功。次は未記述の KDoc を整備する。
- Android の `MainViewModel` に残っていた Compose `mutableStateOf` ６項目を `MainActivityState` と `MutableStateFlow` に集約し、Compose は `collectAsState()` で購読するよう変更した。既存のプロパティ操作と復元処理を保ち、各項目の更新は `update` で他項目を維持する。Android 単体試験、計測試験のコンパイルと Kotlin 定義順検査は成功。StateFlow 更新と Activity 再生成後の保持を確認する計測試験を追加したが、接続端末がなく実行は未了。次は端末またはエミュレーターで画面試験を実行する。
- Android の初回ロード中に ACTION_SEND が届く経路を確認した。ロード中の `editor` は null なので busy 判定を通り、画像 URI を `pendingSharedImage` に保持し、ロード完了後に配置待ちへ進む。ロードキューを意図的に停止して保留を確認する計測試験を追加し、ViewModel 整理後に古いエラープロパティを参照していた既存計測試験も修正した。Android 単体試験と計測試験のコンパイルは成功。端末未接続のため追加計測試験は未実行。次はエミュレーターまたは端末で共有画像・再生成を検証する。
- Android の `MainActivity` に、画面状態、Activity ライフサイクル、ピッカー・権限・共有・保存・容量確認の KDoc を追加した。Android 本体のコンパイル・単体試験と Kotlin 定義順検査は成功。計測試験のコンパイルは既存テストが削除済みの `MainActivity.editor` を参照して失敗したため未検証。次は計測試験を現在の UI 状態 API に合わせる。
- Android 計測テストを現行の MainActivity／MainViewModel の構成に合わせた。ロード済みの共有 UI 状態をテスト専用補助から取得し、画像取込みや出力設定は ViewModel、表編集は ViewModel と repository へ接続する。表編集の期待値は操作受付時に取得する従来のタイミングを維持した。計測テストのコンパイル、共通 Desktop／Android ホスト・Android 単体試験、Kotlin 定義順検査が成功。接続端末がなく計測試験の実行は未了。次は端末またはエミュレーターで画面試験を確認する。
- Android の画像アクセス権状態を Compose 側の状態として保持し、Activity の再開時と権限要求結果の受信時に再確認するようにした。設定画面はその状態を参照し、ViewModel の状態から権限情報を更新する処理を廃止。Android 単体試験、計測試験のコンパイル、Kotlin 定義順検査は成功。既存の権限要求・許可画面試験の端末実行は未了。次はエミュレーターまたは端末で権限変更後の表示を確認する。
- 保存画面の出力名と Android 保存先をタップ式の編集ダイアログに変更し、Desktop 保存先は行のタップで OS のフォルダーピッカーを開く。出力名編集にはリスト図柄のボタンと、日時・連番マクロと説明を並べる一覧ダイアログを追加し、選択範囲の置換とカーソル位置への挿入を維持した。取消時は変更を破棄し、確定時に反映する。英語・日本語リソースと Android のマクロ UI 試験を更新。共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイル、Kotlin 定義順検査が成功。Linux Xvfb の Desktop で保存画面・入力欄・一覧・挿入後の表示とフォーカスを確認。Android 計測試験の実行、狭い画面、日本語・ライトテーマ、Windows 実機は未検証。次は Android 画面で選択範囲の置換・確定と保存先ダイアログを確認する。
- Android の出力名・保存先の保存から `Handler` と 400ms の遅延を廃止し、ダイアログ確定または下書き復元時に共有キューへ直ちに投入するようにした。保存失敗時の未保存状態と、画面中断・ViewModel 終了時の再試行は維持し、古い失敗が新しい名前や保存先の状態を汚さないよう両方を照合する。確定後のキュー順序を確認する Android 計測試験を追加。共通 Desktop／Android ホスト、Android 単体試験、計測試験のコンパイルと Kotlin 定義順検査が成功。計測試験の端末実行と保存失敗後の実画面での再試行は未検証。次は Android 端末またはエミュレーターで確認する。
- 出力名・Android 保存先の編集ダイアログで検証結果が不正なときは OK を無効にし、入力中に修正できるようにした。空の保存先は Pictures 直下として許容する。Android の Bundle から出力名・保存先の下書き保存と復元を削除し、初期ロードは保存済み表の値だけを使う。不正な名前・未知のマクロ・不正な保存先と有効値を対象にした画面試験を追加し、共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。Android 端末での画面試験とプロセス復元の実行は未了。次は端末またはエミュレーターで実行する。
- Linux Desktop の保存名ダイアログを Xvfb で確認し、空欄の確定拒否と、有効名への修正・確定を操作した。空欄時のエラーに内部例外文言が表示されていたため、英語・日本語の「ファイル名を入力してください」に変更し、Desktop で再表示を確認。共通・Android・Desktop 単体試験、Android 計測試験のコンパイル、Kotlin 定義順検査は成功。最初のビルドは Compose Resources の生成物の不整合で失敗し、共通生成物の再生成後に成功した。Android 14 エミュレーターの画面試験を開始したが、仮想化支援がなくサービスの再起動も発生し、結果を引き続き確認中。次は Android 画面試験結果を確認し、Desktop の独立 Executor 移行を進める。
- Android 14 x86_64 AVD を読み取り専用・ゲストメモリ 2 GiB・CPU 2 個・KVM なしで起動し、最新のアプリと計測 APK を構築・インストールした。`FileNameMacroUiTest` の開始までは確認できたが、端末内サービスの再起動が続き System UI が ANR となったため、試験結果は未取得のまま一時エミュレーターを停止した。停止時にエミュレータープロセスは異常終了したが、adb に端末は残っていない。ホスト側のエミュレーター RSS は最大約 6.8 GiB、スワップ設定の変更はしていない。最初の計測起動はパッケージ名の指定ミスで失敗し、正しいパッケージで再実行した。Android ダイアログ検証は未了。次は KVM を利用できる環境または Android 実機で再実行し、それまで Desktop 側の P2 残作業を進める。
- Desktop 保存名ダイアログの Xvfb 試験 `tests/integration/desktop_filename_dialog.py` を追加し、空欄で OK を押してもダイアログが残ること、取消で名前が変わらないこと、有効な名前が保存されることを２回確認した。進捗はディスク上に逐次記録し、画面画像も保存する。試験方法を README と自動試験計画に追加。Android 14 の試験は KVM がない環境で System UI の ANR により未完了。次は Desktop の独立 Executor 移行を進める。
- Desktop の画像取込み・セル編集などの完了処理を、busy 状態のまま新しい表を共有状態へ反映し、その後 finally で busy を解除する順序に修正した。出力名・保存先の下書きは共通の `replaceTableWhileBusy` で維持する。画像取込み時に古い表が IDLE として通知されない単体試験を追加し、一時的に旧順序へ戻した場合は失敗することも確認。共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験コンパイルと Kotlin 定義順検査が成功。Linux Xvfb で取込み中止時の表と元画像の保持・一時ファイル回収、実 renderer による再取込みを確認した。Desktop の独立 Executor から共通キューへの移行、Android／Windows 実機は未了。次は終了・中止の契約を保持して Desktop の処理キューを移行する。
- 保存名と Android 保存先の編集ダイアログを Compose の `rememberSaveable` で保持し、Activity 再生成時に開閉状態と入力途中の値を復元するようにした。保存名は `TextFieldValue.Saver` で選択範囲も保持し、プリセット一覧の開閉状態も復元する。確定済みの出力設定を ViewModel の Bundle に重複保存する方式は戻していない。Android の画面試験に選択範囲と保存先の入力途中の再生成を追加し、共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。端末・エミュレーターでの追加試験実行は、KVM 不在の Android 14 エミュレーターで System UI が ANR となったため未了。次は端末で再生成とマクロ挿入を検証し、Desktop の処理キュー移行を進める。
- Desktop の行列編集、セル設定、画像削除、移動、結合・解除を `PicTsumuUiState.enqueueBusy` へ移した。受付時に busy を予約し、既存の単一 IO Executor を coroutine dispatcher として共有することで未移行処理との IO の同時実行を防ぎ、保存後に共通状態へ反映して予約を解除する。先行キュー処理が停止中でも編集受付から busy になり、先行処理後にのみ永続化される単体試験を追加。共通 Desktop／Android ホスト、Desktop／Android 単体試験、Android 計測試験のコンパイルと Kotlin 定義順検査が成功。Linux Xvfb で結合範囲への行挿入と空行削除、画像位置・保存を確認した。初期読込み・取込み・設定保存・プレビュー・最終保存・回収はまだ独立 Executor を使用し、終了時の未実行編集破棄と Windows 実機は未検証。次は終了・中止時の動作を試験し、残る処理を移行する。

- 出力名・Android 保存先のダイアログについて、入力中の検証、不正値の確定禁止、取消時の破棄と確定後の表への保存を確認した。出力名の検証結果は入力値だけでキャッシュせず、検証条件が変わった場合にも再評価する。共通 Desktop・Android ホストの単体試験と Android 計測試験のコンパイルは成功。Android 画面試験は端末が利用できず未実行。次は実機でダイアログの検証と画面再生成を確認する。

- Desktop の作業領域の容量確認・手動削除を共通キューへ移し、受付時に busy を予約して処理結果の反映後に解除するようにした。先行キュー処理を待つことと既存の回収・他プロセス保護を Desktop 単体試験で確認した。終了時に未実行の表編集を破棄して busy を解除する試験も成功。Desktop 全単体試験と Kotlin 宣言順検査が成功。自動回収や初期読込み・取込み・設定保存・プレビュー・最終保存は未移行であり、次に終了・中止の契約を保って移行する。Windows 実機は未検証。

- Desktop の初期読込みを共通キューへ移し、IO は従来の単一 Executor で実行した。先行処理がある間は読込みを開始せず LOADING のまま編集を禁止することを単体試験で確認。Desktop 全単体試験と Kotlin 宣言順検査が成功。設定保存は通常終了時の書込み完了を保証する終了手順との整合が必要で、取込み・プレビュー・最終保存・自動回収とともに移行が残る。Windows 実機は未検証。

- Desktop の画像取込みを共通キューへ移し、受付時から busy を予約し、コピー・サムネイル作成後に表を反映してから解除する。先行処理の待機中に取込みを中止し、表と保存データが変わらないことを単体試験で確認。Desktop 全単体試験と Kotlin 宣言順検査が成功。配布物を更新し、Java ヒープ 512 MiB 上限の Linux Xvfb で画像選択・中止・一時ファイル削除・実 renderer による再取込みを確認した。最初の画面試験はサンドボックス内で Xvfb に接続できず、権限付きで再実行した。設定保存・プレビュー・最終保存・自動回収の共通キュー移行と Windows 実機での検証は残る。

- Desktop プレビューを共通キューへ移し、受付時から busy と表示中状態を保持して、描画結果またはエラーを反映した後に解除する。先行処理待ちの状態、実 renderer による寸法と一時ファイルの回収を Desktop 単体試験で確認。Desktop 全単体試験と Kotlin 宣言順検査が成功。設定保存・最終保存・自動回収の共通キュー移行と Windows 実機の確認は残る。

- Desktop の使用中画像の自動回収再試行を共通キューへ移行した。別 renderer のロック解放後もキューの先行処理が終わるまでは画像・サムネイルを保持し、その後回収されることを Linux の Desktop 単体試験で確認。Desktop 全単体試験と Kotlin 宣言順検査が成功。設定保存と最終保存の共通キュー移行、および Windows 実機での検証は残る。

- Desktop の最終保存を共通キューへ移し、受付時に busy を予約し、結果または失敗履歴の更新後に解除する。先行処理待ちの中止で出力を作らず表を保持する試験を追加し、保存成功・失敗・ログを含む Desktop 全単体試験が成功。共通 Desktop・Android ホスト単体試験、Android 計測試験のコンパイル、Kotlin 宣言順検査も成功。設定保存のキュー移行と通常終了時の永続化、Windows と Android 実機での検証は残る。

- Desktop の出力名・出力設定の保存を共通キューへ移し、通常終了時は最後に受け付けた設定書込みまで完了を待つようにした。先行処理でキューを停止して終了を要求し、出力名と形式・品質などが永続化される単体試験を追加。Desktop 全単体試験、共通 Desktop 単体試験、Kotlin 宣言順検査が成功。Windows・Android 実機、および設定保存の失敗時に通常終了する画面経路は未検証。次は残る P2 チェック項目と各環境の検証を進める。

- 保存ボタン押下後の入力・容量の非同期検査中にプレビューが変化した場合に備え、保存開始直前に最新のプレビュー処理中・エラー・画像の有無を再確認するようにした。未要求・処理中・失敗・画像なしの拒否を共通単体試験で確認。共通 Desktop・Android ホストと Desktop 単体試験、Android 計測試験のコンパイル、Kotlin 宣言順検査が成功。非同期検査中の画面操作と Windows・Android 実機は未検証。次は残る P2 項目の実装と検証を進める。

- 共通キューの予約なし項目に完了・未実行破棄時の後処理を設け、Desktop の設定書込みがキュー終了で破棄された場合も終了待ちを解除するようにした。キューを先に閉じてから Desktop を終了する単体試験を追加。共通 Desktop・Android ホスト、Desktop 単体試験、Android 計測試験のコンパイルと Kotlin 宣言順検査が成功。通常終了時の設定保存待ちは維持する。Android 8–9 は共有領域でハードリンクが拒否される問題が残り、Android 10 以降の IS_PENDING は利用できない（https://developer.android.com/training/data-storage/shared/media）。既存ファイル保護と未完成画像の非公開を両立する方式と実端末検証は未了。

- 共通キューの busy 操作に未実行破棄時の後処理を追加し、Desktop の取込み進捗・プレビュー処理中表示・保存中状態をそれぞれ解除するようにした。先行処理でキューを止めて３種類の要求を破棄し、busy と表示状態が残らないことを Desktop 単体試験で確認。共通 Desktop・Android ホスト、Desktop 単体試験、Android 計測試験のコンパイル、Kotlin 宣言順検査が成功。Android 8–9 の画像公開と Windows・Android 実機の検証は引き続き未了。

- 共通キューの未実行項目の破棄時に後処理が失敗しても、例外を通知したうえで後続項目と busy 予約の解放を続けるようにした。予約なし・busy 操作の後処理をそれぞれ失敗させ、後続の破棄と busy 解除を確認する単体試験を追加。共通 Desktop・Android ホスト、Desktop 単体試験、Android 計測試験コンパイルと Kotlin 宣言順検査が成功し、最後の試験拡充後も共通 Desktop 単体試験が成功。Android 8–9 の画像公開と Windows・Android 実機の検証は未了。

- Android の画像取込みはキューの実行開始前に進捗と中止制御を用意し、先行処理を待つ間も中止できるようにした。投入失敗・未実行の破棄でも進捗を解除する。先行処理を停止して受付・中止・表と元画像の保持を確認する Android 計測試験を追加した。共通 Desktop・Android ホスト、Android 単体試験、計測試験のコンパイル、Kotlin 宣言順検査が成功。接続端末がなく計測試験の実行は未了。Android 8–9 の画像公開方式と Windows・Android 実機での検証も残る。

- Desktop の最終保存を共通キューへ移した後、配布物を更新して Linux Xvfb の実画面から保存とクリップボードへのファイル URI コピーを再確認した。画面試験に生成 PNG を Pillow で読み込み、19×13 の寸法を確認する検査を追加し、Java ヒープ 512 MiB 上限で再実行して成功。画像は小さい固定 fixture を使用。README と自動試験計画を更新した。Windows と Android 実機、Android 8–9 の画像公開は未検証・未解決。

- Desktop の実画面保存試験で小さな不透明 PNG の全 RGB 画素とアルファを入力と照合する検査を追加し、共通キュー移行後の Linux Xvfb 実画面で成功した。19×13 の画像を使用し、保存後の別 X11 クライアントによるファイル URI 取得も成功。Java ヒープは 512 MiB に制限した。Windows・Android 実機と Android 8–9 の画像公開は未検証・未解決。

- DesktopPreviewTest に実 renderer を使った透明画像の試験を追加し、JPEG 出力指定でもプレビューの透明画素・不透明画素が保持され、指定した不透明背景色がプレビューに反映されることを確認した。対象テストは成功。市松模様自体の今回の実画面再検証、Windows・Android 実機、Android 8–9 の画像公開は未了。

- Desktop の透明プレビューの画面試験 desktop_preview_checker.py を追加。JPEG 選択時に透明部分の市松模様と黒白図柄を Linux Xvfb で画素確認し、画面画像でも配置を確認した。60×40 の小画像を使用し、Java ヒープ上限 512 MiB で成功。README・自動試験計画を更新。Windows・Android 実機と Android 8–9 の画像公開は未検証・未解決。

- Desktop の読込み・取込み・編集・プレビュー・保存・回収などの捕捉例外を LogTag と Crashlytics の DI 抽象へ渡すようにした。破損表の読込み失敗が両方に渡り、例外計測処理自体が失敗しても読込み失敗状態と busy 解除が行われる単体試験を追加。Desktop 全単体試験と Kotlin 宣言順検査が成功。計測実装が DI 提供されていない場合は無処理で、Windows 実機と Android 8–9 の画像公開問題は未了。

- Android の表読込み前に届いたピッカー結果について、URI と配置座標を Activity の保存状態に含め、新しい ViewModel で復元するようにした。同じ ViewModel の画面再生成では古い結果を再投入しない。新旧 ViewModel の復元を確認する計測試験を追加し、Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。端末がなく計測試験と実際のプロセス破棄後の URI 権限は未検証。Android 8–9 の画像公開方式、Windows・Android 実機も未了。

- Android の取込み状態についてホスト単体試験を追加し、受付直後の進捗、中止要求、後着の進捗でも中止状態を維持すること、古い取込みの完了通知が新しい取込みを消さないこと、確定開始後は中止を拒否することを確認した。Android 単体試験が成功。ViewModel・画面を含むキュー待機中止の計測試験と実端末検証、Android 8–9 の画像公開方式は未了。

- Android の保存 Service で捕捉した保存・中止・通知・履歴書込みの例外を LogTag と Crashlytics の DI 抽象へ渡すようにした。履歴書込みの失敗がログと計測に渡り、計測自体が失敗しても元の保存失敗を維持するホスト単体試験を追加。Android 単体試験、計測試験コンパイル、Kotlin 宣言順検査が成功。端末でのログ・計測、Android 8–9 の画像公開と Windows・Android 実機は未検証。

- Android の同じ ViewModel が残る画面再生成では、保存時点から消費済みになった共有画像・共有エラー・履歴表示要求などを古い Bundle から復活させないようにした。新しい ViewModel では保存状態を復元する。ピッカー結果と共有画像の両方を確認する計測試験を拡張し、Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。端末がないため追加計測試験と実際のプロセス破棄後の URI 権限は未検証。Android 8–9 の画像公開と Windows・Android 実機も未了。

- 共通キューで捕捉された未処理例外の既定通知先を LogTag と Crashlytics の DI 抽象に変更した。例外計測自体が失敗しても次のキュー処理が続く単体試験を追加。共通 Desktop・Android ホスト、Desktop・Android 単体試験、Android 計測試験コンパイルと Kotlin 宣言順検査が成功。保存先の一時出力回収は現在の renderer のパスベース処理がアプリ所有ディレクトリを前提とし、ユーザー選択の共有フォルダへ安全に適用できないため未実装のままとした。Android 8–9 の画像公開と Windows・Android 実機も未了。

- 現行 P2 変更について共通 Desktop・Android ホスト、Desktop・Android 単体試験、Android 計測試験コンパイル、Kotlin 宣言順検査と Desktop 配布物生成を実行し成功した。自動回収の共通キュー移行後、19×13 の小画像と実 renderer を使った Linux Xvfb 画面試験で、表の初期化後も別 renderer 使用中の入力とサムネイルを保持し、その終了後に自動回収されることを確認した。Java ヒープを 512 MiB に制限した。Android 8–9 の画像公開と Windows・Android 実機、共有保存先の一時出力回収は未了。

- 出力設定の共通キュー移行後、Desktop の出力名ダイアログを Linux Xvfb で再試験し、空欄の確定拒否、取消時の保存済み名称保持、有効名の project.json への永続化を確認した。Java ヒープは 512 MiB に制限した。通常終了直前の書込み待ちは別の Desktop 単体試験で確認済み。Android と Windows の画面、Android 8–9 の画像公開、共有保存先の一時出力回収は未了。

- Android で他の処理中にピッカー結果が返ると取込みが拒否されて URI が失われる経路を修正した。結果処理を ViewModel に移し、保留結果を StateFlow で監視して busy 解除後に取込む。busy の状態が短時間で切り替わっても保留結果の変化自体で画面側の処理を起動する。busy 中に結果を受けて解除後に取込む計測試験を追加。Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。端末がないため追加試験の実行、Android 8–9 の画像公開、Windows・Android 実機は未了。

- Desktop の透明プレビュー画面試験を日本語設定の Linux Xvfb で実行し、JPEG 選択時の市松模様と黒白図柄の画素検査に成功した。画面画像でも日本語ラベルと配置を確認した。Java ヒープ上限は 512 MiB。保存前の非同期検査中にプレビューが変化する画面操作は試験基盤がなく引き続き未検証。Android 8–9 の画像公開、共有保存先の一時出力回収、Windows・Android 実機も未了。

- Desktop の Compose 実画面で、保存前の非同期入力検査を停止中にプレビューを失敗させ、保存が始まらないことを検証する SavePreviewRaceUiTest を追加した。Linux Xvfb で成功し、保存直前のプレビュー再確認を一時的に外すと同試験が失敗することも確認して元に戻した。共通 Desktop・Android ホスト、Desktop・Android 単体試験、Android 計測試験コンパイル、Kotlin 宣言順検査が成功。画面なし環境では本試験をスキップする。Windows・Android 実機、Android 8–9 の画像公開、共有保存先の一時出力回収は未了。

- Desktop の保存前プレビュー競合の Compose 画面試験に正常復帰の検証を追加し、非同期検査中のプレビュー失敗では保存せず、失敗解除後に保存を開始できることを Linux Xvfb で確認した。Java ヒープ上限 512 MiB。Windows・Android 実機、Android 8–9 の画像公開、共有保存先の一時出力回収は未了。

- Desktop の Compose 保存画面試験を拡張し、模擬した画像取込み中は保存ボタンが検査を開始せず、取込みエラー状態が残っていても busy 解除後は保存できることを Linux Xvfb で確認した。併せてプレビューの非同期失敗・復帰後の保存も確認。Java ヒープ上限 512 MiB。実際の取込み失敗から保存までの連続画面操作、Windows・Android 実機、Android 8–9 の画像公開と共有保存先の一時出力回収は未了。

- Desktop の実アプリで壊れた画像の取込み失敗から保存までを続けて検証する画面試験を追加した。Linux Xvfb で renderer の形式エラーと既存表の保持を確認し、エラーを閉じた後に PNG 保存・元画像との全画素一致・ファイル URI コピーが成功した。最初の試験はダイアログを閉じる座標がずれたため保存まで進まず、修正後に成功。Java ヒープ上限 512 MiB。Windows・Android 実機、Android 8–9 の画像公開、共有保存先の一時出力回収は未了。

- Desktop 設定ストアの保存処理で未実装だった例外通知を追加し、LogTag と Crashlytics の DI 抽象へ渡すようにした。書込み失敗は呼出し元へ伝え、計測自体の失敗は無視する。保存先をファイルで塞ぐ単体試験でログ・計測と元の失敗、状態保持を確認し、Desktop 全単体試験と Kotlin 宣言順検査が成功。Android 8–9 の画像公開、共有保存先の一時出力回収と Windows・Android 実機は未了。

- Android でピッカーの配置先や結果を保留中に別の共有画像が届いた場合、共有を busy として拒否し先の入力を保持するようにした。２経路の計測試験を追加し、Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。初回コンパイルは protected の onNewIntent を直接呼んだため失敗し、Instrumentation の呼出しに修正した。端末がなく計測試験は未実行。PLAN.md の Desktop キュー移行に関する古い未了記述も修正。Android 8–9 の画像公開、共有保存先の一時出力回収、Windows・Android 実機は未了。

- Desktop の出力名ダイアログ画面試験に、確定操作直後に WM_DELETE_WINDOW で通常終了を要求し、正常終了後も出力名が永続化される確認を追加した。Linux Xvfb で空欄拒否・取消・有効名保存とともに成功。Java ヒープ上限 512 MiB。Windows 実機での通常終了、Android 実機、Android 8–9 の画像公開、共有保存先の一時出力回収は未了。

- Desktop の実 renderer 保存中の通常終了試験を見直し、中間作業の検査が旧接頭辞 .render- を使っていた誤りを修正した。現在の .pictsumu-render- が残らず、保存状態が中止となり、表・入力が保持され、出力先が空であることを確認。DesktopControllerTest の13試験が Linux で成功。作業先は ext4 の test-reports/tmp、Java ヒープ上限 512 MiB とし、行進捗開始後すぐ中止した。Windows・Android 実機、Android 8–9 の画像公開、共有保存先の異常終了後の一時出力回収は未了。

- Desktop の通常終了時、保存要求が renderer 起動前でも中止要求を先に記録するようにした。キューで待機中の保存について通常終了後に処理を進めても中止状態となり、出力を作らず表を保持する単体試験を追加。DesktopControllerTest と Kotlin 宣言順検査が成功。実 renderer 描画中の終了試験も同時に成功し、試験領域は ext4、Java ヒープ上限は 512 MiB。Windows・Android 実機、Android 8–9 の画像公開、共有保存先の異常終了後の一時出力回収は未了。

- PicTsumuUiState のキュー投入を trySend から EmptyScope.launch による send へ変更した。無制限 Channel への送信は中断しないため UNDISTPATCHED 開始で受付結果と投入順を確定し、閉鎖時は onUndeliveredElement が未配送項目を破棄する。閉鎖済みキューで busy の破棄と通常項目の完了処理が各１回であることを追加試験した。共通 Desktop・Android ホスト、Desktop・Android 単体試験、Android 計測試験コンパイル、Kotlin 宣言順検査が成功し、追加試験後も共通キュー単体試験が成功。Windows・Android 実機、Android 8–9 の画像公開と共有保存先の一時出力回収は未了。

- send を使う共通キューについて、４スレッドからの投入と終了を競合させる単体試験を追加した。受付前に閉鎖された項目も含め210項目の完了処理がそれぞれ１回だけ呼ばれることを確認し、UiQueueTest が成功。Android・Windows 実機での同時実行、Android 8–9 の画像公開、共有保存先の一時出力回収は未検証・未了。

- Android の保存権限待ち要求についてホスト単体試験を追加し、表のコピーが元データの変更に影響されず、重複要求を拒否し、保留要求を一度だけ取り出せることを確認した。Android 単体試験が成功。権限ダイアログ・画面再生成の今回の端末試験、Android 8–9 の画像公開、共有保存先の一時出力回収、Windows・Android 実機は未了。

- Android の MediaStore 保存失敗後、未完成画像の削除が失敗した場合に、その対象 URI と回収失敗を保存エラーとして表示・履歴に残すようにした。ユーザー中止中でも回収失敗は単なる中止にせず、元の失敗と削除例外を保持する。削除成功・件数ゼロ・削除例外と中止判定のホスト単体試験、Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。実プロバイダーで削除を拒否された場合の画面試験、Android 8–9 の画像公開、共有保存先の一時出力回収、Windows・Android 実機は未了。

- Android の MediaStore 保存で、IS_PENDING を解除する前にもプロバイダーが返す保存先を照合するようにした。不一致なら公開せず回収し、公開後も再照合して実際のファイル名を取得する。公開前後の不一致・公開後の改名をホスト単体試験で確認し、Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。変更後の実プロバイダー・実端末、Android 8–9 の画像公開、共有保存先の一時出力回収、Windows 実機は未了。

- AndroidSaveDestinationTest に、MediaStore への一部書込み後の入力読取り失敗と中止を追加し、pending 項目を含む検索で残存しないことを確認する計測試験を用意した。Android 単体試験・計測試験コンパイル・Kotlin 宣言順検査が成功。接続端末がないため追加した計測試験は未実行であり、プロバイダーが削除を拒否する場合の画面検証、Android 8–9 の公開方式、共有保存先の一時出力回収と Windows・Android 実機も未了。

- 出力名と Android 保存先のダイアログ内検証が既に実装され、不正な入力で確定を無効化することと、確定値を表の出力設定として保存する構成を確認した。出力名のマクロ挿入に関する Desktop 単体試験は成功。今回 Android の画面試験は実行していない。

- Android 保存時のストリームコピーが 0 バイトを返し続ける場合、無限ループせず読取り失敗として処理するよう修正した。pending 画像が残らないことを確認する計測試験を追加し、Android 単体試験と計測試験のコンパイルが成功。追加した計測試験の端末実行、Android 8–9 の画像公開と Windows・Android 実機検証は未了。

- Android 保存先へのコピー処理をホスト単体試験から実行できるように分離し、通常コピー、0 バイト読込みの失敗、途中中止を確認した。対象単体試験と Android 計測試験のコンパイルは成功。接続端末はなく、pending 項目の回収と Android 8–9 の共有ストレージ公開は端末での再検証が必要。

- Android の画像取込みで、一時コピー、未確定の管理コピー・サムネイル、サムネイル要求ファイルの削除失敗を既存の回収警告へ渡すよう修正した。削除成功・不存在・失敗のホスト単体試験、Android 単体試験と計測試験コンパイルが成功。実端末での削除失敗と警告表示、Android 8–9 の画像公開は未検証。

- Android のエラーダイアログを閉じる際、表示中のエラーだけを消し、同時に発生していた回収警告・保存エラー・操作エラーを保持するよう修正した。Android 単体試験と計測試験コンパイルが成功。複数エラーが重なった場合の端末画面操作は未検証。

- Android の回収警告と画像削除エラーを同時に設定し、警告を閉じた後に操作エラーが表示されることを確認する計測試験を追加した。コンパイルは成功したが、接続端末がないため試験は未実行。Android 8–9 の画像公開と Windows・Android 実機検証も未了。

- 保存設定の全体背景・二重外枠・間隔・サイズ制限が共通 UI から表設定とレイアウト計算へ接続されていることを確認した。共通レイアウトと Desktop 設定保存の単体試験が成功。PLAN.md の対象不明な「未接続」を整理し、各項目の画面操作と実機検証は未了として残した。

- セル設定ダイアログで、元寸法がない場合も元寸法と制限後寸法を表示できないことを英語・日本語で示すようにした。共通レイアウトの Desktop 単体試験と Android コンパイルが成功。変更後の画面表示、Android・Windows 実機は未検証。

- Android 8.1 の AOSP 共有ストレージ FUSE 実装を確認し、通常の rename は下層の rename に渡されることを確認した。API 26 で排他的 rename とハードリンクが使えなかった既存試験に照らし、上書き防止を満たさない通常 rename への変更は行わない。端末による違いと代替公開方式は引き続き未解決。セル寸法の変更後の実画面確認も未了。

- 寸法不明時のセル設定画面を Linux Xvfb の一時プローブで確認しようとしたが、ダイアログを含む試験が終了待ちとなり中止した。プローブは削除済みで、スクリーンショットを取得できていない。英語・日本語の実画面確認は引き続き未了。

- 寸法不明時のセル設定画面を Desktop 配布物から Linux Xvfb で開き、スクロール後に英語・日本語の両方で元寸法と制限後寸法が表示できない旨を確認した。スクリーンショットは test-reports/cell-unavailable-en.png と cell-unavailable-ja.png。画面操作用の一時スクリプトは削除した。Android・Windows の画面は未検証。

- Desktop の結合セル途中への列挿入を Linux Xvfb の実アプリで検証し、結合範囲の拡張、画像位置、入力保持と表の永続化を確認した。初回はメニューの右挿入を誤選択したため期待値に合わず、左挿入へ修正後に成功。再実行用スクリプトに --insert-column を追加し、README に記載した。Windows・Android 実機は未検証。

- Desktop 保存で中止要求が同時に存在するだけで別の例外を中止扱いにしないよう修正した。明示的な中止例外または renderer の中止状態を使用し、失敗が履歴に残る経路を維持する。既存 DesktopControllerTest は成功。失敗と中止要求の競合を直接再現する試験、Windows 実機は未了。

- Desktop の保存先エラー直後にログ出力経由で中止要求を注入する単体試験を追加し、失敗状態と Room の失敗履歴が保持されることを確認した。実画面と Windows 実機での競合は未検証。

- Android 保存でも中止要求が通常の失敗を隠していたため、JNI の中止戻り値 4、その他の失敗、成功後の中止を区別するよう修正した。公開処理や回収の失敗も中止フラグだけでは隠さない。ホスト単体試験と Android 計測試験のコンパイルは成功。変更後の端末での JNI 中止・失敗競合は未検証。

- JNI から失敗コールバックが来た時点で中止を要求し、戻り値が失敗のままで出力が公開されないことを確認する Android 計測試験を追加した。コンパイルは成功。端末での試験実行は未了。

- Android 画像取込みでも中止要求が通常の読取り失敗を隠していたため、明示的な取込み中止・JNI 中止・要求されたプロバイダー中止を区別するよう修正した。中止要求と読取り失敗の判定を含む Android 単体試験と計測試験コンパイルは成功。端末での競合試験と Desktop 側の同種の判定見直しは未了。

- Desktop 画像取込みの明示的な中止を専用例外で表し、中止要求が別の読取りエラーを隠さないよう修正した。存在しない画像の取込み失敗直後に中止を要求する試験で、エラー表示と表の保持を確認。関連する Desktop 単体試験も成功した。CLI はサムネイルの中止と処理失敗で異常終了コードが共通のため、サムネイル実行中の競合は未解決。

- Desktop CLI の render／thumbnail が協調中止を終了コード 4 で返し、Desktop が中止と失敗を区別するようにした。Linux で実 CLI のサムネイル SIGINT／SIGTERM と描画中の親パイプ切断を確認し、Desktop 全単体試験と cargo fmt の検査が成功。最初の試験は存在しない TMPDIR と旧コードを返す模擬 renderer が原因で失敗し、修正後に成功。強制終了の判別と Windows 実機、変更後の配布物・画面経路は未検証。

- 新しい CLI を含む Desktop 配布物と debug renderer をビルドし、Linux Xvfb の画面で試験用 renderer の取込み中止、表・入力の保持と一時ファイル回収、その後の実 renderer による画像・サムネイルの再取込みを確認した。中止時は試験用 renderer が終了コード 4 を返す。実 renderer を画面から中止する経路と Windows 実機は未検証。

- Desktop のサムネイル renderer が中止要求後に失敗コード 1 で終了するケースを単体試験で再現し、エラー表示と表・入力の保持を確認した。実 renderer を画面から中止する試験は、小画像では操作前に完了するため中止位置を固定する方法が必要で、まだ実施していない。

- 1024×1024 の試験画像で実 renderer の最初の行進捗を受けて一時停止し、Desktop 画面の中止操作を中継して再開・終了コード 4 を確認した。Linux Xvfb で表と入力の保持、一時ファイル回収、実 renderer による再取込みを２回確認。試験用中継プロセスと pidfd による子の後処理を使用する。README に再実行方法を記載。直接起動時の画面中止と Windows 実機は未検証。

- Desktop が実 renderer を直接起動する取込み画面試験を追加し、中止ハンドラー登録後に一時停止、画面から中止して再開し、エラー画面がないこと、表・入力の保持、一時ファイル回収と再取込みを Linux Xvfb で確認した。初回は停止前に renderer が終了したため、ハンドラー登録直後に停止するよう修正して成功。Windows 実機は未検証。

- 実 renderer の画面中止試験で、進捗を待つ間から中継プロセスと子 renderer を pidfd で追跡し、試験失敗時の後処理対象に含めるよう修正した。Linux Xvfb で中止と再取込みを再実行して成功。進捗待ち中の強制失敗を注入した後処理の検証は未了。

- 中継試験の進捗待ち中に意図的に例外を発生させ、renderer と中継プロセスの両方が終了したことを pidfd で確認した。注入試験は意図どおり失敗終了し、直接起動の画面中止・再取込みは後処理変更後も成功。Windows 実機は未検証。

- CLI の協調中止終了コード変更後、Windows GNU 向け CLI をクロスビルドし、Windows 中止試験を終了コード 4 の検査に変更してテストバイナリもクロスビルドした。rustfmt の検査も成功。変更後の Wine と Windows 実機での中止試験は未実行。

- 更新後の Windows CLI を Proton Wine で検証し、Desktop 向け CTRL+C と、描画・サムネイルそれぞれの CTRL+C で終了コード 4、未完成出力の非公開と作業領域の回収を確認した。Wine は専用の ext4 領域、メモリ 1 GiB・スワップ禁止・CPU １コア相当・時間上限で実行し、サーバーと一時 prefix を終了・削除した。到達点は test-reports/wine-p2-control-trace.txt。変更後の CTRL_BREAK_EVENT と Windows 実機は未検証。

- Windows JVM 上の Desktop 画面を Wine で補助検証できるか調べたが、探索した作業領域・/opt・ユーザーのローカルデータには x64 用 Java 実行ファイルが見つからず未実施とした。変更後の Linux CLI について Clippy の全ターゲット・全 feature・警告エラーと rustfmt が成功。Windows 実機・Android 実機と Android 8–9 の画像公開方式は引き続き未了。

- CLI 終了コード変更後の Desktop 配布物で保存成功経路を Linux Xvfb から再確認した。実 renderer が保存した 19×13 PNG を読み込み、入力との全画素一致と不透明度、別 X11 クライアントからのファイル URI 取得が成功。Windows 実機は未検証。

- Android の現在の debug APK を Gradle でビルドし、arm64-v8a と x86_64 の JNI ライブラリが同梱されることを確認した。実機・エミュレーターでの実行は行っていない。Android 8–9 の公開方式は既存ファイル保護と未完成出力の非公開を両立する手段が未確定で、ユーザーに方針を確認中。

- 現在の変更について共通 Desktop 105 件、共通 Android ホスト 79 件、Desktop アプリ 90 件、Android アプリ 21 件の単体試験と Android 計測試験のコンパイルを実行し成功した。一時領域は ext4、Java ヒープ上限は 512 MiB、Gradle は最大２ worker。画面なしの実行であり、端末・画面試験の代替ではない。Android 8–9 の保存方針への回答待ちと Windows・Android 実機検証は継続中。

- 現在の共通 UI で Xvfb の保存・プレビュー競合試験を再実行し、取込み中の保存禁止、入力検査中にプレビューが失敗した場合の保存禁止、復帰後の保存開始を確認した。Java ヒープ上限は 512 MiB、一時領域は ext4。Windows・Android 実機の画面は未検証。

- 保存設定ダイアログを開いた後に処理が始まった場合も、出力名・Android 保存先・全体レイアウトの入力と確定を無効化し、編集途中の値を保持するようにした。共通 Desktop・Android ホストと Desktop アプリの単体試験、Android 計測試験のコンパイルが成功。出力名と保存先の busy 遷移を確認する計測試験は追加済みだが端末実行は未了。Android 8–9 の保存方針は回答待ち。

- 出力名ダイアログの busy 遷移を独立した Desktop Compose 画面試験で確認しようとしたが、ダイアログ操作で終了待ちとなり２回とも中止した。試験用コードは削除済み。実アプリの画面での確認と Android 端末試験は未了。

- Desktop 実アプリで出力名の入力後にウィンドウをリサイズしてプレビューを開始し、処理中の確定が無効であることと処理後に入力値を保存できることを Linux Xvfb で確認した。プレビュー開始を試験用ラッパーで待機させ、入力状態・スクリーンショット・保存済み表を確認。後処理を加えた再試験も成功した。Android 端末と全体レイアウトの同じ遷移は未検証。

- Desktop の全体レイアウト編集中にもプレビューを開始し、処理中の確定拒否、入力した外枠幅の保持と処理後の表への保存を Linux Xvfb の実アプリで確認した。試験用ラッパーと pidfd でプレビューを制御・回収し、再実行手順を README に追加。Android 端末での同じ遷移は未検証。

- 出力名と Android 保存先のダイアログを再確認した。入力中に検証し、不正な値では確定を無効化する実装と、確定値を表の出力設定として永続化する経路は実装済み。確定後のプロセス破棄に備えた Bundle 下書きは保存していない。共通 Desktop 単体試験は成功。Desktop 画面試験は Xvfb のディスプレイを開けず開始できず、Android の画面試験も今回未実行。

- セル設定・複数セル一括設定・セル既定値ダイアログが開いている間に処理が始まった場合、入力と確定を無効にし、入力値を維持するよう修正した。表編集・既定値変更の確認も処理中は確定できない。共通 Desktop・Android ホスト単体試験および Android 計測試験コンパイルが成功。変更後の画面操作、Android・Windows 実機は未検証。次は処理中に開いたセルメニューの各操作を確認する。

- 処理開始前に開いた単一セルメニューと複数選択メニューの編集項目を、処理中は無効化するよう修正した。キャンセルは利用できる。共通 Desktop・Android ホスト単体試験と Android 計測試験コンパイルは成功。busy 遷移時の実画面操作、Android・Windows 実機は未検証。

- Android の行列編集画面試験に、セルメニューを開いたまま busy を開始・解除したときの行追加の無効化・再有効化を追加した。計測試験のコンパイルは成功。端末では未実行で、他のメニュー項目や Desktop の画面も未検証。

- Desktop 配布物を更新し、Linux Xvfb で出力名の空欄拒否・取消・保存・通常終了時の永続化と、プレビュー処理中の確定拒否・入力保持・処理後の保存を再確認した。セルメニューの busy 遷移は未検証。Android は /dev/kvm がなく、端末画面試験は実行していない。

- Android のセル既定値画面試験に、編集中の busy 開始・解除で入力と確定が無効化され、下書きが保持される確認を追加した。計測試験はコンパイル成功、端末では未実行。次は端末を利用できるときにメニューとセル設定の busy 遷移を実行確認する。

- P2 の保存進捗の記述を現行実装と決定済みの構成に合わせた。Service 独自の StateFlow・中止ラムダではなく、共有 PicTsumuUiState の監視と AndroidSaveJob.cancel() を記載した。文書修正のみで新しい動作検証は行っていない。

- 更新後の Linux Desktop 配布物で、マウスドラッグによる表の横スクロール後、空の結合セル右半分へ別ウィンドウから画像をドロップする試験を再実行した。代表セルへの配置と元画像・既存セルの保持を確認。ホイール操作と Windows 実機は今回未検証。

- Linux Xvfb で Desktop の表にマウスホイール入力を送り、表の縦方向の表示位置が変わることを画面の前後比較で確認した。再実行用の試験と README の実行例を追加。横ホイールと Windows 実機は未検証。

- Desktop の縦ホイール試験を強化し、赤い先頭セルが画面外に移動することを画素数で確認した。Linux Xvfb で成功し、ホイール入力を除いた対照は期待どおり失敗した。横方向と Windows 実機は未検証。

- Desktop のホイール試験に横方向を追加した。Linux Xvfb で XTest のボタン 7 を表の端と中央へ送ったが、どちらも先頭セルが移動せず試験失敗。Xvfb／X11 のイベント変換と Compose 側への到達は未確認で、アプリ側の不具合と断定せず引き続き調査する。

- Xvfb の横ホイール試験を独立した AWT ウィンドウで切り分けた。XTest ボタン 5 は MouseWheelEvent として届くが、ボタン 7 は MouseEvent のボタン 5 押下として届いた。前回の方法は JVM へ横ホイールとして伝わっておらず、アプリの横スクロール可否の証拠にはならない。実機器由来の入力は未検証。最初の試行は javac と java のバージョン差で起動せず、Java 17 互換で再試行した。

- Linux Xvfb の Desktop 実アプリで Shift＋縦ホイールを送り、赤い先頭セルが表示範囲から移動することを確認した。再実行用の --shift-wheel を追加。物理的な横ホイール・トラックパッドと Windows は未検証。

- Xvfb のボタン 7 が横ホイールを再現しないことを受け、ホイール試験から誤解を招く --horizontal オプションを削除した。通常の縦ホイールと Shift＋縦ホイールを整理後に Linux Xvfb で再実行し、両方成功。物理的な横ホイール・トラックパッドと Windows は未検証。

- 日本語設定の Linux Desktop 実アプリで出力名ダイアログを確認した。空欄のエラーと確定無効、取消後の値保持、有効名の保存と確定直後の通常終了後の永続化が成功。空欄エラー画面を確認した。プリセット一覧、狭い画面、Android・Windows は今回未検証。

- 出力名ダイアログの Linux Xvfb 試験を拡張し、日本語のマクロ一覧・説明を画面で確認し、日付マクロの挿入と保存を日本語・英語で確認した。初回は試験の座標が３番目の日時マクロを選択し期待値と一致しなかったため、先頭項目に修正して両言語で成功。狭い画面・Android・Windows は未検証。

- Android 保存時の一時作業領域の削除失敗を検出し、保存結果は維持したまま例外を記録して既存の回収警告へ対象を渡すよう修正した。削除成功・失敗・例外・不存在のホスト単体試験と Android 計測試験コンパイルが成功。端末の実際の削除失敗と警告表示は未検証。

- Android の保存・画像操作で回収警告が重なった場合、既存の警告を上書きせず対象と理由を保持するよう共有状態への追加処理を用意した。共通 Desktop・Android ホストと Android アプリの単体試験は成功。複数警告の端末画面表示は未検証。

- 複数の回収警告をパスと理由の別々の連結文字列で保持すると対応が分かりにくいため、組のリストで保持し、表示中の１件を閉じたら次を表示するよう修正した。共通 Desktop・Android ホスト・Android アプリ単体試験と Android 計測試験コンパイルが成功。端末での複数警告の表示は未検証。

- Android の画面試験を２件の回収警告と操作エラーの順次表示まで拡張し、実際の「閉じる」ボタンを探すよう修正した。計測試験のコンパイルは成功。端末では未実行。

- Android 保存 Service の終了処理で foreground 解除、通知文言生成、通知発行が失敗しても例外を記録して保存結果の共有状態への反映を続けるよう修正した。Android 単体試験と計測試験コンパイルが成功。対象の例外を注入した試験と端末実行は未了。

- Android 保存完了処理の通知・状態確定を試験可能にし、foreground 解除と通知の両方が例外を投げてもそれぞれ記録され、保存失敗状態が確定することをホスト単体試験で確認した。中止時は結果通知を出さず中止状態を確定することも確認。Android 計測試験コンパイルは成功、端末での例外注入は未了。

- 回収警告を４スレッドから同時に100件追加し、パスと理由の組を失わず１件ずつ取り除けることを共通 Desktop 単体試験で確認した。adb で接続済み端末はなく、/dev/kvm も利用できないため Android 画面試験は未実行。

- Android リポジトリ内で複数の回収警告が上書きされないよう保持・一括取出しに変更し、表編集が例外で終わる場合も回収警告を共有状態へ渡すようにした。Android アプリ単体試験と計測試験のコンパイルは成功。複数の実際の削除失敗の注入と端末画面は未検証。

- Android リポジトリの計測試験に、２つの作業領域を読み取り専用にして実際の削除失敗を発生させ、両方の警告と一括取出し後の空状態を確認する試験を追加した。後処理で権限を戻す。計測試験のコンパイルは成功、端末での実行は未了。

- Android の保存・プレビュー作業領域の回収を Java ファイル API の独立関数に整理し、Linux ホストで実際に２つの書込み不可ディレクトリを作り、両方の削除失敗と警告を確認した。権限を戻して試験領域を削除。Android 単体試験と計測試験のコンパイルは成功。Android 端末での同条件と画面表示は未検証。

- Android の保存・プレビュー作業領域の回収について、Linux ホスト単体試験で既知の領域の削除、対象外領域の保持、作業領域内と領域名に置いたシンボリックリンクの参照先の保持を確認した。Android 端末での同条件は未検証。

- Android の保存・プレビュー作業領域で一覧取得が失敗した場合に、空の一覧と誤認せず回収警告を返すよう修正した。削除時の SecurityException も警告にする。空ディレクトリ・不存在・通常ファイルのホスト単体試験と Android 計測試験コンパイルは成功。実端末での権限エラーは未検証。

- Android の作業領域回収で捕捉した例外と一覧取得失敗を LogTag・Crashlytics 抽象へ渡すようにした。ホスト試験でログと計測の呼出し、および計測側が例外を投げても回収警告を返すことを確認した。Android 単体試験と計測試験コンパイルは成功、実端末でのログ・計測は未検証。

- Android リポジトリのサムネイル回復・取込み途中・未参照画像の回収警告にも LogTag・Crashlytics 抽象への例外記録を接続した。Android 単体試験と計測試験コンパイルは成功。個々のリポジトリ経路で実際の失敗を起こした場合の端末ログ・計測は未検証。

- Android の取込み途中画像の回収で、画像領域が初回起動時に存在しない場合は正常扱いとし、存在する領域の一覧取得失敗と SecurityException は回収警告・例外記録に渡すようにした。初回不在と画像領域が通常ファイルである場合の計測試験を追加し、コンパイルと既存 Android 単体試験は成功。端末での実行は未了。

- MainActivity の画像ピッカー、共有 URI、保存権限・Service 起動、保存画像を開く／共有する操作で捕捉した例外を LogTag と Crashlytics 抽象へ渡すようにした。保存画像を開く失敗時、メッセージのない例外について誤って画面状態文字列を使っていた箇所も例外文字列に修正。Android 単体試験と計測試験コンパイルは成功。各エラー注入時の端末ログと画面は未検証。

- Android の保存完了後に「開く／共有」の起動が失敗した場合、保存結果を破棄せず、エラーを閉じた後に再試行できるようにした。起動成功時は従来どおり完了表示を閉じる。Android 単体試験と計測試験コンパイルは成功。変更後の端末画面での起動失敗・成功は未検証。

- Android の保存済み画像を開く操作について、不正な URI による起動失敗後も保存結果が保持され、エラーを閉じて再試行できることを確認する画面試験を追加した。計測試験のコンパイルは成功。端末での実行と共有側の失敗は未検証。

- Desktop の保存完了後の開く／コピーは非同期のため、操作開始直後にダイアログを閉じず、エラー後に再試行できるようにした。共通 Desktop・Desktop アプリ単体試験と配布物生成が成功。Linux Xvfb で実保存、別 X11 クライアントへのファイル URI コピー、コピー後のダイアログ保持を確認。成功スナックバーはダイアログ背後に表示されるため要改善。失敗後の再試行画面・Windows は未検証。

- Desktop の保存結果ダイアログ表示中にコピーが成功した場合、成功文言を背後のスナックバーではなくダイアログ内に表示するよう変更した。共通 Desktop・Desktop アプリ単体試験、配布物生成、Linux Xvfb の実保存とファイル URI コピーが成功し、画面で文言を確認した。失敗後の再試行画面、日本語・狭い画面と Windows は未検証。

- Desktop の保存後操作を Linux Xvfb の実画面で試験した。隔離した試験用出力を削除して「開く」を失敗させ、エラーを閉じると保存結果ダイアログに戻り、再試行すると再びエラーが表示されることを確認した。実保存・ファイル URI コピーも成功。Windows とコピー失敗の再試行は未検証。

- Desktop の保存後コピーについても、隔離した出力ファイルの削除による失敗後にエラーを閉じ、同じ操作を再試行できることを Linux Xvfb の実画面で確認した。開く失敗の再試行と実保存・コピー成功も再確認。Windows は未検証。

- 日本語設定の Linux Desktop で保存後の実保存・コピー成功・開く／コピーの失敗後の再試行を確認し、コピー成功文言を画面で確認した。最初の試験は日本語のボタン位置が英語と異なり別操作を押して失敗したため、日本語用の座標へ修正して再試験は成功。狭い画面・Windows は未検証。

- Desktop 保存後コピーの画面試験に、ダイアログ内の成功文言領域がコピー前は空で、コピー後に表示される検査を追加した。Linux Xvfb の英語画面で成功し、ファイル URI コピーと開く／コピーの失敗後の再試行も再確認。日本語画面は変更前の画面記録で同じ領域を確認したが、変更後の試験自体は未実行。

- コピー成功文言を画面上で検査する Desktop 試験を日本語設定でも実行し、成功した。実保存、ファイル URI コピー、開く／コピーの失敗後の再試行も成功。Windows と狭い画面は未検証。

- 共通エラーダイアログの詳細を縦スクロール可能にした。共通 Desktop・Android ホスト単体試験、Android 計測試験コンパイルと Desktop 配布物生成が成功。Linux Xvfb で保存後の開く／コピー失敗・再試行を確認した。最初の画面試験はダイアログ幅変更に伴う古いクリック座標で失敗し、座標修正後に成功。長文の実スクロール・狭い画面・Android／Windows は未検証。

- 共通エラーダイアログについて、Android 画面に100行の詳細を表示し、アクセシビリティ操作で末尾までスクロールして戻る計測試験を追加した。コンパイルは成功。端末では未実行で、Desktop の長文操作と狭い画面も未検証。

- 長い保存先の実画面試験で成功スナックバーが画面を覆う問題を発見し、短縮表示に変更した。保存結果ダイアログは保存先全文をスクロール可能にした。共通 Desktop 単体試験・配布物生成が成功し、Linux Xvfb で長い保存先への実保存とダイアログ内のスクロールを確認。長文エラー自体のスクロール、狭い画面・Android・Windows は未検証。試験途中の既存座標は長文ダイアログには合わず、独立した試験へ分けた。

- 長いスナックバー文言の短縮位置が絵文字のサロゲートペアの途中になる場合、ペアを分断しないよう修正した。短い文言・上限・境界前後の絵文字を共通 Desktop・Android ホスト単体試験で確認。実画面の絵文字入り長文は未検証。

- Linux Xvfb の長い保存先試験で、隔離した出力画像を削除して長文の「開く」エラーを発生させ、エラー詳細を末尾までスクロールできることを確認した。16階層の試験用パスを使用し、保存結果ダイアログ側のスクロールも再確認。Android・Windows と狭い画面は未検証。

- Linux Xvfb でウィンドウを400×500に縮め、長い保存先のエラーをスクロールして閉じ、保存結果ダイアログへ戻れることを確認した。保存結果の操作ボタンも画面内に表示されることを画面で確認。日本語・Android・Windows の狭い画面は未検証。

- 日本語設定の Linux Xvfb でも、長い保存先の保存結果とエラーを表示し、400×500 のウィンドウでエラーのスクロール・閉じる操作と保存結果への復帰を確認した。初回は日本語スナックバーの座標が異なり試験が誤操作で失敗し、座標修正後に成功。Android・Windows は未検証。

- 長い保存先の Desktop 画面試験に、保存成功スナックバーが画面中央を覆わないことの画像検査を追加した。Linux Xvfb の英語画面で成功し、長いパス・エラーのスクロールと400×500での閉じる操作も再確認。追加検査の日本語画面・Windows は未検証。

- 長い保存先の表示範囲検査を日本語設定の Linux Xvfb でも実行し、スナックバーが画面中央を覆わないことを確認した。長文の保存先・エラーのスクロールと400×500での閉じる操作も成功。試験スクリプト中の重複した言語判定を整理した。Windows・Android は未検証。

- 日本語ライトテーマの Linux Xvfb で長い保存先への実保存、通知表示、保存先と長文エラーのスクロール、400×500でのエラー閉鎖と保存結果への復帰を確認した。保存結果の操作ボタンが画面内に収まることも確認。Android・Windows は未検証。

- 更新後の Linux Desktop 配布物で、結合範囲への行挿入・列挿入と空行削除をそれぞれ実画面から再確認した。結合範囲の拡張、画像位置の移動、入力ファイルの保持を確認。小さな独自画像と隔離 Xvfb を使用し、Windows 実機は未検証。

- Android の取込み途中ファイル回収で、画像ディレクトリ自体がシンボリックリンクの場合は回収せず警告するよう修正した。リンク先に試験ファイルを置いて保持を確認する Android 計測試験を追加。Android 単体試験と計測試験コンパイルは成功、端末実行は未了。

- Android の表編集後の未参照画像回収でも、画像ディレクトリ自体がシンボリックリンクならリンク先を管理領域とみなさず回収を中止し、警告するよう修正した。リンク先の元ファイルとサムネイルが残ることを確認する計測試験を追加。Android 単体試験と計測試験コンパイルは成功、端末実行は未了。

- Android 画像領域の回収前チェックを２経路で共通化し、領域不在、有効なディレクトリ、リンクとリンク切れの判定を Linux ホストで実ファイルを使って確認した。リンク先ファイルの保持も確認。Android 単体試験と計測試験コンパイルは成功。リポジトリ経由の端末試験は未了。

- Android 設定画面の画像アクセス権限要求と OS 設定画面の起動で例外が発生した場合、LogTag・Crashlytics 抽象に記録し、英語／日本語の理由を画面に表示するようにした。最初のビルドは追加文言の import 不足で失敗し、修正後に Android・共通 Desktop 単体試験と Android 計測試験コンパイルが成功。端末での失敗注入・画面とログは未検証。

- 保存開始だけでなく画像を開く・共有する操作や権限設定の失敗にも使われる Android Activity のエラー状態を activityError に改名し、説明と関連計測試験を更新した。Android 単体試験と計測試験コンパイルは成功。端末画面は未検証。

- 出力名・Android 保存先の編集時検証と、確定前の入力を表の保存設定へ反映しない既存実装を再確認した。共通 Desktop の `FileNameFieldTest` と `OutputNameTest` は成功。Android 画面は今回未実行。

- Linux Desktop の現行配布物で不正画像の取込み失敗後、既存表と元画像を保持し、19×13 PNG を保存して全画素が一致すること、保存ファイル URI を別 X11 クライアントから取得できることを確認した。初回は試験用パスの `_` がキー入力時に `-` となって失敗したため、試験用ディレクトリ名を入力可能な文字に限定して再試験した。Windows・Android 実機は未検証。

- Desktop の作業領域回収で、描画領域や一つのプレビュー領域の失敗が後続の独立したプレビュー領域を妨げないようにした。失敗した対象と理由はまとめて通知し、中断とキャンセルは伝播する。複数の回収失敗と後続領域の実行を含む DesktopTemporaryWorkTest が成功。実画面での失敗表示と Windows は未検証。次は未検証環境と P2 の残項目を確認する。

- Desktop の手動作業領域回収で、描画・プレビュー領域の失敗後も入力ロックを確認し、取込み途中ファイルの回収を試みるようにした。失敗とロックによる延期が重なれば両方の理由を表示する。独立した複数の失敗と後続ファイルの削除、既存の使用中保護を DesktopTemporaryWorkTest で確認。失敗と延期の同時発生時の実画面・Windows は未検証。次は P2 の残る実装と対象環境での試験を進める。

- Linux の Desktop コントローラー試験に、試験用 renderer のプレビュー回収失敗と実 renderer の入力ロックの同時発生を追加した。両方の理由が UI 状態に含まれ、使用中の取込み途中ファイルを保持し、ロック解除後は回収失敗が残っていてもファイルを削除することを確認。DesktopTemporaryWorkTest は成功。実画面での表示と Windows は未検証。次は P2 の未検証項目と残る実装を進める。

- 現在の P2 変更で共通 Desktop 109 件、共通 Android ホスト 82 件、Desktop アプリ 93 件、Android アプリ 28 件の単体試験と Android 計測試験のコンパイルが成功した。Android アプリ単体試験と計測試験コンパイルは Gradle の最新結果を再利用した。Android・Windows 実機と画面試験は今回未実施。次は端末利用時の検証と P2 の残項目を進める。

- Desktop の手動回収で取込み途中ファイルの一部だけ削除できない場合も、排他入力ロックを保持して他のファイルの回収を続ける。失敗ファイルと管理画像の保持、他ファイルの削除、ファイル名を含む失敗理由を DesktopTemporaryWorkTest で確認した。実画面・Windows の失敗表示は未検証。次は P2 の残項目と実機検証を進める。

- Desktop の管理画像回収で複数の削除失敗を上書きせず保持し、起動時の別の回収失敗ともまとめて通知するようにした。管理画像とサムネイルの２件の削除失敗、保存済み表の保持、両警告の取得と消去を DesktopProjectRepositoryTest で確認。DesktopTemporaryWorkTest も成功。起動時の異なる回収失敗の同時発生、実画面と Windows は未検証。次は P2 の残項目と対象環境の検証を進める。

- Desktop の管理画像回収で捕捉した削除・回収例外を LogTag と Crashlytics の DI 抽象へ渡すようにした。２件の削除例外を計測へ渡し、計測側が例外を投げても表と両方の警告を保持することを DesktopProjectRepositoryTest で確認。DesktopTemporaryWorkTest も成功。実際の計測サービス・Windows は未検証。次は P2 の残項目と対象環境の検証を進める。

- 表のキーボードフォーカスと矢印キーによる縦横移動を共通 UI に追加した。共通 Desktop・Android ホスト単体試験、Android コンパイル、Desktop 配布物生成が成功。Linux Xvfb の実画面で Tab によるフォーカス移動と右矢印による横スクロールを、キーの直前・直後の画面比較で確認した。最初の試験は Tab だけでもスクロールして誤合格したため修正し、矢印を送らない対照試験が失敗することを確認した。左・上下キー、他テーマ・言語、Android・Windows の実画面は未検証。次はそれらと P2 の残項目を検証する。

- Linux Desktop の Xvfb で表に Tab でフォーカスを移し、右・左と下・上の矢印キーでの移動と元位置への復帰を確認した。保存した画面でフォーカス枠も確認。試験は小画像を使い、キー送信の直前・直後を比較した。他テーマ・言語、Android・Windows は未検証。次は P2 の残項目と対象環境を確認する。

- 表の四辺の画像追加ボタンに、方向と１始まりの行・列番号を含む英語／日本語の読み上げ名を追加した。共通 Desktop・Android ホスト単体試験、Android 計測試験コンパイル、Desktop 配布物生成が成功し、Linux Xvfb で表の表示とキーボードでの横移動・復帰を再確認した。追加した四辺のアクセシビリティ計測試験は端末未実行で、スクリーンリーダー・Windows も未検証。次は端末での読み上げと残る P2 項目を確認する。

- 表セルに行・列位置、複数選択中の選択状態をアクセシビリティ情報として追加した。共通 Desktop・Android ホスト単体試験、Android 計測試験コンパイル、Desktop 配布物生成が成功。Linux Xvfb の実画面で表の表示とキーボード移動・復帰を再確認した。初回コンパイルは `selected` の名前衝突で失敗し、属性の対象を明示して修正した。追加した Android の位置・選択状態試験は端末未実行、スクリーンリーダーと Windows は未検証。次は端末で読み上げと選択状態を確認する。

- セルのアクセシビリティ情報追加後の Linux Desktop 配布物で、セルメニューから結合範囲途中へ列を挿入し、結合範囲の拡張と画像位置の移動を実画面で再確認した。変更後の複数選択操作、Android 端末での読み上げ、Windows は未検証。次は残る表操作と対象環境を確認する。

- セルのアクセシビリティ情報追加後の Linux Desktop 実画面で、複数選択モードの画像セルを選択・解除し、選択数 0→1→0 と枠表示、表データ・入力画像の保持を確認した。初回の画面比較はポインターのホバーによる色変化を検出して失敗したため、ポインターを移動して枠を比較するよう修正し再試験した。Windows とスクリーンリーダーの選択状態は未検証。次は P2 の残項目と実機での検証を進める。

- 共通 UI のサムネイル読込み例外を LogTag と Crashlytics の DI 抽象へ渡し、計測失敗時も代替表示を継続するようにした。コルーチン中止は再送出する。共通 Desktop・Android ホスト単体試験、Android コンパイル、Desktop 配布物生成が成功。Linux Xvfb の実画面で壊れたサムネイルのログ、代替表示、表と入力の保持を確認した。Android・Windows の実画面と実計測サービスは未検証。次は P2 の残項目と対象環境を検証する。

- 壊れたサムネイルの Desktop 実画面試験を日本語ライトテーマでも実行し、失敗ログ、代替表示、表と入力の保持を確認した。画面記録でセルと操作の表示を確認。Android・Windows とスクリーンリーダーは未検証。次は P2 の残項目と対象環境での試験を進める。

- Android と Desktop のサムネイル読込みで、存在する不正なファイルサイズ・寸法と Android のデコード失敗を例外として共通ログ処理に渡すようにした。不在は従来どおり代替表示する。共通 Desktop・Desktop アプリ・Android ホストの単体試験、Android 計測試験コンパイルと Desktop 配布物生成が成功し、Linux Xvfb で破損時のログ・表の保持を再確認した。Android の不在・破損・正常画像の計測試験を追加したが端末未実行。Windows・Android 実機と実計測サービスは未検証。次は端末試験と P2 の残項目を進める。

- Desktop の画像ドロップで転送元のデータ取得例外を LogTag と Crashlytics の DI 抽象へ渡すようにした。非対応形式や複数ファイルは従来どおり拒否し、計測側が失敗しても拒否を続ける。DesktopImageDropTest と配布物生成は成功。変更後の実画面での転送元エラー注入と Windows は未検証。次は P2 の残項目と対象環境の検証を進める。

- ドロップ例外の記録変更後、Linux Xvfb の実画面で四辺へのコピー、移動・複数ファイル・処理中の拒否、取込み中止後の回収と入力保持を再確認した。初回は拒否ダイアログを閉じる試験座標がずれて失敗したため、画面を確認して修正後に成功。メモリ２ GiB、スワップ禁止、CPU２コア相当・JVM ヒープ512 MiBの制限を使用した。実画面での転送元エラー注入と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の別ウィンドウを使うドラッグ試験に転送元の IOException 注入を追加し、アプリ側の例外ログ、ドロップ拒否、表と元画像の保持、その後の正常コピーと中止後の回収を確認した。メモリ２ GiB、スワップ禁止、CPU２コア相当、JVM ヒープ512 MiBで実行。Windows と実際の計測サービスは未検証。次は P2 の残項目と対象環境での検証を進める。

- 日本語ライトテーマの Linux Desktop 実画面で複数選択モードの画像セルを選択・解除し、選択枠、選択数 0→1→0、表と入力画像の保持を確認した。画面記録で選択枠と通常枠が識別できることを確認。Android・Windows 端末とスクリーンリーダーは未検証。次は P2 の残項目と対象環境での検証を進める。

- 結合セルのアクセシビリティ情報に１始まりの結合範囲を追加し、警告のある画像は記号だけでなく英語／日本語の説明で読み上げるようにした。共通 Desktop・Android ホスト単体試験、Android 計測試験コンパイル、Desktop 配布物生成が成功。Linux Xvfb で結合セルのメニューと列挿入を再確認した。結合範囲と警告の計測試験は端末未実行で、スクリーンリーダーと Windows は未検証。次は対象端末での確認と残る P2 項目を進める。

- P2 で追加した表のアクセシビリティ・キーボード操作、サムネイル異常、外部ドロップ失敗の試験条件・実行済み範囲・未検証環境を自動試験計画へ追記した。Android 接続端末はなく、`/dev/kvm` も存在しないため端末試験は実施していない。Desktop の読み上げは必要な試験バインディングが見つからず未検証。次は Android・Windows の対象端末とスクリーンリーダーで計画に従って確認する。

- Linux Desktop の実画面で、マウスで選択したセルへ Tab でフォーカスを移し、Space で選択解除できることと表・入力保持を確認した。最初はフォーカスが「完了」に残っていて Space で選択モードが終了し、次はフォーカスによる色差を試験が誤検出したため、Tab 移動と枠の差分判定を修正した。Space を省く対照試験は期待どおり失敗。キーボードだけでの選択開始・他のセル操作と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Desktop の Xvfb で Tab と Space のみを使い、複数選択の開始、画像セルの選択・解除、表と入力の保持を確認した。選択数 0→1→0 と選択枠を画面記録で確認し、解除の Space を省く対照試験は期待どおり失敗した。他のセル操作と Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の Xvfb で Tab により画像セルへ移り、Space でセルメニューを開いて Escape で閉じ、表と入力画像を保持することを確認した。メニュー画面も確認し、Space を省く対照試験は期待どおり失敗した。メニュー内の各操作と Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- 表セルのキーボードフォーカスを選択枠の内側に描き、画像入りセルでも位置を見分けられるようにした。共通 Desktop・Android ホスト単体試験、Android 計測試験コンパイル、Desktop 配布物生成が成功。Linux Xvfb の英語ダーク・日本語ライトでキーボードによる選択・解除とフォーカス枠を画面で確認し、解除後も枠が表示されることを画像比較した。Android・Windows 実画面は未検証。次は P2 の残る操作と対象環境を確認する。

- セルのフォーカス枠追加後、Linux Desktop の英語ダーク・日本語ライト実画面で画像セルへ Tab 移動し、枠の表示、Space によるメニュー表示、Escape による閉鎖と表・入力の保持を確認した。メニュー内の各操作、Android・Windows 実画面は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、Tab と Space で画像セルの設定を開き、上余白を 7 に編集して Escape で取り消した。画面の入力値、保存済み表の全内容と入力画像のバイト列が変わらないことを確認した。設定の確定操作と Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、Tab と Space によるセル設定の上余白の編集・確定と、再起動後の値の復元を確認した。他の余白と別セル設定、座標、入力画像のバイト列も保持された。試験には小画像と隔離データ領域を使用。Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、セル設定を開き Tab で右余白まで移動した際、ダイアログ内が自動スクロールしフォーカス欄全体が表示されることを確認した。入力途中に Escape で取り消し、表と入力の保持も確認。さらに下の設定欄、狭いウィンドウ、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、セル設定の余白から背景色・サイズ制限まで Tab で移動し、自動スクロールと Space によるメニュー表示・Escape による取消、表と入力の保持を確認した。メニュー項目の選択、狭いウィンドウ、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、セル設定のサイズ制限メニューをキーボードで開き、長辺以内を選択して数値 10 を入力し、Escape で取り消して表と入力を保持することを確認した。入力欄への自動スクロールも画面記録で確認。サイズ制限の確定、狭いウィンドウ、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop の英語ダーク・日本語ライト実画面で、キーボードから画像サイズ制限「長辺以内」10 と上余白を確定し、保存済み設定、別セル設定と入力画像の保持、再起動後の数値表示を確認した。初回の再表示画像比較はフォーカス時のスクロール位置とカーソル位置が異なって失敗したため、位置差を考慮して再試験し、画面記録でも復元値を確認した。狭いウィンドウ、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop のセル設定でサイズ制限を入力した後にウィンドウを 400×500 に縮め、英語ダーク・日本語ライトの両画面で数値欄と確定ボタンの表示、キーボードでの確定と再起動後の復元を確認した。狭い状態から設定を開いて全項目を操作する試験、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- Linux Desktop のウィンドウを最初から 400×500 にし、英語ダーク・日本語ライトで Tab と Space によるセル設定の表示、上余白・サイズ制限の入力と確定、他セル・入力の保持と再起動後の復元を確認した。狭い画面の各段階は画像比較と画面記録で確認し、復元値は保存データと画面を確認した。他の設定値の変更、Android・Windows は未検証。次は P2 の残る操作と対象環境を確認する。

- 出力名と Android 保存先の入力中の検証は既に実装済みであることを確認した。不正値の理由表示と確定無効、取消時の変更破棄、確定値の表への保存を既存実装で扱い、確定直後のプロセス破棄に備える永続的な下書きは設けていない。共通 Desktop の FileNameFieldTest・OutputNameTest と Android 計測試験のコンパイルに成功。Android 計測試験は端末未実行。次は利用可能な端末で画面操作を確認する。

- Desktop の画像ドロップで転送元の読取り例外をファイル数の誤りと区別し、再試行を案内する英語・日本語の文言を追加した。DesktopImageDropTest と配布物生成に成功。Linux Xvfb の英語画面で実際に転送元の例外を注入し、文言、ログ、拒否と表・元画像の保持を確認し、通常コピーと中止も再確認した。試験はメモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBに制限した。日本語画面・Windows と実計測サービスは未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の日本語画面でもドロップ元の読取り例外を注入し、再試行を促す文言が収まること、ログ・拒否・表と入力の保持、その後の正常な取込みと中止を確認した。メモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBに制限。Windows と実計測サービスは未検証。次は P2 の残項目と対象環境を確認する。

- 共通キューで処理例外の通知先も失敗すると後続処理が停止する問題を修正した。ログ出力と例外計測は独立して試み、通知先の失敗は無視してキューを続行する。失敗通知後の次の操作を確認する Desktop 単体試験と共通 Android ホスト単体試験が成功。Android 実機は未検証。次は P2 の残項目と対象環境を確認する。

- Android の手動回収で一件の失敗後も他の回収を実行して失敗をまとめ、先に集めた警告も失敗時に表示待ちへ渡すようにした。複数の独立処理の失敗・継続と中止のホスト単体試験、および Android 計測試験のコンパイルが成功。実ファイルの削除失敗と端末画面での警告表示は未検証。次は端末での確認と P2 の残項目を進める。

- Android の取込み一時ファイル回収をフォルダー単位でも独立させ、片方の列挙失敗で他方の回収を妨げないようにした。ホスト単体試験で実ファイル１件の削除失敗を注入し、失敗ファイル・管理画像を保持して他の一時ファイルと要求ファイルを削除することを確認した。Android 計測試験のコンパイルも成功。列挙失敗の注入と端末画面は未検証。次は P2 の残項目と端末試験を進める。

- P2 の現行変更に対し、共通 Desktop 113 件、Desktop アプリ 94 件、Android アプリ 31 件の単体試験を実行し、共通 Android ホスト 82 件と計測試験コンパイルの Gradle 最新結果も含めて成功を確認した。メモリ３ GiB・スワップ禁止・CPU２コア相当で実行。端末や実画面での確認を代替するものではない。次は P2 の残実装と対象端末での検証を進める。

- Android の取込み一時領域の属性取得で、アクセス失敗を不存在と誤認しないようにした。不在とシンボリックリンクを無視しリンク先を保持するホスト単体試験は成功。実際の属性取得拒否と端末画面の通知は未検証。Android 8–9 の共有ストレージで既存ファイル保護と未完成画像の非公開を両立する公開手段は未解決。次は対象端末の検証と保存方式の検討を続ける。

- Linux ホスト単体試験で Android の取込み一時フォルダーの読取りを実際に拒否し、列挙エラー、別フォルダーの要求ファイルの回収、権限復帰後の元ファイル保持を確認した。権限変更が効かないホストでは該当部分を実行しない。Android 端末画面の警告表示は未検証。次は P2 の残る保存方式と対象端末での検証を進める。

- Android の初期読込み時、強制終了などで残ったサムネイル要求 JSON も、画像の作業領域とは独立して回収するようにした。ホスト単体試験で対象の要求だけを削除し、別名のファイルと取込み途中ファイルを保持することを確認。Android 計測試験のコンパイルも成功。強制終了後の端末での回収は未検証。次は P2 の残実装と対象端末での試験を進める。

- Android の起動時回収の計測試験に、サムネイル要求 JSON の削除、未知名の保持、破損した表の読込み時の要求保持を追加した。計測試験のコンパイルは成功し、端末での実行は未了。次は Android 端末で実行し、強制終了後の回収も確認する。

- Desktop 保存時、renderer への中止要求後に失敗終了した場合に理由を「中止」で上書きせず、renderer の失敗ログを保持するよう修正した。Linux の試験用プロセスに中止後の失敗を発生させ、失敗状態とログを確認。初回試験は画像寸法のない試験データで renderer 起動前に失敗したため、寸法を追加して再試験した。実 renderer・Windows での競合は未検証。次は P2 の残実装と対象環境を確認する。

- Desktop の中止要求と renderer 失敗の競合試験を拡張し、失敗履歴 DB にも renderer のログを含むエラー詳細が１件保存されることを Linux ホストで確認した。実 renderer と Windows での競合は未検証。次は P2 の残実装と対象環境を確認する。

- Desktop の終了待ち中に新しい画面操作が終了処理と競合しないよう、待機ダイアログを追加した。設定書込みを待つ間に終了状態となり、書込み完了後に終了する単体試験と配布物生成が成功。初回コンパイルで Desktop に Material 3 の直接依存がないことを確認し、共通 UI にダイアログを配置した。実画面での表示・操作拒否と Windows は未検証。次は画面での確認と P2 の残項目を進める。

- Desktop 終了待ちダイアログの独立 Compose 画面試験を試みた。初回は表示を別ウィンドウとして判定して失敗し、判定を変更した再試験も35秒の時間制限に達したため試験コードを撤回した。表示と背後の操作拒否は未検証。次は独立試験でなく、終了を遅らせた実アプリで画面を確認する。

- Linux Xvfb の実アプリでプレビューの試験用 renderer の終了を遅らせ、終了待ちダイアログ、背後のタブ操作の拒否、renderer 終了後のアプリ終了と入力保持を確認した。初回の画面でダークテーマなのにダイアログがライト表示となったため、アプリの設定に合わせて修正し再確認した。試験はメモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限。日本語・ライトテーマ、実 renderer と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の日本語ライトテーマでも終了待ちダイアログの文言・配色、背後のタブ操作拒否、試験用 renderer 終了後のアプリ終了と入力保持を確認した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限。実 renderer と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Desktop 終了画面試験のアプリと試験用 renderer を専用セッションに置き、試験終了時に残存プロセスを終了するようにした。変更後の Linux Xvfb 試験は成功。試験途中での異常終了時の回収は未検証。次は P2 の残項目と対象環境を確認する。

- 終了画面試験に SIGTERM 時の後始末を追加し、終了待ち中に試験を時間切れにしてアプリと試験用 renderer のプロセスグループが残らないことを確認した。同時に Xvfb が終了するため X11 接続終了の診断は出る。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の実アプリで 4096×4096 の試験画像を使い、実 renderer のプレビュー作業ロックを確認して一時停止し、終了待ち画面とタブ操作の拒否を確認した。renderer を再開後、プロセス終了・プレビュー作業領域の回収・入力保持を確認。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限した。日本語・ライトテーマと Windows の実 renderer は未検証。次は P2 の残項目と対象環境を確認する。

- 日本語ライトテーマの Linux Xvfb 実アプリでも、実 renderer のプレビュー中の終了待ち画面、タブ操作の拒否、renderer 終了後の作業領域回収と入力保持を確認した。4096×4096 の試験画像を使い、メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限した。Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Desktop の保存先ピッカー表示中も busy 状態を予約し、プレビューや画像ピッカーとの競合を防ぐようにした。画像・保存先ピッカーの予約を原子的にし、異なる操作の予約を誤って解除しないことを Desktop 単体試験で確認した。共通 Android ホスト単体試験と Android 計測試験のコンパイルも成功。実フォルダーピッカーとの競合と Windows は未検証。次は実画面と P2 の残項目を確認する。

- Linux Xvfb の実アプリで保存先ピッカーを２回開いて取り消し、その後の出力名の編集・保存と終了後の復元を確認した。追加した試験は空表で実行し、ピッカー表示中のプレビュー競合は対象外。英語画面・メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限した。日本語・Windows は未検証。次は P2 の残項目と対象環境を確認する。

- 日本語設定の Linux Xvfb 実アプリでも保存先ピッカーの取消・再表示と、その後の出力名の編集・保存・終了後の復元を確認した。空表で実行し、メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限。ピッカー表示中のプレビュー競合と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Desktop の画像・保存先ピッカーの起動失敗を記録し、種類に応じた理由を画面へ渡すようにした。各例外の詳細が表示状態に入ることを Desktop 単体試験で確認し、Android 計測試験もコンパイルした。端末確認のため adb を調べたが接続端末はなく、KVM も利用できない。Desktop の実ピッカー起動失敗と Windows は未検証。次は P2 の残項目と対象端末での試験を進める。

- Desktop の保存先選択の予約・失敗通知・解除をまとめ、選択処理に例外を注入して busy が解除され、再試行できることを単体試験で確認した。実ピッカー起動失敗時の画面と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の実 renderer 保存中に画面を記録し、106／2803 行の進捗、バー、画像の警告と処理ログを確認した。その後アプリを強制終了し、renderer の終了・未完成出力と一時領域の回収・入力と表の保持・再起動後のプレビューを確認した。4096×2803 の出力、メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。実 renderer の画面からの中止、Android・Windows 実機は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の実 renderer 保存を進捗画面から中止し、ダイアログ閉鎖と中止表示、未完成出力・作業領域の回収、入力と表の保持・再起動後のプレビューを確認した。初回は進捗値の変化をダイアログ閉鎖と誤認したため判定範囲を修正し、再試験して画面も確認した。4096×2803 出力、メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。Windows・Android 実機は未検証。次は P2 の残項目と対象環境を確認する。

- 保存先ピッカー予約とプレビューのキュー投入を同時に試みる共通 Desktop 単体試験を追加し、50回とも一方だけが受け付けられることを確認した。実ピッカー表示中の競合と Windows は未検証。次は P2 の残項目と対象環境を確認する。

- Linux Xvfb の実アプリで画像入り表の保存先ピッカーを開き、ウィンドウのリサイズ後もプレビューが開始せず、ピッカー取消後に開始することと表・入力の保持を確認した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。Windows は未検証。Android 8–9 の共有ストレージで安全な公開操作が使えない場合の対応方針はユーザー回答待ち。次は回答を反映し、対象端末で検証する。

- 表のピンチ拡大時に使うセル幅の丸めを表示側と揃え、スクロール上限が切り捨てでずれないようにした。共通 Desktop・Android ホスト単体試験と Android 計測試験コンパイルが成功。変更後の Android タッチ操作は端末未実行。次は端末で確認し、Android 8–9 の保存方式についての回答を反映する。

- 最近のピッカー・終了処理・表操作の変更を含め、共通 Desktop 114 件、共通 Android ホスト 82 件、Desktop アプリ 96 件、Android アプリ 34 件の単体試験と Android 計測試験コンパイルの Gradle 最新結果が成功した。メモリ３ GiB・スワップ禁止・CPU２コア相当で実行。Android 8–9 の保存方式はユーザー回答待ち、Android・Windows 実機は未検証。次は回答の反映と対象環境での確認を進める。

- ピッカーの予約・例外処理を整理した後の Desktop 配布物で、Linux Xvfb の画像入り表からフォルダーピッカーを開き、表示中のリサイズではプレビューを開始せず、取消後に開始することと表・入力の保持を再確認した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。Windows は未検証。Android 8–9 の保存方式はユーザー回答待ち。次は回答の反映と対象環境での確認を進める。

- 現在の変更で Android debug APK と計測テスト APK をオフラインビルドし、アプリ APK に arm64-v8a と x86_64 の JNI ライブラリが含まれることを確認した。Rust 等の一部タスクは Gradle の最新結果を再利用。メモリ３ GiB・スワップ禁止・CPU２コア相当で実行した。端末での実行は未検証で、Android 8–9 の保存方式はユーザー回答待ち。次は回答の反映と端末試験を進める。

- Android 8–9 の公開用一時ファイルの削除失敗を無視せず、対象と原因を回収警告に渡すようにした。公開済み画像の保存結果は変更しない。削除失敗・通知側の失敗・正常削除・不存在のホスト単体試験と Android 計測試験コンパイルが成功。端末画面での警告は未検証で、旧公開方式の対応方針はユーザー回答待ち。次は回答を反映して対象端末で確認する。

- Android の画像ピッカー開始時と配置先復元時の busy 予約を原子的にし、並行する別操作を上書きしないようにした。共通予約の競合試験、Android ホスト単体試験と計測試験コンパイルが成功。変更後の端末画面での競合・復元は未検証。Android 8–9 の保存方式はユーザー回答待ち。次は回答の反映と対象端末での確認を進める。

- Android で選択・共有された画像の取込み予約が拒否された際に URI を失わないよう、予約成功後にだけ保留を解除するようにした。取込み制御が使用中のピッカー結果の保持・解放後の取込みを確認する計測試験を追加し、コンパイルした。Android ホスト単体試験も成功。端末での実行と共有画像の競合は未検証。Android 8–9 の保存方式はユーザー回答待ち。次は対象端末で確認する。

- Android の共有画像の予約と保留解除を ViewModel にまとめ、取込み制御使用中の予約拒否で URI が残り、解放後に再試行できることを確認する計測試験を追加した。Android ホスト単体試験と計測試験のコンパイルは成功。端末での実行は未了。次は端末でピッカー・共有の両競合を確認する。

- 共有画像の保留処理を含む Android debug APK と計測テスト APK のオフラインビルドが成功した。Rust 等の一部は Gradle の最新結果を再利用し、メモリ３ GiB・スワップ禁止・CPU２コア相当で実行した。Android・Windows 実機の検証と Android 8–9 の保存方式は引き続き未了。次は回答の反映と端末試験を進める。

- 日本語ライトテーマの Linux Xvfb 実アプリでも、実 renderer の保存中に行進捗・バー・警告・ログを確認し、画面から中止した。未完成出力と作業領域の回収、入力・表の保持と再起動後のプレビューも確認した。4096×2803 出力、メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。Android・Windows 実機は未検証。次は対象端末の試験と Android 8–9 の方針への回答を待つ。

- Android の保存要求前に busy を原子的に予約し、同時に始まる別操作を上書きしないようにした。権限要求の失敗・取消・Activity 終了時にも予約を解除する。共通予約の競合試験、Android ホスト単体試験と計測試験コンパイルが成功。変更後の権限画面・Service 開始と Activity 終了は端末未実行。Android 8–9 の保存方式はユーザー回答待ち。次は対象端末で確認する。

- Android の権限待ち中に Activity を終了する計測試験へ、保留要求の破棄に加えて busy 状態の解除を確認する検査を追加した。計測試験のコンパイルは成功し、端末実行は未了。次は端末で権限画面と終了時の動作を確認する。
- 出力名・保存先の入力中検証が既に実装されていることを確認した。Linux Xvfb で出力名の空欄の確定拒否、取消時の設定保持、有効名とマクロの保存、通常終了時の保存を再確認した。メモリ２ GiB・スワップ禁止・CPU２コア相当に制限して実行。Android 保存先ダイアログの実端末での検証は未実施。
- Linux Xvfb の実アプリで全体レイアウトの背景色、二重外枠それぞれの四辺と色、水平・垂直間隔を Tab で入力し、表の保存値を確認した。`tests/integration/desktop_layout_fields.py` と経過ログ・画面画像を残した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBで実行。全体サイズ制限、Android・Windows の画面操作は未検証。次は残る UI 操作と対象端末を確認する。

- Linux Xvfb の全体レイアウト画面試験にサイズ制限を追加し、長辺固定で空欄の確定を拒否し、16 を入力した後にモードと値が保存されることを確認した。試験中に選択したメニュー項目と期待値の不一致を修正して再試験した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiB。ほかの制限モードと Android・Windows の画面操作は未検証。次は P2 の残項目と対象端末を確認する。

- Linux Xvfb の全体レイアウト画面試験で、長辺固定 16 と背景・枠を設定した後のプレビュー画面を記録し、出力寸法 16×15 px と更新された画像を目視で確認した。保存値と空欄拒否は自動判定。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiB。他の制限モード、Android・Windows は未検証。次は P2 の残項目と対象端末を確認する。

- Linux Xvfb の保存画面で PNG 圧縮レベル 7、JPEG 品質 73、WebP 品質 64 を入力し、それぞれの保存値と PNG 再選択時の値の保持を確認した。初回は試験用クリックの位置を修正して再試験した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiB。Android・Windows での同操作は未検証。次は P2 の残項目と対象端末を確認する。

- Linux Xvfb の保存画面で WebP 品質に 101 を入力し、範囲外の値は保存されず、入力欄にエラー表示が出ることを確認した。入力途中の有効値 10 は保存される。保存先未選択で実行したため、品質不正だけによる保存ボタン無効化は未検証。Android は接続端末なし、KVM は利用不可。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiB。次は残る P2 試験と対象端末を確認する。

- Linux Xvfb で保存先を選択した状態から WebP 品質 101 を入力し、有効だった保存ボタンが無効になることと押しても出力が作られないことを確認した。64 に戻すと実 renderer で 19×13 の WebP を保存できた。ボタンの表示状態は画面を目視確認し、ファイルの有無・形式・寸法は自動判定した。メモリ２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiB。Android・Windows は未検証。次は P2 の残項目と対象端末を確認する。

- Linux Xvfb で保存先を指定し、PNG 圧縮レベル 10 と JPEG 品質 0 を入力するとエラー表示・保存ボタン無効になり、出力が作られないことを確認した。有効値に戻すと実 renderer で各形式の 19×13 画像を保存できた。表示は目視、出力の有無・形式・寸法は自動判定。各試験はメモリ１ GiB・スワップ禁止・CPU１コア相当、JVM ヒープ384 MiBに制限。Android・Windows は未検証。次は P2 の残項目と対象端末を確認する。

- Linux Xvfb の PNG・JPEG・WebP 品質試験で、保存可能・不正値・修正後の保存ボタンの表示を画面画像から自動判定するようにし、３形式とも実保存まで成功した。README に実行方法を追記した。各試験はメモリ１ GiB・スワップ禁止・CPU１コア相当、JVM ヒープ384 MiB。Android・Windows は未検証。次は P2 の残項目と対象端末を確認する。

- Android の保存画面で WebP 品質の範囲外入力時に保存が無効になり、修正後に有効へ戻ることを確認する計測試験を追加した。オフラインの `:appAndroid:compileDebugAndroidTestKotlin` は成功（大半のタスクは最新結果を再利用）。接続端末がなく KVM も使えないため画面試験は未実行。次は端末で試験し、P2 の残項目を確認する。

- Android の品質画面試験で同じ「保存」文言のタブと保存ボタンを取り違えないよう、既存の保存画面試験と同じ画面上の位置による選択に修正した。計測試験の Kotlin コンパイルは成功。端末未接続のため実際のアクセシビリティツリーでの判定と試験実行は未検証。次は対象端末で確認する。

- 現在の変更で共通 Desktop、共通 Android ホスト、Desktop アプリ、Android アプリの単体試験と Android 計測試験コンパイルを Gradle で確認した。結果 XML は順に 114・82・96・35 件、失敗０件。共通 Desktop のみ今回実行し、それ以外は最新結果を再利用した。メモリ３ GiB・スワップ禁止・CPU２コア相当に制限。Android・Windows 実機試験と Android 8–9 の保存方式は未了。次は対象環境と未決方針を確認する。

- Android の現行変更と品質画面試験を含む debug APK・計測試験 APK のオフライン Gradle ビルドが成功した。アプリ APK に arm64-v8a・x86_64 の JNI ライブラリが入ることを確認。Rust の両 ABI ビルドなどは最新結果を再利用し、端末での実行は未検証。メモリ３ GiB・スワップ禁止・CPU２コア相当で実行。次は Android 端末と Windows で検証する。

- P2 の残検証について Android 接続端末なし、KVM 利用不可、探索範囲に Windows x64 JVM なしを再確認した。Android 8–9 の保存公開方式も方針待ち。Android の計測試験実行、Windows Desktop のビルド・実行と対象実機での検証は未了で、環境または判断が得られた後に再開する。

- Android 8–9 の共有保存を、ハードリンク方式から最終名の排他的作成・直接書込み・完了後のメディアスキャンへ変更した。中止・通常失敗時は未完成ファイルを削除し、削除失敗は元の失敗とともに報告する。強制終了後の残骸は自動回収しない。ホスト単体試験で同名保護、別名保存、途中中止と読取り失敗時の削除を確認し、Android 単体試験・計測試験コンパイル・debug APK ビルドが成功。初回は回収失敗メッセージの期待値を修正して再試験した。Android 8–9 端末での排他的作成・中止・メディア登録は未検証。

- PLAN.md の P2 から検証結果・未検証条件を docs/自動試験計画.md の「P2 UI の検証記録」へ移し、共通状態、タブ UI、保存サービス、renderer 呼出し、編集・保存 UI に分けた。PLAN にはチェック項目と実装内容を残し、試験計画への参照を追加した。文書差分の空白チェックは成功。

- PLAN.md の P2 にあった実装済みのアプリ仕様を docs/app.md に整理し、画面・入力・保存・状態管理と回収に分けた。PLAN から重複を削除し、未着手の旧作業領域・旧要求ファイルの回収と仕様・試験計画への参照を残した。実装済みと対象環境での検証完了は区別する。

- ユーザーの指示により、旧試作の Desktop 要求 JSON と旧プレビュー作業領域の移行・回収は不要とし、PLAN と自動試験計画の残課題から除外した。現行形式の作業領域と共有保存先の取扱いは別途維持する。

- Desktop の共有保存先に残る一時出力について、renderer の staging と `output_recovery::recover` を確認した。既存回収は信頼できるディレクトリ向けで、共有保存先への直接適用は安全性を保証できない。所有の確認、実行中ロック、リンク・パス差替えと OS 別削除の設計が必要なことを PLAN と自動試験計画へ記録した。実装と Linux・Windows での検証は未了。

- renderer の一時出力初期化中にマーカーを作る前のエラーが起きると、空の staging ディレクトリが残る問題を修正した。未知の内容があるディレクトリは削除しない。Linux で output_recovery の２試験が成功し、cargo fmt を実行した。共有保存先に残った中断後の一時出力を安全に回収する機能は引き続き未実装。

- 共有保存先の一時出力回収に向け、描画要求がアプリ管理の作業ディレクトリを renderer に渡す経路を確認した。直前の staging 初期化失敗時の修正を含む renderer core 単体試験バイナリの Windows GNU 向けクロスビルドは成功。Windows での実行と共有保存先の回収機能は未了。

- renderer の既存出力回収部品に別プロセス試験を追加し、staging ロックを保持する子プロセスの実行中は保持、強制終了後は回収することを Linux で確認した。output_recovery の３試験と cargo fmt が成功。信頼できる試験ディレクトリでの確認であり、共有保存先で安全に回収する機能は未接続・未検証。Windows での試験実行は未了。

- 追加した別プロセスの staging 回収試験を含む renderer core 単体試験バイナリを Windows GNU 向けにクロスビルドした。ビルドは成功し、Windows での試験実行および共有保存先の安全な回収機能は未了。

- Desktop の共有保存先の一時出力回収について、アプリ管理領域の記録、生成と記録のクラッシュ順序、実行中ロック、リンク・パス差替え、OS 別削除と検証の未決点を docs/decisions/0003-desktop-output-recovery.md に整理した。記録・回収の実装と Linux／Windows 検証は未了。

- renderer の既存出力回収部品に、未知ファイルを含む staging、完成画像を指すシンボリックリンク、完成画像自体を保持する Linux 単体試験を追加した。関連４試験と cargo fmt が成功。信頼されたディレクトリでの静的な入力に限り、共有保存先での競合・パス差替えや Windows は未検証。共有保存先の回収は未実装。

- 共有保存先回収の準備として、staging の絶対パスをアプリ管理領域に新規記録し、ファイルを同期・ロックして明示的に削除する部品を試作した。Linux 単体試験で記録保持、既存記録の保護、明示削除、不正パス拒否を確認した。まだ描画経路・回収処理に接続しておらず、記録ディレクトリの同期や削除時のロック競合・Windows は未検証。利用者の保存動作は変更していない。

- 出力回収記録の試作に Unix での記録ディレクトリ同期と、記録削除までロックを保持する処理を追加した。Linux 単体試験で別ハンドルからロックできないこと、記録の保存・削除を確認し、cargo fmt を実行した。Windows のディレクトリ同期とロック中削除は未検証で、描画・回収経路にも未接続。

- 一時出力 staging の記録付き生成を追加した。作業領域の記録を作ってから staging を作り、正常に staging を片付けられた場合だけ記録を消す。未知の内容でディレクトリ削除が失敗した場合は記録を残す。Linux の関連５単体試験と cargo fmt が成功。描画処理にはまだ接続しておらず、クラッシュ後の記録読込み、安全な共有保存先回収、Windows は未検証。

- 記録付き staging を別プロセスで生成し、実行中の記録ロックと強制終了後のロック解放・記録と staging の残存を Linux 単体試験で確認した。既存回収は記録を処理しないため残ることも確認。関連５試験と cargo fmt が成功。共有保存先の記録読込み・安全な回収と描画経路への接続、Windows は未了。

- アプリ管理領域の保存記録をロックして検査する部品を追加した。記録名と staging 名の一致、バージョン、絶対パス、親への遡り、サイズ、不正形式を検査し、使用中の記録は対象外とする。Linux 単体試験で記録ロック、正しい記録の取得、名前不一致の拒否を確認。記録の列挙、描画への接続、共有保存先の安全な削除と Windows での検証は未了。

- アプリ管理領域の出力回収記録を１件ずつ列挙してロックする部品を追加した。使用中・不正記録を除外し、処理失敗後も別の記録を続行して件数を分ける。ロック非対応などの実エラーは使用中と区別する。Linux 単体試験２件と cargo fmt が成功。描画への接続と共有保存先の安全な削除、Windows での実行は未了。

- 記録付き staging とアプリ管理の保存記録に共通の OS 乱数トークンを追加し、固定の名前・マーカーだけに頼らず対応付ける準備をした。Linux の関連７単体試験と Windows GNU 向けクロスビルドは成功。トークンは共有領域で読まれ得るため、それ自体を認証や差替え対策とは扱わない。実際の照合・安全な回収と描画経路への接続、Windows 実行は未了。

- 記録と staging マーカーの照合部品を追加し、一致した場合は両方のロックを保持する。未知ファイルやリンク、マーカー不一致は対象外とし、属性取得エラーは不存在と区別する。Linux の別プロセス試験で強制終了後の照合成功、二重ロック拒否、マーカー不一致の拒否を確認し、関連７試験と cargo fmt が成功。パス差替えに安全な削除は未実装で、描画経路・実回収への接続と Windows は未検証。

- 回収記録付き staging を使う原子的出力 API を追加した。Linux 単体試験で、書込み中の記録存在、正常確定・書込み失敗・中止・同名衝突での記録回収と既存画像保持を確認した。関連９試験と、同名衝突追加後の出力確定２試験が成功。アプリの描画経路からはまだ呼ばず、共有保存先の安全な回収と Windows 実行は未了。

- 共通描画で記録付き出力を選択できる API を追加した。Linux の実描画試験で行進捗中に記録が存在し、正常終了後に出力が残って記録が消えることを確認。既存の描画呼出しは従来どおりで、CLI・アプリへの接続、共有保存先の安全な回収、Windows は未了。

- CLI の Desktop パイプ経由 render に記録付き出力の内部オプションを追加し、共通 renderer の要求解析から選択できるようにした。Linux で実際の描画の行進捗後に CLI を強制終了し、保存記録・対応する staging とマーカーが残り完成画像がないことを確認した。既存パイプ要求を含む３試験が成功。試験には時間45秒・メモリ２ GiB・スワップ禁止・CPU１コア相当の上限を設けた。アプリからは未接続で、共有保存先の安全な回収と Windows 実行は未了。

- Desktop の最終保存を記録付き CLI 描画へ接続した。プレビューとサムネイルには適用しない。Linux の Desktop 保存・プレビュー・中止の単体試験23件、更新配布物の Xvfb 画面からの実 PNG 保存・元画像との全画素一致・ファイル URI コピーと失敗後の再試行が成功。Gradle 配布物生成を含めメモリ３ GiB、画面試験は２ GiB・スワップ禁止・CPU２コア相当、JVM ヒープ512 MiBに制限。クラッシュ後の記録からの安全な回収と Windows 実行は未了。

- Linux の共有保存先回収に向け、`openat2` で全パス要素のシンボリックリンクを拒否してディレクトリハンドルを取得する部品を追加した。通常のディレクトリ、末尾・中間リンクの拒否、パス差替え後も開いたハンドルが元ディレクトリを指すことを Linux 単体試験で確認。README にヘッダーの前提と openat2 非対応時の扱いを追記した。削除処理には未接続で、Windows の同等処理と安全な回収は未実装。

- Linux の安全なディレクトリ操作に、取得済み親ハンドルを基準として子ディレクトリを開く処理を追加した。親パスを差し替えた後も元の親から子を開き、子リンクと親への遡りを拒否する単体試験が成功。共有保存先の検査・削除への接続と Windows は未了。

- Linux の staging 照合でディレクトリをリンクなしで開いて保持し、所有マーカーをそのハンドルから相対的に開くようにした。マーカーのリンクや通常ファイル以外を拒否する。別プロセスの staging でマーカーをリンクに差し替えた場合の拒否とリンク先の保持を確認し、関連５単体試験が成功。未知項目の列挙も保持したディレクトリを参照する。削除処理への接続と、同時差替え・Windows での安全性は未検証。

- 追加した出力記録・照合と Linux ディレクトリ操作を含め、renderer workspace の rustfmt チェックと Clippy（全ターゲット・全 feature・警告をエラー）が成功した。PLAN の P2 の重複・文の崩れを修正した。共有保存先の削除と回収接続、および Windows での実行は未了。

- 旧試作の Desktop 要求 JSON とプレビュー作業領域は移行・回収を要しないという判断を PLAN の未決事項にも明記した。現行形式の回収は引き続き対象とする。文書のみの変更のためビルド・試験は実施していない。

- Linux の Desktop 保存記録に作成した staging のデバイス番号と inode を同期し、回収候補のハンドルと照合するようにした。不完全な記録と、マーカーを複製して同名に差し替えたディレクトリを拒否することを含む関連７単体試験が成功。保存時には openat2 を要求しない。systemd のユーザーバスに接続できなかったため、試験は仮想メモリ３ GiB・Cargo 並列１に制限して実行した。共有保存先の削除・アプリ起動時の回収接続と Windows の同等処理は未実装。

- 回収側がロックした出力記録を、staging の回収完了後に削除する API を追加した。Linux の関連７単体試験と workspace の Clippy（全ターゲット・全 feature・警告をエラー）が成功。直前の識別情報追加後、Windows GNU 向け core 単体テストバイナリのクロスビルドも成功したが、Windows 実行は未検証。共有保存先の削除と起動時回収への接続は引き続き未実装。

- Desktop 出力の回収記録列挙で、対象のパスと失敗理由を呼出し側に通知し、検査後に回収を見送った記録も成功と区別するようにした。失敗後に後続を処理し、成功・見送り・失敗の件数とエラー詳細が正しいことを Linux 単体試験で確認した。関連７試験と workspace の Clippy が成功。削除と UI の警告表示への接続は未了。

- Windows の記録付き保存で staging ディレクトリのボリューム番号とファイル ID を記録し、回収候補のハンドルと照合する処理を追加した。末尾の reparse point は拒否する。Linux の関連７試験と Windows GNU の core 試験バイナリのクロスビルドが成功。Windows 実行、親パスの reparse point・差替えへの対処、安全な削除と回収の接続は未検証・未実装。

- Linux の共有保存先検査を、親ディレクトリのハンドルを保持して staging を相対的に開く方式に変更した。検査後に親パスを別ディレクトリに差し替えても、保持したハンドルからは元の staging を参照することを単体試験で確認。関連７試験と workspace の Clippy が成功。staging 内や子名の同時差替えに対する安全な削除、および回収の接続は未了。

- Desktop パイプ経由の実 CLI 統合試験に、記録付き保存が正常終了すると完成画像のみを残し、作業記録と staging を除く確認を追加した。強制終了試験では保存されたデバイス番号・inode と実ディレクトリの一致も確認する。Linux の同試験４件が成功（仮想メモリ３ GiB、Cargo 並列１、45秒上限）。Windows での実行と、強制終了後の安全な自動回収は未了。

- Desktop の起動時・手動回収時に出力記録を検査し、ロックされていない有効な記録と検査エラーを既存の回収警告へ渡すようにした。使用中の記録は警告せず、検査ではファイルを削除しない。別領域の回収は警告後も続ける。Linux の実 CLI 試験４件と DesktopTemporaryWorkTest が成功。Gradle は既存キャッシュへの書込みが必要だったため許可された環境で実行した。不正な記録の通知、安全な削除と自動回収、Windows での実行は未了。

- 出力回収記録の検査で、不正な記録を使用中・消滅済みの記録と区別し、パスを回収警告へ伝えるようにした。不正な記録は削除しない。Linux の関連 core 試験７件・実 CLI 試験５件と workspace Clippy が成功。Windows での実行と安全な自動回収は未了。

- 実 renderer を使う Desktop コントローラー試験で、起動時に不正な出力記録のパスが警告状態へ渡り、表の読込みが成功し記録が保持されることを確認した。Linux の DesktopControllerTest が成功。Compose 画面での警告表示と Windows 実行、安全な自動回収は未検証・未実装。

- Linux Xvfb の英語ダーク画面で不正な出力記録の警告を確認した。実際には削除しなかったのに削除失敗と表示され、パスも重複していたため、起動時の警告を後片付け全般の文言に変え、重複と stderr 接頭辞を除去した。DesktopControllerTest・DesktopTemporaryWorkTest と配布物ビルドが成功し、最終画面を `test-reports/desktop-output-record-warning.png` で再確認した。日本語・ライト・Windows の画面と安全な自動回収は未検証・未実装。

- 共通の警告文言リソース追加後、Android の `:appAndroid:compileDebugKotlin` が成功した。Room の expect/actual と Compose タブ API の既存警告が出ている。これは Kotlin とリソースのコンパイル確認であり、APK・JNI・実機の実行検証ではない。Desktop の安全な自動回収も引き続き未実装。

- 実 renderer を使う Desktop の起動試験に、構文上有効な未回収出力記録から保存先の一時領域を警告し、記録と一時画像を保持する確認を追加した。Linux の DesktopControllerTest が成功。`adb devices -l` に接続端末はなく、Android 実機での検証は引き続き未実施。Desktop の安全な自動回収と Windows での実行も未了。

- Linux Xvfb で不正な出力記録20件の警告を表示し、Desktop ウィンドウを 620×460 にリサイズして閉じるボタンが画面内に収まることを目視確認した。画面は `test-reports/desktop-output-record-warning-narrow.png`。記録は保持された。スクロール操作、日本語・ライト・Windows での表示と安全な自動回収は未検証・未実装。

- Linux で保持中ディレクトリを名前の再解決なしに削除できるか、試験用の空ディレクトリで確認した。`/proc/self/fd/<fd>` の `rmdir` は ENOTDIR、`unlinkat` の空パスと `AT_EMPTY_PATH | AT_REMOVEDIR` は EINVAL で、対象は保持された。手引きと合わせて `docs/decisions/0003-desktop-output-recovery.md` に制約と次の検討を記録した。安全な共有保存先の自動削除は未実装。

- 出力記録の検査・警告を追加した後の Desktop パイプ CLI 統合試験を、Windows GNU 向けにクロスビルドした。テストバイナリの生成は成功。実行はしていないため、Windows 上の保存、ロック、警告および自動回収の動作は未検証。

- Linux の出力回収候補について、staging の所有者が現在の実効 UID であり、グループ・その他に権限がないことを検査するようにした。権限を 0777 に変更した候補が見送られ、一時画像を保持することを関連７単体試験で確認し、workspace Clippy も成功。これは検査後の権限変更や同一 UID の競合を防ぐものではなく、安全な削除・自動回収は未実装。

- Linux Xvfb の 620×460 日本語ダーク画面で20件の不正記録の警告を表示し、マウスホイールで警告内容がスクロールし、閉じるボタンが表示されることを確認した。前後の画像は `test-reports/desktop-output-record-warning-ja-before.png` と `desktop-output-record-warning-ja.png`。ライト・Windows の表示と安全な自動回収は未検証・未実装。

- Linux の試験用ディレクトリで `O_TMPFILE` の作成・書込みと `linkat(AT_EMPTY_PATH)` による公開を試した。通常環境では成功したが、サンドボックス内では公開が ENOENT で失敗した。対応差や事前のフォールバック選択、Windows と既存 staging の扱いを `docs/decisions/0003-desktop-output-recovery.md` に記録した。製品経路への導入・安全な自動回収は未実装。

- Linux の匿名一時出力を Rust 側で試作した。未公開時にディレクトリへ名前が現れず、公開失敗後も既存ファイルを保持する単体試験と workspace Clippy が成功。公開可否を一度リンクして検査してから同じファイルを再リンクする案は、リンク削除後の再リンクが ENOENT で失敗したため使えない。Rust API からの公開成功・同名衝突原因の検証、対応可否の事前判定、保存経路への接続は未了。

- Linux の Rust 匿名出力 API を、公開を許可する通常環境の明示試験で実行し、完成データの公開と既存名に対する AlreadyExists・元データ保持を確認した。通常テストでは実行されないため、明示実行コマンドを README に記載した。製品保存経路への接続、非対応環境のフォールバック、クラッシュ時検証、Windows は未了。

- Linux の匿名出力を名前付き staging へ小分けにコピーして確定するフォールバック部品を追加した。コピー・既存名の保持・中止時の出力非公開と記録の後片付けを含む３単体試験と Clippy が成功。実際の保存経路からはまだ呼んでおらず、コピー途中の強制終了後の安全な回収も未実装。

- Linux の Desktop 最終保存に匿名一時出力を接続した。匿名ファイル作成不可時は従来の記録付き staging を使用し、書込み後に公開操作が非対応・権限等で失敗した場合は逐次コピーして staging から確定する。同名衝突と中止はフォールバックせずエラーとする。Linux の core 出力３試験、実 CLI ５試験をサンドボックス内と通常環境で実行し、正常保存、強制終了時の未完成出力非公開と作業領域の扱いを確認。Clippy も成功。フォールバック中の強制終了後と既存 staging の安全な回収、Windows 実行は未了。

- 更新した renderer を同梱する Desktop 配布物をビルドし、Linux Xvfb の実画面から表の画像を PNG 保存した。独立した読込みで 19×13 の寸法・入力との全画素一致、別 X11 クライアントでのファイル URI、存在しない保存画像の操作失敗後の再試行を確認。試験はメモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBに制限した。Windows 実機とフォールバック途中の強制終了後の自動回収は未検証・未実装。

- 匿名出力を使う Desktop 保存について、JPEG 品質73と WebP 品質64を実画面で保存し、Pillow で形式・19×13・元画像との平均差（各色10以下）を確認した。`tests/integration/desktop_save_formats.py` を追加し、Linux Xvfb・メモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBで成功。品質値の正確な符号化結果や Windows 実行を証明するものではない。自動回収は未了。

- 匿名出力を接続した Linux Desktop の実画面で、最大 4096×2803 の保存中に親アプリを強制終了した。子 renderer の終了、未完成画像・中間作業の回収、入力と表の保持、再起動後のプレビュー生成を確認した。`desktop_ui_parent_death.py` を Xvfb・メモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBで実行し、到達点を `test-reports/desktop-ui-death-i69i86qk.log` に保存した。フォールバックのコピー中に子自体が強制終了した場合と Windows は未検証。

- 匿名出力の同期とリンクを分離し、同期エラーをリンク非対応と誤認してフォールバックしないようにした。Linux の匿名公開が許可される環境とサンドボックスの両方で出力関連３試験が成功し、Clippy も成功。従来方式も含めて保存先ディレクトリの同期・電源断後の耐久性は未検証。

- renderer の出力処理変更後、`appAndroid:assembleDebug` を実行し、arm64-v8a と x86_64 の Rust・CMake ビルドおよび APK 生成が成功した。APK 内に両 ABI の `libpictsumu_jni.so` があることを確認。ビルドはメモリ３ GiB・スワップ禁止・CPU２コア相当・Cargo 並列１で実行した。端末上での JNI 実行と Android 実機検証は行っていない。

- 同じ変更後に `:appAndroid:assembleDebugAndroidTest` を実行し、JNI・画面等の計測テスト APK の生成が成功した。メモリ３ GiB・スワップ禁止・CPU２コア相当・Cargo 並列１で実行。計測テスト自体は端末で実行しておらず、Android arm64 実機は未検証。

- Linux の匿名出力フォールバックで、途中の読込みエラーを注入し、既存画像を変更せず staging と記録を通常回収する単体試験を追加した。出力関連５試験と Clippy は成功。実際の容量不足・書込み障害や強制終了後の自動回収はこの試験では確認していない。

- Linux でフォールバックと同じ逐次コピー・記録付き staging の途中に試験用子プロセスを強制終了した。小さな試験データで未完成画像が公開されず、残存記録と一時出力の照合が成功することを確認した。関連６単体試験と Clippy は成功。これは実際の画像描画と匿名公開失敗を経た統合試験ではなく、残骸の自動削除も未実装。

- Linux の実 CLI 強制終了試験を強化し、保存先で匿名一時ファイルを作成できる場合は、描画途中の強制終了後に名前付き staging と回収記録が残らないことを検査した。Desktop パイプ関連５試験が成功。フォールバック中の実描画の強制終了と既存 staging の自動削除は未了。

- Linux の実 CLI で匿名出力の `linkat` に ENOSYS を注入したところ、フォールバックせず保存に失敗する不具合を発見した。ENOSYS を対象に追加して再実行し、失敗注入後に記録付き staging から `renameat2` で正常保存されることを確認した。出力関連７単体試験と Clippy も成功。注入試験のコマンドを自動試験計画に記録した。共有保存先の強制終了後の自動回収は未了。

- 匿名出力の `linkat` だけに EACCES を注入すると保存が失敗することを確認し、通常の staging が利用可能な場合はフォールバックするよう修正した。実 CLI の再試験で注入された EACCES と staging からの rename 成功を確認。出力関連７単体試験と rustfmt チェックも成功。保存先自体の権限不足が解消されるわけではなく、強制終了後の自動回収は未了。

- 最新 renderer を同梱した Linux Desktop 配布物で、保存中に画面の中止ボタンを押す試験を実行した。子 renderer の終了、未完成出力・中間領域の回収、入力と表の保持、再起動後のプレビューを確認した。最大 4096×2803、Xvfb、メモリ２ GiB・スワップ禁止・CPU２コア相当・JVM ヒープ512 MiBで実施し、到達点を `test-reports/desktop-ui-death-penn32sg.log` に記録した。Windows 実行とフォールバック中の強制終了後の自動回収は未了。

- Linux で `:common:desktopTest :appJvm:test` を実行し、共通114件・Desktop 99件が成功、失敗・スキップは０件だった。メモリ３ GiB・スワップ禁止・CPU２コア相当・Gradle 並列１で実施。Wine 実行ファイルはこの環境の通常の配置にはなく、Windows の動作は確認していない。共有保存先に残る名前付き staging の自動回収も未了。

- Linux ホストで `:common:testAndroidHostTest :appAndroid:testDebugUnitTest` を実行し、共通 Android ホスト82件・Android アプリのホスト単体36件が成功、失敗・スキップは０件だった。メモリ３ GiB・スワップ禁止・CPU２コア相当・Gradle 並列１で実施。これは端末上の計測試験・JNI・Foreground Service の実行ではなく、Android 実機は未検証。

- P2 の計画に再び混在していた検証記録と実装済みの説明を、それぞれ自動試験計画と回収設計へ整理した。警告の UI 接続を未了とする古い記述と、Linux の匿名出力を未実装とする回収設計の記述を修正。PLAN には未完了の共有保存先回収だけを残した。文書のみの変更でビルド・試験は実行していない。

- Windows の staging マーカー検査で、末尾の reparse point をたどらずにハンドルを開き、通常ファイル以外を拒否するよう変更した。Linux の回収関連５試験と Windows GNU 向け core 単体テストバイナリのクロスビルドは成功。Windows での実行、親パスの reparse point・差替えへの対処、共有保存先の安全な削除と自動回収は未了。

- Windows の回収候補検査に、各親を reparse point をたどらず順に開き、削除共有を許可しないハンドルを保持する部品を追加した。マーカーも名前変更・削除を許可しない共有モードで開く。保持中の親・staging のリネーム拒否を確認する Windows 単体試験を追加し、Windows GNU 向けテストバイナリのクロスビルドが成功。Windows 上の試験は実行しておらず、ファイルシステム別の挙動と安全な削除・回収接続は未検証・未実装。

- Windows の回収候補について、マーカーと親がシンボリックリンクの場合に拒否し、リンク先を保持する単体試験を追加した。シンボリックリンク作成権限がない場合は理由を出してスキップする。Windows GNU 向けテストバイナリのクロスビルドは成功したが、Windows 上の実行は未了。試験方法と未実施を自動試験計画に記載した。

- 上記の Windows リンク試験を修正し、権限不足で何も検証せず成功扱いになることを避けた。通常試験では ignored とし、権限のある環境で明示実行した場合に作成失敗を試験失敗とする。rustfmt チェックと Windows GNU 向けクロスビルドは成功したが、Windows での試験は未実行。

- Windows のハンドル指定削除について公式 API を確認した。`FileDispositionInfo` にはハンドルを開く時点の DELETE アクセスが必要で、現在の検査用ハンドルをそのまま転用できない。共有モード、他のハンドルが残る場合、空でないディレクトリと記録の削除順を `docs/decisions/0003-desktop-output-recovery.md` に整理した。削除処理・Windows 実行試験は未了。

- Windows の DELETE 権限付きハンドルを開き、末尾の reparse point と種類を検査して `FileDispositionInfo` で削除指定する独立部品を追加した。非空ディレクトリと別ファイル保持の試験を含む Windows GNU クロスビルドは成功。Windows 実行、親の保護・所有者照合との連携、削除完了と記録削除の順序、および自動回収への接続は未了。

- Windows の削除ハンドルに、マーカーを読取り・書込み・DELETE アクセスで開き、同じハンドルでロックと削除指定を行う入口を追加した。そのロック・削除試験を含む Windows GNU クロスビルドは成功。Windows では実行しておらず、共有モードと削除完了の実動作、回収経路への接続は未了。

- Windows の回収候補検査を DELETE アクセス付きマーカーハンドルへ接続し、内容照合と排他ロックを同じハンドルで行うようにした。削除はまだ呼ばない。Linux 回収関連５試験と Windows GNU 向けクロスビルドが成功。Windows 実行、削除の順序と自動回収への接続は未了。

- Windows の回収候補検査で staging 自体を DELETE アクセス付きで開き、親ハンドルを維持したまま同じハンドルを削除部品に渡せるようにした。空の staging のハンドル指定削除試験を追加し、Windows GNU 向けクロスビルドが成功。Windows 上の実行と子ファイル・記録の削除順、自動回収の接続は未了。

- Windows の回収候補検査で、存在する一時出力も DELETE アクセス付きハンドルで開いて保持するようにした。保持中の一時出力のリネーム拒否を試験に追加し、Windows GNU 向けクロスビルドが成功。Windows 実行、削除の順序・失敗後の記録保持と自動回収への接続は未了。

- Windows の照合済み候補について、一時出力、マーカー、staging の順に保持ハンドルで削除指定し、staging 不在を確認した場合だけ回収記録を削除する処理を追加した。Linux の既存回収関連５試験と、削除成功ケースを含む Windows GNU テストバイナリのクロスビルドは成功。Windows 実行、削除遅延・未知項目・エラー時の確認、および CLI・アプリへの接続は未了。

- Windows の回収候補試験に、未知ファイルが検査前からある場合の拒否と、検査後に追加できた場合の削除失敗・記録と未知ファイルの保持を追加した。共有モードで追加が拒否される場合も許容する。Windows GNU 向けテストバイナリのクロスビルドは成功。Windows での実行と自動回収への接続は未了。

- Windows の記録列挙、候補照合、ハンドル指定削除を回収関数として接続し、失敗・不正記録の通知後も別の記録を処理できるようにした。削除成功ケースを回収関数経由にした試験を含む Windows GNU クロスビルドと Linux の既存回収５試験が成功。Windows 実行と CLI・アプリの自動回収への接続は未了。

- Windows GNU 向け renderer core に対し、テストを含む全ターゲット・全 feature の Clippy を警告エラー付きで実行し成功した。実行方法を README に追記。Windows 上での実行と共有保存先回収の CLI・アプリ接続は未了。

- Windows 回収関数で、記録を取得できても staging を安全に照合できない場合は、単なる見送りではなくパス付きエラーとして通知して保持するようにした。未知ファイルを含む候補について通知と保持を確認する試験を追加し、Windows GNU クロスビルドが成功。Windows 上の実行と CLI・アプリへの接続は未了。

- Windows の記録付き出力回収関数を内部 CLI `__recover-output-records` に接続した。不正な記録を通知して保持する CLI 統合試験を含む Windows GNU クロスビルドが成功。Windows 上の実行は未了で、アプリ起動時・手動操作の自動回収にはまだ接続していない。

- Windows の出力記録に、描画前の一時出力ファイルのボリューム番号・ファイル ID を追加し、回収時に保持ハンドルと照合するようにした。ファイルが存在して識別子が未記録または不一致なら削除しない。差替えを拒否する Windows 試験を追加し、Windows GNU クロスビルドと同ターゲットの Clippy、Linux の関連７試験が成功。Windows での実行と自動回収への接続は未了。

- Windows の Desktop パイプ統合試験に、実 renderer の描画中強制終了後、内部回収 CLI で staging と記録を回収し、完成画像と無関係なファイルを保持する確認を追加した。Windows GNU クロスビルドは成功。Windows 上では未実行で、自動回収への接続も未了。

- Windows 回収関数に、使用中・未知ファイルあり・正常の３候補を同時に扱い、１件の検査失敗後も別の候補を処理する試験を追加した。Windows GNU 向けクロスビルドは成功。Windows 上では未実行であり、CLI・アプリの自動回収にもまだ接続していない。

- 匿名出力のフォールバック用コピーを独立した中止可能な処理に整理し、最初の読込み後に中止する試験を追加した。Linux の出力関連４試験で未完成出力が公開されず、staging と記録が通常回収されることを確認し、Clippy も成功。コピー中にプロセス自体が強制終了した場合の自動回収は引き続き未実装。

- Web サイト作業の準備として git status と wrangler.jsonc を確認した。設定は静的アセット ./webSite とカスタムドメイン pictsumu.jinz.dev を指定している。アプリコードは変更していない。

- Windows の共有保存先の回収で、staging と一時出力のファイル ID がゼロの場合は一致と判定せず保持するようにした。ID の照合規則の Linux 単体試験と Windows GNU 向けテストのクロスビルドは成功。Windows 上の動作や各ファイルシステムにおける ID の一意性は未検証で、自動回収も未接続。次は対象環境で回収処理を試験し、Linux の名前付き出力の安全な回収方式も仕上げる。

- Windows の回収候補に検査後の未知ファイルが既にあれば、削除直前の再確認で一時出力・マーカー・記録を保持するようにした。再確認と削除の間に追加された場合の競合は残る。関連する Linux 単体６試験・フォーマット確認と Windows GNU 向けテストのクロスビルドは成功。Windows 実行と自動回収は未了。次は残る競合を扱い、対象環境で検証する。

- Windows の一時出力回収で、マーカー削除後のディレクトリ削除が失敗した場合に、ディレクトリのハンドルを保持したまま所有マーカーの復元を試みるようにした。既存ファイルを上書きせず、復元失敗時も回収記録とエラーを残す。削除直前の再確認後に未知ファイルが追加される試験を追加し、Windows GNU 向けクロスビルドと Clippy、Linux の関連６試験・フォーマット確認は成功。Windows 上の実行と自動回収は未了。次は Windows で復元経路と共有モードを検証し、Linux の名前付き回収も仕上げる。

- 回収時のマーカー復元を独立した処理にし、正しい内容の作成と既存ファイルを上書きしないことを Linux の単体試験で確認した。関連７試験と Windows GNU 向け試験のクロスビルドが成功。Windows の削除失敗からの復元は未実行で、自動試験計画に実行条件と残課題を記載した。次は Windows で回収の実動作を検証し、Linux の安全な名前付き回収を仕上げる。

- Windows のマーカー復元試験を独立した明示実行試験に分離した。未知ファイルを追加できなければ試験は失敗し、復元経路を通らず成功扱いにならない。Windows GNU 向けクロスビルドと Clippy は成功。Windows 実行は未了で、コマンドと実行条件を自動試験計画に記載した。次は対応する Windows 環境で実行する。

- Desktop の未検証画面を試験する準備として Xvfb の起動を試みたが、実行環境でローカルソケットの bind が拒否され起動できなかった。共通・Desktop の Gradle 単体試験も試みたが、既定の Gradle wrapper ロックが読取り専用で書き込めず開始できなかった。どちらも今回の実行では未検証。次は書込み可能な Gradle 環境と画面表示環境で再実行し、Windows・Android 実機と名前付き出力回収の未了分を進める。

- ローカル通信を許可し、Gradle 本体を直接起動して作業領域内の Gradle ホームと既存の読取り専用依存キャッシュを使うことで、前回開始できなかった共通 Desktop 114 件・appJvm 99 件の単体試験を再実行し成功した。画面なしの実行では画面依存の試験を実質的に確認できないため、別途 Xvfb 上で `SavePreviewRaceUiTest` １件を再実行し成功した。最初の代替実行は読取り専用キャッシュの指定先が不正で失敗し、修正して成功。Windows・Android 実機と Desktop の名前付き一時出力の安全な回収は引き続き未了。

- API 36 x86_64 小画面エミュレーターで `OutputQualityUiTest` １件と `AndroidSaveDestinationTest` ４件を実行し成功した。WebP 品質が不正な場合の保存禁止・修正後の復帰、および MediaStore 保存の失敗・中止時の扱いを確認した。エミュレーターは読取り専用で起動し、試験後に終了。Android 実機とプロバイダーが削除を拒否する場合は未検証。次は残る P2 の Desktop 回収と対象環境の試験を進める。

- API 36 小画面で起動時回収・セル既定値・出力名の計測試験を実行した。初回は同一プロセスの Activity 再作成を再ロードとみなす古い期待と、Compose ボタン内のテキストではなく操作ノードに付く無効状態の検査不足で３件失敗した。期待とアクセシビリティ判定を修正し、３クラスを個別および連続実行して計６件成功した。ログは `test-reports/AndroidP2Combined.log` に保存。Android 実機・強制終了後の回収は未検証。次は Desktop の名前付き出力回収と残る対象環境を検証する。

- API 36 x86_64 小画面エミュレーターで全体レイアウト１件、保存画面２件、処理ログ１件の計測試験を個別実行し成功した。各ログは `test-reports/` に保存し、試験後にエミュレーターを終了した。Android 実機と Desktop の共有保存先にある名前付き一時出力の安全な回収は未了。次は回収処理の安全な接続と対象環境での試験を進める。

- Proton Wine の隔離領域で Windows 回収テストを実行したところ、削除権限付きディレクトリハンドルの保持中に `read_dir` が共有違反となり、正常候補の回収にも失敗した。空 staging のハンドル削除と親の名前変更防止の２試験は成功。失敗箇所と候補別エラーを分かるよう診断を追加し、Windows GNU クロスビルド、Linux 関連７試験とフォーマット確認は成功した。最初の診断再試行は前回の試験ディレクトリと衝突し失敗し、隔離領域内の該当ディレクトリを除去して再実行した。Wine サーバーは停止した。次は保持済みハンドルからの列挙を実装・再試験し、Windows 実機でも確認する。

- Windows の staging 列挙を保持済みハンドルに対する GetFileInformationByHandleEx に変更し、Wine での共有違反を解消した。複数候補・別プロセス・未知項目を含む回収関連７試験と、明示実行の未知項目追加・マーカー復元試験１件が Wine で成功。Linux 関連７試験と Windows 向け Clippy も成功した。Clippy 初回は３警告で失敗し修正した。Wine サーバーは停止。Windows 実機・各ファイルシステムの挙動とアプリ接続、Linux の名前付き出力回収は未了。

- Windows の出力記録回収を Desktop の起動時・手動回収に接続し、Linux は引き続き警告のみとした。OS 別のコマンド選択を Desktop 単体試験で確認し、アプリと同じ CLI オプションを使う Windows CLI の６統合試験が Proton Wine で成功した。強制終了後の回収、既存画像と未知ファイルの保持、不正記録の報告を含む。Windows JVM・実機とファイルシステムごとの動作、Linux の名前付き出力回収は未了。次はこれらを検証・実装する。

- Downloads 内の Windows JDK 26 を使い、Proton Wine 上の Windows JVM から `DesktopRender` 経由で実際の Windows CLI を呼ぶ試験を追加した。不正記録のエラー・保持と、記録がない場合の正常終了を確認した。Windows JVM の全画面と実際の記録済み出力の回収、Windows 実機は未検証。Wine サーバーは終了した。次は JVM からの実回収と Linux の名前付き出力回収を進める。

- Windows JVM の回収試験に実 renderer の描画中強制終了を追加し、残った記録付き一時出力を `DesktopRender` 経由で回収し、完成画像と無関係なファイルを保持することを Proton Wine で確認した。初回は Wine の Z ドライブがリンクを含む経路として拒否され失敗し、隔離 C ドライブで再実行して成功。Windows 実機・Windows JVM の全画面と Linux の名前付き一時出力回収は未了。Wine サーバーは停止した。次は Linux の安全な回収と対象環境の試験を進める。

- Proton Wine で Windows の親・マーカーのシンボリックリンク拒否試験を明示実行し成功した。ハンドル指定のファイル削除・非空ディレクトリ拒否・マーカーロックの２試験も成功。Wine サーバーは終了した。Windows 実機と Linux の名前付き出力回収は未了。Linux では検査後の名前差替えに対し `unlinkat` を同一性条件付きで実行できないため、隔離と失敗時の復元を含む方式の検討を続ける。

- Windows JVM の実回収試験を、起動時と手動操作が共用する `DesktopController` の回収処理経由に拡張し、Proton Wine で成功した。描画中の強制終了後の一時出力と記録が消え、完成画像と無関係なファイルが残ることを確認。コントローラーの共通処理を直接呼んだ試験であり、画面からの起動・手動操作、Windows 実機と Linux の名前付き出力回収は未了。Wine サーバーは終了した。

- Linux 回収の隔離部品として、開いた親ディレクトリを基準に既存の移動先を上書きしない `renameat2` を追加した。移動先衝突時の両ファイル保持、複数要素の拒否と、親パス差替え後も保持ハンドルを使うことを単体試験で確認し、Linux の Clippy・フォーマット確認も成功。初回ビルドは定数のヘッダー不足で失敗し、修正後に成功した。移動元の同一性照合、失敗時の復元、クラッシュ回復と回収への接続は未了。NFS のエラー後の状態確認も必要。

- Linux の隔離部品に、移動後のデバイス・inode を保持済みハンドルと照合し、不一致や検査失敗では上書きせず元へ復元する処理を追加した。元の名前が埋まって復元できない場合は隔離先に残してエラーにする。同一対象、不一致の復元、復元先の競合で双方を保持する単体試験と Linux Clippy が成功。隔離先を第三者が変更できないようにする仕組み、クラッシュからの復旧、削除と回収への接続は未了。

- Linux の隔離先作成部品を追加し、実効 UID が所有し他ユーザーが書き込めない親を検査したうえで、既存名を使わず非公開の子を作成する。安全でない親の拒否、権限と既存名の保持を含む４試験と Clippy が成功。同一 UID の他プロセスに対する競合制御、クラッシュ時の既存隔離先の識別、同一ファイルシステム確認と実際の回収は未了。

- Linux の隔離前に隔離先の所有者・非公開権限と対象のデバイス番号を検査するようにした。権限不正なら対象を動かさず拒否することを確認し、関連４試験と Clippy が成功。デバイス番号の一致だけでは異なるマウント間の移動を保証しないため、`EXDEV` や NFS の結果確認、同一 UID の競合、クラッシュ回復と実際の回収は未了。

- Linux の検査済み一時出力を、回収記録とマーカーのロックを保持したまま隔離できる部品を追加した。隔離中に同じ記録とマーカーのロックを別ハンドルが取得できず、復元後の解放を確認する単体試験と Clippy が成功。ロックを無視する同一 UID の操作は防げず、隔離先の記録・クラッシュ復旧・削除と自動回収への接続は未実装。

- Linux の隔離ディレクトリ名を回収記録のトークンから再現し、内部の候補名を固定した。記録を読み直しても同じ名前が得られることを含む出力関連10試験と Clippy が成功。名前だけでは所有を確認できず、隔離先の親の選定、既存領域の照合、クラッシュ後の状態判定、削除と自動回収は引き続き未実装。

- Linux の隔離済み候補について、再取得した記録との識別情報・所有マーカー・権限・未知項目を照合し、記録とマーカーのロックを保持する部品を追加した。不正マーカー、同じマーカーを持つ別ディレクトリ、未知ファイルの拒否と正常候補の再取得を単体試験で確認し、Clippy も成功。プロセスの実際の強制終了、隔離先自体の所有確認、状態判定と削除・自動回収は未了。

- Linux の隔離後に子プロセスを実際に強制終了し、記録から隔離名を再現して候補を再照合する単体試験を ext4 上で実行し成功した。生存中は記録を取得できないことも確認。初回はテストの作業ディレクトリがグループ書込み可能で隔離先作成を拒否したため、試験用ディレクトリを 0700 にして再実行した。Clippy も成功。製品の作業領域は既定権限が異なり得るため、隔離先の選定と所有確認が必要。削除と自動回収は未接続。

- Linux の隔離先に記録トークンを含む所有マーカーを作成・同期し、再取得時に権限・内容・ロック・ハードリンク・未知項目を検査する部品を追加した。マーカー改ざん、未知ファイルとリンクの拒否、および隔離後の強制終了からの再照合を含む12試験と Clippy が成功。初回の一括試験は前回の失敗が残した試験ディレクトリ名との衝突で失敗し、試験名を一意化して再実行した。隔離先の親の選定、実際の削除と自動回収は未了。

- Linux の回収記録から、元の候補、隔離準備済み、隔離済み、曖昧な状態を分類する部品を追加した。隔離前後の状態と元・隔離先の両方に候補が存在する場合の保留・ファイル保持を単体試験で確認し、Clippy が成功。分類後も差替えは起こり得るため後続処理の再確認が必要で、実際の隔離先の親の選定・削除・自動回収は未接続。

- Linux の隔離先の親を回収記録の管理ディレクトリに限定し、同一の開いたディレクトリ・所有者・権限を検査するようにした。別の親やグループ書込み可能な親を拒否する確認を含む出力関連13試験と Clippy が成功。既存のアプリ管理領域が条件を満たさない場合の用意・移行、クラッシュ後の再確認、削除と自動回収は未了。

- Desktop の新しいアプリデータ領域を POSIX 環境では 0700 で作成するようにした。既存領域の権限は変更せず、Windows では通常の作成を使う。新規領域の権限と既存領域の保持を含む Desktop 単体10試験が成功。既存領域の権限が回収の条件を満たさない場合の扱い、Linux の実際の削除と自動回収、Windows 実機は未了。

- Linux の記録付き一時出力にファイルのデバイス・inode を記録し、隔離後に出力が存在する場合は同一性・所有者・ハードリンク数を検査するようにした。差替えファイルとハードリンクの拒否を確認し、出力関連13試験、Linux と Windows 向け Clippy が成功。初回の Linux ビルドは条件付きコンパイルの指定ミスで失敗し、修正後に成功した。照合後の差替え防止、実際の削除と自動回収は未了。

- Linux の記録付き出力は隔離前にもファイルの識別情報・所有者・ハードリンク数を照合し、合格したハンドルを保持するようにした。差し替えられた元の出力を保留し保持する確認を含む出力関連13試験と Clippy が成功。照合後の差替え防止、実際の削除と自動回収は未了。

- Linux の staging 所有マーカーを 0600 で新規作成し、隔離前後に所有者・権限・ハードリンク数を検査するようにした。ハードリンクされたマーカーの保留と保持を含む出力関連13試験、Clippy が成功。従来の広い権限のマーカーは削除せず保留する。隔離後の安全な削除と自動回収への接続は未了。

- Linux Desktop の起動時・手動操作で行う非破壊の出力記録検査に、元の場所・隔離準備済み・隔離済み・不明の分類結果、または分類できない理由のログを追加した。不明な記録を保持し失敗として通知する CLI 統合試験と Linux・Windows 向け Clippy が成功。検査は削除・移動を行わず、安全な削除と自動回収は引き続き未了。

- Linux の匿名出力公開で `AT_EMPTY_PATH` が権限・非対応などで失敗したとき、`/proc/self/fd` 経由の公開も試すようにした。最初の linkat の EPERM 注入で代替公開が成功し、既存画像の上書き拒否も確認。両方式に ENOSYS を注入すると名前付き staging へ移行して保存し、既存画像を保持した。公開関連７試験、Clippy とフォーマット確認も成功。サンドボックス内の最初の試験では両方式が ENOENT で拒否され、隔離領域で再試験した。名前付き staging の異常終了後の回収は未了。

- 出力回収記録の更新をロック済みファイルへの追記に変更し、途中で切れた更新を無視して直前の完全な状態を読めるようにした。更新間のパス・トークン・バージョンの不一致は拒否する。書きかけと改変の単体試験を含む Linux 出力関連14試験、Linux CLI６試験、Wine の Windows 回収７試験・CLI６試験、Linux・Windows の Clippy が成功。実際の書込み中の電源断は未検証。Linux の名前付き一時出力の自動回収と Windows 実機は未了。

- Linux で回収記録の追記途中に子プロセスを実際に強制終了し、最後の完全な記録から一時出力のデバイス・inode を再取得できることを確認した。記録ロックの生存中の競合も含む記録関連４試験と Clippy が成功。試験データは ext4 上に作成した。電源断、Linux の実際の削除・自動回収、Windows 実機は未検証。

- 追記された回収記録について、設定済みの staging・出力の識別情報が後続の更新で変わる、または消える場合を拒否するようにした。識別情報の改変・欠落を含む Linux の記録関連４試験と Clippy、Wine の Windows CLI６試験が成功。Linux の名前付き一時出力の自動回収と Windows 実機は引き続き未了。

- 現行コードで共通 Android ホスト82件と Android アプリのホスト単体36件を再実行し成功した。Rust／JNI を含むデバッグ APK と計測試験 APK もビルドし、API 36 x86_64 小画面エミュレーターで JNI 描画・サムネイル等の33試験が成功した。ログは `test-reports/android-p2-jni-current.log`。エミュレーターは試験後に停止。Android arm64・実機、Windows 実機と Linux の名前付き一時出力の自動回収は未了。

- Linux の隔離移動がエラーを返した場合も、同一対象が隔離先に見つかれば保持して再検査が必要と報告するようにした。実際には移動してからエラーを返す模擬条件を注入し、対象を削除せず隔離先に保持することを含む４試験と Clippy が成功。実 NFS やキャッシュの挙動、自動回復と削除は未検証・未接続。

- Anthropic の frontend-design を参考に、既存 UI・ユーザー指示の尊重、題材に沿うデザインと視覚確認を重視する Codex 用スキルを個人用スキル領域に作成した。Apache 2.0 のライセンスを添付し、quick_validate.py で検証した。

- docs/WebSite.md の TODO と関連文書を確認し、暫定サイトの多言語化と最終サイト用素材の検討事項を整理した。サイトの制作・デプロイは行っていない。

- 試作サイトのアクセス制限について Cloudflare の公式資料を確認した。Workers Static Assets は Worker を先に実行して認証でき、Cloudflare Access でもパス単位の保護が可能。設定変更は行っていない。

- Web サイトの試作を `webSite/proto-20261118-01/` とルートに作成し、`pictsumu` Worker をカスタムドメインにデプロイした。試作 URL の HTTP 200 とブラウザー表示を確認。Worker 名にドットが使えないため Wrangler 設定を修正した。Cloudflare Access は未有効で、接続にも Access 読取り権限が不足しており、設定は未完了。

- Cloudflare Zero Trust 組織の作成後、組織と既定の Cloudflare 認証方式を確認した。Access アプリとポリシーの確認には接続スコープ access.read / access.write が不足しており、試作パスの保護は未設定。

- Cloudflare Access に試作パス `pictsumu.jinz.dev/proto-*` を保護するアプリとアカウント所有者のメールアドレスに限定した再利用ポリシーを作成。未認証の試作 URL・index.html が認証先へ 302、ルートが 200 を返すことを確認。認証後の閲覧は未検証。

- Wrangler の Worker 名を、既存のデプロイ先と一致し命名規則を満たす `pictsumu` に修正した。ドライランは成功（サンドボックスの制限でログ書込みは失敗）。

- 試作ページのフッターに ISO 8601 形式の更新日時を追加し、Wrangler のドライラン後に `pictsumu` をデプロイした。Access 認証後の表示は未確認。

- Web サイトの試作、Wrangler デプロイ、Cloudflare Access と検証状況を docs/WebSite.md に記録した。文書のみの変更のため試験は実行していない。

- 作者による試作サイトの折りたたみ端末での表示確認が問題なしだったことを docs/WebSite.md に記録した。

- ローカル試作をブラウザーで 320×640 の目視と 1440×900 の寸法検査で確認。PC 幅の全体目視と Access 認証後の閲覧は未確認。

- docs/WebSite.md の TODO と試験項目を別リストとし、試験の確認済み・未確認を区別した。

- Cloudflare プラグインの再接続時に指定したスコープ一覧と、Wrangler の認証プロファイルとの違いを docs/WebSite.md に記録した。

- 最終 Web サイト向けに、実画面・独自画像を用いた連結例・アプリアイコンなどの素材候補を整理した。機能の公開表現はリリース時の実装・検証状況に合わせる。

- 最終サイトの素材案に、余白なしの単純な連結例と余白・区切りを使うフォトアルバム風の例を記録した。

- 最終 Web サイトの画像素材案を、優先度・用途・準備方法を含む提案表として docs/WebSite.md に記載した。

- 素材提案表で連結前後のサンプルは元画像を含む組、レイアウト例は完成画像のみと明確にし、兼用できることを記載した。

- 最終サイトの素材表で共有用画像を OGP サムネイルと明記し、推奨寸法・メタデータ・表示確認を記載した。

- 最終サイト用の素材表に、素材ごとの枚数・寸法・形式と日英スクリーンショットの内訳を制作目安として追記した。

- Web サイト用のサンプル画像収集に向け、Pexels・Unsplash・Pixabay の公式ライセンスを比較した。採用サイトと画像は未決定。

- サンプル用画像素材の収集方針が、４テーマ各12枚を ChatGPT で生成し、作者が品質と類似性をレビューする内容に更新されていることを確認した。画像生成は行っていない。

- サンプル素材４テーマ各12枚の生成・保存・レビュー・補充方法を docs/WebSite.md に追記した。

- ChatGPT でサンプル画像を花・猫・集会イベント・アニメ各12枚生成し、samples に保存。全48枚の読込みと完全一致重複なしを確認し、テーマ別のレビュー一覧を作成した。類似ポーズと解像度は作者レビュー・最終素材化時の検討事項。

- サンプルの再生成対象の判定、重複を避けるための題材一覧、補充と検証の手順を docs/WebSite.md に記録し、レビュー一覧の再生成スクリプトを追加した。

- 絵文字テーマを追加し、透明背景と半透明を含む PNG を12枚生成。アルファ画素と市松模様上の一覧を確認し、レビュー方法と未検証事項を記録した。

- 画像タイルを組み合わせたアプリアイコン案を SVG の前景・背景・単色・合成版として icons/ に作成し、1024 px 画像にレンダリングして確認。アプリへの組込みや端末上の検証は未実施。

- SVG 原本の中央72×72座標を共通で切り出す生成スクリプトを追加し、各 density の角丸レガシー PNG、Play 提出用正方形 PNG、角丸宣伝用 PNG を生成・寸法と透過を確認した。Play の角丸は提出後に適用される仕様を記録。

- icons/README.md に Play 提出用・レガシー画像の共通切り出し、角丸の扱い、dp と px の対応および出力先を明記した。

- mblode/agent-skills の ui-animation スキルを参照資料・補助スクリプトと MIT ライセンス付きで個人用 Codex スキル領域に導入し、形式と参照リンクを検証した。

- icons/splash に画像タイル３枚が外側から650 msで集まる AVD と静止版を作成し、Android aapt2 でリソースのコンパイル・リンクを確認した。端末は offline のため再生とアニメーション無効設定は未検証。アプリコードへの組込みは行っていない。

- Web サイトとアイコンの文書を現状に合わせて整理し、作者が了承したアイコン案、原本と派生物、生成済み画像、AVD の検証状況と未実施事項を記録した。

- Web サイトの Wrangler 設定を `pictsumu.ponkotuapps.dev` に変更し、旧ドメインでの公開・Access 検証と新ドメインの未実施事項を文書に記録した。デプロイと Access 設定の変更は行っていない。

- 新ドメイン用の Access アプリに既存の所有者限定ポリシーを適用し、Worker をデプロイ。公開ルートの HTTP 200 と未認証の試作 URL・index.html の Access への HTTP 302 を確認した。認証後の閲覧は未検証。

- Web サイトの公開トップと試作の著作権表記を `ponkotuapps.dev` に変更し、仕様文書と試作の更新日時を揃えた。

- 現在の試作内容を正式公開トップに反映し、著作権表記からデベロッパーサイトへのリンクを設けた。

# P3.5 アーカイブの復元順序と検証

- ZIP の検証と確認が済んでから既存の表と管理画像を消去し、表とサムネイルを復元した後に設定を復元する。キャンセル時は既存データを保持し、復元失敗時は空表を表示する。出力先・名前・形式・品質は引き継ぐ。
- Android と Desktop の開発者タブ、ZIP の入出力、JVM CLI を実装。ピッカーや権限要求から後続処理へ busy 状態を引き継ぎ、別操作の割込みを防いだ。
- Linux の共通・Desktop・CLI 単体試験、Android 14・16 x86_64 エミュレーターの確認画面と復元の試験、Kotlin 定義順検査が成功。Wine 上でも Windows 向け CLI を試行した。検証条件と未実施項目は `docs/自動試験計画.md` の P3.5 に記録した。

## CLI 引数解析の移行

- 保守終了扱いの kotlinx-cli を Clikt 5.2.0 に置き換えた。`CommandLineParser.parse` と invocation の確定後に既存の処理を実行し、従来の単一ハイフン形式も受け付ける。
- Linux で CLI 単体試験と Kotlin 宣言順検査が成功。配布スクリプトの `--help` は終了コード 0、不正なオプションは終了コード 1 を確認した。

## PicTsumu CLI の文書

- JVM CLI の実行例とオプションを `docs/PicTsumuCli.md` に移し、README と PLAN の参照先を更新した。Rust renderer CLI との違いも明記した。

## ローカル Fat JAR とデプロイ

- `buildLocalArtifacts` は実行環境向けの Desktop・CLI Fat JAR と Cargo renderer を生成し、`deploy` は３成果物をプロジェクトルートに内容が異なる場合だけコピーする。Fat JAR は隣の OS・アーキテクチャ別 renderer を探す。
- Linux x64 でビルドと再デプロイ、CLI Fat JAR を別ディレクトリから起動した ZIP の画像出力を確認。Desktop Fat JAR は Xvfb のソフトウェア描画で起動し、試験時間内に異常終了しなかった。Windows と他アーキテクチャは未検証。

## ビルド文書の分離

- README のビルド前提条件とビルド・テスト手順を `docs/BuildOnUbuntu.md` に移し、関連文書の参照先を更新した。`docs/BuildOnWindows.md` は `TBD` の仮文書として追加した。

## CLI ビルド手順の移動

- Fat JAR・renderer の生成と配置、および CLI の試験コマンドを `docs/BuildOnUbuntu.md` に移動した。`docs/PicTsumuCli.md` には実行方法とビルド文書へのリンクを残した。

## Windows の協調中止試験手順

- Windows 実機での renderer CLI 協調中止試験を Ubuntu のビルド文書から CLI／JNI 仕様へ移し、自動試験計画の参照先を更新した。Linux 上のテストバイナリのクロスビルド手順は Ubuntu 文書に残した。

## Ubuntu ビルド文書と試験計画の整理

- Ubuntu 文書から単体・UI・実機試験、静的検査、ASan・Valgrind の実行手順を `docs/自動試験計画.md` に移した。ビルド依存の準備とビルド・配布物生成の手順は Ubuntu 文書に残し、関連リンクを更新した。

## ICC の説明の配置

- `moxcms` と同梱 ICC プロファイルの説明を Ubuntu のビルド前提条件からレンダラーの色空間仕様へ移した。

## Ubuntu ビルド文書の導入

- 冒頭を対象環境と前提条件の説明に修正し、未説明だった `xtask` は Linux 向けの依存検出を説明する箇所で紹介した。準備の章に重複していたビルドコマンドを取り除いた。

## Cargo ビルド成果物の削除

- 指示により `cargo clean --manifest-path renderer/Cargo.toml` を実行。60,029 ファイル、17.1 GiB のビルド成果物が削除された。

- `cargo fetch --manifest-path renderer/Cargo.toml` を実行し、出力なし・終了コード 0 で完了した。今回、新たなダウンロードが発生したかどうかは出力からは分からない。

- 指示により `cargo clean --manifest-path renderer/Cargo.toml`（削除対象 0 件）、共有 `~/.cargo/registry` の削除、`cargo fetch --manifest-path renderer/Cargo.toml` を順に実行した。キャッシュ削除後の fetch は crates.io のインデックスと依存クレートをダウンロードし、終了コード 0 で完了した。

## Cargo のオフライン固定解除

- Gradle・xtask・補助スクリプトの Cargo 呼出しから `--offline` を削除し、ビルド・試験文書のコマンド例を更新した。C ライブラリは引き続き事前準備し、Cargo は通常の依存クレート取得を行う。
- `cargo test --manifest-path renderer/Cargo.toml -p xtask` の４件、`cargo fmt --check` と Gradle からの renderer ビルド・CLI ヘルプを確認した。Gradle 自体はローカルキャッシュを使って実行した。

- `openat2` の実行時挙動は対象関数のコードコメントに既に記載されているため、Ubuntu ビルド文書から削除した。

- `xtask` の Linux 向け依存検出とビルドの説明を Ubuntu 文書から `renderer/xtask/src/main.rs` のモジュールドキュメントへ移した。

- CLI の利用方法への案内を Ubuntu ビルド文書から外し、README にリンクを置いた。

- Ubuntu ビルド文書の apt パッケージ一覧を実際のインストールコマンドと一致させ、Rust／Cargo は rustup による別途準備と明記した。

- Ubuntu の `pkg-config` 確認例を libpng・libjpeg・libwebp・FreeType・zlib に拡張し、この環境で各バージョンとコンパイル・リンクオプションを取得できることを確認した。

## Fat JAR 起動スクリプト

- プロジェクトルートに Desktop／CLI 向けの Bash・Windows バッチ起動スクリプトを追加した。OS とアーキテクチャに対応する隣の Fat JAR を選び、引数と終了コードを引き継ぐ。
- Linux の別ディレクトリから CLI のヘルプを実行し、模擬環境で Linux／Windows Bash の x64・arm64 判定、空白・日本語を含む引数、JAR 不在、終了コードを確認した。Windows の実 Bash とバッチは未実行。

- renderer CLI のヘルプと関連仕様への案内を Ubuntu ビルド文書から CLI／JNI 仕様へ移動した。

- Ubuntu ビルド文書の「Desktop の配布ディレクトリ」以降を README の「配布パッケージ」章へ移動し、関連リンクを修正した。

## Ubuntu ビルド手順のクリーン環境検証

- ビルド文書から実行案内と環境固有の古い記述を除き、Windows のクロスビルド順序、共通 vcpkg 準備、JDK・Android SDK の準備と NDK 選択の説明を修正した。SDK の実際のパッケージ名は `platforms;android-37.0` と確認した。
- 新規の Ubuntu 24.04 Podman コンテナで準備から実行し、問題を修正した後、別の新規コンテナで再実行した。Ubuntu 依存と pkg-config、Rust 1.100.0 と Cargo 依存、vcpkg 依存、Linux／Windows renderer、Android arm64-v8a・x86_64 renderer、Android debug APK、Gradle 9.9.1 の Fat JAR と deploy が成功した。APK 内の両 ABI の JNI と再 deploy の変更なし判定も確認した。Android renderer の release は両 ABI でビルド成功。Windows と Android の実機実行は行っていない。

## Android debug／release 署名設定

- `appAndroid/signing/debug.properties` と `release.properties` から各ビルドの署名情報を読み込む。debug 未設定時は AGP の既定鍵を使い、release 未設定時は署名タスクをエラーにする。設定ファイルと鍵は Git 管理外とし、手順を `docs/AndroidSigning.md` に記載した。
- release AAB の生成に必要な初期 `versionCode=1` と `versionName=0.1.0` を設定した。一時的な別々の JKS を使い、Unicode・空白を含むパスの debug／release APK と release AAB を生成して署名証明書を照合した。設定を外した後の既定 debug 鍵での APK ビルドと、release 未設定時のエラーも確認した。試験鍵と試験署名済み release 成果物は削除した。

- 配置済みの Android 署名設定で debug APK・release APK・release AAB をビルドし、各成果物の署名を検証した。APK は各設定の証明書、AAB は release 設定の証明書と一致し、debug と release の証明書が異なることを確認した。

## PLAN の未決事項の確認

- 「実装前または該当段階で決めること」を現行の設計・実装・試験記録と照合し、決定済みの部分と未決定・未検証の部分を整理した。コードや仕様は変更していない。

- 丸めの責務をコードと仕様で再確認した。最終出力寸法と画素化は renderer が決定し、KMP はサイズ制限と事前検証のため同じ寸法を計算する。調査で具体的な不具合は確認していない。その後、KMP は整数寸法を予測せず Float で計算してよいと方針を確認した。

- 描画要求の版互換について現行契約を確認した。版 1 以外と未知フィールドは拒否され、将来の互換方針は具体的な変更時に判断できることを整理した。

- 公開名に関する作者の確認状況を受け取った。製作者・製品サイトのデザインとドメインがあり、既存商標との重複は確認済み、商標登録は予定していない。サイトは調査ツールからアクセスできなかった。

## 未決事項の整理

- 会話で確認した丸めの責務、描画要求の将来の版互換、旧試作データの扱い、製品名・サイト・商標の方針を関連文書に記録し、PLAN の該当章を削除した。KMP の整数寸法を使う現行処理の見直しを P1 に残した。画質・資源・各環境の検証と配布前確認は引き続き別途扱う。

## build-logic とアプリバージョンの共有

- composite build の `build-logic` に何も設定変更しない Gradle プラグインを追加し、`appAndroid` で適用した。`AppVersion.kt` を `common/src/buildConfig/java` に移し、build-logic と commonMain の双方でコンパイルする。Android の `versionName` は同じ `APP_VERSION` を参照する。
- Gradle 9.9.1 のオフライン環境で Android の設定・マニフェスト生成、common Desktop のコンパイル、Kotlin 宣言順検査を実行し成功した。生成済みマニフェストの `versionName` は `0.1.0`。APK 全体のビルドや実機試験は行っていない。

## P5 計測方式の検討

- PLAN・既存設定と例外記録の抽象、および PostHog KMP の公式資料を照合した。PostHog と Firebase の併記、対象 OS ごとの差、送信設定・未送信キュー、例外に含まれる情報と計測対象を判断点として整理した。実装や既定の送信方針は変更していない。

## 共有アプリバージョン

- `AppVersion` を `object` にし、`versionCode` と `versionName` を共有する。Android のビルド設定は両方を参照し、Desktop と CLI のバージョン表示も `versionName` を使う。
- Android マニフェスト生成、Desktop・CLI の Kotlin コンパイル、Kotlin 宣言順検査が成功した。マニフェストの値は versionCode 1、versionName 0.1.0。APK 全体のビルドは未実施。

- P5 の検討で、イベント計測用の `EventLog` と Koin 取得 getter、未登録時のダミー実装を確認した。計測引数は TODO で、送信設定の随時反映を会話で確認した。実装は変更していない。

- PostHog KMP のバージョンカタログを 0.10.0 に固定し、P5 の依存例をカタログ参照へ変更した。Gradle のオフライン `help` でカタログの解釈を確認した。依存の取得・利用および互換性は未検証。

## Firebase 記述と例外計測抽象の整理

- Firebase SDK の依存・実装は存在しなかった。Firebase 固有名の `Crashlytics` 抽象を `ExceptionLog` に改名し、呼出し箇所とテストを更新した。計測実装未登録時の無処理と既存の例外処理は維持する。
- PLAN・IDEA・試験計画から Firebase 前提を除き、PostHog の計画と送信設定の随時反映方針を記した。PostHog の実装や設定変更の即時反映はまだ実装していない。
- `./gradlew --offline :common:desktopTest :appJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder` が成功した。実機試験は行っていない。

## Telemetry の統合

- 例外記録とイベント計測の DI 抽象を `Telemetry` に統合し、`e(Throwable)` とイベント名・プロパティを受ける `log` を設けた。Koin 未登録時は両方とも無処理とし、既存の例外記録箇所とテストを更新した。PostHog 実装とイベントの種類は未実装。
- 共通 Desktop・Desktop アプリ・Android の単体テストと Kotlin 宣言順検査が成功した。

## P5 実装の着手

- PostHog KMP 0.10.0 を common の依存に追加し、Android と Desktop のコンパイルが成功した。SDK の初期化やデータ送信は未実装。
- 計測の接続とコンパイルを含む操作は、例外メッセージ・スタックトレース等の PostHog 送信と Android ネットワーク権限追加に対する具体的な送信内容・宛先の明示承認がないとして自動承認審査に拒否された。確認用の実装案を `docs/telemetry-proposal.md` に記載した。

- PostHog のデータ収集資料を確認し、オプトアウト前の未送信イベントが OFF 後も送信され得ることと、機能フラグ取得が別途通信し得ることを確認案に追記した。採用する Android・JVM SDK での実挙動と対策は未検証。

- PostHog KMP の公式設定一覧で、モバイルのライフサイクル・ディープリンク自動取得と機能フラグ事前取得が既定で有効なことを確認案に記録した。SDK の初期化・送信は行っていない。

- 作者の指示により、プライバシーポリシー画面を P5.5 の追加 UI で扱うよう PLAN と計測実装の確認案を更新した。

- 作者の指示により、オプトアウトの変更を遡及的に適用せず、変更前の送信待ち・通信中のデータを取り消さない方針と、ライフサイクル・ディープリンクの自動取得を無効にする方針を記録した。

- 作者の指示により、PostHog の機能フラグは使用せず、事前取得も無効にする方針を記録した。

- 作者の許可を受けて Android マニフェストに INTERNET 権限を追加した。`./gradlew :appAndroid:processDebugMainManifest` が成功し、生成マニフェストへの反映を確認した。PostHog 送信処理は未接続。

## PostHog 計測の接続

- 作者が例外情報の PostHog EU 送信を承認したため、Android と Desktop の `Telemetry` を PostHog KMP に接続した。設定画面に送信スイッチを追加し、設定値の変更を SDK に反映する。ライフサイクル・ディープリンクの自動取得と機能フラグ事前取得は無効にした。未捕捉例外の自動収集は有効。既存のイベント呼出しは増やしていない。
- 模擬バックエンドで設定変更と例外・イベントの振り分けを確認し、共通 Desktop、Desktop アプリ、Android ホスト単体テストおよび宣言順検査が成功した。実際の PostHog への送信、Android 実機と画面の視覚確認は未実施。プライバシーポリシー画面は P5.5 で扱う。

## PostHog の実 SDK と Android 画面の試験

- Desktop の `PostHogIntegrationTest` で実 SDK をローカル HTTP サーバーへ接続し、合成した例外・イベントの送信と OFF／再 ON を確認した。外部への試験イベント送信は行っていない。
- `TelemetrySettingsUiTest` で Android 16 x86_64 の読み取り専用 AVD 上の設定スイッチと実 SDK のオプトアウト・再開を確認した。`connectedDebugAndroidTest` は１件成功。作業用エミュレーターは停止した。Android の例外送信と実機、PostHog EU での受信は未検証。

## Android・Desktop の再ビルド

- `PostHogBackend` の debug 引数に既定値がなく Android コンパイルが失敗したため、既定値 false を追加して既存の debug 指定を維持した。
- `./gradlew --offline --rerun-tasks --max-workers=2 :appAndroid:assembleDebug deploy` が成功し、debug APK と Linux x64 の Desktop／CLI Fat JAR を更新した。renderer は再ビルド後に配置済みファイルと同一だった。両起動スクリプトの `--version` は 0.1.0 を表示した。

## PostHog の debug 指定

- 既定値に頼らず `PostHogTelemetry` の作成元が debug を渡すように修正した。Android は `BuildConfig.DEBUG`、Desktop は JVM プロパティ `pictsumu.debug` を用い、Gradle の開発用 `run` では true、通常の JAR 実行は指定がなければ false とする。テストも値を明示する。
- Android debug APK の生成、release Kotlin のコンパイル、Desktop コンパイル、PostHog のローカル受信試験と Kotlin 宣言順検査が成功した。生成された Android BuildConfig が debug=true、release=false であることと、Desktop の Gradle run が true を指定することを確認した。Desktop の起動用成果物も deploy で更新した。

## Android のビルド種別定数

- `BuildConfig` の生成指定を除き、Android の `src/debug` と `src/release` に同名の `BuildMode` を置いて、それぞれの debug 値を PostHog 初期化へ渡すようにした。
- debug APK 生成、release Kotlin コンパイルと Kotlin 宣言順検査が成功。両バリアントのクラスファイルで debug がそれぞれ true／false であることを確認した。

## アーカイブ設定の対象整理

- 出力画像に影響しない言語、テーマ、利用統計設定と新規画像の既定値をアーカイブから除外し、復元時にも変更しない。空行・空列の最低寸法は保持する。旧形式の余分な項目は読み飛ばす。旧アプリによる新形式の読込みは保証されない。
- 共通 Desktop・Desktop アプリ・CLI の単体テスト、Android 計測テストのコンパイルと Kotlin 宣言順検査が成功。Android 16 x86_64 エミュレーターでアーカイブ復元試験２件が成功した。実機は未検証。

## PostHog 初期化の確認

- 現行の Android debug Kotlin コンパイルと Desktop の deploy が成功し、`debug` は両方の作成元から明示的に渡されていることを確認した。
- 一時的なデータディレクトリと user.home の Desktop 環境で `-Dpictsumu.debug=true` を指定し、PostHog の例外自動収集有効ログと EU 側の設定応答を確認した。設定ファイルは存在せず `sendUsageStatistics` は既定の true。Xvfb の GL コンテキスト生成が失敗したため、通常の画面表示・イベント送信完了までは検証できていない。20 秒後に試験プロセスを停止した。
- 使用中の JVM SDK `posthog` 6.47.5 の `PostHog.close()` は内部で `flush()` を呼んでからキューを停止することをバイトコードで確認した。送信完了を同期的に待つかどうかは未検証。

- 作者の指示で `PostHog/ai-plugin` を Codex のマーケットプレイスに追加し、一覧に `posthog` が表示されることを確認した。プラグイン自体のインストールは行っていない。

- 作者の指示で PostHog マーケットプレイスから `posthog@posthog` 1.2.1 をインストールし、インストール済み・有効であることを確認した。

- PostHog MCP の OAuth 認証を PC の既定ブラウザで完了した。現在のチャット環境には追加後の PostHog MCP ツールがまだ読み込まれておらず、プロジェクト情報は未取得。

- 再起動後に PostHog MCP のプロジェクト一覧・設定を読み取り、Default project が１件、EU の API ホスト、例外自動収集が有効であることを確認した。プロジェクト設定の初回イベント取込みフラグは false。イベント検索などの権限は今回の認証範囲に含まれず、実イベントは確認していない。

## PostHog ３環境の試験イベント

- PostHog のプロジェクト読み取りに加え、イベント照会用の読み取りスコープを OAuth で認証した。Android の実アプリの DI を使う計測テストと、appJvm・cliJvm の各テストプロセスから `pictsumu_telemetry_probe` を実 PostHog EU プロジェクトへ送信した。
- PostHog のイベント行を照会し、probe_id `verify_20261119_01` で appAndroid、appJvm、cliJvm の３種類を確認した。Android は 16 x86_64 エミュレーターで実施した。一時エミュレーターは停止済み。JVM ２件はテストプロセスで共通 Telemetry を明示初期化したもので、CLI の通常起動には現時点で計測が接続されていない。

## CLI の利用統計オプトアウト

- `cliJvm` の通常の描画要求で PostHog を初期化して `cli_started` と対象例外を記録し、`--optOut` の実行では SDK を初期化しない。設定は実行単位で Desktop の設定を変更しない。ヘルプ・バージョンのみは計測を開始しない。
- `./gradlew --offline --max-workers=2 :cliJvm:test :cliJvm:fatJar checkKotlinDeclarationOrder` が成功。隔離した user.home の実 CLI を `--optOut` で実行し、PostHog の状態ファイルとデバッグログが作られないことを確認した。欠損入力による終了コード 1 は想定どおり。
- 通常モードの欠損入力による即時終了では、SDK 初期化は確認したが、非同期イベントの送信完了は確認できなかった。短時間終了での配信は引き続き未検証。

## CLI の計測タイミング

- 作者の指示により `cli_started` を廃止し、最初の renderer 呼出し直前に計測を初期化する。生成成功時は `cli_render_succeeded`、開始後の失敗時は例外を記録する。CLI の I/O 例外も記録し、キャンセルは除外する。オプション解析・入力の事前検証だけで終了した場合は計測しない。`--optOut` は引き続き SDK を起動しない。
- CLI の解析・実 renderer テスト、PostHogTelemetry の I/O 例外記録試験と Kotlin 宣言順検査が成功した。PostHog 実サーバーでの新しい成功・失敗の受信は未確認。短時間での CLI 終了時に非同期送信が間に合わない問題は引き続き残る。

## PostHog 例外の実送信試験

- Android のアプリ DI と appJvm の試験プロセスから識別子付きの合成例外を記録し、CLI は実 Fat JAR で renderer の起動に失敗させた。Android は 16 x86_64 エミュレーターを使用し、試験後に停止した。各テストと Kotlin 宣言順検査は成功したが、テスト成功自体は PostHog 側の受信を保証しない。
- PostHog のイベント照会で Android と appJvm の例外を確認した。CLI の対象例外は見つからず、短時間で終了する CLI の SDK ログには例外のキュー登録・送信完了が現れなかった。非同期送信を待たずにプロセスが終了する可能性があり、原因と対策は未確定。
- 試験イベント３環境と Android・appJvm の試験例外を PostHog で照会し、全行に匿名 `distinct_id` とセッション ID、アプリ／OS／SDK の情報があることを確認した。同一試験のイベントと例外では `distinct_id` が一致した。試験イベントには source があるが例外にはなく、受信イベントには IP 由来と考えられるおおまかな地理情報も付与されていた。CLI の通常実行における例外受信・ID の永続性は未確認。

## 例外送信と匿名 ID の追加確認

- Android 16 エミュレーターの同じインストールを保持してアプリプロセスを２回起動し、PostHog の試験イベントで `distinct_id` の一致とセッション ID の変化を確認した。appJvm も同じ一時 user.home で別プロセスを２回起動し、同様の結果を PostHog で確認した。
- CLI の Fat JAR を同じ一時 user.home で２回実行して renderer 起動を失敗させた。SDK の設定ファイルでは匿名 ID が一致したが、両回ともイベントファイルは 0 バイトで、対象の例外は PostHog 上に見つからなかった。受信イベントでの CLI ID は検証できない。
- 使用中の JVM SDK 6.47.5 のソースでは通常イベントのキュー追加と flush は非同期、ワーカースレッドはデーモンであり、close は flush の完了を待たない。CLI 側の一時ディレクトリ削除などは例外の計測呼出しより前に完了する。送信処理とプロセス終了の競合が強く疑われるが、対策は未実装。

## CLI 計測後の待機

- CLI でイベントまたは例外を計測した場合、終了時に PostHog の flush を呼び、１秒 delay してから close する。オプトアウト時や計測まで進まなかった場合は待たない。指定された暫定的な待機であり、送信完了を保証するものではない。
- CLI のテスト、Fat JAR の再ビルド、Kotlin 宣言順検査に成功。実 CLI で renderer の起動失敗を４回発生させたところ、４件すべての試験用例外を PostHog EU のイベント照会で確認した。SDK の終了前ログには送信完了応答が出ていないため、待機時間内の送信完了は保証できない。

## OkHttp の依存追加

- common の Android／Desktop 共通 `jvmSharedMain` に OkHttp 4.12.1 を追加し、バージョンカタログに固定した。既存の PostHog 依存で利用される版を明示し、両ターゲットのコンパイル用依存解決を確認した。
- Android と Desktop のコンパイルは、既存の作業中の `commonMain` 内 `PostHogApi.kt` に未完成の構文などがあるため失敗した。同ファイルは変更していない。`commonMain` から `jvmSharedMain` の OkHttp を直接参照することはできない。
- `PostHogApi.kt` を `jvmSharedMain` に移し、OkHttp の import を追加した。両ターゲットで OkHttp の参照エラーは解消したが、ファイル内の未完成の宣言や使用例が原因でコンパイルは引き続き失敗する。

## OkHttp coroutines の導入

- `jvmSharedMain` に `okhttp-coroutines` を追加し、OkHttp 本体とともに 5.5.1 に揃えた。Android・Desktop の両方で依存解決を確認した。coroutines 拡張が必要とする `kotlinx-coroutines` は 1.11.0。
- Android・Desktop のコンパイルと共通テストを試みたが、作業中の `PostHogApi.kt` の未解決参照などでコンパイルが失敗し、テストは実行されなかった。5.5.1 の非同期 API は `await()` ではなく `okhttp3.coroutines.executeAsync()`。

## PostHog Capture API v1 のレビュー

- Capture API v1 の必須ヘッダー、イベント単位の結果・再送規則と、JVM 共通の独自送信・SDK 実装を照合した。独自実装は未接続で、現時点で SDK を置き換えられない。未実装の UUID、送信終了待ち、送信設定、例外の自動捕捉、ID の永続化などを確認した。
- `:common:compileKotlinDesktop` は `PostHogEvent.kt` の未解決 import で失敗した。ソースの修正や外部への送信は行っていない。

## Capture v1 独自実装の修正

- 必須 SDK 情報ヘッダーと User-Agent を追加し、200 応答のイベント別結果を JSON として読み、再試行が必要なイベントのみを再送する。OkHttp の自動接続リトライを無効化した。
- 未解決 import を除き、イベント UUID を生成し、キュー登録を同期的な `trySend` に変更して上限を設けた。例外の先頭 cause の重複を除去し、送信ワーカーを IO dispatcher に移して終了待ち API を追加した。
- ローカル HTTP サーバーで一部イベントの再送、キューのクローズと例外原因を検証し、Android コンパイルと Kotlin 宣言順検査が成功した。独自実装はまだ既存 Telemetry に接続しておらず、SDK の除去、匿名 ID の移行・永続化、送信設定、未捕捉例外、オフライン時の保存と実 PostHog での検証は未完了。

- 作者の指示により、Capture v1 の `Retry-After` が秒数で指定された場合はその秒数を待ち、未指定または数値として読めない場合のみ指数バックオフとジッターを使うよう修正した。`Retry-After: 0` も指定値として扱う。
- 再試行待機と CLI の１秒待機を `delay(Duration)` に変更し、時間単位を明示した。
- 作者の指示により `capture()` の未送信イベント戻り値を廃止し、再試行上限に達したイベントは破棄する。上限回数をローカル HTTP サーバーで検証する。
- OkHttp が `503` と `Retry-After: 0` で暗黙に再送していたため、各要求のボディを one-shot とし、自前の再試行回数に含まれない再送を防止した。ローカル試験で要求が４回で終了すること、Android コンパイルと宣言順検査を確認した。
- `PostHogTransmitterJvm.job` を公開し、キューを閉じて `job.join()` すると最後のイベント送信まで待てるようにした。CLI に Main dispatcher がないため、`EmptyScope.launch(Dispatchers.IO)` を使う。
- チャネル終了時に誤った例外型を捕捉してジョブが終了しない問題を修正し、クローズ後の送信と join をローカルサーバーで検証した。
- 送信ジョブの dispatcher を Koin の `dispatcherProvider.io` に変更した。CLI から利用する際も `DispatcherProvider` の登録が必要。

## Room による送信待ちキュー

- 独自送信のイベントを Room の別データベースに保存し、チャネルは保存後の通知に使用する。自動採番 ID 順でバッチを読み、試行後にその末尾 ID まで削除する。上限を 2,000 件・１件 64 KiB・７日とし、追加時に古いものを削除する。
- 送信は最大 100 件／バッチ、１秒以上の間隔、１周期最大 10 バッチ・15 秒、１バッチ最大 10 秒とした。上限後は休止し、キューが閉じた場合や１バッチが時間切れの場合は残件を次回に残す。仮のファイルベース Outbox は取り除いた。
- Desktop の実 Room とローカル HTTP サーバーで再オープン、件数上限、送信中の追加行の削除境界、ペース制限、残件の次回回収を確認。Android 16 エミュレーターでも Room の再オープン試験に成功し、エミュレーターを停止した。Kotlin 宣言順検査と既存 PostHog SDK のローカル接続試験も成功。独自送信のアプリ・CLI への接続は引き続き未実装。
- `capture()` は PostHog が `ok` / `warning` と応答したイベント UUID のみを返す。Room 側では従来の合意どおり再試行上限到達や拒否のイベントも破棄するため、送信試行したバッチを引き続き連番 ID で削除する。
- 作者の指示で `capture()` の返却値を再試行不要の UUID に変更した。`ok`・`warning`・`drop` と、再試行不能な HTTP エラー・再試行上限到達を対象にする。後２者も従来の上限後は破棄する方針に従う。
- HTTP 200 の部分再試行でも `Retry-After` を参照するよう修正し、変更された `capture(events, ...)` の呼び出しに送信側とテストを合わせた。ローカルサーバーで１秒の待機と部分再送を確認し、Android コンパイルと宣言順検査が成功した。
- 作者の指摘によりイベント上限を 64 KiB から 900 KiB に引き上げた。PostHog の要求サイズ上限を超えないよう１バッチを最大８件とし、Room 内のイベント JSON の合計を 128 MiB に制限する。制限超過時は古い行から削除する。SQLite 本体や WAL の物理ファイルサイズ自体の上限ではない。

## 未捕捉例外ファイル保存の実装とレビュー

- `saveUncaught` は指定先と同じディレクトリの一時ファイルに JSON を書き、同期してから置換する。指定ファイル・例外情報・時刻と再書込みを Desktop で検証した。通知チャネルの `Unit` 型を送信機に合わせ、既存試験を現在のキュー API に合わせた。
- Desktop の Capture API 試験、Android 計測テストのコンパイル、Kotlin 宣言順検査が成功。レビューでは、復元後のファイルが削除されず繰り返し登録される点と、非同期 enqueue と close の競合を残課題として確認した。
- 作者の指示で例外ファイルを直接書き込み、読込み直後に削除するよう変更した。Room への非同期登録完了前に削除するため、その間に終了すると例外が失われ得る。

## TelemetryEventRow の変更追従と送信機レビュー

- JSON カラムの `ByteArray` 化に合わせ、イベントの保存と Desktop／Android テストの読み書きを更新した。Room の `deleteByUuid` の SQL を修正し、変更後の送信機に合わせて関連テストを更新した。
- 対象 Desktop テスト、Android 計測テストのコンパイル、Kotlin 宣言順検査が成功。送信機レビューでは、渡された通知チャネルが使われないこと、チャネルを閉じても送信ジョブが終了しないこと、周期・送信タイムアウト制限がなくなっていることを確認した。実アプリへの独自送信の接続は未実装。

## PostHog 送信機の再レビュー

- 通知チャネルのクローズと送信ジョブのキャンセルは別の責務であり、前回のチャネルがジョブを終了させるべきという指摘を撤回した。更新後のコードで lazyThreshold が取得件数の上限とサイズ制限後に適用され、大量蓄積でも遅延条件を満たす点を確認した。
- 共通 Desktop・Android の製品コードはコンパイルできた。Desktop テストは送信機コンストラクタ変更に未追従でコンパイルできず、実行していない。レビューのため送信機の動作は変更していない。

- 送信機の生成時に `lazyThreshold` が非負かつ `maxQueueFetch` 未満であることを検査し、待機判定には JSON のバイト数で送信対象を絞る前の取得件数を使うようにした。Desktop の対象テスト、Android 製品コードのコンパイル、Kotlin 宣言順検査が成功した。

- 更新後の送信機を再レビュー。空キュー待機中の通知チャネル close が待機を解除しないこと、設定検査の例外がジョブ内で捕捉されること、送信ジョブと通知読取ジョブの寿命が独立していることを確認した。宣言順検査は成功したが、Desktop テストはコンストラクタの変更に未追従でコンパイルできなかった。

- 作者との確認により、設定検査エラーのログ記録とジョブ停止は妥当であり、通知読取ジョブの終了はチャネル送信側が close する責務であるため、直前の２点の指摘を撤回した。close 時の通知更新追加後を再レビューし、空キュー待機の解除を確認した。キュー登録と close の競合、および Desktop テストのコンストラクタ未追従は残る。

- 作者の判断により、close と登録の競合で残ったイベントは次回送信でよいものとし、指摘を撤回した。`PLAN.md` の旧送信条件を現在の実装に合わせて更新した。

## PostHog KMP SDK の削除

- PostHog KMP SDK の依存と各起動経路の SDK 初期化・送信処理を削除し、SDK 専用試験と文書を更新した。独自の Room キューと API 送信機は保持しているが、アプリ・CLI への接続は未実装のため、現時点で計測は送信されない。`--optOut` は引き続き受け付ける。
- 共通 Desktop・appJvm・cliJvm のテスト、Android debug 本体と Android 計測テストのコンパイル、Kotlin 宣言順検査が成功した。Android 端末上でのテストは実行していない。

## MockK の導入

- MockK 1.14.11 をバージョンカタログに追加し、common の Desktop・Android ホスト、appJvm・cliJvm・appAndroid の JVM 単体テストで利用可能にした。PostHog API の実クラスをモックする対象テスト、各アプリのテストコードのコンパイル、Kotlin 宣言順検査が成功した。

## CLI の Koin 設定

- CLI 開始時に Koin を初期化し、DispatcherProvider、HTTP クライアント、Room、PostHog 送信機・キュー・Telemetry を定義した。CLI 専用のインストール ID と送信待ち DB をデータディレクトリに保存し、解析した `--optOut` を Telemetry に渡す。生成開始後に成功・例外を記録し、終了時にキューを閉じて送信ジョブを待つ。
- CLI の全テスト、DI の実送信機とオプトアウトのテスト、Fat JAR の生成、Kotlin 宣言順検査が成功した。PostHog 実サーバーへの受信は確認していない。

- 作者の指摘を受け、CLI で main と mainImmediate に IO dispatcher を割り当てていた暫定実装を廃止した。Desktop と同じ `DispatcherProviderImpl` と Swing Main dispatcher を使用し、Main 上での immediate の動作をテストした。CLI のテスト、Fat JAR の生成、Kotlin 宣言順検査が成功した。

- Swing 依存の実行時グラフを追加前後で比較し、増えたアーティファクトは `kotlinx-coroutines-swing` のみと確認した。CLI の Fat JAR は同一ソースの再ビルドで 37,044,403 バイトから 37,051,943 バイトへ 7,540 バイト増加した。JRE の `java.desktop` は別途必要。

- Swing のメモリ影響を Linux・Zulu Java 21・headless・`-Xms128m -Xmx512m` で簡易測定した。同じ CLI Fat JAR をクラスパスにした小さな JVM プロセスを各６回起動し、Swing Main dispatcher とイベントスレッドを初期化しない場合の RSS は 57,156〜57,908 KiB、初期化した場合は 66,536〜67,232 KiB。GC 後の値であり、実 CLI の画像処理全体の測定ではない。

- 作者の指示で `PostHogEventQueue.close()` の atomic 更新をコルーチン外へ移し、mutex とチャネル close を IO dispatcher で実行するようにした。CLI の Swing 依存を削除し、CLI に Main dispatcher がないことを DI で明示した。CLI テスト、Fat JAR、Android debug コンパイル、Kotlin 宣言順検査は成功。common Desktop テストは既存の送信機・Telemetry の API 変更にテストが未追従のためコンパイルできなかった。

- 作者の指示で未捕捉例外ハンドラから画像生成開始前の判定を外し、未捕捉例外は開始前も `Telemetry` に渡す。CLI の `--optOut` は通常の引数解析前にも反映し、記録可否は `PostHogTelemetry` で判断する。ハンドラから元のハンドラへの委譲と復元を Desktop テストで確認した。

- 作者の変更に合わせ、CLI の描画開始前の計測制限を文書から削除した。現行の引数解析結果を消費してから処理するよう修正し、解析エラーの終了コードも保持した。CLI テストを現在の二重ハイフンのオプションと `RenderCommand` に追従させた。Clikt の解析エラーは Koin 初期化前に処理されるため現在は計測されない。

## P5 独自送信の接続と検証

- Android・Desktop の Koin に独自送信、Room キュー、インストール ID を接続した。設定の OFF は新規イベント・捕捉例外・未捕捉例外に随時適用し、既に受け付けたイベントは取り消さない。未捕捉例外はファイルに保存して次回起動時にキューへ移し、元のハンドラにも委譲する。Android は画面が前面にあるとき送信を開始する。
- CLI の終了時に受付済みイベントが非同期登録前に失われる競合を修正した。クローズは登録済みの DB 書込みを待ち、チャネルが閉じられた後は送信機の遅延を省く。送信後は HTTP クライアントと Koin を終了する。通信可能な環境で合成画像の生成・送信後、CLI が約 3.6 秒で正常終了した。
- PostHog EU に実 CLI・Android 16 x86_64 エミュレーター・Desktop の合成イベントと例外を送り、各環境でイベントと例外の `distinct_id` が一致することを照会した。初回の例外形式には PostHog のスタックトレース診断が付いたため、Java フレームの形式を修正した。修正後は各環境の例外が Java フレーム付き issue に登録され、形式エラーは付かなかった。合成データを実プロジェクトに残している。
- 共通・Desktop・CLI・Android ホスト単体テスト、Android 計測テストのコンパイル、Kotlin 宣言順検査が成功。Android 16 x86_64 エミュレーター上で設定 UI・キュー再読込の２件と実送信プローブ１件が成功し、終了後にエミュレーターを停止した。実機と Windows では未検証。

## 未捕捉例外時のプロセス終了

- 作者の指示で未捕捉例外を保存・既存ハンドラへ委譲した後に終了コード 1 でプロセスを終了し、ハンドラへの再入時はループを防ぐため即時強制終了する。保存失敗時も既存ハンドラへの委譲と終了を行う。
- コルーチン例外、保存失敗、ハンドラ再入を単体テストし、別 JVM プロセスでは通常時に shutdown hook が実行されて終了コード 1、再入時には hook を経由せず終了コード 1 となることを確認した。Android debug コンパイルと Kotlin 宣言順検査も成功した。

## Windows 環境での文書確認

- README.md、PLAN.md、docs/BuildOnWindows.md を確認した。Windows の製品ビルドと配布、開発用 Python の導入手順は実機未検証と記載されており、今回は文書確認のみを行った。

- 2026-11-21、Windows x64（OS ビルド 26300、PowerShell 7.6.9）で公式インストーラーから uv 0.13.9 を導入し、CPython 3.12.16 と仮想環境を作成した。Pillow 13.0.0 の診断で PNG・JPEG・WebP 対応を確認した。`runPython.bat` 経由のパス衝突検査、同検査の単体テスト２件、終了コード 23 の引き継ぎが成功。実行手順を Windows の文書に反映した。

- 2026-11-21、Ubuntu の手順とビルド設定を参照し、Windows x64 向けの JDK、MinGW、Rust、vcpkg、renderer、Desktop 配布ディレクトリ、Fat JAR の手順を追記した。Android は Linux ホスト用 NDK を使う現行手順に案内した。Windows 上で Gradle 9.9.1 の起動を確認した。製品ビルドと配布物の動作確認は未実施。

- 同日、Windows 11 x64 実機で MSYS2 MinGW GCC 16.2.0、Rust 1.100.0 GNU、vcpkg `24f4f7fb`、Zulu JDK 21.0.5 を使用した。MSYS2 のアーカイバー名に合わせて Windows ホストの `xtask` を修正し、最適化版 renderer、Gradle `:deploy` と `:appJvm:createDistributable` をビルドした。Gradle の構成時に既存の Android SDK に NDK 28.2.13676358 が追加された。
- 同梱 renderer の SHA-256 一致、Desktop 配布版と両バッチの `--version`、JVM CLI の隣接 renderer による PNG 保存を確認した。最適化版 renderer の PNG・JPEG・WebP とサムネイルの寸法・画素を照合した。`xtask` ４件と `draw_cli` 18 件、`xtask` の rustfmt 検査が成功した。別途実行した Kotlin 宣言順検査は変更対象外の既存 Kotlin ソースの違反で失敗。Desktop の画面操作による保存と別端末での配布物検証は未実施。

## Windows 実機の検証

- 2026-11-21、Windows 11 x64 で Rust core・CLI・xtask の通常試験191件、Ctrl+C／Ctrl+Break、Exif ８方向、D2B １〜16次元、PNG のゲインマップ・XMP、重複 ICC、JVM 経由の出力回収、2 GiB 超の疎タイル、4 GB の横長タイルを検証した。
- Windows の共有ロックと書込みが衝突していた Desktop プレビューを修正。Rust の回収テストがロック中の記録を別ハンドルで読んでいた問題と、中止テストの英語固定の比較も修正した。Desktop JVM 106件と JVM CLI ６件が成功した。Common Desktop の保存前チェック画面試験１件は失敗し、巨大画像の製品経路・資源計測と残る画面・配布検証は未了。
- シンボリックリンク拒否試験は Windows のリンク作成権限が不足し、エラー1314で停止した。未知ファイル追加後の再回収試験は成功した。
- 実画像・プロファイルを最適化版 Windows CLI で確認した。colord 由来の５プロファイルは PNG・JPEG・WebP の描画とサムネイル計30ケースが成功。公開 HDR 試料の SHA-256 は Ultra HDR `1b34b3a474593907314321e23b9b009736ede3b89df75604b47f6a04ea0e4ba0`、Apple `d45452f7d8749a3d2e237fbd931ee2d9b671ac64c6d0c641c7df5cec19dfc57e`、Skia `0dc28d306df210780e9ce9358ace5587243c8bb67b4527919ad530c2850daf4b`。Ultra HDR・Skia の警告、Apple の現行走査範囲での警告なし、基底画像を照合した。
- 修正版の Desktop 配布物とローカル成果物を再ビルドした。隔離データで配布版を起動しウィンドウを確認した。操作ツールの画面取得が再試行でもタイムアウトしたため、画面操作による取込みと保存は未実施。

- Windows の最適化版 CLI で Adam7 PNG ３寸法と固定座標ノイズの Progressive JPEG を90度回転し、行単位で全画素を照合した。最大出力は100,000×10,000、描画152.03秒、ピークワーキングセット34.4 MiB。一時作業ファイルの論理ピークは約7.47 GiB、Windows プロセス I/O の読み／書きは約26.65／29.84 GiB。Progressive JPEG の最大成分差は２。補助 C プログラムを Windows に対応させ、再実行手順と全４ケースの測定値を自動試験計画に記録した。
- Windows CLI で別ファイル16点を128命令で配置して16,384×8,192の PNG を生成し、全画素が一致した。描画10.63秒、ピークワーキングセット12.5 MiB。Windows GNU で core の全ターゲット・全機能の Clippy が警告なしで成功。保存前チェックの画面試験を Compose UI Test v2 のセマンティクス操作に変更し、Common Desktop 147件が全件成功した。
- Windows の CRLF を PSI が誤解釈していた Kotlin 宣言順検査を改行正規化で修正した。製品コードの宣言や初期化順の並べ替えは発生せず、全242ファイルの検査が成功した。
- Windows の runtime 依存から OSS 用 POM を取得し、Desktop 124件・CLI 132件の JSON を生成した。CLI Fat JAR の依存名・版は一致。Desktop Fat JAR は Compose Desktop と Skiko 各１件に Linux 用の名前が残っていた。Python の OSS 生成テスト２件は成功した。再ビルドした配布版はシステムディレクトリだけを PATH に指定し、別作業ディレクトリからアプリと同梱 renderer の `--version` が成功した。
- 8192×8192 の固定座標ノイズで Windows の可逆 WebP 入出力を実行し、全画素が一致した。WebP→WebP は290.08秒、ピークワーキングセット2.38 GiB、ピークコミット2.51 GiB。PNG→WebP は13.23秒で、ピークワーキングセットは同じく約2.38 GiB。WebP→WebP 中に別のビルド・検査が動いており、時間は負荷隔離条件での再測定が必要。
- Windows の OSS 一覧を製品単位で別ファイルに生成し、Gradle に渡して Desktop 配布物と Fat JAR を作成した。両方に Windows の runtime 依存124件を含む JSON が１件だけ存在し、生成結果とバイト一致した。
- Windows Job Object でレンダラーのコミットを128 MiBに制限し、8192×12280の Adam7 と Progressive JPEG を90度回転した。どちらも全画素照合に成功した。ホスト物理 RAM 超の条件は未実施。
- 日本語を含む382文字のパスで発生した最終出力の確定失敗と Adam7 の中間ファイル作成失敗を修正した。JVM CLI の通常 PNG・Adam7 の両経路で保存・全画素照合・一時出力の回収を確認した。Windows では拡張長パスを C 側に渡す。Rust の通常試験193件、Clippy、配布物の再ビルドが成功した。
- Windows 最適化版 EXE で PNG・JPEG・WebP・SharpYuv・FreeType・zlib の定義シンボルを確認した。Windows 向け Cargo の runtime 依存36件を現在の Rust 一覧と照合し、Windows 用４件の欠落と Linux 用３件の残存を確認した。ネイティブ一覧にも Ubuntu パッケージが残っている。
- 128 MiBのコミット上限で、Adam7 10000×100000を90度回転して10億画素すべてが一致した。描画191.80秒、ピークコミット29.39 MiB、一時領域の論理ピーク7.47 GiB。再ビルド後の Fat JAR・同梱 renderer で Windows JVM 出力回収試験を再実行し成功した。
- Progressive JPEG も日本語を含む382文字のパスから JVM CLI で PNG 化し、全画素の成分差３以内と後片付けを確認した。Windows の ProGuard 付き配布ディレクトリも生成し、付属 JRE でのランチャーの `--version`、同梱 renderer の実行・ハッシュ一致、Windows Gradle OSS JSON のバイト一致を確認した。ProGuard では任意の TLS プロバイダーと GraalVM 参照の警告を対象を絞って扱った。最適化したアプリの画面操作は未検証。
- `:appJvm:tasks --all` に MSI／EXE インストーラータスクが登録されていないことを確認した。インストール・アンインストール試験には P6 の配布設定が必要。
- Windows 最適化版のリンクマップを静的アーカイブと照合し、libpng・libjpeg-turbo・libwebp／SharpYuv・FreeType・MinGW の zlib と、GCC／MinGW ランタイムのオブジェクトを確認した。Windows 用 Rust 一覧36件は `cargo tree`、画像・フォント関連のネイティブ一覧５件はリンク元と照合した。両 JSON とライセンスファイル80件が、Desktop／CLI Fat JAR と通常／ProGuard 付きの Desktop 配布物で生成元とバイト一致した。隔離した通常版のウィンドウは起動したが、アクセシビリティ取得はツールの継続期限切れで未了。
- OSS 情報の実画面確認で残っていた試験用 PicTsumu ウィンドウを閉じ、ウィンドウ一覧から消えたことを確認した。失敗・タイムアウト・中断時の試験プロセスの回収手順を AGENTS.md に追記した。
- Windows 11 実機で `OssInfoDesktopUiTest` の２件を実行し、合成した JVM・Rust・ネイティブ一覧の表示と閉じる操作、空の一覧と不正 JSON のメッセージを確認した。Gradle は `--no-daemon` で動かし、試験後に新規試験プロセスが残っていないことを確認した。

## 製品サイトの公開トップ更新

- 2026-11-21、準備中の公開トップに承認済みアイコンとファビコンを組み込み、狭い画面での文字組みと著作権リンクのキーボードフォーカスを調整した。更新日時は既存試作に残した。
- Chromium で 320・374・776・1440 px 幅の日英表示、横方向のはみ出し、アイコン、著作権リンク、JavaScript 無効時の英語表示を確認した。320 px と 1440 px のスクリーンショットも目視確認した。今回の変更は折りたたみ実機では未検証。

- 同日、公開トップに日英切替ボタンを追加した。`la=ja` / `la=en` をブラウザーの言語設定より優先し、切替時には他のクエリとフラグメントを保持する。背景を白に変更し、親サイトを参考に、独自の ISO 8601 更新日時・著作権・連絡先をフッターに配置した。Chromium で自動判定、明示指定、無効値、切替後の URL、JavaScript 無効時の表示を確認し、320 px と 1440 px の画面を目視確認した。

- 公開トップのアイコンとタイトルを中央に配置し、アイコンの表示幅を約４倍（256〜480 px、狭い画面では本文幅まで）にした。拡大表示には宣伝用の 1024 px 画像を使用し、更新日時を更新した。Chromium で幅 320・374・776・1440 px の中央配置と横方向のはみ出しがないことを確認した。

## 2026-11-22 製品サイトの本番デプロイ

- `main` の `e219db7` に含まれるサイトを、Wrangler 4.164.0 と `pictsumu` 認証プロファイルで事前検証し、Cloudflare Workers の `pictsumu.ponkotuapps.dev` にデプロイした。バージョン ID は `4e8daabe-5c90-40a2-b808-d1548a17f83d`。
- curl で公開トップ、日英の指定付き URL、PNG ２点の HTTP 200 と手元のファイルとの一致を確認した。未認証の試作ディレクトリと `index.html` が Cloudflare Access に HTTP 302 で転送されることも確認した。ブラウザー表示と認証後の試作閲覧は未検証。

## 製品サイトのタイトル調整

- アイコンの落ち着いた色調に合わせ、公開トップのタイトルを柔らかい書体と控えめな濃色に変更した。フォントは端末にあるものを使用するため、表示は環境によって異なる。ブラウザーでの目視確認は未実施。

- 公開トップのタイトルを Google Fonts の Asap、ウェイト 900 に変更した。その他の文字のフォントは変更していない。ブラウザーでの表示確認は未実施。

- 公開トップのタイトルに使用する Asap のウェイトを 900 から 700 に変更した。

- Asap ウェイト 700 の公開トップを Cloudflare Workers にデプロイし、公開 HTML がローカルと一致することを確認した。バージョン ID は `d50366cd-4a69-4b45-8922-8ea707f31645`。ブラウザー表示は未確認。

## 製品サイトの内容更新

- 公開トップに概要、対応環境、Rust レンダラー、CLI、ダウンロード、使い方、Joint Pics への敬意を日英で追加した。性能値・ダウンロード・使い方は準備中。リリース一覧ページは未作成のため、案内文を掲載した。
- リリース一覧へのリンク先として、日英の準備中案内を置いた `webSite/releases.html` を追加した。
- 日本語のレンダラー説明に合わせ、英語にも JPEG・PNG を全体同時にメモリへ読み込まずに処理する旨を追記した。

## Desktop 配布名の修正

- Compose Desktop の配布名を `PicTsumu` に設定し、Linux・Windows の配布ディレクトリと起動ファイルの案内を更新した。Linux x64 で `:appJvm:createDistributable` が成功し、生成された `PicTsumu --version` が `0.1.0` を返した。Windows での再ビルドと起動は未検証。

## PR #3 の競合解消

- 2026-11-25、Windows ビルド・MSI のブランチへ main を統合した。両方の作業記録と Windows の配布・試験手順、製品サイトの変更を保持し、Desktop 配布名を全対象 OS で `PicTsumu` に統一した。ProGuard の設定を保持し、配布物を参照する試験２件と Windows JVM 回収試験のパスを更新した。
- Linux x64 で `./gradlew --no-daemon --configure-on-demand :appJvm:createDistributable checkKotlinDeclarationOrder` が成功し、Kotlin 243 ファイルを検査した。配布版の `--version` は `0.1.0`、同梱レンダラーは release バイナリとバイト一致した。Python 試験スクリプト２件の構文検査とパス衝突検査の単体試験２件も成功した。Windows MSI の再ビルド、ProGuard 配布版の再ビルド、実 UI 試験は未実施。

## 2026-11-26 Android 実機試験の候補整理

- 現行の minSdk 26、targetSdk 37、arm64-v8a／x86_64 対応と自動試験計画を確認した。実機試験は arm64 の現行世代の標準的な端末を第一候補とし、低 RAM・旧 OS（特に API 26–28）、メーカー独自のバックグラウンド制御、可能なら外部ストレージを持つ端末を補完候補とする。端末の確保・試験・性能測定は未実施。

## 2026-11-26 Android 最低対応を API 29 に変更

- ユーザーの指示により Android 8–9 の対応を廃止し、appAndroid・common の minSdk と Rust の NDK コンパイラ指定を 29 に変更した。画像と Downloads ZIP の保存を MediaStore に統一し、旧公開ディレクトリ書込み、WRITE_EXTERNAL_STORAGE の要求、旧保存画像用 FileProvider と関連テスト・文言を削除した。API 29 以降に必要な画像読取り・通知権限は維持した。
- IDEA、PLAN、README、アプリ仕様、Ubuntu ビルド手順、自動試験計画、製品サイトの対応環境を更新した。API 26 の過去の試験記録は保持し、API 29 の試験を未実施として登録した。サイトの本番反映は未実施。
- Linux で共通 Desktop 単体試験149件、Android ホスト単体試験35件が成功し、計測試験コードのコンパイルと Kotlin 宣言順検査（241ファイル）が成功した。NDK 28.2 の API 29 コンパイラで Rust を arm64-v8a／x86_64 両方に再ビルドし、既存の vcpkg 静的ライブラリでデバッグ APK と計測試験 APK を生成した。aapt で両 APK の minSdk 29・targetSdk 37、製品 APK の両 ABI と旧書込み権限の非掲載を確認した。vcpkg 依存の API 29 での再構築、API 29 エミュレーターおよび arm64 実機での動作・性能試験は未実施。

## 2026-11-30 Android 17 arm64 実機試験開始

- Pixel 7a、API 37、arm64-v8a、MemTotal 7,645,440 KiB、試験開始時の /data 空き約103 GiB。未導入状態からデバッグ APK・試験 APK を導入した。NativeRenderTest・NativeIdentityTest・CodecDiagnosticTest の計34件が成功（`test-reports/pixel7a-api37-native.log`）。
- 全計測試験の初回では旧 Espresso 3.5.0 が Android 17 の InputManager.getInstance を反射で取得できず、多数の UI 試験に失敗が波及した。Espresso 3.7.0 を androidTest の明示依存として追加（公式リリースノートで該当修正を確認）、計測 APK を再ビルドした。保存済み画像の外部受信操作にもタイムアウトがあり、切り分け中。
- 実機の JNI 描画を行単位生成・全画素照合しながらプロセス PSS・RSS・ネイティブヒープ・作業領域・I/O を測る opt-in の NativeStressTest と Python ハーネスを追加した。デバッグ版で 4096×1024 のタイル出力を memory-limiter manual の整数指定で成功、RGB 全画素一致（512MB のつもりだったが下記訂正のとおり無効な指定）。約6.35秒、測定 PSS 最大93,722 KiB、作業領域最大16,843,814 bytes。制限の実際の cgroup 値は初回未取得。最適化済み Rust レンダラーをリンクするデバッグ APK の明示オプションを追加し、両 ABI の APK ビルド・宣言順検査242ファイルが成功した。大画像・各形式・強制終了復旧と制限値の確認は継続中。
- Espresso 更新後の一括試験は168件中156件成功・4件失敗・8件スキップ（`pixel7a-api37-full-espresso37.log`）。保存先 chooser の確認ボタンと結合範囲に含まれる他セル座標を誤認するテストを修正し、保存・連結・セル移動の再試験5件が成功した。通知権限の拒否、画像権限拒否、通知権限待ち中の再生成も別条件で成功した。
- **メモリ制限指定の訂正**：初回は ADB の文書の整数 MB 指定に従ったが、この Android 17 実機は `manual PID 512` を `limit=0MB` と解釈することが MemoryLimiter の logcat で判明した。約60秒で `SYSTEM MEMORY LIMIT EXCEEDED`（AnonSwap）になった37.25GiB出力試験と、キャッシュ抑制試作後の3.7GiB出力試験は、有効な512MB試験ではない。以前の小規模試験の512MB表記も無効。ページキャッシュは当初の仮説であり、原因と確定できないため core の試作変更を取り除いた。以後は `manual PID 512MB` を使い終了原因・イベントを記録する。
- 単位付きの制限で再実行：256MB 指定、4096×1024 と4096×10240 は不透明度を含む全画素一致。PSS 最大93,691/94,323 KiB（基準93,444/93,716 KiB）、ホスト計測1.28/5.40秒。512MB 指定、10,000×100,000（RGBA 4,000,000,000 bytes）は99.66秒で全画素一致、PSS 最大99,622 KiB、native PSS 最大10,092 KiB、作業ファイル最大422,992,023 bytes、I/O write_bytes 最大4,041,678,848 bytes。`pixel7a-valid256-*`、`pixel7a-valid512-3g7`。512MB 条件では以前の60秒終了を越えて正常完了した。cgroup の直接値はアクセス不能、制限値は単位付き ADB 指定と OS ログで確認。PSS はアプリの総メモリ制限使用量とは異なる。
- Adam7 PNG 12,000×8,000 の Exif 6 回転（出力8,000×12,000）も512MB 指定で全画素・不透明度一致、約22秒、PSS 最大101,243 KiB、write_bytes 最大2,691,637,248 bytes。初回の作業ファイル計測は unlink 済み Adam7 退避を捕捉できなかった可能性があり、測定コードにデータディレクトリの別名と unlink 専用列を追加。
- 実保存中のプロセス強制停止ハーネスで、Foreground Service が isForeground=true (ID 1001) で動作し request.json が存在する時点に試験所有 PID を force-stop。別プロセスの起動で同じ表・入力を保持し、一時領域が消え、pending 含む未完成画像なし、1,024ピクセルに指定して再保存成功（`pixel7a-process-recovery-v3`）。通知シェードの表示有無には依存しない。
- 実 Photo Picker は Android 17 のアカウント案内・日時ラベル・選択後の「完了」操作に対応させ、生成画像を実選択して元画像とコピーのバイト一致・サムネイルを確認（`pixel7a-api37-real-picker-v5.log`）。画像権限許可、全権限時 chooser の２経路も成功し全写真権限を解除した。最終一括試験は実行中。Rust core の試作は戻した後、Linux の既定テスト中に xtask prerequisite 3件が旧 checkout のバイナリ絶対パスを参照して失敗したが、独立 target-dir で再ビルドした３件は成功。
- Progressive JPEG 24,000×16,000、Exif 6 回転を512MB指定で完了し、出力16,000×24,000 の全画素と alpha の照合に成功。82.88秒、PSS最大98,227 KiB、native PSS最大11,261 KiB、unlink済み係数退避768,000,000 bytes（割当768,757,760 bytes）、全作業ファイル論理最大2,311,044,996 bytes、I/O read/write最大5,984,190,464/6,127,226,880 bytes。固定グレーブロックの独立期待値と一致した（`pixel7a-progressive-rotated`）。端末の物理RAM全体ではなく512MBの指定値より大きい係数配列を検証した。
- 最適化版の一括再試験は170件中158件成功・2件失敗・10件スキップ（`pixel7a-api37-full-final.log`）。日本語 chooser の「1 回のみ」と、別試験のキュー予約解放を待つセル移動テストを修正して再試験中。共通149件・Androidホスト35件成功、Kotlin 宣言順244ファイル合格。
- 保存ログ UI と飛び地移動を続けて実行すると、前の Activity が終了した後も `SAVING` ビジー理由が残るため初期ロードできないことを再現。保存の開始・完了に伴うビジー理由の設定・解除を AndroidSaveJob のプロセス共通処理に移し、画面の LaunchedEffect からの遅延更新を廃止した。権限待ちの予約・結果は従来どおり。Activity なしの完了と別のビジー理由の保持をホスト単体試験で検証。関連18件の実機試験が成功（`pixel7a-api37-save-state-fix.log`）。最終全計測試験170件中160件成功・10件スキップ・失敗0（`pixel7a-api37-full-save-state-fix.log`）。スキップは権限条件7件と opt-in 3件で、関連条件は別実行済み。変更後の通知権限拒否・手動再保存1件と通知権限待ち再生成2件も成功。ホスト36件・宣言順244ファイルが成功した。
- 保存中にホームへ移動してランチャーのフォーカスを確認、6秒で描画行42→528。その後 `KEYCODE_SLEEP` で電源状態 Dozing を確認し6秒で542→1,035、`KEYCODE_WAKEUP` で再点灯。Foreground Service を実 force-stop し、別プロセスで作業領域回収・入力保持・再保存まで成功（`pixel7a-background-screen-recovery`）。完全なディープスリープや長時間制限の試験ではない。
- Adam7 の再計測（512MB指定、12,000×8,000→8,000×12,000、全画素一致）では独立に unlink 済み退避384,000,000 bytes、割当384,380,928 bytesを捕捉。全作業ファイル最大770,364,172 bytes、PSS最大100,121 KiB、20.90秒（`pixel7a-adam7-rotated-fd`）。
- 可逆 WebP→可逆 WebP の座標模様を4096²（512MB指定）と8192²（1024MB指定）で全画素・alpha 検証。7.48/23.14秒、最大サンプル PSS 324,842/620,282 KiB、native PSS 234,859/530,787 KiB、VmHWM 605,564/1,030,596 KiB、native heap allocated 264,638,864/1,033,294,080 bytes。WebP は全画素バッファが重なるため PNG/JPEG とは別に評価する。1秒サンプルの PSS が真の瞬間最大値とは限らない。`pixel7a-webp4096`、`pixel7a-webp8192`。
- 512MB指定の10,000×1,000,000 PNG タイル連結（画素量40,000,000,000 bytes、37.25GiB）を最適化 JNI で完了し、独立した行単位検証で100億画素の RGB・alpha 全一致。995.39秒、972サンプル、PSS最大99,727 KiB（基準93,231）、native PSS最大10,056 KiB、VmHWM 250,376 KiB、作業ファイル最大584,775,185 bytes、割当583,450,624 bytes、write_bytes最大40,416,837,632 bytes、出力PNG 179,560,366 bytes。バッテリー温度は途中最大観測33.0℃。`pixel7a-valid512-37g-tall`。同一入力のタイル連結であり単一巨大入力ではない。全画素照合後に試験出力を消去した。
- 実アプリの Activity・KMP レイアウト・Foreground Service・MediaStore 保存を含む測定（4096² PNG 4個→8192²、512MB指定）は全画素・alpha 一致、PSS基準113,505 KiB→最大145,822 KiB（増分32,317 KiB、約31.6MiB）、native PSS最大11,846 KiB、8.18秒、作業ファイル最大135,341,856 bytes。`pixel7a-foreground256-v2`。MediaStore の試験結果はコピー後に削除した。初回のエラーは試験側の二重削除であり修正済み。
- 1000個の別ファイル（同一座標模様256² PNG）を256MB指定で10×100連結して全画素・alpha 一致。出力2,560×25,600、15.22秒、PSS基準88,095→最大97,224 KiB、FD基準109→最大132、作業ファイル最大5,311,239 bytes（入力ファイル含む）。`pixel7a-1000-inputs`。
- 512MB指定の横長1,000,000×10,000（RGBA 40,000,000,000 bytes、37.25GiB）を100タイル連結し、全100億画素 RGB・alpha 一致。1078.71秒、1037サンプル、PSS基準88,059→最大359,596 KiB、native PSS最大274,697 KiB、VmHWM 505,108 KiB、作業ファイル最大40,561,642,716 bytes（割当40,409,468,928 bytes）、FD最大314、I/O read/write最大40,246,054,912/40,452,698,112 bytes、出力PNG175,431,506 bytes。`pixel7a-valid512-37g-wide`。縦長と比べ作業ディスクおよびメモリが増加した。端末の空き容量は処理後103GiBまで回復。
- 物理RAMを上回る単一PNG 50,000×50,000（RGBA 10,000,000,000 bytes）を512MB指定で Exif 6 回転し、全25億画素 RGB・alpha 一致、最大成分誤差0。412.00秒、404サンプル、PSS基準93,921→最大103,296 KiB、native PSS最大17,017 KiB、VmHWM 254,684 KiB、作業ファイル最大10,096,295,516 bytes（割当10,096,652,288 bytes）、I/O read/write最大10,152,034,304/10,073,669,632 bytes。`pixel7a-single-50k-rotated`。
- JNI・コーデック診断の最終35件成功（`pixel7a-api37-native-width-final.log`）。出力幅を1,048,576画素の上限より1大きくした要求は `invalid output dimensions` で公開前に拒否される。初回の64MiB行制限の試験は、その前段の幅制限に達するためエラー文字列の期待が誤っていた。幅上限に合わせて試験を修正し、製品の上限は変更していない。Kotlin 宣言順245ファイル合格。
- 固定seedノイズPNG 4096²を4タイル→8192²、512MB指定で全画素・alpha 一致。12.63秒、PSS基準93,674→最大97,096 KiB、作業ファイル最大303,021,412 bytes、出力118,376,286 bytes。可逆WebP 4096²→可逆WebP（同ノイズ、1024MB指定）も全画素・alpha 一致、54.02秒、PSS最大550,575 KiB、native PSS最大471,250 KiB、VmHWM 856,452 KiB、native heap最大512,265,712 bytes、出力50,331,728 bytes。`pixel7a-noise8192`、`pixel7a-noise-webp4096`。WebPは座標模様より大きいピークを観測。
- 公開実HDR画像3点（Ultra HDRグレーチャート600²、Apple JPEG 525×361、Skia PNG 128²）の描画・サムネイルをAPI37 arm64で検証し、標準画像部分の独立RGB参照との差2以下および警告の有無が期待どおり。NativeRenderTestのopt-in 2件を含む35件成功（`pixel7a-api37-real-hdr.log`）。SHA-256は順に `1b34b3a474593907314321e23b9b009736ede3b89df75604b47f6a04ea0e4ba0`、`d45452f7d8749a3d2e237fbd931ee2d9b671ac64c6d0c641c7df5cec19dfc57e`、`0dc28d306df210780e9ce9358ace5587243c8bb67b4527919ad530c2850daf4b`。外部試料はリポジトリに同梱せず、端末の試験キャッシュを回収した。HDRの再現やApple画像一般の検出を保証するものではない。
- 数値目標との比較：縦長の PSS 増分6,496 KiB、実アプリ8192²の増分32,317 KiB は小さい。一方、横長では JNI 試験の PSS 増分271,537 KiB（約265 MiB）、native PSS 最大274,697 KiB（約268 MiB）となり、参考目標192/128 MiBを超える。512MB指定下での正常完了とメモリ目標の達成は別であり、横長の資源削減・実UI込み再測定を性能改善課題として残す。WebPの例外は別評価。
- 物理RAM 7,645,440 KiB（7,828,930,560 bytes）を超える係数退避の確認：Progressive JPEG 65,000×62,000、Exif 6、512MB指定で出力62,000×65,000（RGBA 16,120,000,000 bytes）を完了。893.19秒、869サンプル、全40.3億画素 RGB・alpha 一致、最大成分誤差0。unlink済み係数退避8,060,000,000 bytes（割当8,067,928,064 bytes）、PSS基準93,687→最大104,913 KiB、native PSS最大20,418 KiB、VmHWM 246,360 KiB、作業ファイル最大24,264,056,465 bytes（割当24,239,607,808 bytes）、I/O read/write最大64,675,028,992/64,621,441,024 bytes。`pixel7a-progressive-over-physical-ram`。

## 2026-11-30 Android 実機検証の成果整理

- ユーザー判断により、横長37.25 GiB出力の PSS 増分約265 MiBは許容範囲・合格とする。初期参考値との差だけで不合格とせず、処理時間・ディスクI/O等の性能改善を別の作業として残す。
- 最新試験 APK 一括再試験は172件登録中157件成功・4件失敗・11件スキップ。通知シェード前面による UI 操作の失敗を観測し、シェードを閉じた後の再試験は未実施。成果、測定条件、性能改善候補と未検証事項を `docs/Android実機検証.md` に整理した。今回は文書更新のみ。

## 2026-11-30 Rust コードの整理

- Rust workspace の core・cli・android・xtask、ビルドスクリプト、結合試験を含む全101ファイルを確認。ファイル／インラインモジュールの `//!`、公開・非公開関数、トレイト実装、ネイティブ FFI 宣言、テスト関数の `///` を補完した。簡易宣言走査で716件の関数宣言・定義にコメントを確認し、実装の契約や所有権・中止条件を記述した。既存のコメントは保持。
- EXIF 方向の行列と寸法を `Orientation::affine` へ、色文字列・RGBA 変換を `Argb` へ、要求の型付き命令・形式オプション・文字揃えへの変換を `DrawCommand`・`DrawOutput`・`TextAlignment` の定義側へ移動した。`Alignment` の基準位置、エンコーダー `Writer` の形式固有処理、ICC の `Element` と `Kind`、`InspectError` のエラー変換も、それぞれの型に集約した。CLI サブコマンドの定義・判定・実行は新設 `command.rs` に移し、Android の描画／サムネイルの同期 C ABI イベント変換を共通化。プロトコル、公開形式、処理順、資源上限は変更していない。
- ARGB バイト順・無効文字列、形式別の出力設定と描画命令の変換、Android C ABI のイベント種別と UTF-16 の回帰試験を4件追加。Linux の Cargo workspace 全テスト204件成功・失敗0・条件付き未実行4件（巨大JPEGメタデータ計測、2 GiB超の疎ファイル、匿名出力公開、4 GBタイルストレス）。Rustfmt、Clippy（警告をエラー化）、非公開項目を含む Rustdoc 生成も成功（`test-reports/rust-organization-final-*.log`）。Android arm64-v8a／x86_64 の API 29 向け Rust 静的ライブラリと Windows x86_64 GNU CLI のクロスビルド成功。今回の変更後の Android APK/JNI 実機、Windows 実機、巨大画像の性能再測定は未実施。README と renderer 仕様に確認手順・責務の方針を追記した。

## 2026-11-30 Lanczos リサイズのベンチマーク基準値

- `pictsumu-renderer-core` の開発用依存に Criterion 0.8.2 を追加し Cargo.lock を更新。製品の通常依存には含まれないことを確認。Git 管理外の `samples/` を使用するので `sample-benchmarks` の明示指定で有効にする `resize_samples` ベンチマークを追加した。
- 代表6画像（cats、anime、emoji、flowers、events、review JPEG）の10変倍条件を、メモリ入力と製品タイル入力の各10サンプル、計20条件で最適化前に実測。デコードを計測外、タイル出力作成・書込み・回収を計測内とした。Linux x86_64、Ryzen AI MAX+ 395、Rust 1.100.0、bench プロファイル。猫1/2縮小はメモリ1.202秒／タイル1.741秒、1/8縮小1.110秒／1.679秒、1.25倍拡大2.101秒／2.977秒。基準値名 `before-resize-optimization` として全20条件の Criterion JSON を保存し、専用作業ディレクトリの回収を確認した。
- `docs/ベンチマーク記録.md` に入力ハッシュ・寸法、全推定時間と95%信頼区間・出力画素/秒、再現手順と所見を記録。Rustfmt、ベンチマークを有効にした Clippy、Linux workspace 自動試験204件成功・失敗0・条件付き未実行4件。リサイズ実装は変更していない。Android／Windows 実機・最小 Rust 1.89 での実行は未検証。

## 2026-11-30 Lanczos 3 リサイズフィルタの最適化（第一段階）

- Pillow の係数事前計算と分離畳み込み、fast_image_resize の SIMD・アルファ考慮の高速実装を参考に、旧実装の出力画素ごとの2次元積和・水平係数の再計算・1画素ずつのタイル読出しを分析した。`RowSampler` で垂直→水平に分離し、f64 の premultiplied RGBA 中間値を量子化せず保持。入力4096／出力1024画素のブロック、係数65,536個／出力4096座標の1形状キャッシュに制限し、巨大範囲は逐次計算する。ジョブ全体で1サンプラーを共有し、描画・サムネイル・`resized` のすべてへ接続した。整数等倍は直接範囲読出し。既存のフィルタ・端の正規化・座標式・中止契約は維持する。
- 分離初版で猫の拡大2画素の1階調差、絵文字のアルファ丸め境界で1画素のRGB差を発見したため、半整数等の不安定な境界だけ旧2次元積和順で再評価するよう修正。最終版と変更前release CLIを独立デコーダーで比較し、実サンプル描画10件・サムネイル3件・小数座標／半透明合成1件、総7,923,448画素のRGBAが完全一致（相違0）。小画像の直接積和参照・独立Pillow参照、70,000画素の支持範囲、1画素軸、ブロック境界・キャッシュ上限、中止回収も検証。128×96→64×48の全画素一致試験でget_range呼出し418,500→558回。
- 最終版のCriterion 20条件を同じ`before-resize-optimization`基準値と比較し、全条件改善。猫のタイル入力1/2縮小1741.232→36.808 ms（47.31倍）、1/8縮小1679.174→21.242 ms（79.05倍）、1.25倍拡大2977.172→109.053 ms（27.30倍）。Pillow 10.2.0 のメモリ出力の1/2縮小中央値15.731 msは参考値（PicTsumuのタイル出力I/O込みとは異なる）。次の改善候補は垂直支持範囲の重複処理の削減、処理順選択、SIMD。`docs/ベンチマーク記録.md` に全条件の時間・95% CI、比較理由、実装と画素比較の記録を追加。生ログ・JSONは `test-reports/resize-optimization/`。既存基準値は保持。
- Linux Cargo workspace 自動テスト209件成功・失敗0・条件付き未実行4件。Clippy（ベンチマーク有効、警告エラー化）・Rustfmt・Python構文検査も成功。Android arm64-v8a／x86_64 API 29 向け最適化Rust静的ライブラリとWindows x86_64 GNU CLIのreleaseクロスビルド成功。Android・Windows実機および巨大画像の性能再測定は未実施。試験プロセスと専用作業領域の回収済み。

## 2026-11-30 Lanczos 3 リサイズフィルタの最適化（追加段階）

- 第一段階の分離積和版を、最大65,536個のf64 RGBA画素（2 MiB）・256行の水平処理済み行キャッシュで改良。連続出力行でのみ再利用し、入力IDと水平形状の変更で無効化。予算外や非連続行は従来の有界な垂直→水平処理を維持。重み和の再計算と最終丸めの重複演算を減らした。独立参照と完全一致する範囲読出しは418,500→103回（第一段階558回）。
- Callgrindの命令数を参考にx86_64のAVX2対応CPUで4成分のf64積和・丸めを同時処理。実行時選択で非対応CPUとARM64にも対応。FMA・係数量子化は行わず、旧積和順による境界再評価を保持した。逆数・アルファ表・バッファ配置の試作は20条件の幾何平均0.994倍、追加のRGBA変換SIMDは1.010倍で後退する条件もあったため取り消し、実測した範囲で一貫した追加改善が得られなくなった段階で終了した。
- 最終版のCriterion 20条件で、猫のタイル入力1/2縮小1741.232→10.928 ms（159.33倍）、1/8縮小1679.174→6.365 ms（263.80倍）、1.25倍拡大2977.172→31.300 ms（95.12倍）。Pillowのメモリ出力中央値15.731／10.965／33.538 msとの比較は参考値。全条件の第一段階・移植可能版・最終版の比較と95% CI、候補の採否、測定範囲は `docs/ベンチマーク記録.md` に記録。各候補の生データと採用版のソースは `test-reports/resize-optimization/round2/`〜`round6/`。
- 元のrelease CLIとの画素比較14条件、7,923,448画素のRGBA完全一致。AVX2丸めのスカラー比較を含むLinux Cargo workspace 自動試験211件成功・失敗0・条件付き未実行4件。Rustfmt、Clippy（ベンチマーク有効、警告エラー化）、Python構文検査、Android arm64-v8a／x86_64 API 29、Windows x86_64 GNU releaseクロスビルド成功。試験プロセス・専用作業領域回収済み。Android・Windows実機および巨大画像の性能・メモリ再測定は未実施。

## 2026-11-30 ImageLike ランダム矩形読出しベンチマーク

- `renderer/core/benches/get_range.rs` を追加し、既存ベンチマークの連続RGBA8メモリ画像と一時領域を `benches/support/mod.rs` に共通化。固定シードの4096×4096ノイズ画像を製品Builderでタイル化し、固定シードの10,000矩形の全バイト一致を確認後、同一矩形列を循環して指定時間内に完了したget_range回数を計測する。入力生成・タイル化・照合・出力バッファ確保は計測外。秒数と矩形の幅・高さ上限は環境変数で指定可能、既定は5秒・各64px。追加依存なし。
- Linux x86_64で5秒間ずつ実測。幅・高さ各1〜64pxはメモリ9,047,612回／タイル1,545,230回（5.855倍）、幅1〜4096×高さ1pxは12,542,995／128,170回（97.862倍）、1pxは178,565,779／3,908,762回（45.683倍）。`docs/ベンチマーク記録.md` に測定条件・回数・MiB/s・解釈を記録、READMEに再現手順を追加。生ログは `test-reports/get-range/`。
- Cargo workspace全ターゲット211件成功・失敗0・条件付き未実行4件、Clippy・Rustfmt成功、既存Criterionリサイズのテストモード20条件成功。試験プロセスと一時領域の回収確認済み。製品コードは変更せず、Android・Windows実機は未計測。

## 2026-11-30 OrientedImage の90度回転読出し計測

- get_rangeベンチマークに `PICTSUMU_GET_RANGE_ORIENTATION=90` を追加。双方の元画像を `OrientedImage` の時計回り90度ビューに包み、回転済み画像を生成せず同じ10,000矩形でRGBA完全一致を確認して5秒間測定。幅・高さ各1〜64pxの条件で、メモリ217,354回、タイル149,261回。回転なしの前回比それぞれ41.63倍、10.35倍低速。以後の評価対象は2次元ランダム矩形とし、高さ1px・1×1px固定の条件は対象外とする。
- READMEとベンチマーク記録に再現手順・結果を追記。製品コード変更なし。既存非回転モード動作確認、Cargo workspace全ターゲット211件成功・失敗0・条件付き未実行4件、Clippy・Rustfmt成功。試験プロセスと一時領域回収済み。

## 2026-11-30 OrientedImage::get_range の矩形転置最適化

- 旧版の画素ごとの逆変換・矩形検査・読出しを、軸交換なしの一括取得＋その場反転、軸交換ありの最大64×64画素の矩形取得＋転置へ変更。作業バッファは遅延確保・再利用しビューごと最大16 KiB。libyuvのARGB回転（逆向きストライドと転置、SIMD）を参考にx86_64のSSE2 4×4画素転置を追加、その他は移植可能なコピー。追加依存なし。座標簡略化とAVX2 8×8の候補は反復測定で一貫した追加改善がなく取り消した。
- 4096×4096固定シードノイズ、幅・高さ各1〜64pxの10,000矩形、5秒ずつの比較。最適化前メモリ217,354回／タイル149,261回、移植可能版6,104,661／1,450,767回、最終SSE2の3回中央値7,944,102／1,520,484回（36.55倍／10.19倍）。タイルは回転なし1,509,773回とほぼ同等。任意のlibyuv比較Cプログラムを追加し、同一矩形列で連続バッファに詰める経路7,386,386回を実測。全比較結果と再現手順を `docs/ベンチマーク記録.md`、README、レンダラー仕様に記録。生ログは `test-reports/orientation-optimization/`。高さ1px固定・1×1px固定の性能計測は実施していない。
- 全10,000矩形のRGBA完全一致、全8方向の独立画素式、ブロック境界・ストライド・端数・I/O失敗・不正範囲、最大バッファと呼出し回数を検証。既存の二重回転モックをImageLikeの矩形契約へ修正。Linux Cargo workspace全ターゲット214件成功・失敗0・条件付き未実行4件、既存リサイズベンチ20条件のテストモード、Clippy、Rustfmt、Android両ABI／Windows releaseクロスビルド成功。試験領域回収済み。Android／Windows実機・巨大画像の性能・メモリは未計測。

## 2026-11-30 Builderによる正立済みタイルの直接生成

- `TileCachedImage` の `Builder::new_oriented(parent, width, height, orientation, disk_budget)` を追加。元画像のRGBA行を既存の `push_row` で受け、向き1は従来経路、それ以外は最大64行・16 MiBの帯を正立後のタイル境界に合わせて蓄積し、最大64×64の小矩形を既存の転置・反転処理で正立後の位置へ書き込む。小矩形作業領域は計32 KiB。50,000px幅では64行を保持可能、70,000px幅では59行、1行すら予算に収まらない場合は直接書く。部分幅の書込みは他の帯の有効画素を上書きしない。
- 正立後の寸法とパディングでディスク予算を検査し、元画像のタイルファイルや第二の変換用ファイルを作らない。全8方向、非正方形・奇数寸法・1画素軸、通常帯・強制小帯・帯なしで独立RGBA期待値と全画素／パディングを比較。実際に70,000×65の帯を分割して全画素一致。予算不足、行不足、中止、I/O失敗の回収も確認。既存のデコーダーは未変更で、今回の変更はBuilder単体の機能追加に限定した。
- Linux Cargo workspace全ターゲット218件成功・失敗0・条件付き未実行4件、Rustfmt・Clippy（サンプルベンチ有効、警告エラー化）成功。Android arm64-v8a／x86_64とWindows x86_64のreleaseクロスビルド成功。生ログは `test-reports/oriented-builder/`。Android／Windows実機での性能測定・デコーダー統合試験は今回未実施。

## 2026-11-30 Orientationの合成関数

- `image::merge_orientation(orientation1, orientation2) -> Orientation` を公開const関数として追加。第1の方向の後に第2の方向を適用する順序で、元軸の交換・反転の組合せから全8方向のいずれかを返す。画像寸法や画素処理は不要。鏡像と回転の非可換性も含め非正方形の独立画素格子で64組を照合した。現行UIやデコーダーへの接続は変更なし。
- Linux Cargo workspace全ターゲット219件成功・失敗0・条件付き未実行4件、Rustfmt・Clippy（サンプルベンチ有効、警告エラー化）成功。生ログは `test-reports/merge-orientation/workspace-tests.log`。Android／Windows実機・クロスビルドは今回未実施。

## 2026-11-30 正立済み画像ローダーと色警告インタフェースの統一

- PNG・JPEG・WebPはヘッダーから回転前の寸法とEXIF方向を取得し、`Builder::new_oriented` へ渡して正立後のタイルを直接生成する。 `LoadedImage` をenumから構造体へ変更し、単一の `TileCachedImage`、元EXIF方向（未指定はNormal）、色警告を保持する。寸法・矩形読出しはタイルへ直接委譲する。公開APIを `load_png`、`load_jpeg`、`load_any_image` に統一し、旧 `load_png` の原画像タイル・検査情報のtupleと `load_*_oriented` を廃止した。 `Orientation::apply_size` に正立後寸法を集約した。
- `ImageInfo` を `DecodeInfo` へ改名し、回転前の符号化寸法を保持するデコーダー内部の型に限定。メタデータ検査と色分類の既存テストを内部モジュールへ移動した。ローダーごとにICC・HDR・EXIF警告を一度検査して保持し、ヘッダーのEXIF再解析とPNG色構造の重複走査を削減。 `ImageLike::color_warnings` は取得済み警告を返し、メタデータを持たない画素画像は空、借用・回転ビューは委譲する。描画・サムネイルは成功したロード結果から警告を出力する。色の変換は行わない。
- 6種類の形式（通常／Adam7 PNG、通常／Progressive JPEG、可逆／非可逆WebP）×8方向×2バイト順の96条件で実際の `0.rgba` が正立済みであること、元方向・寸法・画素・単一タイルファイル・回収を検証。色警告の3形式・借用・回転ビューを確認。CLIの同じ96条件の描画／サムネイル（192回）も成功。Rustfmt、Clippy、Rustdoc成功。Linux workspaceの初回に既存の出力ジャーナル試験1件が一時的に失敗したが、再実行では221件成功・失敗0・条件付き未実行4件。Android両ABIのAPK・Windows releaseクロスビルド成功。前回reset後に残っていた未追跡のmmap試作 `mapping.rs` は `test-reports/mmap/discarded-mapping.rs` へ退避し、製品へ接続していない。
- 正立済みローダーの実機再測定：Pixel 7a / Android 17 / 512MB指定でEXIF 6のPNG 50,000×50,000（10GB相当）を211.89秒・PSS最大112,426 KiB（旧412.00秒）、Adam7 12,000×8,000を12.71秒・102,408 KiB（旧20.90秒）、Progressive JPEG 24,000×16,000を49.05秒・99,879 KiB（旧82.88秒）。全画素／alpha一致・最大成分誤差0、512MBのMemoryLimiterイベントと正常終了を確認。 `docs/Android実機検証.md` とベンチマーク記録を更新。生ログは `test-reports/preoriented-loader/`。全試験プロセス・専用領域の回収済み。既存リサイズベンチ20条件のテストモードも成功。

## 2026-11-30 OrientedImageビューの廃止

- 正立済みロードへ統一したため `OrientedImage` 型・公開export・読出し時の逆変換・作業バッファを削除。Builderが使用する `Orientation` の転置・反転処理、SSE2／移植可能実装、`apply_size`、方向合成・矩形変換は維持した。回転ビューの試験を正立済みBuilderの直接読出し・合成方向を一度だけ適用する試験へ変更し、転置処理は端数・ストライド・パディングの独立RGBA比較で引き続き検証。借用ImageLikeの色警告も確認した。
- get_rangeベンチの90度条件は正立済みメモリ画像を独立座標式で生成し、タイル画像はBuilderで正立化してから計測するよう変更。両条件10,000矩形RGBA完全一致。5秒のNormalメモリ9,779,772／タイル1,499,478回、Rotate90メモリ9,504,385／タイル1,542,288回。旧ビューの回転時間を含む結果とは条件が異なる。IDEA、仕様、試験計画、README、ベンチマーク記録を更新。
- Linux workspace全ターゲット219件成功（廃止ビュー固有の試験を減らし、Builder転置の試験に置換）、失敗0・条件付き未実行4件。Clippy・Rustfmt、Android両ABI／Windows releaseクロスビルド成功。生ログは `test-reports/remove-oriented-view/`。製品ロード経路の変更はなく、実機巨大画像の再試験は今回未実施。試験プロセス・専用領域回収済み。

## 2026-11-30 2タイル行のメモリマップによる読出し

- 正立済みタイル画像の読出しLRU・タイル単位のヒープコピーを廃止し、`memmap2` による画像幅依存の最大2タイル行（128画素行）の読取り専用窓を採用。隣接帯の読出しで再マップを抑制し、従来のファイル配置・Builderの書込みを維持。窓長・ファイル長・オフセットを検査し、ファイル／作業領域より先にマップを解放する。マップ中の外部改変は禁止。IDEA、README、仕様・試験計画、設計判断0004を更新。
- Linux workspace全ターゲット220件成功、失敗0、条件付き未実行4件。2 GiB超のスパースファイル試験も個別に成功。Rustfmt、Clippy（サンプルベンチ有効・警告エラー化）、Android両ABI・Windows releaseクロスビルド、Android試験APKビルド成功。最後に初期化失敗時のファイル解放順を明示し、自動テスト・クロスビルドで確認した。
- Pixel 7a / Android 17 / 512MB指定で、EXIF 6の50,000×50,000 PNG（10GB相当）を164.42秒、PSS最大109.36 MiBで完了（旧LRU211.89秒、109.79 MiB）。幅100万×256画素PNG（窓488.28 MiB）も22.89秒、PSS最大371.11 MiB、VmHWM486.75 MiBで完了。両方とも全画素・alpha完全一致、MemoryLimiterのmemory.highイベントと正常終了、試験プロセスと作業領域の回収を確認。cgroup直接値は取得不能。巨大Adam7・Progressive JPEG・WebP・複数入力37.25GiB出力・UI経由およびWindows実機は今回未再試験。
- Linuxの固定乱数10,000矩形・5秒get_range比較で、タイルNormalは1,499,478→1,044,137回、Rotate90は1,542,288→964,326回。全矩形一致だが完全ランダムアクセスでは後退。実サンプルの同時期Criterion比較10条件は速度比幾何平均1.015倍、縦横比変更の初回後退は2回の再測定で再現せず。詳細・生ログはベンチマーク記録、Android実機検証、`test-reports/mmap-two-bands/`。

## 2026-11-30 マッピング窓の64 MiB上限

- ユーザー指示により1画像あたりの論理マッピング窓を64 MiB以下に制限。2タイル行が収まる画像は既存方式を維持し、収まらない場合は1タイル行、さらに広い場合は64 MiB単位の連続タイル列へ分割。矩形読出しは窓内のタイルをまとめてコピーし、窓境界を越える場合も行順RGBAを維持する。ファイル配置・Builderは変更なし。窓長は全プロセスのRSS上限ではない。
- 幅131,072／131,073／262,144／262,145／1,000,000pxで帯境界と窓境界を跨ぐ画素、再マップ回数、窓長を検証。Linux workspace全ターゲット221件成功、失敗0、条件付き未実行4件。Rustfmt・Clippy（全feature、警告エラー化）成功。ログは `test-reports/mmap-window-cap/`。Android巨大画像の実測値は上限導入前のもので、今回の実機・Windows実機再試験は未実施。IDEA・README・仕様・試験計画・設計判断0004を更新。1画像あたり1出力矩形の順次走査を主な性能指標とする。

## 2026-11-30 Linux ローカルデプロイ

- `./gradlew --no-daemon --offline deploy` でコミット `6fb05c9` の成果物を配置。Desktopの生成名が `PicTsumu-linux-x64-1.0.0.jar` になっているのに、従来の `appJvm-` パターンが旧JARを選択していたため、deployの検索パターンを修正して再実行。3成果物ともビルド元とのバイト一致、各実行コマンドのバージョン表示（0.1.0）を確認。Androidへのインストールや外部公開は行っていない。

## 2026-11-30 Desktopのディスプレイ倍率調査

- Compose Desktop 1.12.2 の `LayoutConfiguration.desktop.kt` を確認。AWTの `GraphicsConfiguration.defaultTransform.scaleX` をdensityに使用し、fontScaleは1固定。GNOME/Wayland実環境のMutter DisplayConfigは3840×2160モニターの論理倍率2.0を返すが、Zulu JDK 21.0.13.1のAWTは1.0、Toolkitは96 DPIを返す。`GDK_SCALE=2` または `-Dsun.java2d.uiScale=2` を一時的に指定したJava試験では2.0と認識した。OS設定は変更なし。固定1.25倍の文字拡大案はユーザーの意図と異なるため撤回し、再デプロイ成功。倍率の自動補正は未実装。

## 2026-11-30 Desktop画像選択のフォルダ記憶

- Desktopの画像選択で確定したファイルの親ディレクトリを `desktopInputFolder` に保存し、次回のJFileChooser初期フォルダとして使う。再起動後も復元し、取消時は変更せず、欠損・不正な保存値や利用できないフォルダは既定の場所にフォールバックする。保存先・アーカイブ選択・Androidには影響しない。
- `DesktopImagePickerFolderTest` で初回・別フォルダへの更新・取消・設定の再読込・消失や不正パスのフォールバックを確認。Kotlin宣言順チェックとLinuxローカルdeploy成功。実際のダイアログ操作による追加試験は未実施。

## 2026-11-30 OSS情報一覧のスクロール確認

- 既存の `LazyColumn` がスクロール可能であることを確認し、30件の依存情報をDesktop Compose UI Testでマウスホイール操作して末尾と固定の閉じるボタンが表示される回帰試験を追加。Linux XvfbでOSS情報試験3件成功。製品のスクロール実装は変更していない。

## 2026-11-30 アプリの多言語対応状況の確認

- Compose Resourcesの英語・日本語の文字列キーを照合（各243件、欠落なし）。DesktopのResourcesTestで日本語と未対応言語の英語フォールバックを再確認。Save failure historyは画像保存失敗の日時とエラー詳細を記録・閲覧・削除する現行機能で、日本語訳は「保存失敗履歴」。AppPrefにはSystem／English／Japaneseの言語設定があるが、現行UIからの切替操作とアプリ実行時の適用処理は未実装。現時点の実行環境は英語ロケール。製品コードの変更なし。

## 2026-11-30 OSS情報一覧のマウスドラッグ対応

- OSS情報のLazyColumnに左マウスボタンによる縦ドラッグを追加。移動閾値を超えたらスクロールに変換し、リンクのクリックを誤発火させない。タッチ・ホイールの既存処理を維持。
- XvfbのDesktop Compose UI Testで一覧の末尾へのドラッグと先頭への逆ドラッグ、ホイール、リンク通常クリック・ドラッグ時の誤発火防止を含む5件成功。Kotlin宣言順検査247ファイル、Android Debug Kotlinコンパイル、Linuxローカルデプロイ成功。実機Android・Windowsおよび配布物の物理マウス操作は未検証。

## 2026-11-30 Linuxの表示言語判定の環境差調査

- GNOMEのセッション・シェルはLANG=ja_JP.UTF-8、LANGUAGE=ja:en_US:en、AccountsServiceのユーザー言語もja。対して実際のCodexバックエンドはLANG=en_US.UTF-8、LANGUAGE空。エージェントの実行シェルはさらにLC_ALL=C.UTF-8で、JVMのuser.languageはen。Compose Desktop 1.12.2のリソース選択はLocale.getDefault()を使用。LC_ALL/LANGをja_JP.UTF-8に指定したJavaプローブでuser.language=ja、user.country=JPを確認。PicTsumuの言語自動判定処理は変更していない。以前起動していたPicTsumuのプロセスは調査時点では確認できず、その環境変数は直接取得していない。

## 2026-11-30 Desktopの表示言語とUI倍率設定

- 設定タブ先頭に表示言語（System／English／日本語）とUI倍率（System／100%／200%／300%）を追加。言語を切替えるとJVMの既定Localeを更新し、ウィンドウとコントローラーを保持してCompose内容を再構成。Systemは起動時のJVMロケールに戻す。倍率は設定ファイルをDI・AWT初期化前に読み、sun.java2d.uiScaleへ渡して次回起動時に適用する。SystemではJVMの自動判定・起動引数を変更しない。現行LinuxのJava2Dが小数倍率を切り捨てることをプローブで確認したため整数倍率のみ。画像の出力設定とは独立、AndroidのUIは従来のシステム設定のまま。
- DesktopAppearanceTestの3件（言語選択、倍率、保存・再読込・起動前読込・不正値）成功。宣言順250ファイル、Android Debug Kotlinコンパイル、ローカルdeploy成功。4K相当Xvfbで英語から日本語、明示日本語からSystem英語への即時切替と200%選択の設定書込みを確認。初期試作ではKoin後に倍率を指定しても効かなかったため初期化前読込へ修正、100%の800×600px、200%の1600×1200pxの日本語設定画面を実測・目視確認。試作の倍率選択後の終了試験1回が応答しなかったため、その試験プロセスのみ回収した。最終版の200%起動とSystem復帰試験は正常終了。画面記録は `test-reports/desktop-appearance/`。Windows実機・Androidの設定操作は未実施。

## 2026-11-30 render・thumbnail進捗コールバックの1秒間引き

- Rust core共通の `ProgressThrottle` を追加し、描画・サムネイルの出力行処理で第一行は即時、その後は単調時計で前回通知から1秒以上経過した場合のみ通知する。抑制行では時刻を更新せず、最終行も例外としない。CLI・JNI共通で適用。警告・ログ・エラー、中止確認と出力確定は従来どおり、処理の成否は進捗とは独立した戻り値・結果で判定する。IDEA・renderer仕様・CLI/JNI契約を更新。
- 時刻境界を待機なしに検証する単体試験と短時間サムネイルのCLI試験を追加。短時間2行の描画・サムネイルでは最初の通知だけ発行するようRust、Desktop、Android JNI試験の期待値を更新。workspace全ターゲット223件成功・失敗0・条件付き未実行4件、Rustfmt・Clippy成功。DesktopのCLI/画像取込み試験18件、Kotlin宣言順250ファイル、Android計測試験Kotlinコンパイルと両ABIのRust releaseクロスビルド、ローカルdeploy成功。Android実機でのコールバック間隔測定は未実施。ログは `test-reports/progress-throttle/`。

## 2026-11-30 後処理進捗と画像追加アイコン

- render・thumbnailの行ループは最終行を通常進捗通知から除外し、ループ終了後・encoder.finish前に `row == total` を間引き対象外で通知する。既存CLI／JNIイベント形式を保持し、成功判定は戻り値・RESULT・確定済み出力で行う。1秒間引きはループ内だけ適用する。KMPの保存・サムネイル取込み・プレビューは後処理中の翻訳文言と不定進捗表示を使い、Android保存通知も後処理を即時表示する。Android取込みのサムネイルコールバックを共有状態へ伝え、取消時もその状態を保持する。
- 指定されたGoogle Material Symbols Outlinedのadd_box 24dp Kotlinベクターを共通UIに取り込み、空セルと四辺の追加ボタンを同一図柄へ変更。翻訳文字列は読み上げ名として保持し、座標・クリック・D&D経路を維持する。配布元とApache 2.0ライセンス本文を記録・同梱した。
- Rust workspace223件成功、失敗0、条件付き未実行4、Rustfmt・Clippy成功。Desktop Compose UI4件（保存／取込み／プレビューの後処理、空セル・四辺の操作、プレビュー競合）とDesktop CLI／取込み／プレビュー21件、Android取込み状態4件、Android計測試験Kotlinコンパイル、Kotlin宣言順、Android両ABI release Rustクロスビルド、Linuxローカルdeploy成功。Xvfbで日本語空表の実画面を目視確認。ライセンス本文のJAR同梱を確認。Android・Windows実機の画面操作は未実施。記録は `test-reports/postprocessing-add-icon/`。IDEA・renderer／CLI/JNI／アプリ仕様・デザインガイド・README更新。

## 2026-11-30 表編集UIのセンタリングとコンテンツ余白

- 表のツールバーとスクロール領域を分け、LazyColumnは残り領域全体を占有する。縦方向はArrangement.Centerと上下16dpのcontentPadding、横方向はセル・四辺48dp操作・左右16dp余白を含むコンテンツ幅から中央配置とスクロール範囲を算出する。各軸を独立に判定し、あふれる場合は端の余白もスクロール対象にする。仮想化、追加座標、D&Dの修飾子、キーボード・ドラッグを維持。ピンチ時の横方向の基準点は旧・新コンテンツ原点で補正する。
- 共通計算試験4件、Desktop UI試験6件（中央配置・横長・縦長、選択モード、追加ボタン・後処理表示）成功。Kotlin宣言順254ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbの日本語800×600実画面で中央配置を目視し正常終了を確認（`test-reports/table-centering/table.png`）。Android実機・Windowsでの操作、および画面座標を固定した既存のX11操作スクリプトの再調整・実行は今回未実施。IDEA・アプリ仕様・デザインガイド・README更新。

## 2026-12-01 テーブルツールバーの整理

- テーブルタブ内の重複見出しを削除し、全幅・最小48dpのツールバーに通常操作をまとめた。通常時はグレー（alpha 0.3）、セル選択中はprimaryContainer、移動先選択中はtertiaryContainer。選択ボタンの右にMaterial Symbols Outlinedのdelete（24dp）を置き、初期化は通常時のみ表示（空表・処理中は無効）、既存確認ダイアログと翻訳済み読み上げ名を維持。移動先選択中は取消操作と状態文言を表示する。
- Desktop UI試験7件成功（ツールバーのライト・ダーク両テーマの実画素色、モード切替・初期化の表示条件、取消・確定、中央揃え・追加ボタン等）。Kotlin宣言順256ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbの日本語実画面で通常・選択モードを確認。初回の試験用ウィンドウ終了要求が時間切れとなり当該プロセスを回収、再試験は正常終了。画面は `test-reports/table-toolbar/`。Android・Windows実機操作、固定座標旧X11試験は未実施。IDEA・アプリ仕様・デザインガイド・README更新。

## 2026-12-01 移動先選択アイコンと表外移動

- 指定されたMaterial Symbols Outlined location_on（24dp、weight 400、FILL 0）を共有UIに取り込み、「ここへ移動」のテキストをアイコンへ変更。四辺は通常の追加ボタンと同じ操作位置に移動先アイコンを表示し、翻訳された読み上げ名を付与、移動中はD&Dによる新規取込みを有効にしない。画像・結合セルの既存サムネイルをアイコン背面にalpha 0.5で表示する。従来の表内移動の上書き確認を維持。
- 共通モデルで四辺の仮座標を許可。選択範囲全体が指定方向の表外に収まるよう平行移動し、必要な行列を拡張・最小矩形へ正規化する。上・左は選択範囲の下・右端を元の表の境界に接するよう扱う。全画像を表外へ移動する場合の正規化、結合の復元座標、寸法上限と四隅の不正候補を検証。Desktop・Androidは同じモデルを使用する。
- 共通モデル8件、Desktop UI9件（四辺、半透明画素、上書き取消、既存ツールバー・中央揃え等）、Desktopリポジトリ試験16件、Kotlin宣言順258ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Android・Windows実機操作は未実施。IDEA・アプリ仕様・デザインガイド更新。

## 2026-12-01 セル選択ボタンのアイコン化

- 通常時のツールバーの「セルを選択」を指定のMaterial Symbols Outlined select_check_box（24dp、weight 400、FILL 0）のIconButtonに変更。翻訳済み読み上げ名、初期化アイコンとの並び、選択中の「完了」操作とモード切替は維持。Desktop・AndroidのUI試験を読み上げ名に合わせて更新した。
- Desktop UI回帰試験9件、Kotlin宣言順259ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。日本語実画面をXvfbで目視確認し正常終了（`test-reports/select-checkbox/table.png`）。Android・Windows実機は未検証。IDEA・アプリ仕様・デザインガイド更新。

## 2026-12-01 セル選択終了ボタンのアイコン化

- セル選択中の「完了」を指定のMaterial Symbols Outlined check（24dp、weight 400、FILL 0）のIconButtonに変更し、ツールバー左端・選択数の左に配置。翻訳済み読み上げ名と選択終了処理、右端の選択メニュー、移動先選択モードは維持。IDEA・アプリ仕様・デザインガイド更新。
- Desktop UI回帰試験6件、Kotlin宣言順260ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。日本語の選択モード実画面をXvfbで目視確認し正常終了（`test-reports/check-selection/table-selection.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 セル選択メニューのアイコン化

- セル選択中の右端の3点文字ボタンを指定のMaterial Symbols Outlined more_vert（24dp、weight 400、FILL 0）のIconButtonに変更。翻訳済み読み上げ名と既存メニュー動作を保持。IDEA・アプリ仕様・デザインガイドを更新。
- Desktop UI回帰試験3件成功、Kotlin宣言順261ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。日本語実画面をXvfbで目視確認し正常終了（`test-reports/more-vert/table-selection.png`）。Android・Windows実機は未検証。

## 2026-12-01 選択モードの空セルアイコン

- セル複数選択中の通常空セルの「空」を指定のMaterial Symbols Outlined crop_free（24dp、weight 400、FILL 0）へ変更。翻訳済み読み上げ名、セル選択操作と結合セルの表示は維持。IDEA・アプリ仕様・デザインガイドを更新。
- Desktop UI回帰試験6件、Kotlin宣言順262ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで実画面を目視確認し正常終了（`test-reports/crop-free/table-selection.png`）。Android・Windows実機は未検証。

## 2026-12-01 選択モードの空の結合セルアイコン

- セル選択中の空の結合セルに表示する「結合」を指定のMaterial Symbols Outlined cell_merge（24dp、weight 400、FILL 0）へ差し替え。翻訳済み読み上げ名、既存の表示位置、結合全体の代表セル選択、画像付き結合セルのサムネイルを維持。IDEA・アプリ仕様・デザインガイド更新。
- Desktop UI回帰試験7件（結合セルの代表選択を含む）、Kotlin宣言順263ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbで空の結合セルの実画面を目視確認し正常終了（`test-reports/cell-merge-icon/table-selection.png`）。Android・Windows実機未検証。

## 2026-12-01 上部ナビゲーションのアイコン化と特殊タブの改名

- 上部4タブの文字を指定のMaterial Symbols Outlined（24dp、weight 400、FILL 0）のsettings、grid_on、download、question_markへ変更。英語DeveloperをAdvanced、日本語開発者を特殊に変更し、画面見出しと読み上げ名にも適用。画面状態・タブ順・選択インジケーターを維持。文字幅・フォント倍率依存のスクロール判定を48dp×タブ数に変更し、320dp幅で全タブを表示する。Android試験のタブ操作を読み上げ名対応に更新。IDEA・PLAN・アプリ仕様・デザインガイド更新。
- Desktop UI／リソース試験7件、Kotlin宣言順268ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで日本語実画面を目視確認し正常終了（`test-reports/navigation-tabs/table.png`）。Android・Windows実機は未検証。

## 2026-12-01 タブの表示順と初期選択

- 共通UIのタブをテーブル・保存・設定・特殊の順に変更。既存の初期状態およびプロジェクト読み込み時のテーブル選択を維持し、IDEA・アプリ仕様・デザインガイドを更新。
- Desktop UI回帰試験6件（320dp幅の表示順・初期選択を含む）、Kotlin宣言順268ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで起動直後の表示順とテーブル選択を目視確認（`test-reports/tab-order/table.png`）。試験アプリは通常終了要求がタイムアウトし、試験所有プロセスを停止・回収した。Android・Windows実機は未検証。

## 2026-12-01 セル複数選択モードのスクロール位置維持

- 四辺の操作の表示条件と領域確保を分離した。複数選択中は左右48dpの領域と上下48dpの空のLazyColumn項目を維持し、ボタン・読み上げ・ドロップ先を表示しない。通常時・移動先選択時と同じコンテンツ寸法・項目番号でスクロール位置を維持する。IDEA・アプリ仕様・デザインガイド更新。
- 横長・縦長の表を末端までスクロールして選択開始・終了前後のセル座標が一致することと外周操作の非表示・復帰を自動検証。Desktop回帰試験11件、Kotlin宣言順268ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfb実画面も確認し試験アプリは正常終了（`test-reports/selection-placeholder/table.png`、`table-selection.png`）。Android・Windows実機は未検証。

## 2026-12-01 タブのマウスドラッグとプレビューのnested scroll

- 共通のdragVerticalScrollを設定・保存・特殊タブへ適用。マウス左ボタンのドラッグを追加し、標準のタッチ・ホイール・nested scrollと通常クリックを維持する。表UIは既存の二軸処理のままとする。
- プレビューは単指とマウスのパンで実際に変化した画像の移動量を求め、NestedScrollDispatcher.dispatchPostScrollで未消費分を親に伝達する。複数指のピンチ中は親に伝達せず、画像中心・拡大率制限とズームボタンを維持する。IDEA・アプリ仕様・デザインガイド・READMEを更新。
- Desktop回帰試験16件（3タブ実画面、等倍・拡大時のマウスドラッグ残量、シミュレートした単指ドラッグ・ピンチ、既存の表示・OSS操作等）、Kotlin宣言順270ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで日本語設定タブのマウスドラッグ前後を目視確認し試験アプリは正常終了（`test-reports/drag-scroll/screen-settings-before.png`、`screen-settings-after.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 表ツールバー全モードの中央寄せ

- 通常・セル複数選択・移動先選択の3種類のツールバー内容を一まとまりとして中央に配置。背景は全幅のまま維持し、狭い画面では見出しに残りの幅を割り当てる。移動先選択見出しを日本語「対象を選択」、英語「Select target」に変更。キャンセルは指定Material Symbols Outlined close（24dp、weight 400、FILL 0）のアイコンボタンに変更し、読み上げ名と取消動作を維持。IDEA・アプリ仕様・デザインガイド更新。
- Desktop UI回帰試験8件成功（全3モードの中央配置、ライト・ダークの背景色、取消と初期化操作を含む）。Kotlin宣言順271ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで日本語通常・複数選択の実画面を目視確認し正常終了（`test-reports/centered-toolbar/table.png`、`table-selection.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 セルの右クリックメニュー

- 通常編集モードのセルにマウス右クリックを追加し、長押しと同じセルメニューを開く。空セル・画像入りセル・結合セル代表座標の既存処理を共有する。右ドラッグや左右ボタン同時押しではメニューを開かず、表のマウスドラッグスクロールは左ボタンに限定。選択・移動先選択・処理中の既存動作を維持。IDEA・アプリ仕様・デザインガイド・READMEを更新。
- Desktop UI回帰試験7件（右クリック、画像選択との区別、タッチ長押し、右ドラッグ、複数選択中のメニュー非表示等）、Kotlin宣言順272ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbの実画面で右クリックによるメニュー表示を確認し試験アプリ正常終了（`test-reports/cell-right-click/table-menu.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 タブストリップの最大幅

- 共通上部ナビゲーションを最大500dp幅とし、広い画面では左右余白を均等に取る。狭い画面は利用可能な幅にフィットさせ、極小幅での従来のスクロール判定、タブの選択・読み上げ名、表のビューポート全幅を維持。IDEA・アプリ仕様・デザインガイド更新。
- Desktop UI回帰試験7件（320dp・800dp幅でのストリップ寸法・中央位置と表領域を含む）、Kotlin宣言順272ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで800dp幅の実画面を目視確認し正常終了（`test-reports/tab-strip-width/table.png`）。Android・Windows実機未検証。

## 2026-12-01 結合セルを単一のUI操作単位にする

- LazyColumnの行・列の仮想化を維持し、結合範囲内の個別セルを操作対象から除外した。実測行座標の派生状態と横スクロール原点から可視矩形を計算し、結合領域ごとに単一のクリック・長押し・右クリック・フォーカス・読み上げ・ドロップ先を配置する。代表行が画面外でも操作可能。サムネイル、外枠、1個の操作アイコンを結合全体の座標で描画し、巨大な結合範囲全体のComposeレイアウトを確保しない。表のドラッグ・ピンチは共通親へ移し、結合セル上でも縦ホイールを使えるようにした。
- 複数選択の状態は結合内部の全座標を一括トグルする。表示上の選択数と結合操作の有効判定は論理セル単位を維持し、画像を対象とする一括操作は従来どおり代表画像を処理する。移動先として結合セルの任意部分を指定した場合は左上の代表座標を用いる。IDEA・アプリ仕様・デザインガイド・READMEとAndroid計測試験の期待値を更新。
- Desktop UI・モデル回帰試験32件成功（2×2の単一操作対象と4色サムネイル、全座標選択・解除、代表への移動先指定、画面外代表の8×8結合・ホイール・左ドラッグ等）。Kotlin宣言順273ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbの実画面で2×2結合の右下クリックによる全体選択、1個の中央アイコンと選択枠を目視確認し試験アプリは正常終了（`test-reports/merged-single-cell/table.png`、`table-selected.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 表タブの処理中オーバーレイとプレビュー再利用

- 表タブの上部に挿入していた汎用「処理中」行を、ツールバーと表全体を覆う半透明オーバーレイに置換。スピナーと現行の進捗（後処理を含む）を中央に表示し、ポインター操作を遮断。表の寸法・座標は維持し、タブ切替は許可。保存タブのプレビュー処理では枠内の進捗表示のみとする。既存の保存・取込み専用ダイアログは維持。
- 要求済み状態がSaveScreenのrememberにあり、タブ切替で失われていた問題を修正。共有EditorSnapshotにPreviewRequestKeyを保持し、両プラットフォームのキュー予約時にキー・busy・プレビュー状態を原子的に更新。同じ描画入力・表示サイズの成功済み結果は再生成しない。保存名・保存先・圧縮品質・リビジョンをキーから除外し、描画設定・表・空行列設定・サイズ変更で再生成する。画面の制約から表示寸法を取得し、未測定による処理中表示のちらつきを抑制。失敗した結果はタブ再表示で再試行可能。IDEA・アプリ仕様・デザインガイド・README更新。
- 共通Desktop回帰試験25件、実CLIを使うDesktopPreviewTest 3件（同一要求の重複排除を含む）、Kotlin宣言順275ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbでsamples/catsの9画像を使いプレビュー中の表の覆い表示、完了後の保存タブ再表示と再生成作業ディレクトリが残らないことを確認。アプリ・レンダラーとも終了（`test-reports/preview-reuse/table-busy.png`、`table-save.png`、`table-reopened.png`）。Android・Windows実機操作は未検証。

## 2026-12-01 保存タブの固定ツールバー

- 保存タブ上部に全幅の薄いグレー（alpha 0.3）の固定ツールバーを追加。「画像全体のレイアウト」と「保存」ボタンを一まとまりとして中央に並べ、狭い幅では折り返し可能とした。重複する保存見出しと下部の旧ボタン配置を除去。既存のダイアログ・保存可否判定・非同期検査を維持し、プレビューおよび設定だけを縦スクロールする。プレビューの要求幅は従来の両側16dp余白を保つ。IDEA・アプリ仕様・デザインガイド・README更新。
- Desktop UI回帰試験10件（320dp・800dp幅の配置、背景色、スクロール前後の固定座標、レイアウトダイアログと保存操作、プレビュー再利用等）、Kotlin宣言順276ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbでサンプル9画像の保存タブのスクロール前後を目視確認し、アプリとレンダラーは終了（`test-reports/save-toolbar/table-save.png`、`table-scrolled.png`）。Android・Windows実機未検証。

## 2026-12-01 プレビュー生成中の保存メタデータ編集

- プレビュー生成中に保存先、ファイル名、保存形式・圧縮品質を編集可能にした。共有状態でPREVIEW中のエンコード設定だけの変更を認め、描画レイアウトや表編集、保存実行と他のbusy理由の編集禁止は維持する。Desktopのモーダル保存先選択はプレビューの予約を上書きせず、Androidのダイアログも使用可能にする。両プラットフォームの保存メタデータ更新は既存の直列保存キューを通す。
- プレビューのキャッシュキーから最終保存形式を除外し、縮小前の論理寸法をPNG基準で計画してWebPプレビューを生成する。最終出力の形式別寸法制限は従来どおり別途検査するため、形式変更でもプレビューを再生成しない。IDEA・アプリ仕様・デザインガイド・README更新。
- 共通Desktop回帰試験19件、Desktopコントローラーと実CLI試験6件（プレビュー中の保存設定変更・重複要求排除、保存先ピッカー、形式固有寸法制限の分離を含む）、Kotlin宣言順277ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbで9画像のプレビュー中に保存先・名前カードが有効である画面を目視確認し、アプリとレンダラーは正常終了（`test-reports/preview-output-metadata/table-busy-save.png`）。Android・Windows実機は未検証。

## 2026-12-01 保存タブの空き容量表示順

- 作業領域と保存先の空き容量を保存先編集カードより上に連続表示する。Desktopの保存先未選択時の非表示、AndroidのPictures既定位置、取得中・失敗・容量ゼロの警告と保存判定は維持。日英リソースから「保存先は別の領域の場合があります」の注釈を削除。IDEA・アプリ仕様更新。
- Desktop回帰試験7件（Android・Desktop用の保存先カードに対する表示順、容量判定、保存ツールバー等）、Kotlin宣言順277ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Xvfbで保存先選択済みの日本語実画面を目視確認し、アプリとレンダラーは正常終了（`test-reports/storage-order/table-save.png`）。Android・Windows実機は未検証。

## 2026-12-01 プレビュー画素数上限と画面サイズ独立の表示

- 設定に「プレビュー画素数上限」を追加し、既定4096×4096＝16,777,216画素、1以上の整数のみ受け付ける。出力画像寸法、物理画面寸法、出力アスペクト比へ配分した総画素数上限から最小の倍率を採用し、整数寸法へ切り下げる。極端な細長画像でも最低1pxを確保し総画素数上限を守る。WebPの各辺16,383px上限も維持。Desktopは表示デバイスのDisplayMode、Androidは最大WindowMetrics（API29はreal size）を用いる。
- プレビュー要求キーに画素数上限と画面寸法を含め、ウィンドウの表示領域を除外した。リサイズ時は既存ビットマップをフィットし直し、ズーム率を保ち、パンを表示倍率に合わせて変換・制限する。画素数設定や実際の描画設定変更では再生成。IDEA・アプリ仕様・デザインガイド・READMEを更新。
- 共通Desktop/UI試験22件、Desktop実CLI試験3件、Kotlin宣言順277ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfb（1280×900）で9画像のプレビューを生成し、800×600から1000×700へのウィンドウリサイズ後に再生成用作業ディレクトリが作られないこと、設定の既定値を目視確認（`test-reports/preview-screen-resize/table-resized.png`、`table-settings.png`）。試験アプリの通常終了要求はタイムアウトしたため所有プロセスのみ停止・回収。Android・Windows実機未検証。

## 2026-12-01 単一画像の結合セルへの移動と画像交換

- 単一の画像入り論理セルから別の結合セルへの移動は、移動先の結合を維持し代表座標へ画像を移す。既存画像は従来の上書き確認後に回収する。移動元も結合セルの場合は空の結合として保持する。複数論理セルの範囲移動の部分上書き禁止、四辺移動、正規化と設定を伴う従来の移動を維持。
- 画像入りセルメニューおよび単一画像選択中のメニューに「交換」を追加。対象選択は既存のツールバーとlocation_onを再利用し、別の画像入りセルのみ選択可能（空セル・四辺・自分は対象外）。画像ファイル、元寸法、色警告だけを交換し、各セルの余白・背景・その他設定と結合範囲・復元位置を維持する。両プラットフォームのリポジトリで確定時の表照合と保存を行い、参照集合は変えないためファイル回収不要。IDEA・アプリ仕様・デザインガイド・README更新。
- 共通モデル・Desktop UI回帰試験22件、Desktopリポジトリ試験17件成功、Android計測試験Kotlinコンパイル（交換の永続化試験を追加）、Kotlin宣言順チェック、Linuxローカルdeploy成功。Xvfb実画面の正常セル→結合セルで交換を実行しproject.jsonの参照入替と結合維持を確認、試験アプリ正常終了（`test-reports/image-swap/actual-target.png`、`actual-swapped.png`）。Android・Windows実機操作未検証。

## 2026-12-01 保存形式の既定値と空欄入力

- PNG圧縮レベルの既定値を6に明示し、JPEG 92・WebP 85と共通の形式別既定値／入力範囲として管理する。旧プロジェクトのnullは引き続き読込み可能で、PNG表示と描画要求では6に解決する。全形式で空欄なら既定値を保存状態へ反映し、入力欄の空欄を維持したまま保存を許可。範囲外・数値以外は従来どおり無効化する。日英の説明文に既定値と空欄時の動作を記載し、IDEA・アプリ仕様・デザインガイド・README更新。
- 共通Desktop回帰試験21件（3形式の初期値・説明・不正入力・空欄からの保存、旧PNG未指定値のwire互換を含む）、Kotlin宣言順チェック、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbで日本語JPEG・PNG実画面の表示を確認し正常終了（`test-reports/quality-defaults/table-save.png`、`table-png.png`）。Android・Windows実機は未検証。

## 2026-12-01 設定系ダイアログのドラッグとスクロールインジケーター

- 共通dragVerticalScrollにスクロール可能時に表示する非操作型インジケーターを追加。可視割合と位置に追従し、収まる内容では表示しない。現在のJetBrains Material3 1.9.0はAndroidX Material3 1.5.0-alpha29のnonInteractiveScrollbarを含まないため、依存更新は行わず共通の描画Modifierで実装。保存・設定・特殊タブとセル設定・全体レイアウト・新しい画像の既定値・一括設定ダイアログへ適用した。セル設定のサムネイルは単指・マウスドラッグを親スクロールに任せ、複数指ピンチは維持。IDEA・アプリ仕様・デザインガイド・README更新。
- Desktop UI回帰試験11件（インジケーターの画素検証・位置変化・非スクロール時非表示、各ダイアログでのドラッグと既存タブ操作を含む）、Kotlin宣言順チェック、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。隔離Xvfbの全体レイアウトダイアログ実画面でインジケーター表示を確認し正常終了（`test-reports/scroll-indicator/table-layout.png`）。Android・Windows実機未検証。

## 2026-12-01 表の縦横スクロールインジケーター

- 表のビューポートに既存の非操作型スクロールインジケーターと同じ外観の縦・横インジケーターを重ねて描画する。行高・四辺の操作領域・余白から縦の全長と位置を計算し、横は既存のスクロール範囲と位置を利用する。各軸でコンテンツが収まる場合は非表示とし、両方表示時は右下で重ならない。レイアウトやジェスチャー、選択モードの位置維持に影響しない。IDEA・アプリ仕様・デザインガイド・README更新。
- Desktop UI・幾何学回帰試験13件成功（縦横各軸のみ・両軸・非表示の画素検証、スクロール後の位置も確認）。Kotlin宣言順281ファイル、Android計測試験Kotlinコンパイル、Linuxローカルdeploy成功。Android・Windows実機操作は未検証。

## 2026-12-01 アイコンパッケージ整理

- 共通UIのアイコン図柄13ファイルを `common.ui.icon` サブパッケージに移動し、参照元のimportを更新。図柄・ライセンス・動作は変更しない。
- Desktop・Androidの共通Kotlinコンパイル、Kotlin宣言順チェック（281ファイル）成功。外観・挙動の変更がないため実機操作試験は未実施。

## 2026-12-01 ダイアログパッケージ整理

- 共通UIのダイアログ6ファイルを `common.ui.dialog` に移動。画像取り込み・ファイル名・保存フォルダの編集ダイアログも独立したファイルに切り出して同パッケージに配置した。画面固有の簡単な確認ダイアログは既存の画面内に維持。関連ヘルパー、Android・Desktop・テストの参照先を更新し、外観・動作は維持。
- 関連Desktop試験16件、Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（284ファイル）成功。Android・Windows実機操作は未実施。

## 2026-12-01 タブ別画面実装の分割

- `PicTsumuApp.kt` からテーブル・保存・設定・特殊の各タブの内容と専用ヘルパーを `TableScreen.kt`、`SaveScreen.kt`、`SettingsScreen.kt`、`DeveloperScreen.kt` に切り出した。アプリ本体には共通テーマ・タブナビゲーション・共通通知／ダイアログと画面の接続を維持する。本体は2536行から498行に減少。各タブの画面内ヘルパーはprivateを維持し、接続に必要なComposableのみinternalとした。動作変更なし。
- 共通Desktop全試験198件成功、Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（288ファイル）成功。Android・Windows実機操作は未実施。

## 2026-12-01 テーブルタブのパッケージ整理

- `common.ui.table` サブパッケージを追加し、TableScreen・TableVisibleColumns・ThumbnailLoadingを移動。表専用の縦横インジケーターも共通ドラッグスクロールからTableScrollIndicatorsへ切り出した。描画の共通関数、共通状態、既存のicon・dialogパッケージは維持。参照元とテストのimportを更新し、挙動は変更しない。
- 共通Desktop全試験198件成功、Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（289ファイル）成功。Android・Windows実機操作は未実施。

## 2026-12-01 保存タブのパッケージ整理

- `common.ui.save` サブパッケージを追加し、SaveScreen・FileNameField・PreviewViewport・PreviewRequestKeyを移動。保存可否の判定関数はStorageSpaceからSaveAvailabilityへ切り出し、設定タブでも使用する容量書式・共通スクロール・進捗表示・dialogパッケージは維持。共有プレビュー状態とテストの参照先を更新し、挙動は変更しない。
- 共通Desktop全試験198件成功、Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（290ファイル）成功。Android・Windows実機操作は未実施。

## 2026-12-01 設定・特殊タブのパッケージ整理

- 設定タブ専用のSettingsScreenとDesktopAppearanceSettingsを `common.ui.settings` に、特殊タブのDeveloperScreenを `common.ui.advanced` に移動。アプリ本体・Desktopの参照先を更新。ArchiveUiStateはタブを越えた処理・確認・通知の状態なので共通パッケージに維持し、共通スクロール・ダイアログも従来の配置を維持。挙動変更なし。
- 共通Desktop全試験198件成功、Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（290ファイル）成功。Android・Windows実機操作は未実施。

## 2026-12-01 空セルの最低寸法を全体レイアウトへ移動

- 設定タブの空セルの最低幅・高さを保存タブの全体レイアウトダイアログへ移動。既存の論理ピクセル単位・0以上の整数・既定値0・設定ストアとアーカイブ形式を維持し、OK時だけ両寸法を同じ設定更新で確定する。取消や不正入力は保存しない。既存のプレビュー要求キーと保存計算に同じ設定値を利用する。IDEA・アプリ仕様・デザインガイド・READMEを更新。
- Desktop回帰試験19件成功（設定からの除去、初期値、負数無効、取消・確定・再表示、プレビュー再利用と寸法計算を含む）。Desktopアプリ・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（291ファイル）、Linuxローカルdeploy成功。Android・Windows実機操作は未実施。

## 2026-12-01 新規画像の既定値編集をテーブルへ移動

- 設定タブの新規画像既定値編集を通常のテーブルツールバーへ移した。設定アイコンを初期化ボタンの右側に配置し、複数選択・対象選択中は非表示、処理中は無効とする。編集と既存画像への適用確認をNewImageDefaultsDialogに独立させ、従来の確定・取消・既定値のみ・既存画像にも適用の処理を維持。説明文も編集ダイアログへ移動し、IDEA・アプリ仕様・デザインガイド・READMEを更新。
- Desktop回帰試験17件成功（空表・画像入り表、選択中非表示、設定タブからの除去、処理中無効、取消・既定値のみ・既存画像適用を含む）。AndroidのCellDefaultsUiTestの起点を表に修正し計測試験Kotlinコンパイル成功、Desktopコンパイル・Kotlin宣言順チェック（293ファイル）・Linuxローカルdeploy成功。Android・Windows実機操作は未実施。

## 2026-12-01 設定タブのセクション分類

- 設定をアプリ情報（About、AppVersion.versionName・OSS情報）、UI（言語・表示倍率・テーマ）、パフォーマンス（プレビュー画素数上限）、メンテナンス（一時データ・Androidの画像アクセス権限）、利用統計（保存失敗履歴・送信設定）の順に分類。日英の見出しを区切り線と読み上げ用heading semantics付きで表示する。テーマ選択は狭い幅で折り返し可能とし、既存の状態・動作・ドラッグスクロールを維持。IDEA・アプリ仕様・デザインガイド・READMEを更新。
- Desktop回帰試験19件成功（5見出しと項目の順序、狭い幅での操作、OSS・保存失敗履歴と送信トグル、ドラッグスクロールなど）。Desktop・Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（294ファイル）、Linuxローカルdeploy成功。隔離Xvfbの実画面を日本語ライト800×600と英語ダーク360×640で確認（`test-reports/settings-sections/` のtop・bottom画像）、両試験アプリ正常終了。Android・Windows実機操作未実施。

## 2026-12-01 新規画像既定値のボタンをテキストに変更

- テーブル通常ツールバーの既定値編集を歯車アイコンから翻訳済みのテキストボタンへ変更。他のボタンと中央寄せ、処理中無効、選択中非表示を維持。幅制約を付けて長い文言も折り返し可能とした。IDEA・アプリ仕様・デザインガイドとUIテストを更新。
- Desktop回帰試験6件成功、Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（294ファイル）、Linuxローカルdeploy成功。隔離Xvfbの英語ダーク360×640の実画面で文字が収まることを確認し正常終了（`test-reports/defaults-text-button/narrow-dark-toolbar.png`）。Android・Windows実機未検証。

## 2026-12-01 プレビュー画素数上限の数値を右揃え

- プレビュー画素数上限の入力テキストを右揃えにし、見出し・ラベル・説明・入力検証は維持。
- Desktop回帰試験9件成功、Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（294ファイル）、Linuxローカルdeploy成功。隔離Xvfbで右揃えの実画面を確認（`test-reports/preview-pixel-align/settings-bottom.png`）。通常終了要求はタイムアウトしたため試験所有プロセスだけ停止・回収。Android・Windows実機未検証。

## 2026-12-01 設定コンテンツの最大幅と中央寄せ

- 設定タブの全項目を最大500dp（左右16dp余白を含む）のコンテンツ領域にまとめ、横中央に配置する。狭い画面では利用可能幅に収め、画面全幅のドラッグスクロール・右端インジケーターは維持。利用統計スイッチとラベルの最小間隔は12dp。IDEA・アプリ仕様・デザインガイドを更新。
- Desktop回帰試験6件成功（800px・320px幅でのコンテンツ幅、中央位置、各操作、ドラッグスクロールを含む）。Android計測試験Kotlinコンパイル、Kotlin宣言順チェック（294ファイル）、Linuxローカルdeploy成功。隔離Xvfbの日本語800×600で中央寄せとスイッチ位置を目視確認（`test-reports/settings-centered/settings-bottom.png`）。通常終了要求はタイムアウトしたため所有プロセスのみ停止・回収。Android・Windows実機未検証。

## 2026-12-01 設定UIライブラリの比較

- 既存のAppPref/PrefStoreとMaterial 3を維持する前提で alorma/Compose-Settings と zhanghai/ComposePreference を比較。後者2.2.0は値・変更コールバックだけのAPIに加え選択リスト（ドロップダウン・ダイアログ）、ラジオ、スイッチ、カテゴリ、入力を備え、現行Material3 1.9.0と同じ依存バージョンのため第一試作候補。前者はUI専用モジュールが利点だがドロップダウンの専用部品は公開一覧になく、確認できた3.4.0のCompose依存に1.13.0-beta01が含まれる。最新版の依存解決・実画面は未検証。候補選定のみで依存追加・実装変更なし。

## 2026-12-01 ComposePreference移行計画

- 現在のUI・レンダラー進捗通知・パッケージ整理を基準コミット `6154217` に確定。設定保持を維持し、設定→保存→設定ダイアログの順でComposePreferenceへ移行する計画を `docs/decisions/0005-compose-preference-ui.md` とPLAN.mdに記載。カラーピッカーはComposePreferenceに含まれないためskydoves/colorpicker-composeを独立した候補とした。計画のみで依存追加・実装・ビルドは未実施。

- ユーザー指摘のMFlisar/ComposePreferencesのPreferenceColorを調査。外部の値・変更コールバック、アルファ、RGBA直接編集をサポートする。現行mainのCompose/Kotlin/Material3のバージョン記載も本プロジェクトと一致するため、第一試作候補をMFlisarに変更し、zhanghaiを比較候補とした。公開リリースの推移依存、ドロップダウンと既存スクロールとの互換性は未検証。計画文書を更新のみ。

- 移行計画に特殊タブを追加。設定タブと同じ設定行・カテゴリ・最大500dp中央配置を共通化し、アーカイブ操作の既存コールバック、確認、排他条件を維持する方針とした。

## 2026-12-01 ComposePreferences UI移行実装

- MFlisar/ComposePreferences 3.0.0を採用し、core・bool・button・list・colorと明示的色ダイアログのComposeDialogs 4.0.0をcommonMainへ追加。Kotlin 2.4.21、Compose 1.12.2、Material3 1.9.0を維持し、KotPreferences・設定保存・モデル・Rustには変更なし。
- 設定・特殊を共通PreferencePanel／カテゴリ・最大500dp中央配置に統一。言語・表示倍率・保存形式・サイズ制限をSpinner、テーマをラジオ選択、利用統計をスイッチ、OSS情報・履歴・アーカイブ・保存先・ファイル名を設定操作行へ移行。設定ダイアログの数値右揃え・数値キーボードとColorピッカーを共通化し、既定値編集・一括設定・全体レイアウトのARGB直接入力と確定・取消を維持した。Android・Desktop・CLIのGradle OSS情報を再生成（POMライセンス未取得0件）。
- 共通Desktop全203件、Desktopホスト112件、Androidホスト37件、Android計測試験コンパイル、Kotlin宣言順298ファイル、Linuxローカルdeploy成功。Android 17 Pixel 7aで関連9件、色選択の親ダイアログ取消を追加したCellDefaultsUiTestを再実行し1件成功。日本語ライト800×600・英語ダーク360×640の隔離Xvfb実画面（`test-reports/composepreferences/`）を確認し、所有プロセス・実機試験の終了を確認。Windows実機と一部のプラットフォーム固有の読み上げ・キーボード操作は未検証。IDEA・PLAN・実装計画・アプリ仕様・デザインガイド・README更新。

## 2026-12-01 anyColorPickerへの色入力変更

- MFlisarの色モジュールを削除し、anyColorPicker Material3 2.0.0へ差し替え。その他のComposePreferencesモジュールと設定値・モデル・Rustは維持。セル設定・新規画像既定値・一括編集・全体レイアウトの色入力行を項目名／透過色見本／選択／クリアに統一し、狭い幅では折り返す。選択ダイアログでRGB、Okhsl、OkLCh、HSV、CMYK、アルファ、8桁ARGBの直接入力、元の色への復元を利用できる。クリアは00000000、確定値は従来の8bit sRGB ARGB。親の確定・取消、処理中無効を維持。
- Desktop共通203件、Desktopホスト112件、Androidホスト37件、Android計測試験コンパイル、Kotlin宣言順299ファイル、Linuxローカルdeploy成功。Pixel 7a（Android 17）CellDefaultsUiTest 1件成功。OSSライセンス情報を3ターゲットで再生成（POMライセンス未取得0件）。日本語ライト800×600の隔離Xvfbで設定行・RGB/Okhslダイアログを目視確認（`test-reports/any-color-picker/`）。所有Desktopプロセスの正常終了、Android試験プロセスの終了を確認。Windows実機・読み上げ操作・全色空間の実機スライダー操作は未検証。IDEA・PLAN・アプリ仕様・設計判断・デザインガイド・READMEを更新。

## 2026-12-01 保存品質の設定行・編集ダイアログ化

- PNG圧縮レベル・JPEG/WebP品質をComposePreferencesのBasePreferenceで名前・説明・右寄せ現在値の設定行に変更し、タップで数値編集ダイアログを開く。入力途中の状態はローカルに保持し、形式別範囲外・非整数ではOKを無効化、空欄の確定は既定値、取消は無変更。プレビュー生成中の編集可否と保存時の設定値再確認は維持。新規依存なし。複数項目のフォームは従来通り直接入力。
- Desktop共通203件、Desktopホスト112件、Androidホスト37件、Android計測試験コンパイル、Kotlin宣言順300ファイル、Linuxローカルdeploy成功。Pixel 7a（Android 17）のOutputQualityUiTest 1件成功。日本語ライト800×600と英語ダーク360×640の設定行・入力ダイアログを隔離Xvfbで目視確認（`test-reports/quality-dialog/`）。両Desktop試験プロセスの正常終了とAndroid試験プロセス消失を確認。Windows実機は未検証。IDEA・PLAN・関連仕様・READMEを更新。

## 2026-12-01 テーマ選択の統一

- テーマのPreferenceListをDialogからSpinnerへ変更し、言語・表示倍率・保存形式と同じドロップダウンに統一。選択肢・永続化・有効条件は変更なし。IDEA・アプリ仕様・移行計画を更新。
- SettingsSectionsUiTest（800px・320px幅）とKotlin宣言順300ファイル、Linuxローカルdeploy成功。日本語ライト800×600の実画面でドロップダウンを確認（`test-reports/theme-spinner/japanese-light-theme.png`）、試験所有プロセスの正常終了を確認。Android・Windows実機は今回未検証。

## 2026-12-01 保存タブの設定領域の最大幅

- 保存タブのプレビュー下の寸法・容量・保存先・名前・形式・品質・処理ログを左右16dp余白込み最大500dpの中央カラムに集約。プレビューと固定ツールバーの幅、画面全幅のドラッグスクロールと右端のインジケーターは維持。プレビューがない場合も同じ中央配置を使用。IDEA・アプリ仕様・デザインガイドを更新。
- Desktop回帰試験8件成功（320px・800pxでのカラム幅・中央寄せ・プレビュー幅・固定ツールバー・ドラッグスクロールを含む）、Kotlin宣言順300ファイル、Linuxローカルdeploy成功。日本語ライト800×600の画像入り実アプリで通常・スクロール後を目視確認（`test-reports/save-centered/`）。所有アプリとレンダラーの終了を確認。Android・Windows実機は今回未検証。

## 2026-12-01 アーカイブ操作の個別説明

- 特殊タブの共通説明行を削除し、エクスポート・インポートそれぞれの操作行にサブタイトルを設定。日本語・英語で ZIP に含める表・元画像・レイアウト設定、復元による現在の表の置き換えを説明。操作の有効条件・確認処理は維持。アプリ仕様・デザインガイドを更新。
- Desktop回帰試験5件、Kotlin宣言順300ファイル、Linuxローカルdeploy成功。日本語ライト800×600の実画面で説明の配置を目視確認（`test-reports/archive-subtitles/japanese-light-advanced.png`）、試験アプリの正常終了を確認。Android・Windows実機は今回未検証。

## 2026-12-01 テーブルツールバーの前景色統一

- 3種類のツールバー内をCompositionLocalProvider(LocalContentColor)で統一。通常はprimary、セル選択はonPrimaryContainer、対象選択はonTertiaryContainer。Material3のTextButtonは既定色がprimary固定のため明示的にLocalContentColorを参照し、無効時もIconButtonと同様のalpha 0.38を使用する。背景・配置・操作条件・表本体は変更なし。IDEA・デザインガイド更新。
- Desktop回帰試験3件（ライト／ダークの全モードの描画色、通常時テキスト・アイコン、無効アイコンを含む）、Kotlin宣言順300ファイル、Linuxローカルdeploy成功。日本語ライト800×600の通常・選択時実画面を目視確認（`test-reports/toolbar-tint/`）、試験プロセス正常終了確認。Android・Windows実機は今回未検証。

## 2026-12-01 設定操作行と情報行の見た目の区別

- 読取り専用の情報行は従来の平坦なsurfaceを維持し、ComposePreferences操作ボタンに共通のPreferenceActionを導入。角丸surfaceContainerHigh背景・primaryタイトル・内外余白でボタンであることを示す。OSS情報、更新、削除、履歴、Android権限操作、特殊タブのアーカイブ、保存先・ファイル名に適用。選択リスト・スイッチ・情報行・各操作の有効条件は維持。IDEA・アプリ仕様・デザインガイドを更新。
- Desktop回帰試験10件成功（ライト／ダークの情報行と操作行の背景・クリック可否、狭幅・他タブの操作・スクロール）、Kotlin宣言順300ファイル、Linuxローカルdeploy成功。日本語ライト800×600の実画面を確認（`test-reports/action-affordance/`）、試験プロセス正常終了確認。Android・Windows実機は今回未検証。

## 2026-12-01 操作行のleading iconへの変更

- ユーザー指示により操作行の角丸トーナル背景とprimaryラベルを取り消し、他のComposePreferences設定行と同じ体裁に復元。PreferenceActionのleading iconに指定されたGoogle Material Symbols Outlined play_arrow（24dp）を追加。取得した公開ベクターをicon/PlayArrowIcon.ktへ収録し、既存のApache 2.0ライセンス表記を適用。アイコンは装飾とし、操作の有効条件・説明文は維持。IDEA・アプリ仕様・デザインガイド更新。
- Desktop回帰試験10件（ライト／ダークで通常背景と操作行のみアイコン、各タブの操作・スクロール）、Kotlin宣言順301ファイル、Linuxローカルdeploy成功。日本語ライト800×600の設定・特殊・保存タブを実画面確認（`test-reports/action-play-arrow/`）、試験プロセス正常終了確認。Android・Windows実機は今回未検証。

## 2026-12-01 一時作業データの容量行から更新

- メンテナンスの独立した説明・更新ボタンを削除し、容量行に既存説明と「ここをタップすると更新。」、インラインRefresh図柄を表示。容量行全体のタップで従来の更新処理を呼び出し、確認中も一時作業データの名称を表示する。日本語・英語対応、処理中の無効条件と削除の確認条件を維持。公式Material Symbols Outlined refreshを共通アイコンに追加。IDEA・アプリ仕様・デザインガイド更新。
- Desktop回帰試験6件（タップで更新コールバック、説明・インラインアイコン、ライト／ダークと狭幅、スクロール）、Kotlin宣言順302ファイル、Linuxローカルdeploy成功。日本語ライト800×600で目視確認（`test-reports/temp-refresh-row/japanese-light-bottom.png`）、試験プロセス正常終了確認。Android・Windows実機は今回未検証。

## 2026-12-01 取込み・アーカイブ・画像出力の全画面進捗表示

- 画像取込み、ZIPアーカイブの検証・復元・出力、画像保存は受付直後から終了までタブストリップを含む全ウィンドウを覆う非取消可能なモーダル進捗レイヤーに変更。操作の中止ボタン（利用可能な場合）、コピー量・サムネイル行数・画像出力行数、後処理、ログは維持。アーカイブ用BusyReasonを分離し、検証完了後の確認はモーダル終了後に表示。プレビュー生成中は従来どおり表の内容オーバーレイ・保存タブ内の進捗・タブ移動を維持し、タブストリップ下の独立した処理中テキスト行を廃止。IDEA・アプリ仕様・デザインガイド・README更新。
- Desktop共通206件、Desktopホスト112件、Androidホスト37件、Android計測試験コンパイル、Kotlin宣言順304ファイル、Linuxローカルdeploy成功。Pixel 7a（Android 17）のMainActivityImportTest 22件、SaveProcessLogUiTest 1件成功。日本語ライト800×600で実画像4608×3584を隔離した一時出力先へ保存し、ウィンドウ全体の進捗・行数・ログ・中止ボタンを目視確認（`test-reports/window-progress/japanese-light-saving.png`）、出力成功と所有プロセス・レンダラーの終了を確認。Windows実機未検証。

## 2026-12-01 一時作業データ説明文のリソース統合

- 一時作業データの説明・更新案内を日英それぞれのtemporary_work_descriptionに統合し、XML内の\nで改行を指定。Kotlin側の翻訳文字列連結と不要になったtemporary_work_refresh_hintを削除。インラインRefresh図柄は維持。
- SettingsSectionsUiTest 2件成功（リソースの改行文字と表示を確認）、Kotlin宣言順304ファイル、Linuxローカルdeploy成功。Android・Windows実機は今回未検証。

## 2026-12-01 Compose コールバックの非Nullable化

- AGENTS.mdに必須イベントの非Nullable・呼出し側必須指定、単一項目の表示／有効条件はBoolean、複数項目はComposableスロット、試験用スタブはテスト専用という設計規則を追記。PicTsumuApp、TableScreen、SaveScreen、SettingsScreen、DeveloperScreen、進捗ダイアログを整理し、必須操作をコールバックのnullで隠さない。保存先選択、キャンセル、保存後の操作は表示・有効フラグを独立させ、プラットフォームの設定／外観設定とドロップ処理は非Nullableのスロットで接続。サムネイル取得は関数自体は非Nullable、結果のみNullable。保存前の読取り・容量検査の提供関数も必須化。Desktop／Androidの呼出し側を更新。
- TestPicTsumuAppにテスト専用のスタブを集約し、通常のボタンが常に表示されること、プレビュー有無と両OSの保存先選択を明示するよう試験を更新。全共通UIのNullableな関数型引数が残っていないことを確認。設計判断文書を更新。
- Desktop共通206件、Desktopホスト112件、Androidホスト37件、Android計測試験コンパイル、Kotlin宣言順305ファイル、Linuxローカルdeploy成功。Pixel 7a（Android 17）MainActivityImportTest・CellDefaultsUiTest・OutputQualityUiTest・FileNameMacroUiTest・SaveProcessLogUiTestの26件成功。隔離したDesktop実アプリで4608×3584の出力成功を確認（`test-reports/callback-contract/`）、試験所有プロセス・レンダラーとAndroid試験プロセスの終了を確認。Windows実機未検証。

## 2026-12-01 保存ファイル名のsubtitle統合

- FileNameFieldの現在値・展開例／エラーを別Textではなく改行付きAnnotatedStringのsubtitleとして統合。rememberのキーに値・詳細・エラー状態・テーマ色を指定し、エラーの範囲だけSpanStyle(error色)を適用。OutputFolderFieldの不正パス表示も同じ方式とし、PreferenceActionに非NullableのsubtitleRendererを追加。アプリ仕様更新。
- Desktop回帰試験5件成功（同一設定行、クリック可能、エラー色の範囲、保存関連操作）、Kotlin宣言順306ファイル、Linuxローカルdeploy成功。日本語ライト800×600で設定行を目視確認（`test-reports/filename-subtitle/japanese-light-save.png`）、試験プロセス正常終了確認。Android・Windows実機は今回未検証。

## 2026-12-01 Desktop終了停止の診断ログ

- appJvmには既にJvmLogPrinter（stderr、日時・レベル・カテゴリ・例外）が存在する。終了停止の切分けのため、LogTagをPicTsumuタグに設定し、DesktopLifecycle／DesktopControllerでPID、終了要求、レンダラー回収、設定書込み待ち（5秒ごとの警告）、IO終了、アーカイブ・入力ロック回収、exitApplication呼出し、Window/Compose破棄、JVM shutdown hookを出力する。通常終了の順序は変更しない。READMEにログ採取とjcmdによるダンプ取得手順を記載。
- JvmLogPrinterTest・DesktopControllerTest、Kotlin宣言順306ファイル、Linuxローカルdeploy成功。隔離Xvfbで起動・終了8回と4608×3584の実出力後の終了1回がすべてexit 0、停止は再現せず。ログは `test-reports/shutdown-trace/`。全試験でJVM shutdown hookまで到達した。Compose Desktop 1.12.2のapplication()は既定でexitProcess(0)を呼ぶため、正常終了ではmainのfinally（共有キュー・Telemetryのクローズ）に到達しないことも確認。停止との因果関係は未確認なので本件では終了順序を変更していない。実環境での停止時はPIDに対するスレッドダンプを取得する。試験所有プロセス・レンダラーの消失確認。

## 2026-12-01 残留Desktop JVMの調査（PID 2415041）

- ユーザー指定の実プロセス（18:13開始）の生存を確認。jcmd Thread.print -lは10.5秒でAttachNotSupportedException、gdbはYama ptrace_scope=1等により接続拒否。実行環境のno_new_privsによりsudo不可、/procのthread stackも読取拒否。対象JVMには64スレッドが残り、main・AWT・Skiko・Signal Dispatcher等のwchanはfutex_do_wait。子レンダラープロセスと入力ロックFDは見当たらず、GPU・Room DBのFDは残存。ユーザーの元端末pts/1へSIGQUITを送りHotSpotのスレッドダンプを要求したが、出力は端末側にしか出ないため未取得。対象を終了・強制停止せず、Java/ネイティブの具体的な待機箇所は未特定。追加調査には元端末のダンプ、またはユーザー権限でのデバッガ取得が必要。
- SIGQUIT送信直後は生存を確認したが、その後PIDが消失した。終了理由・端末のダンプ出力有無は未確認。こちらからTERM/KILLは送信していない。

## 2026-12-01 Desktop初期化・後始末のコンソールログ

- DI前からJvmLogPrinterでPID・バージョン、UI倍率設定、データ領域、Koin、言語、Telemetry DB／計測、Compose・Controller・Failure DB・プロジェクト読込み、入力リース・一時領域復旧の進捗をstderrへ出力。Composeのapplication(exitProcessOnExit=false)を使用し、mainのfinallyで共有UIキューとTelemetryをクローズしてから明示的にexitProcess(0)を呼ぶ。JVM shutdown hookも診断ログを出す。README・アプリ仕様更新。
- Desktopホスト全112件、Kotlin宣言順306ファイル、Linuxローカルdeploy成功。--versionの出力維持を確認。隔離Xvfbの実画像出力後、およびGDB配下の起動終了4回は正常終了。別の隔離通常起動1回で終了停止を再現し、Window／Compose破棄・共有UIキュー・Telemetryのクローズ・exitProcess要求・JVM shutdown hookまで到達した後停止したことをログで確認。jcmdダンプ採取もタイムアウトしたため試験所有JVMのみTERM→KILLで回収。GDB下では停止が再現せず、nativeの具体的な停止箇所は未特定。ログは `test-reports/lifecycle-console/`。所有試験プロセス・レンダラー・デバッガの消失確認。Windows実機未検証。

## 2026-12-01 設定値のフォントサイズ

- ComposePreferences 3.0.0の右側コンテンツがlabelMedium（12sp）を使用しているため、共通PreferencePanel内だけMaterialThemeのlabelMediumをbodyLarge（16sp）に置き換え、選択値・保存品質の現在値を項目名と同じサイズに統一。アプリ全体のタイポグラフィ、入力検証、説明文のサイズは変更しない。
- Spinnerの項目名と現在値のフォントサイズ一致、およびPNG・JPEG・WebPの品質値16spをTextLayoutResultで検証。Desktop関連UI試験4件、Kotlin宣言順306ファイル、Linuxローカルdeploy成功。日本語ライト800×600、英語ダーク360×640の実アプリで保存タブを目視確認（`test-reports/preference-value-font/`）。両試験所有JVMはexit 0で終了。Android・Windows実機は今回未検証。

## 2026-12-01 プレビュー画素数上限の設定行・数値ダイアログ

- 設定タブの直接入力欄を現在値付きComposePreferences設定行に変更し、タップで右揃えの整数入力ダイアログを開く。保存品質のダイアログとNumericPreferenceDialogを共通化。正のLong整数のみOKで確定し、空欄・0・負数・不正文字・オーバーフローは確定不可。取消時は設定・プレビュー生成条件を変更しない。
- 一覧では完全に割り切れる最大のSI/IEC単位（K/M/G、Ki/Mi/Gi）を選び、既定16777216は16Mi、1000000は1Mと表示する。割り切れない値はそのまま表示し、丸めない。編集ダイアログには実際の整数を表示。アプリ仕様・デザインガイド・README更新。
- Desktop回帰試験6件成功（略記、入力検証・取消・確定、プレビュー再生成、320dp画面、保存品質）、Kotlin宣言順309ファイル、Linuxローカルdeploy成功。800×600日本語ライト、360×640英語ダークの一覧と日本語編集ダイアログを実アプリで目視確認（`test-reports/preview-pixel-limit/`）。一覧確認の2プロセスは正常終了。ダイアログ確認の1プロセスは以前からのJVM終了停止を再現し、終了要求・shutdown hookまでのログを確認した後、試験スクリプトが所有JVMのみ回収した。3つの試験PIDの消失を確認。Android・Windows実機未検証（sandbox内adbアクセス不可）。

## 2026-12-01 Spinnerの現在値に応じた幅

- ComposePreferences 3.0.0のSpinnerは右側幅96dp固定、値は最大2行・超過時省略だったため、日本語の「システムに合わせる」が切れていた。共通PreferenceSpinnerで現在値を実フォントで測定し、矢印分を加えた幅を設定する。パネルの実幅の55%を上限として項目名の領域も確保し、狭幅では省略せず折り返す。言語・UI倍率・テーマ・保存形式・サイズ制限の全Spinnerに適用。デザインガイド・README更新。
- Desktop関連試験9件成功（日本語の長い現在値の非省略、広幅1行、狭幅・値切替、既存画面回帰）、Kotlin宣言順310ファイル、Linuxローカルdeploy成功。日本語ダーク・200%（1600×1200）および狭幅360×640の実アプリで「システムに合わせる」が省略されず表示されることを確認（`test-reports/spinner-width/`）。200%の試験は正常終了、狭幅試験は既知のJVM終了停止を再現し、shutdown hookまで到達後に試験所有JVMを回収。試験PIDの消失確認。Android・Windows実機未検証。

## 2026-12-01 標準Preference入力コンポーネントへの移行

- ComposePreferences公式デモ、3.0.0配布ソース、ComposeDialogs 4.0.0ソースを確認し、screen-inputとComposeDialogs coreを追加。プレビュー画素数上限はPreferenceInputNumber<Long>（formatterで16Mi等の略記）、保存品質はPreferenceInputText（空欄を既定値に変換可能）へ移行。dialogスロットに標準DialogInputNumber/DialogInputを指定し、数値キーボード、右揃え、範囲検証、説明、翻訳済みOK／取消を維持。独自NumericPreferenceDialogは廃止。標準コンポーネントのセマンティクスでUI試験を更新。設計判断・PLAN・デザインガイド更新。
- Desktop関連試験8件成功（全保存形式の初期値・範囲検証・取消・空欄の既定値、プレビュー上限の検証・確定・再生成、狭幅、略記、設定部品）、Android計測試験コンパイル成功、Kotlin宣言順310ファイル、OSS情報3製品再生成（Android236・Desktop166・CLI174件、ライセンス欠落0）、Linuxローカルdeploy成功。800×600日本語ライトで画素数・品質の標準ダイアログ、360×640英語ダークで品質ダイアログを目視確認（`test-reports/standard-input/`）。2試験JVMはexit 0、試験PIDの消失確認。Android・Windows実機未検証。

## 2026-12-01 設定UI移行・操作改善のコミット前総合確認

- 直前コミット（6154217）以降の変更をまとめる。設定系画面はComposePreferences 3.0.0を採用し、標準入力ダイアログ・anyColorPicker 2.0.0・可変幅Spinner・現在値16sp・操作アイコンによる区別へ統一。保存設定領域の幅、ファイル名の説明とエラー、アーカイブ操作の説明、一時作業データ更新、ツールバー色、ウィンドウ全体の処理中表示を改善。UIの必須コールバックを非Nullable化し、Desktopの初期化・終了診断ログを追加。関連仕様・設計判断・OSS情報を更新した。
- 総合確認: `xvfb-run -a -s '-screen 0 1280x900x24' ./gradlew --offline --no-daemon :common:desktopTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin :cliJvm:test checkKotlinDeclarationOrder` が成功。共通210件、Desktop112件、Androidホスト37件、CLI6件、計365件すべて合格（失敗・スキップなし）。Android計測試験コンパイル成功、Kotlin宣言順310ファイル、差分の空白エラーなし。直近の実画面確認とローカルdeploy結果は各作業記録を参照。
- 残課題: 直近の標準入力コンポーネントのAndroid実機・Windows実機での動作確認。Desktopの偶発的なJVM終了停止はshutdown hookまで到達するが具体的なnative停止箇所は未特定であり、今後も追加診断が必要。最新の実アプリ確認2回は正常終了。調査用JVMアタッチファイル（.attach_pid*）はGit管理対象外とした。

## 2026-12-01 プレビュー性能計測の準備

- cliJvmにDesktopと同じpreviewPlanを使用する画面幅・高さ・画素数上限、外部Callgrind/perf起動、出力先とrenderer時間計測のオプションを追加。WebP品質90固定、プロファイルファイルの上書き防止、引数のシェル非経由、異常時の子プロセス回収を実装。CLI試験・Kotlin宣言順311ファイル・Fat JARビルド成功。CLI仕様書更新。
- 指定ZIP（PNG14画像、6×6表）を使用し、物理画面3840×2160・既定画素数上限で2861×2160のプレビューを生成。初回renderer所要時間はdebug 6.797秒、シンボル付きrelease 1.633秒。2出力のSHA-256一致。Callgrind関数別計測を開始。perfはOSのperf_event_paranoid=4により利用不可。性能改善はこれから継続する。

## 2026-12-01 プレビュー生成のボトルネック改善・終了判定

- 指定ZIPのCallgrindで、単一サンプラーの画像切替による水平係数の再計算と水平処理済み行の無効化が主因と判明。最大8個の有界LRUサンプラー、透明背景への合成省略、非可逆WebPの標準スレッド設定、小PNGの予算付き並列デコードと近接行先読みを採用。並列は実CPU数以下、Desktop最大8枚/タイル・圧縮入力各64MiB、Android最大4枚/36MiB・32MiB。対象外デコーダーは逐次、ディスク予算・中止・警告・失敗回収を維持。開発用Rustをopt-level=1（デバッグ情報・検査あり）、ホスト試験は0に維持した。
- 同一アーカイブ・画面3840×2160・出力2861×2160の交互3回測定（中央値）で、開発用6.662秒→0.585秒（11.39倍）、release 1.560秒→0.483秒（3.23倍）。全12回WebPバイト一致。native最大RSS中央値は開発91,692→96,580KiB、release88,700→96,248KiB。release Callgrind命令数23,623,469,928→11,394,878,598。残りはPNGロード36.83%、WebPエンコード36.50%、リサイズ18.84%。16並列・追加AVX2試作に改善なし、現在の品質・資源制約を保つ範囲で追加の大幅改善が見込めないと判断。比較の原本、採否、再現方法は `docs/ベンチマーク記録.md` と `test-reports/preview-profile/`。
- Rust workspace 227件成功（既存opt-in4件は未実行）、Clippy・fmt、CLI7件、Kotlin宣言順311ファイル、Android両ABI最適化ビルド、Linux deploy成功。既存出力ジャーナル試験の並列実行時失敗は単独・逐次成功を切り分け、従来のopt-level=0ホスト試験で全件成功を再確認（具体的な原因は未特定）。Pixel 7a/Android 17のJNI・プレビュー・診断36件成功。別PNG16枚の4096×4096描画は512MB指定、全画素照合成功、1.33秒、ピークPSS 99,779KiB、RSS HWM 252,208KiB。cgroup直接値・制限閾値イベントは未観測。試験プロセス・作業領域回収。デプロイ済みCLIの既定rendererで指定ZIPを再生成し基準ハッシュ一致。Windows実機未検証。

- 最終確認としてデプロイ済みrendererを `PICTSUMU_ENGINE_CLI` で指定し、`:cliJvm:test --rerun` を実行。CLI全7件とKotlin宣言順検査が成功。

## 2026-12-01 サムネイルのプレビュー画素数上限

- Desktop・Androidの通常取込みとアーカイブ復元で現在のpreviewMaxPixelsをrenderer要求のmaxPixelsとして渡す。既存コードの固定256×256指定を廃止。RustはExif正立後の元寸法を基準に拡大せず縦横比を維持して面積を制限し、極細画像・1画素上限・整数丸めでも縦×横が上限を超えない。WebP最大辺16383、任意の旧maxWidth/maxHeight要求との互換性を維持し、maxPixels省略時は既定4096×4096。既存サムネイルは設定変更時に再生成しない。
- 実際のUI読込み側にもあった256px・8MiB固定制限を廃止し、WebPの寸法と最大RGBAサイズに基づく共通の構造上限へ変更。元画像のsourceSize情報は縮小されない。IDEA・プロトコル・アプリ/renderer仕様・README更新。
- Rust workspace・Clippy・fmt成功（面積上限、極端な縦横比、従来丸めの試験追加）。Desktop取込み・アーカイブ復元5件成功、Android両ABIビルド、宣言順312ファイル、ローカルdeploy成功。Pixel 7a（Android 17）のAndroidProjectRepositoryTest・AndroidArchiveRestoreTest・ThumbnailLoaderTest計24件成功。512×256元画像が既定設定で縮小されずUIローダーで読めること、8192画素設定で128×64、復元時1画素設定で1×1になることを両OSで確認。Android試験プロセス回収。Windows実機・巨大サムネイルのUI資源消費は今回未検証。

## 2026-12-01 プレビュー画素数上限の既定値を1.5 MPに変更

- 共通DEFAULT_PREVIEW_MAX_PIXELSを1,500,000（SI単位の1.5 MP）に変更。Desktop・Androidのプレビュー、サムネイル、CLIの省略時、Rustのサムネイル要求の省略時に同じ既定値を使用する。保存済みのユーザー設定値は上書きしない。設定一覧では正確な小数1桁も略記できるようにし、既定値を1.5Mと表示する。設定説明・仕様を更新し、旧ベンチマーク再現には明示的に16,777,216を指定する。
- Desktop共通関連17件、Desktop取込み2件、CLI7件、Rust面積上限試験、Kotlin宣言順312ファイル、Linuxローカルdeploy成功。指定ZIPをCLIの新既定値・3840×2160上限で生成し、1409×1064（1,499,176画素）、renderer332ms、正常終了を確認（`test-reports/preview-default-1point5mp/`）。Android・Windows実機は今回未検証。

## 2026-12-01 サムネイルのGPUテクスチャ寸法上限4096px

- rendererのサムネイル最大辺を4096pxに固定。任意のmaxWidth/maxHeightが4096より大きくても上書きできない。Exif正立後の元寸法に同一縮小倍率を適用し、長辺4096px以下に収めた上でmaxPixelsがさらに厳しければ縮小する。元画像・保存プレビューの寸法計算・最終出力の制限は変更しない。Desktop/AndroidのUI読込み側も共通の4096px上限に統一。既存ファイルは書き換えない（上限超過の既存サムネイルは読込み時に拒否）。IDEA・プロトコル・renderer/app仕様更新。
- Rustの長辺制限・面積制限2件、Clippy・fmt、Desktop取り込み/復元5件、Android両ABIビルド、宣言順312ファイル、Linux deploy成功。Pixel 7a / Android 17の取込み・復元・読込み24件成功。両OSで画素数上限20,000,000を指定し、8192×128→4096×64、128×8192→64×4096となり、元寸法を保持しUIローダーで読み込めることを確認。試験所有プロセス終了。Windows実機未検証。

## 2026-12-01 プレビューのGPU寸法・設定値上限

- サムネイルと同じ表示画像の各辺4096px上限をKMPのpreviewPlan、SaveScreen、PreviewRequestKeyに適用。物理画面寸法・元出力寸法・面積上限と同一縮小倍率を使い、辺の制限が最小の場合の浮動小数点誤差による1px欠落も回避。最終保存出力は制限しない。
- プレビュー画素数設定を1〜16,777,216（4096×4096）に制限し、標準入力ダイアログの範囲エラーを日本語・英語で表示。PrefItemLongの任意範囲指定を利用し、上限超過の旧保存値は有効最大値、非正の旧値は既定値として復元する。CLIにも同じ入力検証を適用。IDEA・アプリ/CLI仕様・デザインガイドを更新。
- Desktop共通関連18件、CLI7件、Desktop取り込み2件、Android計測試験コンパイル、Kotlin宣言順312ファイル、Linuxローカルdeploy成功。実アーカイブを8K画面・面積上限16,777,216で生成し、長辺4096pxの制限を確認（`test-reports/preview-edge-4096/`）。試験プロセス正常終了。Android・Windows実機は今回未検証。

## 2026-12-01 画素数上限1の境界確認

- プレビュー計画・Rustサムネイル寸法で、画面/辺上限を別途1にせず、面積上限だけ1にした場合に正方形・横長・縦長・極端に細長い画像が1×1になる回帰試験を追加。CLI試験も3840×2160画面指定で面積上限1を検証するよう変更。
- 共通PreviewPlanTest、CLI CliTest、Rustサムネイル試験、Kotlin宣言順成功。デプロイ済みCLIで指定ZIPを3840×2160・maxPixels=1で生成し、同ZIPのPNG（1199×1312）をrendererにmaxPixels=1のみ指定してサムネイル生成。両WebPの実寸法1×1と正常終了、サムネイル元寸法保持を確認（`test-reports/one-pixel-limit/`）。既存サムネイルの自動再生成は行わない。

## 2026-12-02 最終保存処理のプロファイリングと速度改善

- 指定ZIPの9423×7114出力をCallgrindで分析。PNGは行エンコード包含84.75%、JPEGは背景合成の自己コスト17.84%、WebPはエンコード包含67.56%。PNG圧縮1〜6でフィルタNone/Sub/Upのみ比較、7〜9は従来どおり。省略時6を明示。JPEGの完全不透明/透明の背景合成を簡略化し、Lanczosの正確な再評価に既存水平係数を使用、source-overをインライン化。追加の全画像バッファなし。
- Linux releaseの各3回中央値でPNG 6011→4876ms（18.9%短縮、容量3.9%増）、JPEG 797→627ms（21.3%短縮）、WebP 2935→2807ms（4.4%短縮）。PNG全RGBA一致、JPEG/WebPファイルSHA-256一致。WebPの67MPでのピークRSS約906MiBは既存の課題。比較ログ・詳細はdocs/ベンチマーク記録.mdとtest-reports/save-profile/。
- Rust workspace試験・Clippy・fmt、Android最適化ビルド成功。Pixel 7a / Android 17で512MB指定の4096×4096 PNGのJNI保存・全画素照合成功（16独立入力、1.28秒、PSS 99,818 KiB、RSS HWM 251,208 KiB）。Windows実機・Androidの67MP WebPは未検証。READMEに再現手順、renderer仕様にPNGフィルタ方針を追記。
- Android実機JNI回帰36件も成功。試験プロセス回収確認済み。Rust workspaceは230件合格、4件は既存のopt-in。

## 2026-12-02 Linuxローカルデプロイ

- 現在の作業ツリーで `CARGO_NET_OFFLINE=true ./gradlew --offline --no-daemon deploy checkKotlinDeclarationOrder` 成功。Desktop JARとrendererを更新、CLI JARは内容同一。3成果物のビルド元との内容一致、rendererの実行権限、Kotlin宣言順312ファイルを確認。

## 2026-12-02 Desktop保存成功時の操作ダイアログ直接表示

- DesktopControllerで保存成功のダイアログ用状態と失敗・中止通知を分離。保存進捗モーダルが終了したら、共通の保存結果ダイアログを直接表示する。開く・ファイルコピー・閉じるを維持し、コピー成功はダイアログ内に表示。閉じた後の遅延コピー完了ではダイアログを再表示しない。外部連携失敗時は保存結果を維持する。Androidの既存の保存結果・通知経路は変更しない。
- DesktopControllerTest 16件、SavedImageDialogUiTest・WindowProgressUiTest・SnackbarMessageTest計4件、Kotlin宣言順313ファイル、AndroidデバッグAPKビルド、Linux deploy成功。隔離Xvfbでデプロイ済みappJvmの実保存を実行し、追加操作なしで日本語の保存完了ダイアログが表示されるスクリーンショットを確認（test-reports/save-dialog/desktop-after.png）。試験アプリ正常終了、既存プロジェクトに影響なし。Android実機でのUI操作は今回未実施。

## 2026-12-02 PicTsumuAppのダイアログ分離

- PicTsumuApp内の保存成功、保存権限拒否、エラー、アーカイブ確認、画像保存進捗、アーカイブ進捗の6ダイアログをui/dialog配下の個別Composableファイルに分離。表示条件・状態遷移・コールバック・文字列リソース・レイアウトは維持し、PicTsumuAppには呼出しと画面全体の状態管理を残した。既に分離済みのダイアログは変更なし。
- SavedImageDialogUiTest・WindowProgressUiTest・SnackbarMessageTest計4件、Desktop/AndroidのKotlinコンパイル、Kotlin宣言順319ファイル成功。リファクタリングのみのため実機操作・デプロイは今回未実施。

## 2026-12-02 保存完了ダイアログのプラットフォーム操作と縦配置

- SavedImageDialogとPicTsumuAppに非nullableの`@Composable ColumnScope.() -> Unit`操作スロットを設け、従来の開く・共有・コピー用の個別コールバックと表示フラグ・クリップボードフラグを廃止。appJvmは開く・ファイルをコピー、appAndroidは開く・共有のComposableを指定する。共通側は結果、操作結果、閉じるを担当し、共通SavedImageActionButtonで全幅・縦並びに統一する。新規依存なし。
- SavedImageDialogUiTest 2件（800×600、320×480の任意操作・長いパス・縦配置・コールバック）とWindowProgressUiTest 1件、Desktop/Android Kotlinコンパイル、宣言順319ファイル成功。Linux deploy成功。隔離Xvfbで実保存・日本語の縦並びダイアログを目視確認（test-reports/saved-image-actions/desktop-after.png）、試験アプリ正常終了。Android実機UIは未検証。

## 2026-12-02 Desktop保存後のファイルパスコピー

- appJvm固有の保存操作に「ファイルパスをコピー」を追加。従来のファイルコピーはjavaFileListFlavorを維持し、新操作は保存した実ファイルの正規化済み絶対パスをStringSelectionでコピーする。日本語・英語のボタン、成功・失敗メッセージを追加。コピー処理の結果通知は共通化し、Androidの操作は変更なし。
- DesktopFileClipboardTest 2件、DesktopControllerTest 16件、SavedImageDialogUiTest 2件、Kotlin宣言順319ファイル、Linux deploy成功。隔離Xvfbで実保存後にパスコピーをクリックし、xclipでクリップボードの実際の絶対パスとの完全一致、4ボタンの縦配置と成功メッセージを確認（test-reports/copy-saved-path/desktop-copied.png）。試験アプリ正常終了、Windows実機は未検証。

## 2026-12-02 Material 3タブAPIの非推奨警告解消

- PicTsumuAppの旧TabRow/ScrollableTabRowをSecondaryTabRow/SecondaryScrollableTabRowへ置換。旧APIと同じ全幅選択インジケーターとprimary系のコンテナ・コンテンツ色を明示し、500dp上限、狭幅時の横スクロール、タブ順序・選択状態を維持する。
- NavigationTabsUiTest 3件（160dpのスクロール分岐を追加、320dpと800dpを維持）とWindowProgressUiTest 1件成功。Desktop・Android Kotlinコンパイル、宣言順319ファイル成功。対象の非推奨警告が出ないことを確認。実機操作・デプロイは今回未実施。

## 2026-12-02 保存失敗履歴の自動記録確認

- ErrorDialogの「保存失敗履歴」は閲覧の導線であり、保存操作の失敗はDesktopControllerのcatchとAndroidSaveServiceのrecordSaveFailureで画面通知以前にRoom DBへ自動登録されることを確認。ユーザー中止は履歴登録対象外。保存以外のエラーは保存失敗履歴の対象外。実装変更なし。
- DesktopFailureHistoryTest・DesktopSaveFailureRaceTest・DesktopSaveCancelTest計4件、AndroidSaveJobStateTest・AndroidSaveFailureLoggingTest計12件のホスト試験成功。Android実機は今回未実施。

## 2026-12-02 失敗履歴の表示ラベル変更

- 共通のfailure_historyリソースを英語「Failure History」、日本語「失敗履歴」に変更。履歴を保存する操作との誤解を避ける。記録対象（保存処理の失敗）・自動登録・DBスキーマは変更なし。両言語のXML構文とリソース値を確認。
- LinuxローカルdeployとAndroid Kotlinコンパイル成功。

- SaveState.Failedは直前の保存失敗結果でありbusyとは別。DesktopのsaveとAndroidSaveJob.startはFailedを拒否せず、他の開始条件を満たせばRunningへ遷移できる。failureHistoryAvailableは直前の失敗通知に履歴への導線を出す条件で、DBの記録や設定タブからの閲覧可否を表さないことをコードで確認。

## 2026-12-02 ErrorDialog引数名の変更

- ErrorDialogのshowFailureHistoryをisSaveErrorにリネームし、呼出し側を更新。判定・表示の挙動とSettingsScreenのshowFailureHistoryは変更しない。
- 共通Desktop・Androidコンパイル、Kotlin宣言順319ファイル成功。

## 2026-12-02 ダイアログの表示条件を各Composableへ移動

- PicTsumuAppで個別ダイアログを囲んでいたif/whenを廃止し、保存結果・権限拒否・エラー・履歴・アーカイブ確認・OSS情報・各進捗ダイアログが引数から自身の表示可否を判断し、非表示の場合に早期returnする形に整理。横断状態とイベントはアプリ側が保持し、進捗はWindowProgressKindで従来どおり保存→画像取込み→アーカイブの排他優先順位を決定、タブ無効化と共有する。非表示時にロードやrememberを開始しない。
- 表示・非表示・OSS再読込・複数進捗の優先順位の試験を追加/更新。Desktop/Androidコンパイル、宣言順320ファイル成功。既存の操作・レイアウトは変更せず、実機・デプロイは今回未実施。

## 2026-12-02 Desktopウィンドウ位置・サイズの記憶と安全な復元

- appJvmのDesktopWindowPreferencesを追加。専用設定ストアdesktop-windowに位置・通常時サイズ・最大化状態をAWT/Compose論理画面座標で保存する。WindowStateを監視し250ms間引きで記録、通常終了時に最後の状態を永続化。最小化時の座標を無視し、最大化時に通常時のサイズを上書きしない。
- 起動時に画面ごとのタスクバー等を除く作業領域を取得し、保存矩形との重なりが最大の画面を選び、幅・高さ・位置を補正して全体を収める。重なりがない場合は主画面中央、不正または欠損値は800×600を作業領域内で中央配置。負座標のモニターも対応。
- DesktopWindowPreferencesTest 6件、DesktopPrefStoreTest 4件、Kotlin宣言順322ファイル、Linux deploy成功。隔離Xvfbで実ウィンドウ移動・変更中の永続化・終了直前のサイズ変更・同一画面での再起動・640×480への解像度縮小・完全画面外座標・200% UI倍率（1280×900物理、640×450論理）を確認、全5試験プロセス正常終了。最大化状態・複数モニターとタスクバーの境界は自動試験で確認し、ウィンドウマネージャー付き実環境・Windows実機では未検証。

## 2026-12-02 新しい画像の既定値ダイアログの体裁

- ツールバーボタン文言は維持し、ダイアログ専用タイトル「新しい画像の既定値」/「Defaults for new images」を追加。画像サイズ制限の設定行をダイアログに埋め込む際のPreferencePanel背景をTransparentにして親背景と統一。通常の設定タブの背景は従来どおり。共通サイズ制限部品を使う他のダイアログも同じ背景統一のみを適用。
- NewImageDefaultsUiTest・ScrollIndicatorUiTest・SettingsSectionsUiTest計8件成功（ライト/ダークの背景画素照合含む）、Desktop/Androidコンパイル、宣言順322ファイル、Linux deploy成功。隔離Xvfbのライト・ダーク画面を目視確認。初回のXvfb GLコンテキストエラー環境で終了待機がタイムアウトし試験所有プロセスを回収、ソフトウェア描画での再試行は両方正常終了。Android実機UIは今回未検証。

## 2026-12-02 セル設定ダイアログの外周スクロールインジケーター

- セル設定と新しい画像の既定値で共通のScrollableSettingsDialogを使用。Material 3のBasicAlertDialogと標準配色・形状・文字体裁を維持し、本文スクロール領域をダイアログ全幅、入力欄の左右余白をコンテンツ内24dpとした。非操作型縦インジケーターを外周から2dp内側に重ねる。タイトルとOK/キャンセルは固定。その他のダイアログは変更しない。
- ScrollIndicatorUiTest 4件、NewImageDefaultsUiTest 2件成功（ライト/ダークで外周の描画画素、本文の幅・余白、固定ボタン、既存ドラッグを確認）、Desktop/Androidコンパイル、宣言順323ファイル、Linux deploy成功。隔離Xvfbで画像入りセルを操作し、ダークテーマで実表示を目視確認（test-reports/cell-dialog-scrollbar/desktop-settings.png）。試験プロセス正常終了。Android実機UIは未検証。

## 2026-12-04 空セル交換とDesktopの複数画像ドロップ

- 表UIの交換先を空セルにも拡張。画像入りセル同士では画像・元寸法・警告だけを交換し、設定・結合範囲を維持する。空セルには個別設定が存在しないため移動元画像の設定を引き継ぎ、結合の解除位置と表の最小矩形を正規化する。表外の交換先は追加しない。
- Desktop D&Dを1〜1000ファイルの順序付きコピーに拡張。2〜5枚は横一列、6枚以上は折返し列数を入力（既定5、1〜枚数）。入力に応じた列・行数を表示し、複数画像のセット先矩形に結合セルがあればコピー前に拒否。単一画像は結合セルの代表位置への配置・置換が可能。実際に置換する画像数を確認し、空セルは確認不要。既存セル設定を維持、新規セルは既定値。日本語・英語リソースと仕様更新。
- TableDropPlacementで画像数・表寸法・結合・セット先を事前検査。既存取込みの逐次コピー・サムネイル生成処理を共通化し、全ファイルの準備後に表を一括拡張・置換して1リビジョンで確定。失敗・中止前の表と既存画像を保持し、未確定管理コピーを回収。元ファイルは変更しない。
- 関連自動試験59件、Android Kotlinコンパイル、Kotlin宣言順328ファイル、Linux deploy成功。Xvfbの別ウィンドウで3枚横配置、10枚3列4行の順序、単一置換取消、複数置換確認、結合矩形拒否、画像入り/空結合セルへの単一コピー、移動・転送失敗・処理中拒否、右辺追加、終了時中止を確認（test-reports/batch-drop/xvfb-complete.log）。四辺追加はモデル試験で確認。Windows実機・Ubuntuの実ファイルマネージャーは未検証。
- 最終デプロイでも同じXvfb試験を再実行し、終了中止後に管理ファイル集合が確定済み画像とそのサムネイルだけに一致することを確認（test-reports/batch-drop/xvfb-final.log）。試験プロセス正常終了・回収済み。

## 2026-12-04 複数画像ドロップの中断時の確定

- ユーザー指示により、中断はロールバックではなく完了済み画像の保持に変更。コピー・サムネイルが完成した先頭画像だけを当初の配置計画に従って一括確定する。未処理セルの既存画像、元ファイルを保持し、処理途中の管理ファイルのみ回収。表は完成分に必要な最小矩形へ正規化し、通常の取込み失敗は従来どおり表を保持する。
- TableDropPlacementTest・DesktopBatchDropTest・DesktopControllerTest と Kotlin 宣言順検査が成功。初回の試験では削除済み管理ファイル名の再利用を考慮していない検査が失敗したため、直前の置換対象パスを検査するよう訂正して再試験した。実画面での複数画像の途中中断と再デプロイは未実施。
- 中断仕様のLinux配布物を再デプロイし、隔離Xvfbのウィンドウ間D&D試験を更新・再実行。10枚の折返し、上書き確認と結合セル、右辺追加に加え、2枚ドロップの2枚目サムネイル処理を停止してアプリを通常終了。1枚目のみ表へ確定し、既存セルと元画像を保持、未確定コピーを回収することを確認（test-reports/batch-drop/xvfb-interruption.log）。アプリ・子プロセス終了を確認。WindowsおよびUbuntu実ファイルマネージャーは未検証。

## 2026-12-05 結合セルからの単一画像移動

- 単一画像入り論理セルの移動を結合範囲の平行移動から分離し、通常セル・結合セル・表外の指定座標だけに画像を置く。元の結合は空の結合として残し、移動先の結合も維持。上書き確認対象は指定先画像のみ。複数論理セルの範囲移動は従来どおり。
- 空セルBに移動したとき右隣Cを保持して確認ダイアログを出さない共通モデル・Desktop Compose UI回帰試験を追加。Android MergedMoveUiTestも指定先だけの上書きに更新。モデル12、Compose UI6、Desktop repository17試験成功、Android計測試験コンパイル、Kotlin宣言順328ファイル、Linux deploy成功。Android実機の画面試験は未実施。

## 2026-12-05 表のPan/Rect操作切替

- 共通表UIの右下（スクロール領域外側のオーバーレイ）に48dp×2のフロートバーを追加。DragControl.Pan/Rectのenumで排他的に選択し、Material Symbols Outlinedのpan_tool・select図柄を使用。背景alpha 0.3、アイコンalpha 1、選択中はprimaryと輪郭、翻訳された読み上げ名・選択状態を指定。Panは従来のドラッグ／長押し／ピンチを維持。移動・交換先選択中は一時Panでバーを無効化。
- Rectはマウス左ボタン・単指のドラッグを初期パスで取得し、スクロールや長押しによる誤操作を抑止。ドラッグ中は矩形を描画、終了時は実測LazyColumn座標と横スクロール・セル倍率からセル矩形を取得。通常セルおよび矩形に完全に含む結合セルだけを一括反転して複数選択状態に入り、部分的な結合セルは既存の選択を維持する。対象なし・中断・複数指では確定しない。
- 関連26試験成功（マウス・タッチ独立試験、結合セル部分/全体、反転・解除、長押し抑制、既存Pan・中央寄せ・スクロール表示）。初回は同一Composeテストでマウスからタッチへ切り替えた際の入力注入例外が発生したため独立ケースに分離。Android Kotlinコンパイル、Kotlin宣言順333ファイル、Linux deploy成功。Xvfbで800×600英語ライトと440×520日本語ダークの実ウィンドウを撮影し、バー・ドラッグ矩形・2セル選択を目視確認（test-reports/rect-control/）。試験アプリ正常終了、残留なし。Android実機でのジェスチャー未検証。

## 2026-12-05 矩形選択の結合セル交差判定

- 結合セルも通常セルと同じ論理セルとして扱い、矩形が一部にかかるだけで全構成座標を一括選択・反転するよう変更。代表セルに触れない場合も対象とし、複数座標に交差しても一度だけ反転する。空矩形は無視する。
- 共通モデルとマウス・タッチのCompose試験で部分交差から選択・解除、通常セルとの混在、論理セル選択数を検証。関連16試験、Androidコンパイル、Kotlin宣言順333ファイル、Linux deploy成功。Xvfbの実ウィンドウ英語ライト・日本語ダークで2通常セルと結合セルの計3個選択を目視確認（test-reports/rect-intersection/）。正常終了・残留なし。Android実機未検証。

## 2026-12-05 複数画像ドロップ時の結合解除確認

- 配置矩形と重なる結合セルがある場合の無条件エラーを解除確認（「セット先の結合セルは解除されます。よろしいですか？」）へ変更。折返し指定→結合解除確認→実際の置換画像数の確認の順で、どちらかを取消すると表・画像を変更しない。
- 通常の結合解除と同じ復元位置への画像移動を正規化前に行い、置換対象を正確に算出する。復元位置がセット先外なら画像を保持し、既存セル設定も維持。全件完了時は確認済み矩形の結合を解除し、中断時は完成済み配置先に重なる結合のみ解除して未処理の結合・画像を保持。単一画像は従来どおり結合を維持する。
- 関連自動試験27件、Androidコンパイル、Kotlin宣言順333ファイル、Linux deploy成功。Xvfbで実ウィンドウ間ドロップ（解除確認取消、解除承認後の置換確認取消、6枚3列2行の折返し入力、結合解除と5枚上書き、無関係な結合と元画像保持、終了中断）を検証。初回は確認ダイアログの幅に合わせていないクリック座標で失敗し、修正して再試験成功（test-reports/batch-drop/xvfb-unmerge-rerun.log）。正常終了・試験プロセス残留なし。Windows実機および実ファイルマネージャー未検証。

## 2026-12-05 選択範囲の画像交換（計画検討）

- 現行の単一画像交換を調査。複数選択のmoreメニューから、選択したセルの相対配置を保つ同形の対象範囲との画像交換に拡張する案を検討。飛び地、空セルの設定、重複範囲、結合形状、表外と候補表示、両プラットフォームの一括永続化が主要な仕様判断。変更・試験はまだ行わず、提案として扱う。

## 2026-12-05 複数セルの画像交換

- 選択中ツールバーのmoreメニューに単一・複数論理セルの「交換」を用意。選択範囲の外接矩形左上を基準に相対座標を維持して交換し、飛び地の隙間は対象外。実セル集合が重複する候補、表外、結合の位置・形状不一致は拒否（単一論理セルは従来どおり異形結合も可）。空セルを含む交換、画像入りセルの固定設定、空セルへの設定引継ぎ、結合解除位置を維持する。
- TableSwapSelectionで結合の索引と候補キャッシュを共有し、候補のlocation_onだけを表示。ホバー／タッチ押下中に実際の交換先の論理セルをtertiaryで強調し、クリックで即座に交換。モデルのprepareSwapで元スナップショットから同時交換し、Desktop／Android repositoryで一括保存。画像・サムネイルのコピー・削除は行わない。
- モデル、Compose UI、Desktop repositoryおよび既存の関連51試験成功。Android本体・計測試験コンパイル、Kotlin宣言順335ファイル、Linux deploy成功。Xvfb実ウィンドウのmoreメニュー、有効候補のみ表示、飛び地のホバー範囲、交換結果、表永続化と全管理ファイル保持を確認（test-reports/range-swap/、test-reports/range-swap-visual.log）。試験正常終了・残留なし。Android実機試験は未実施。

## 2026-12-05 共通画面配色 AppColors

- ユーザーが定義したAppColorsLight／AppColorsDarkの色値を保持し、Material 3の全ColorScheme役割と独自UIの色参照を同じファイルに集約。LocalAppColorsとappColors()を定義し、PicTsumuAppはAppColorsを必須引数に受け取って供給する。Desktop・Androidの入口で設定／OSテーマから配色を選択し、読込み中・終了待機、Androidシステムバーの前景にも反映。
- 表・保存ツールバー、選択枠・移動先・フォーカス、ドラッグ切替、プレビュー市松模様、スクロールインジケーター、エラー・ダイアログ、設定行などの独自色を共通定義に移行。固定ベクターのマスクと透明定数も同ファイルに置く。入力ARGB・画像の画素・ランチャー素材はテーマとは独立させる。
- Desktop関連UI試験61件成功（両テーマのツールバーの背景・前景、スクロールインジケーター、動的テーマ切替と市松模様を含む）。初回は保存ツールバーの試験に旧色の期待値が残っていたため修正して再試験。Android本体・計測試験コンパイル、Kotlin宣言順337ファイル、Linux deploy成功。Android・Desktopの既存透明プレビュー試験の期待色も更新（Android実機と既存Desktop統合スクリプト自体は未実行）。
- 最終デプロイの隔離Xvfbで英語ライト800×600、日本語ダーク440×520の実ウィンドウを目視確認。通常・選択・矩形ドラッグ、保存プレビュー、設定、OSSダイアログを撮影し、透明部に指定された両テーマの市松色がそれぞれ描画されることを画素検査した（test-reports/app-colors/、test-reports/app-colors-visual-final.log）。試験アプリ正常終了・残留なし。

## 2026-12-05 Material Symbols の素材定義を復元

- ユーザー指示により、iconサブパッケージの17アイコンのAppColors参照を除去し、元のSolidColor(Color.Black)とimportを復元。追跡済み15ファイルに差分がないことを確認し、新規PanToolIcon・SelectIconも同様に復元。使用側のtintと画面配色は維持する。AppColorsの不要なiconPathColorを削除し、scrimには従来と同じ黒を直接指定。デザインガイドへ素材定義を維持する方針を記載。
- 関連Desktop UI試験、Androidコンパイル、Kotlin宣言順337ファイルの検査成功。表示色・図柄は変化しないため実画面の再撮影・再デプロイは行わない。

## 2026-12-05 透明色の参照をAppColorsへ移動

- トップレベルのtransparentColorをAppColorsのcompanion objectのtransparentへ移動。参照2箇所を更新し、透明度とテーマ非依存性を維持。関連Desktop UI試験、Android共通コードコンパイル、Kotlin宣言順検査成功。

## 2026-12-05 AppTheme関数の分離

- AppColorsThemeをui/theme/AppTheme.ktへ移動してAppThemeに改名。本番・試験の呼出しを更新し、同名設定enumと共用する試験ではAppThemePreferenceとしてimportする。配色・テーマ適用の挙動は維持。関連Desktop UI試験、Desktop／Androidコンパイル、Kotlin宣言順検査が成功。

## 2026-12-05 アクセント色と選択色の分離

- 通常操作のアクセントをアンバー系（ライト #783C00、ダーク #FFBB73）に変更し、緑系の表セル選択、青系の移動・交換先、赤系のエラーは既存色を維持。Material 3のprimary／secondaryと各container・fixed色も専用のアンバー系に統一。通常文字とメイン背景のコントラスト比はライト8.59、ダーク12.61、通常ツールバー背景では5.57／6.42（sRGB計算）。
- 関連Desktop UI試験8件、Androidコンパイル、Kotlin宣言順検査、Linux deploy成功。隔離Xvfbの英語ライト・日本語ダーク実画面で選択ツールバーとタブの色が分離したことを目視確認（test-reports/accent-separate/）。試験正常終了・残留なし。Android実画面未検証。

## 2026-12-05 逆背景用アクセント色をテーマごとに独立定義

- AppColorsにfgInverseAccentを追加し、各実装で独立した色値を指定。Material 3のinversePrimaryはレシーバのfgInverseAccentのみを参照し、別のテーマを直接参照しない。既存のライト・ダークの表示色は不変。AppColorsTest、Android共通コードコンパイル、Kotlin宣言順検査成功。

## 2026-12-05 シックテーマ追加

- AppTheme.ChicとAppColorsChicを追加。チャコールの背景、低彩度のゴールド（通常操作）、セージ（選択）、ブルーグレー（対象）、ローズ（エラー）を採用し、通常文字は明るいニュートラル色とする。システム・ライト・ダークの既存の値は維持。日英の設定Spinnerから選択し即時反映・保存し、Androidシステムバーは暗色テーマとして処理する。Material 3のFixed色も各テーマが独立して定義するよう変更し、既存ライト・ダークのFixed値は維持した。
- 設定選択と復元、3配色のCompositionLocal／Material色／市松模様、ツールバー、スクロールインジケーターを含むDesktop・共通70試験成功。Android本体・計測試験コンパイル、Kotlin宣言順338ファイル、Linux deploy成功。sRGB計算上のシックのメイン文字と背景は12.22:1、アクセント7.77:1、エラー文字と背景5.28:1。Android実画面未検証。
- 隔離Xvfbで英語800×600・日本語440×520のシック設定から起動し、表選択、保存プレビュー、設定、OSSダイアログを目視確認（test-reports/chic-theme/、test-reports/chic-theme-visual.log）。両試験プロセス正常終了、残留なし。

## 2026-12-05 表内・外周の操作アイコンを中立色に統一

- 表内の空セル・結合セルおよび四辺のadd_box、crop_free、cell_merge、location_onの表示色をテーマのfgMainに統一し、無効時はfgMutedのalpha 0.38。セル選択枠・対象強調、ドラッグモードバー、画像素材と操作は維持。TableScreenとMergedTableCellで共通の色選択関数を使用する。
- 全3テーマの通常・選択・移動先の図柄中央の画素を確認する回帰試験を追加し、関連15件成功。初回生成リソースのcollector欠落は共通アクセサ再生成で修復し、画素比較はアンチエイリアスによる差を許容した。Androidコンパイル、Kotlin宣言順検査、Linux deploy成功。
- 隔離Xvfbでライト・ダーク・シックの通常の空セルと四辺、選択中の図柄を目視確認（test-reports/cell-neutral/）。試験正常終了・残留なし。Android実画面未検証。

## 2026-12-05 表のドラッグモードをアプリ設定に保存

- DragControl enumをprefパッケージに移動し、AppPref.dragControl（既定Pan、未知値もPan）として既存のプラットフォーム別設定ストアに追加。PicTsumuAppがFlowを監視し、TableScreenへ値と非nullableの更新コールバックを渡す。タブ切替・次回起動時に復元する。移動・交換先選択中の一時的なPanは設定に書き込まない。アーカイブの復元対象にも含めない。
- AppPrefの既定・復元・未知値・アーカイブ保持、Composeの選択・タブ切替・一時Pan・再構成、Desktop PrefStoreを含む22試験成功。Android本体・計測試験コンパイル、Kotlin宣言順339ファイル、Linux deploy成功。Android実機未検証。
- 隔離Xvfbで初回Pan→Rect選択→正常終了→再起動Rect→Pan選択→正常終了→再起動Panの3プロセスを検査し、ボタンの選択色画素と実設定JSONが期待どおりであることを確認。初回スクリプトのPillow import漏れを修正して再実行成功（test-reports/drag-pref/、test-reports/drag-pref-visual-rerun.log）。全試験プロセス回収済み・残留なし。

## 2026-12-05 移動・交換先の表拡張

- 見出しを「目的地の左上を選択」／「Select top-left of destination」に変更。移動・交換とも表内のアンカーから右・下にはみ出す選択範囲を許可し、結果を最小矩形へ正規化。交換も四辺から指定可能にし、外周の上・左は従来の移動と同様に選択範囲全体が表外に接する位置へ置く。
- 交換の表外部分は空の論理セルとして扱い、画像と設定を持ち出せる。複数選択の結合範囲が完全に新領域に入る場合は同形の結合を追加するが、既存の異形結合・通常セルとの不一致と実セル重複は拒否する。候補キャッシュを四辺へ拡張し、表外を安全に索引し、最小矩形で1024列・行の上限を検証。選択が表の半数を超える場合も交換できる。移動の上書き確認、飛び地、交換時の既存セル描画設定、管理画像の参照保持を維持。
- 共通モデル・Compose UI39件、Desktop repository18件成功。Android本体・計測試験コンパイル、Kotlin宣言順339ファイル、Linux deploy成功。寸法上限の初回試験は空になった外周が正規化されることを考慮したデータに修正して再試験した。Android実機未検証。
- 隔離Xvfbで飛び地選択から6列目を選ぶ実交換・移動を検証。交換は8列へ拡張・全管理画像保持、移動は上書き確認後に7列へ正規化・上書き対象だけを回収した。両処理のproject.jsonを検査。移動試験の初回は確認ボタンの座標が誤っていたため実測位置に修正し再実行成功（test-reports/destination-expansion/、test-reports/destination-move/、各visualログ）。最終試験正常終了、全試験プロセス残留なし。

## 2026-12-05 DragControlバーの背景を不透明化

- 表の右下の切替バーは背面画像が透けないよう、通常・選択とも背景alphaを0.3から1へ変更。アイコンはfgMain、選択状態はfgSelectionの枠とbgSelectionの背景で識別する。クリック、長押し・矩形選択、設定保存は変更しない。
- 3テーマ・4種類の背面色・2選択状態の描画画素を検査し、関連8試験、Androidコンパイル、Kotlin宣言順検査、Linux deploy成功。初回はクリックのリップルを含んだ画素を計測したため、静止時の状態変更に分離して再試験した。
- 隔離Xvfbの狭幅3テーマで高彩度のチェック画像36枚を配置し、背面画像の上にバーがある状態でPan/Rectを目視確認（test-reports/drag-bar-opaque/）。初回スクリプトの変数名衝突を修正して再実行成功（test-reports/drag-bar-opaque-visual-rerun.log）。試験プロセス回収済み、Android実画面未検証。

## 2026-12-05 目的地見出しの文言補足

- 日本語の移動・交換先選択見出しに、指定どおり括弧内のdestinationを含めて「目的地(destination)の左上を選択」とした。英語は従来のSelect top-left of destinationを維持。関連UI試験、Androidコンパイル、宣言順検査、Linux deploy成功。デプロイ済みJAR内の日英リソースの値も照合。

## 2026-12-05 目的地見出しの日英分離

- ユーザー訂正に従って日本語は「目的地の左上を選択」、英語は「Select top-left of destination」に分離。関連UI試験、Androidコンパイル、宣言順検査、Linux deploy成功。配布物の両リソースを照合。

## 2026-12-05 CLI薄型配布物の依存JAR名衝突を修正

- 現行Gradle 9.9.3で:cliJvm:distTarの失敗を再現。ComposePreferences 3.0.0とComposeDialogs 4.0.0がlist-jvm.jar、input-jvm.jar、core-jvm.jarをそれぞれ別の内容で配布するため、Applicationプラグインがlib/へ平坦にコピーする際に衝突していた。
- 同名の依存JARだけをコンポーネント座標付きの名前に変更し、Tar・Zip・installDistおよびLinux／WindowsのstartScriptsに同一の名前を適用する。依存をEXCLUDEせず全件保持する。既存Fat JAR、renderer配布方式、Gradle wrapper／依存バージョンは変更しない。
- :cliJvm:build・installDist・Kotlin宣言順検査成功。衝突した6JARの元ファイルと配布物のSHA-256一致を確認。tests/integration/cli_distribution.pyでTar・Zip・installDistの89 JARずつ、両起動スクリプトの全クラスパス、Linuxでの各--helpと実rendererによる同一PNG出力を検査した（test-reports/cli-distribution.log）。起動したプロセスはすべて正常終了。Windows起動自体は未検証。

## 2026-12-05 作業ツリーの総括とコミット

- 直前コミット72fb35f以降の変更をまとめる。プレビュー・保存のプロファイリングとRust高速化、プレビュー／サムネイルの1.5 MP・各辺4096制限、Desktop保存結果／ウィンドウ復元・ダイアログ分離、複数画像ドロップと中断・結合解除確認、単一／範囲移動・交換と表拡張、Pan/Rect選択と設定保存・不透明バー、AppColorsの共通化とライト／ダーク／シック、CLI薄型配布物の同名JAR衝突修正を収録する。既存のGradle wrapper 9.9.1→9.9.3変更も含める。
- ComposePreferenceの再選定を調査。zhanghai版2.2.0を次期候補とし、現行の右側値表示・検証付き数値ダイアログなどを維持できることを条件にする（docs/decisions/0005-compose-preference-ui.md）。今回は移行未実施。
- 最終総合検証：Gradle 9.9.3で `./gradlew --continue :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:build :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin :cliJvm:installDist checkKotlinDeclarationOrder` 成功。共通Desktop256件・共通Androidホスト108件・Desktop122件・CLI7件・Androidホスト37件、計530件合格（失敗・スキップなし）。初回Desktop試験のログ日時の期待値を既存実装のミリ秒付き書式に更新して再試験成功。宣言順339ファイル、Android計測試験コンパイル、CLIのTar・Zip・installDist成功。ログ /tmp/pictsumu-precommit-gradle2.log。
- Rust workspace `cargo test --manifest-path renderer/Cargo.toml --workspace --locked` 230件合格・失敗なし、既存opt-in4件は未実行。cargo fmt --all --check成功（/tmp/pictsumu-precommit-rust.log）。直近のLinux実画面・性能測定・配布物の確認は個別記録参照。最新のAndroid実機・Windows実機でのUI回帰試験は未実施。

## 2026-12-05 zhanghai ComposePreference 移行試作（検証完了）

- `zhanghaiPreference` ブランチで 2.2.0 の公開ソース・Desktop依存解決を確認。既存のKotlin 2.4.21、Compose Resources 1.12.2、Material3 1.9.0を維持できた。
- 共通設定行とスイッチをzhanghai版に置換し、右側の現在値付きドロップダウンおよび入力検証付き数値編集を共通部品に集約。MFlisarの直接依存を除去し、anyColorPicker・設定モデルは保持。
- 初回試験はAndroid計測試験コンパイル・Kotlin宣言順339ファイル成功、Desktop関連9件中8件成功。狭幅を含むスピナー検証でタイトルの表示領域に問題があり、改善・再試験中。
- スピナーのタイトルに利用可能幅を明示して修正後、共通Desktop 256件・Androidホスト108件・Desktopホスト122件・CLI7件・Androidホスト37件の計530件成功。CLI配布とLinuxローカルdeploy成功。
- OSS情報を再生成（Android 189件・Desktop 134件・CLI 142件、ライセンス欠落0、生成テスト2件成功）。3製品ともzhanghaiを収録し、MFlisar関連を除外。
- Linux実画面を800×800英語ライト・320×640日本語ダーク・800×700日本語シックで撮影した。設定の説明と右側の現在値の間隔を追加し、再検証する。試験アプリ3回とも通常終了。
- Android 17 Pixel 7a の初回計測試験は12件中11件成功。ファイル名字幕の全文に対し旧試験が部分文字列を完全一致で検索していたため、その検索を部分一致かつクリック可能な行に修正。残りの試験内容は変更せず再実行中。
- 再撮影（英語ライト・日本語ダーク・シック）で現在値と説明の間隔、正しい現在値のハイライト、プレビュー画素数ダイアログの右揃え生の値を目視確認。試験アプリ3回とも通常終了。再計測でファイル名試験は成功したが、セル既定値試験のActivity再作成直後の状態待機に1回タイムアウト。
- OSS依存のバージョン差分を確認し、zhanghaiが使わない独自永続化APIのために要求するLifecycleベータ版を除外。Android既存依存の版変更なし、Desktop/CLIはMFlisar除去に伴うatomicfuの0.33.0→0.28.0のみ。既存Lifecycle 2.9.6を維持できたことを再生成したOSS一覧で確認し、回帰試験中。
- 最終のLifecycle安定版構成で全ホスト530件、Pixel 7a Android 17計測12件、Kotlin宣言順340ファイルが成功。CLI install/TAR/ZIPはいずれも73個のJARと両OS起動スクリプトが一致し、Linuxで同一PNG出力を確認。ローカルdeploy成功。
- 最終配布版で320px幅の日本語システムテーマ名の折返し、200%表示の完全な現在値を目視確認。試験用Desktopアプリは全て通常終了。Androidはホーム画面に戻り試験プロセス非残留。懸案事項は解決できたためzhanghai採用を推奨、mainへの統合は未実施。Windows実機・読み上げソフト・キーボード操作網羅は未試験。詳細は設計判断0005を参照。

## 2026-12-05 CLI配布の同名JAR回避処理の廃止試験

- zhanghaiPreferenceブランチで、MFlisar移行前に必要だった座標付きJAR改名、ステージングおよびstartScripts・distributionsの独自設定を除去。Gradle 9.9.3標準のApplication配布に戻した。
- `./gradlew :cliJvm:clean :cliJvm:build :cliJvm:installDist` 成功。CLI試験7件、標準startScripts・distTar・distZip・installDist成功。配布試験はステージング済みJARではなく、Gradle runtimeClasspathで実際に解決した元JARを直接SHA-256照合する方式に変更した。
- `python3 tests/integration/cli_distribution.py` 成功。元の名前で73 JARすべて一意（アプリ本体を含む）。install/TAR/ZIPそれぞれで全JARの名前とSHA-256が一致、重複アーカイブエントリーなし、Linux/Windowsのランチャーが全JARを参照。Linuxで3種の起動と実rendererによるPNGの完全一致を検証し、全試験プロセスは終了した。Windows上のランチャー実行は未検証。現行依存では独自改名が不要と判断し、除去を維持する。今後の同名衝突はGradle標準のビルド失敗と配布照合試験で検出し、黙って除外しない。

## 2026-12-05 zhanghai版の採用

- 移行試作およびCLI同名JAR回避の廃止試験に合格したため、ユーザー指示に従いzhanghaiPreferenceブランチの変更をコミットしmainへ統合する。試作ブランチは統合後に削除する。

## 2026-12-05 スクロール付き設定ダイアログの共通化

- ScrollableSettingsDialogのtitle・dismissButton・confirmButtonを廃止。スクロール内容は呼出し側が見出しを配置し、固定の操作領域はnullableな `footer: (@Composable FlowRowScope.() -> Unit)?` で指定する。nullではFlowRowと固定余白を構成しない。スクロール領域の余白は中身に持たせ、ダイアログ外周のインジケーターを維持する。
- セル設定・新しい画像の既定値（編集と既存画像への適用確認）・全体レイアウト・一括セル設定を同じ共通ダイアログへ統合。設定値の検証・適用・取消・処理中無効・サムネイルのピンチ操作は維持。
- Desktop共通関連10件に加え全257件、Androidホスト108件、宣言順340ファイル、Android計測試験コンパイル、Pixel 7a Android 17のCellDefaultsUiTest 1件成功。新規試験で4種類のタイトルの移動・フッター位置不変・外周スクロール領域・footer=null時に固定領域なし・適用確認の3ボタンを確認。
- Desktop JARを生成し、隔離環境で英語ライト800×650・日本語ダーク380×420の既定値および全体レイアウトダイアログを撮影。スクロール時に見出しが領域外へ移り確定・取消ボタンが下端に固定されることを目視確認。画像はtest-reports/scrollable-settings-dialog/。Desktop試験プロセスは両方通常終了、Androidはホーム画面へ戻り試験プロセスが残っていないことを確認。Windows実機は未検証。

## 2026-12-05 出力ファイル名の拡張子マクロ

- OutputName に `${ext}`（png/jpg/webp）と `${EXT}`（PNG/JPG/WEBP）を追加。末尾に指定した拡張子は重複させず、明示指定の大小文字を保持する。固定拡張子の形式不一致、未知マクロ、ファイル名検証、連番・同名回避の従来動作は維持。既定テンプレートを `PicTsumu-${datetime}-${serial}.${ext}` に変更し、既存プロジェクトの保存済みテンプレートは書き換えない。
- ファイル名ダイアログのプリセットに両マクロと日英説明を追加。出力形式切替時の既存検証・展開例の再計算を利用する。
- 共通Desktop・Androidホスト、Desktopアプリ全テスト、Android計測試験コンパイル、宣言順340ファイル成功。最終コードでOutputNameTest 6件、Androidホスト109件、Pixel 7a Android 17 FileNameMacroUiTest 1件成功。3形式・大小文字・連番衝突、既定名、マクロの挿入・置換・永続化を確認（/tmp/pictsumu-ext-test.log、/tmp/pictsumu-ext-android.log）。
- Desktop JARを生成し、隔離した800×800英語ライト・380×640日本語ダークの画面で既定テンプレート・展開例・両プリセットを目視確認（test-reports/extension-macros/）。試験アプリ2回とも通常終了、Androidはホーム画面に戻りプロセス非残留。Androidでの大文字拡張子の実ファイル出力・Windows実機・旧座標依存のDesktop統合スクリプトは今回未実行。

## 2026-12-05 設定部品UIテストのロケール依存修正

- PreferenceComponentsUiTestの失敗ログを調査。日本語環境でanyColorPickerの取消ラベルが「キャンセル」なのに英語のCancelを検索していた。確定・取消の検索を両方ともCompose Resourcesの実際の翻訳文字列に置換した。製品コードと色設定は変更していない。
- 日本語JVMロケール（user.language=ja、user.country=JP）で対象2件成功、宣言順340ファイル成功。英語ロケール（en/US）で共通Desktop全テスト成功。ログ /tmp/pictsumu-preference-ja.log、/tmp/pictsumu-preference-en.log。

## 2026-12-05 AppColors の前景色・背景色の命名整理

- AppColors に Material 3 の on* という役割を持ち込まず、fg* を前景・bg* を背景として同じ接尾辞で対にする。fgOnAccent/Destination/Error を bgAccent/Destination/Error、従来の淡い bgAccent/bgError を bgAccentSubtle/bgErrorSubtle、fgOn*Fixed 系を fg*Fixed 系に改名。fgOn* の参照をすべて除去し、Material 3 への役割反転は materialColorScheme() 内に限定。既存のユーザーによる青系アクセント変更を含め、整理前の色定義と ColorScheme の対応は維持。
- AppColorsTestで3テーマの primary/secondary/tertiary/error と対の色、Fixed系の対応を検査。共通Desktop258件・Androidホスト109件、Desktop/Androidアプリコンパイル、宣言順340ファイル成功（/tmp/pictsumu-appcolors-names.log）。色値の変更を伴わないリファクタリングのため今回実機表示は未試験。

## 2026-12-05 ライト・シックの追加とFixed色の共通化

- ユーザーが整理した高コントラスト・シックの配色名を維持して AppColorsLightChic を追加。温かみのあるオフホワイトに低彩度ゴールド・セージ・ブルーグレー・ローズを組み合わせた。invertColors は両系統で明暗の相互参照を行う。設定にライト・シックを追加し、既存保存値 Chic はダーク・シックのまま扱う。
- AppColorsのFixed専用8プロパティと全テーマの重複定義を廃止。materialColorSchemeでinvertColorsから同じ系統の明暗ペアを取得し、両テーマで同じFixed値を生成する。既存テーマの通常色値は維持（Fixedの導出値のみ変更）。
- 共通Desktop全テスト、Androidホスト109件、宣言順340ファイル、Desktop JAR生成、Android計測試験コンパイル成功（/tmp/pictsumu-light-chic.log）。設定選択の確認を追加した最終テストはAppColorsTest/SettingsSectionsUiTest 5件、Pixel 7a Android 17 PreferenceMigrationUiTest 1件成功（/tmp/pictsumu-light-chic-android.log）。明暗ペア、全Fixed役割の同一値、保存・復元、4テーマの共通UI、設定切替を検証。
- 新ライト・シックの主文字・アクセント・補助文字・選択・目的地・エラーと対応背景の相対輝度コントラストを計算し、検査した組合せで5.07:1以上。隔離Desktopで800×800英語・380×640日本語の表・設定・保存・全体レイアウトを撮影し目視確認（test-reports/light-chic/）。試験プロセス2回通常終了、Androidもホーム画面へ戻り非残留。Windows実機未検証。

## 2026-12-05 全テーマのアクセント色相の統一

- 全4テーマのfgAccent、反転アクセント、淡い強調背景、Fixed色をコバルトブルー系に統一。ハイコントラストの既存fgAccent/fgInverseAccentは保持し、シックは彩度と明度を調整して青系に変更した。対になるbgAccentは無彩色または淡い青系。選択・目的地・エラーなど他の用途の配色は未変更。
- AppColorsTestに色相（HSV 205〜215度）、fgAccent彩度（0.5以上）、前景と背景のコントラスト、Material 3 SwitchのON/OFFでのアクセント色ピクセルを確認するテストを追加。初回の既知のCompose Resources生成不整合はaccessor再生成で解消。共通Desktop261件、Androidホスト109件、両アプリビルド、宣言順340ファイル成功（/tmp/pictsumu-accent-blue-retry.log）。
- 隔離Desktopでダーク・シック800×800英語とライト・シック380×640日本語の表・設定・保存・全体レイアウトを撮影し、青系のアクセントと読みやすさを目視確認（test-reports/accent-blue/）。試験プロセス2回とも通常終了。今回Android実機・Windowsは未検証。

## 2026-12-05 Material 3のコンテナ背景5段階を独立

- AppColorsに `bgSurfaceContainers: Array<Color>` を追加し、4テーマそれぞれでLowest〜Highestを明示定義。ライトでは段階が高いほど暗く、ダークでは明るくする。materialColorSchemeで5要素を検査し、順に対応させる。surfaceBright/Dimも明暗に応じた配列の両端、surfaceVariantはHighから取得し、bgDialog・bgToolbarNormalから独立させた。既存のダイアログとツールバーの専用色値は維持。
- AppColorsTestで5つの異なる不透明色・相対輝度の順序・Material 3の割当・Bright/Dimを全4テーマで検証する。共通Desktop262件、Androidホスト109件、両アプリビルド、宣言順340ファイル成功（/tmp/pictsumu-surface-levels-retry.log）。
- Desktopの隔離環境でハイコントラスト・ダーク800×800英語とライト・シック380×640日本語の設定・保存・全体レイアウト等を撮影し目視確認（test-reports/surface-levels/）。両試験プロセス通常終了。Android実機・Windowsは今回未検証。

## 2026-12-05 Destination系コンテナの配色整理

- 全4テーマに bgDestinationSubtle を追加。tertiaryContainer はその値、tertiaryFixed は light.bgDestinationSubtle、tertiaryFixedDim は dark.fgDestination とし、Accent系と同じ規則に統一した。ツールバーの専用色は維持し、Material 3 のDestination系背景をそこから独立させた。
- 全4テーマのFixed/FixedDimの相対輝度順と明暗ペアの対応を検査。共通Desktop262件、Androidホスト109件、両アプリコンパイル、宣言順340ファイル成功（/tmp/pictsumu-tertiary-fixed.log）。既存の表UI固有色を変えない役割整理のため今回は実機目視未実施。

## 2026-12-05 Secondaryアクセントの独立

- 全4配色に fgAccentSecondary / bgAccentSecondary / bgAccentSecondarySubtle を追加し、補助アクセントをオレンジ系にした。Material 3のsecondary・onSecondary・secondaryContainer・Fixed・FixedDim・onFixedを独立定義に接続。Primaryのコバルトブルー、選択・目的地・エラー色は維持。
- AppColorsTestでSecondary系の色相（HSV 20〜35度）、対になる色・Container・FixedDimのコントラスト、Fixed/FixedDimの明度順、明暗ペアの一致と既存Switchの描画を検証。共通Desktop262件、Androidホスト109件、両アプリコンパイル、宣言順340ファイル成功（/tmp/pictsumu-secondary-orange.log）。今回は実機目視未実施。

## 2026-12-05 Fixed系の前景色をライト側に統一

- onPrimaryFixed/onSecondaryFixed/onTertiaryFixed を light.fgMain に統一し、FixedDim背景の定義とは分離した。既存のonFixedVariantは維持。全4テーマでFixedとFixedDimの両背景に対して4.5:1以上のコントラストを検証した。
- AppColorsTest、Desktop/Androidアプリコンパイル、宣言順340ファイル成功（/tmp/pictsumu-on-fixed.log）。今回は対象テストのみ実行し、実機目視未実施。

## 2026-12-05 AppColorsFixed の配色見直し

- ユーザーが追加した明暗共有の AppColorsFixed 構造を保持。ハイコントラストは鮮やかな青・オレンジ・紫、シックは彩度を抑えた青・オレンジ・ブルーグレーに変更。FixedDimは同系統のFixedより暗くし、onFixedには白系、Variantには明度を抑えた不透明色を用いる。検査した全Fixed/Dim・on/Variant組合せで4.5:1以上（最小約4.83:1）。
- AppColorsTestを独立したFixed配色の共有・色相・彩度・明度・コントラスト検証に更新。既存のDragVerticalScroll色変更に合わせ、2件の旧ピクセル期待値もfgBorder alpha 0.5に修正（UI実装は変更しない）。共通Desktop全件・Androidホスト全件・両アプリコンパイル・宣言順341ファイル成功（/tmp/pictsumu-fixed-design-final.log）。Fixed色を直接参照するアプリ画面がないため今回は実機目視未実施。

## 2026-12-05 ファイル名プリセット図柄をMaterial Symbolsに統一

- 指定されたGoogle公式 Material Symbols Outlined list (24dp, weight 400) のKotlinベクターを取得し、icon/ListIcon.ktへ追加。パッケージ・公開識別子・出典コメント以外は取得した図柄コードそのまま。FileNameDialogのCanvasによる自前描画をIconに置換し、色は使用側で指定する。読み上げ名・マクロ挿入・フォーカス処理は維持。
- 共通DesktopのFileNameFieldUiTest/OutputNameTest、Pixel 7a Android 17 FileNameMacroUiTest 1件、Desktopコンパイル、Kotlin宣言順成功（/tmp/pictsumu-list-symbol-test.log）。Android試験終了後はホーム画面へ戻りプロセス非残留。ベクター定義の照合を実施、今回は別途目視撮影未実施。

## 2026-12-05 プレビュー操作バーの図柄統一

- Google公式 Material Symbols Outlined 24dp・weight 400のremove/select_all/addを取得し、icon/RemoveIcon.kt、SelectAllIcon.kt、AddIcon.ktを追加。図柄コードは取得時のまま、パッケージと識別子のみ合わせ、出典を記載した。PreviewViewportの3個のIconButton内のテキストをIconに置換。使われなくなったpreview_fitリソースを削除し、既存の読み上げ名・ズームの操作と境界・ドラッグ／ピンチを維持。
- 文字倍率100%→300%で3ボタンの位置・大きさ・描画ピクセルが一致し、縮小／全体表示／拡大が動作するテストを追加。PreviewReuseUiTest、DragScrollUiTest、PreviewViewportTest、AppColorsTest計14件、Desktop JAR生成、Androidコンパイル、宣言順成功（/tmp/pictsumu-preview-icons-retry.log）。取得元ベクターとの一致を照合。
- 隔離Desktopで800×800英語ライト・380×640日本語ダークの保存画面を撮影し、拡大前／後のバーを確認（test-reports/preview-icons/）。両試験プロセス通常終了。今回はAndroid実機・Windows未試験。

## 2026-12-05 Desktop終了停止の再調査（PID 3887324）

- ユーザーの実プロセスの生存を確認。提示ログではレンダラー・IO・入力リース・Compose Window/Composition・UIキュー・Telemetryの終了後、明示exitProcess(0)からJVM shutdown hookのログまで到達している。
- Zulu 21.0.13.1実行中のJVMに対して既定のJDK25 jcmdと同版JDK21 jcmdでThread.print -lを試したが双方10.5秒でAttachNotSupportedException（/tmp/pictsumu-hang-3887324-threads.txt、/tmp/pictsumu-hang-3887324-jcmd21.txt）。65スレッドが残り、main・AWT・Skiko等のwchanはfutex_do_wait。入力リースFDは見当たらず、GPU renderD128とTelemetry DBのFDは残存。これだけでは待機原因を特定できない。
- gdbの読み取りアタッチはYama ptrace_scope=1により拒否、非対話sudoも利用不可。実プロセスを終了させず保存。具体的なネイティブ停止箇所の特定には利用者のsudoでのネイティブバックトレースが必要。製品コードの変更は未実施。

## 2026-12-05 Desktop JVM終了停止のネイティブ原因特定

- ユーザーのsudo gdbで取得した /tmp/pictsumu-hang-3887324-native.txt を解析。メインJavaスレッド(3887329)は JVM_Halt → vm_exit → VMThread::wait_until_executed。VM Thread(3887336)は vm_direct_exit → os::exit → glibc __run_exit_handlers → _dl_fini → libGLX.so.0 → XESetCloseDisplay → libX11のpthread_cond_wait。AWT-XAWT(3887357)は XGetWindowProperty → _XReply → _XError → ToolkitErrorHandler → JNI FindClass → SafepointSynchronize::block。JVMの最終Safepoint中にGLXの終了処理がX11側の待機に入っており、AWT側はSafepoint解除待ちの循環。アプリのKotlin後始末やJavaのshutdown hookの待機ではないことを確認。ロック所有の詳細は非公開Xlib内部関数のため推定だが、停止箇所は確定。
- 対象はZulu21.0.13.1、libGLX/GLVND 1.7.0、libX11 1.8.7、AMD supplied /opt/amdgpu のlibGLX_mesaおよびGallium 26.0.0-develをロード。特定のドライバ/JDK単独の不具合とは断定しない。
- 同じ配布JAR、同じJDK21、隔離Xvfbと試験データでSKIKO_RENDER_API=OPENGL／SOFTWARE各2回起動し通常終了を確認（/tmp/pictsumu-shutdown-glx-comparison.log、test-reports/shutdown-glx-comparison/）。OpenGLはAMDGPUのlibGLX_mesaをロード、Softwareは汎用libGLXのみでベンダーGLXをロードしなかった。今回の各2回では停止再現なし。Softwareは有力な回避策だが実デスクトップでの長期検証は未実施、既定描画方式は変更しない。試験4プロセスはexit 0。ユーザーの対象PIDは終了させていない。

## 2026-12-05 テーマの表示名変更

- 日英の表示名を Light high contrast／明るいハイコントラスト、Dark high contrast／暗いハイコントラスト、Light soft／明るいソフト、Dark soft／暗いソフトに変更。既存の保存識別子System/Light/Dark/Chic/LightChicと色値は保持。Androidの表示名検証も更新。
- Desktop関連15件、Pixel 7a Android 17 PreferenceMigrationUiTest、Desktop JAR生成、宣言順345ファイル成功（/tmp/pictsumu-theme-display-names.log）。隔離Desktopの800×800英語・320×640日本語で長いテーマ名が表示され、省略せず折り返すことを目視確認（test-reports/theme-display-names/）。両試験プロセス通常終了、Androidもホーム画面へ戻り非残留。

## 2026-12-05 ローカルデプロイ

- 最新ワークツリーで `./gradlew deploy` 成功。Linux x64のDesktop/CLI fat JARを更新、rendererは同一内容のため変更なし。Desktop JARの生成物と配置先のSHA-256一致、`./picTsumu --version` が0.1.0で正常終了することを確認（/tmp/pictsumu-deploy-20261205.log）。外部公開・コミットは行っていない。

## 2026-12-05 テーマ選択肢の表示名順

- SettingsScreenのテーマ選択肢を現在の言語の文字列リソースで評価し、表示名の文字列昇順に変更。選択値・保存識別子は従来どおり。表示言語の変更時もラベルから並べ直す。他の選択肢の順序は変更しない。
- 英語・日本語のドロップダウン表示順と選択状態のUIテストを追加。SettingsSectionsUiTestおよびKotlin宣言順345ファイル検査成功（/tmp/pictsumu-theme-sort.log）。今回はAndroid実機・目視試験・デプロイ未実施。

## 2026-12-05 保存ツールバーの前景色統一

- 保存タブの「画像全体のレイアウト」のTextButtonを表タブと同じfgMain（無効時alpha 0.38）に変更。主操作の「保存」は従来のアクセント色の塗りつぶしボタンを維持。
- 全4テーマ、320dp・800dpの保存ツールバーについて実描画の前景色・保存ボタン配色と既存操作を検証。SaveToolbarUiTest、TableToolbarUiTest、Desktop JAR生成、宣言順検査成功（/tmp/pictsumu-save-toolbar-tint.log）。
- 隔離Desktopの800×800英語ダーク・320×640日本語ライトで表／保存タブを撮影して目視確認（test-reports/save-toolbar-tint/）。試験2プロセスは正常終了。Android実機試験・デプロイは未実施。

## 2026-12-05 main コミット前の総合検証

- 前回コミット以降のダイアログ共通化、出力ファイル名拡張子マクロ、テーマ配色・表示名・表示言語別ソート、Material Symbolsとツールバー配色の変更を集約。
- `./gradlew :common:desktopTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder` 成功。共通Desktop 264件、appJvm 122件、cliJvm 7件、Androidホスト37件（合計430件、失敗・スキップなし）、宣言順345ファイル。差分の空白検査も成功（/tmp/pictsumu-commit-20261205.log）。
- Android実機は上記の個別検証を実施済みだが、今回の総合検証では再実行していない。終了停止問題の実デスクトップ長期検証、および最新のテーマソート・保存ツールバー変更のデプロイは未実施。

## 2026-12-05 カラーピッカーの未設定色初期値

- 共通ArgbPreferenceFieldで透明黒 #00000000 または未設定値から開く場合のみ、HSVの色相0°・彩度50%・明度50%・不透明度100%（8bit ARGB #FF804040）を編集初期値にする。色見本・保存値は確定まで変更せず、取消では元の値を保つ。他の設定済みARGB（透明非黒も含む）は従来どおり。
- PreferenceComponentsUiTest 3件成功。透明黒・未設定・既存色の初期値、確定・取消を検証。Kotlin宣言順検査成功（/tmp/pictsumu-picker-initial.log）。今回はAndroid実機・別途目視・デプロイ未実施。

## 2026-12-05 出力画像のレイアウトダイアログの分類

- 区切り線付きPreferenceHeadingを使い、全体（出力サイズ制限・背景色）、外枠1、外枠2（各色・左辺・右辺・上辺・下辺）、画像間隔（既存の左右・上下）、空セル（最低幅・最低高さ）の順に整理。各枠のラベルに枠名を付け、日英リソースを更新。寸法値と保存モデルの対応は維持。
- OutputLayoutMinimumsUiTest、SaveToolbarUiTest、ScrollIndicatorUiTest計9件と宣言順345ファイル、Androidテストコンパイル、Desktop JAR生成成功。Pixel 7a Android 17 OutputLayoutUiTestも旧日本語ボタン名による初回失敗を修正後に成功。端末はホーム画面に戻りプロセス非残留（/tmp/pictsumu-output-layout-sections*.log）。
- 隔離Desktopの800×800英語ダーク・320×640日本語ライトでダイアログの見出し・折返し・入力欄・フッターを目視確認（test-reports/output-layout-sections/）。両試験プロセス通常終了。デプロイ未実施。

## 2026-12-05 新しい画像の既定値ダイアログの分類

- 共通セル編集フォームの既定値表示（showImage=false）をサイズ制限、色、余白の3ブロックに分類し、区切り線付きPreferenceHeadingを使用。余白は左、右、上、下の順。日英リソース追加、確定・取消・既存画像への変更適用は維持。個別セル設定の表示順は変更しない。
- NewImageDefaultsUiTest、ScrollIndicatorUiTest、PreferenceComponentsUiTest計10件成功。Androidテストコンパイル、Kotlin宣言順345ファイル、Desktop JAR生成成功（/tmp/pictsumu-cell-default-sections-retry.log）。隔離Desktopの800×800英語ダーク・320×640日本語ライトで目視確認（test-reports/cell-default-sections/）。試験2プロセス正常終了。Android実機・デプロイ未実施。

## 2026-12-05 表タブのダイアログ実装分離

- TableScreenの直接のAlertDialog 10個をui.dialogサブパッケージの個別ファイルへ抽出。CellMenuDialog、RemoveImageDialog、RemoveSelectedImagesDialog、ResetTableDialog、ResetCellSettingsDialog、InvalidCellDefaultsDialog、MergeCellsDialog、MergeInvalidDialog、MoveOverwriteDialog、MoveInvalidDialog。TableScreenには表示状態と確定・取消による操作処理を残す。表示文言・条件・ボタン順・無効化・スナップショットの扱いを維持し、TableScreen内のAlertDialog直接呼び出しを解消。
- 共通Desktop全件266件、Androidテストコンパイル、Kotlin宣言順355ファイル検査成功（/tmp/pictsumu-table-dialog-extract.log）。構造整理のみのため別途目視・Android実機・デプロイ未実施。

## 2026-12-05 表ダイアログの表示判定を各関数へ移動

- PicTsumuAppと同様、TableScreenから各ダイアログを無条件に呼び出し、nullableな要求データまたはvisibleフラグに応じてダイアログ内部で早期returnする構成に変更。確定時の要求データ展開と閉じる操作も各ダイアログ内で実行。TableScreenは要求発行と表操作の状態・コールバックを保持。個別セル編集のサムネイル読込みは表示時だけ行い、既存ヘルパーをThumbnailLoading.ktへ移動して共有。
- 共通Desktop全266件、Androidテストコンパイル、Kotlin宣言順355ファイル合格（/tmp/pictsumu-table-dialog-visibility.log）。表示・操作仕様は変更なし。別途Android実機・目視・デプロイ未実施。

## 2026-12-05 設定・保存タブと共通設定部品のダイアログ整理

- SettingsScreenの一時作業データ削除確認、ArgbPreferenceFieldのカラーピッカー、ValidatedNumericPreferenceの数値入力をそれぞれClearTemporaryWorkDialog.kt、ArgbPickerDialog.kt、ValidatedNumericDialog.ktに抽出。ARGB変換ヘルパーはColorUtils.ktで共用し、数値入力のドラフトと検証はダイアログ内に保持。
- OutputLayoutDialog・FileNameDialog・OutputFolderDialogの表示判定も内部へ移動し、呼び出し側は表示要求・操作コールバックのみ保持。共通mainのui.dialog外にAlertDialog、BasicAlertDialog、Dialog、ColorPickerDialogの直接呼び出しがないことを検索で確認。
- 共通Desktop全266件、Androidテストコンパイル、Kotlin宣言順358ファイル成功（/tmp/pictsumu-other-dialog-extract.log）。表示・入力・確定仕様は変更なし。別途目視・Android実機・デプロイ未実施。

## 2026-12-05 全画面進捗を同一ウィンドウのOverlayへ移行

- WindowProgressDialog、SaveProgressDialog、ImageImportDialog、ArchiveProgressDialogをWindowProgressOverlay、SaveProgressOverlay、ImageImportOverlay、ArchiveProgressOverlayへ改名しui.progressに移動。ネイティブDialogを廃止し、PicTsumuAppの最前面の同一ウィンドウ内に進捗を描画。優先順・受付直後の不定進捗・中止・後処理・ログを保持。Androidのプロジェクト読込み待ち中の取込み表示も同様に変更。
- 進捗中は背面のポインター、キー操作、フォーカス、セマンティクス／アクセシビリティを遮断し、オーバーレイ内のスクロールと中止操作を許可。LocalWindowProgressActiveにより別ウィンドウの確認・設定・エラーダイアログも一時的に抑止する。AndroidはActivityのBackHandlerで戻る操作を処理中のみ抑止。
- 共通Desktop全267件成功（実タッチによる中止、キーボード中止、物理クリックによる背面タブ切替の遮断、別Dialogルートなし、既存ダイアログの一時非表示と再表示を含む）。Desktop・Androidコンパイル、Kotlin宣言順358ファイル成功（/tmp/pictsumu-window-overlay-full-retry.log）。
- Pixel 7a Android 17 MainActivityTest、SaveProcessLogUiTest、MainActivityImportTest計26件成功。同一アクセシビリティウィンドウID、戻る操作によるActivity終了抑止、Activity再生成と保存進捗・取込み中止の維持を検証（/tmp/pictsumu-window-overlay-android-retry.log）。初回のウィンドウ未準備時のテスト失敗は取得待ち追加で解消。ホームに戻り試験プロセス非残留。
- 隔離Linux Desktop 800×600日本語ライトで9画像の実保存（4608×3584）を実行、進捗が同一ウィンドウ全面を覆うこと、保存成功後の操作ダイアログを撮影・目視確認。X11ウィンドウツリーにも別進捗ウィンドウなし。アプリとrendererの試験プロセス正常終了・非残留（test-reports/window-progress-overlay/、/tmp/pictsumu-window-overlay-visual.log）。Windows未試験、デプロイ未実施。

## 2026-12-05 ダイアログの非同期待機と状態復元の設計検討

- 現状のPicTsumuApp・TableScreen・各編集ダイアログのremember状態と、Android MainViewModelのBundle保存・復元、DesktopControllerの寿命を確認した。ダイアログの表示要求と引数、編集中の値、結果処理を分離する必要がある。
- 既存候補としてCircuitのOverlayHost（suspend showと型付き結果、プロセス破棄には非対応）、Decompose Child Slot、Compose Navigationのdialog destinationとNavigation 3を公式文書で比較した。PicTsumuでは画面遷移基盤の全面導入より、復元可能な型付き要求を保持する小規模DialogHostと、復元不要な一時要求向けのsuspend APIを分離する案を推奨する。
- 復元可能な操作は要求ID・操作段階・対象参照・下書き等から再構成し、コールバックや継続を永続化しない。既存の表復元と処理状態を照合し、古い確認結果や重複実行を拒否する。ネイティブウィンドウの表示終了とComposeの破棄のタイミング、回転、バックグラウンド時の進捗優先、親子ダイアログの扱いを先行試作で検証する。現段階は設計検討のみで、依存追加・実装・実機試験は未実施。
- 追記（ユーザー指摘）：Adaptive app quality Tier 3 の Config_Changes / Config_Combinations は回転・折り畳み・ウィンドウリサイズ時の状態維持を対象とする。MainActivityの現行ManifestにはconfigChanges指定がない。まず orientation|screenSize|smallestScreenSize|screenLayout の指定と実際の状態維持を検証する方針に修正。ダイアログ要求・コルーチン段階のプロセス破棄後の完全復元は初期移行の必須条件から外す。ただしTier 3の前提となるCore app qualityのState_Preservationと既存の確定済みプロジェクト・処理回復は維持し、未確定編集の復元は別途評価する。Manifest変更・実装・試験はまだ行っていない。

## 2026-12-05 Androidのサイズ変更時のActivity再生成抑止

- MainActivityのManifestに `android:configChanges="orientation|screenSize|smallestScreenSize|screenLayout"` を追加。回転・折り畳み・マルチウィンドウのサイズ変更をActivity再生成ではなく構成変更として扱う。
- `./gradlew :appAndroid:processDebugMainManifest` 成功。実機での表示状態・入力状態維持の検証は未実施。

## 2026-12-05 ContentRegistryによるダイアログ非同期待機

- common/ui/ContentRegistry.kt を追加。登録の同一性を key(entry) で維持し、PicTsumuApp の共通ホストが登録順に Compose する。型付き結果の await は Main dispatcher 上の CompletableDeferred を用い、二重完了を拒否し、呼び出し元のキャンセルでも finally で登録解除する。親待機に従属する子のスコープも終了時に取消する。
- Android は MainViewModel にRegistryを保持して viewModelScope を dialogScope として渡す。Desktop は DesktopController の SupervisorJob + Dispatchers.Main.immediate を使用し終了時に取消。ユーザー回答待機は既存IOキューを占有しない。ダイアログの永続化は追加しない。
- セルメニュー、表の各種確認・設定、出力レイアウト・ファイル名・Android保存先・数値入力・色選択、一時作業データ削除、OSS情報・失敗履歴、アーカイブ確認を個別のsuspend拡張関数で開く。新規画像の既定値とDesktopの複数画像ドロップは複数の確認をコルーチン内で順次待機する。保存完了・エラー・進捗など実処理状態から派生する通知表示は既存の状態駆動を維持。ネイティブDialogのUIやアニメーション指定は変更しない。
- 既存の処理中の編集制限を動的に参照し、プレビュー中に許される出力メタデータ編集は維持する。通常の構成変更はconfigChangesで同一画面を維持し、Compositionが実際に破棄された場合は古いUI参照を持つ待機を取消。既存の保存名・保存先のActivity再生成時の下書き・選択位置復元は、同一ViewModelの登録と既存のrememberSaveable、ViewModelメソッド参照で維持する。プロセス破棄後のダイアログ復元は対象外。
- 共通Desktop全試験成功（従来267件＋新規Registry試験2件、/tmp/pictsumu-registry-desktop-final.log）。二重確定、待機取消、親待機取消による子の解除と、suspend版ドロップの折返し・結合解除・上書き確認の3件再試験成功。appJvmの取込み・コントローラ・アーカイブ18件、Kotlin宣言順360ファイル、Android/desktopコンパイルとデバッグAPK生成も成功（/tmp/pictsumu-registry-drop-tests.log、/tmp/pictsumu-registry-final4.log）。
- Pixel 7a Android 17実機で6クラス29件成功（/tmp/pictsumu-registry-android-final.log）。全体レイアウト編集の未確定入力を保持して縦横往復し、Activityの同一性と確定後の保存を検証。保存名の文字選択・保存先の下書きの強制Activity再生成時の復元、親子カラーピッカー、保存進捗・取込み・中止の回帰も合格。初回の処理中OKボタンの回帰を動的制限に修正した。試験ハンドル・PIDを追跡して終了後に回収。折り畳み・分割画面リサイズ、フレーム単位のフェードアニメーション、Windows目視検証は未実施。製品配布版のデプロイ・コミットなし。

## 2026-12-05 Registry登録型ダイアログの表示条件整理

- Registry登録自体を表示条件とするため、登録型ダイアログのvisible・pendingフラグと表示条件専用のnullable引数を削除。必要な入力値・操作対象・DBは非nullとし、処理中の表示抑止や編集許可、実際に任意の設定値と取消結果のnullableは維持。状態駆動の保存権限通知は従来どおり。
- Desktopの複数画像ドロップで段階選択用のnullable引数と未使用コールバックを渡す共通関数を廃止し、折返し入力と確認用Composableに分離。表示検証試験も登録/Composeの有無と進捗による抑止を検証する形へ調整。
- 共通Desktop全269件、Android・Desktopコンパイル、Kotlin宣言順360ファイル成功。初回は増分コンパイルの生成クラス欠落によるNoClassDefFoundErrorが発生したため、commonのビルド成果物をクリーン再生成しincremental=falseで再試験（/tmp/pictsumu-dialog-visibility-cleanup-retry.log）。実機再試験・デプロイは未実施。

## 2026-12-05 全画面進捗によるダイアログ抑止の集約

- 個別ダイアログのLocalWindowProgressActiveチェックを廃止し、PicTsumuAppの単一の `if (!windowProgress)` 内でRegistry・プラットフォーム・状態駆動ダイアログの表示をまとめて管理する。保存完了ダイアログへの常にfalseになるsaving引数も削除した。
- 進捗開始時に既存の待機要求を取り消さず、新規要求も表示せずに保留する。一時的にComposeしない間に編集値が失われないよう、Registryの各EntryにドラフトのStateをプロセス内だけで保持するrememberDialogStateを導入した。親子ダイアログが同じState参照を使えるようにし、状態の永続化は追加しない。既存の保存名・保存先の同一ViewModelでのActivity再生成対応もこの仕組みを利用する。
- 共通Desktop全270件（新規の表示抑止中の待機とドラフト維持試験を含む）とappJvmコンパイル成功。ただし作業中に別途作成された未完成のDialogSimple.ktは変更せず、試験時のみGradle init scriptによりDesktopソース対象から除外した（/tmp/pictsumu-dialog-progress-host-desktop.log）。同ファイルには構文エラー・重複宣言・廃止したLocalへの参照が残るため、除外なしの全体ビルド、Android最終ビルド・実機検証は未完了。

## 2026-12-05 単純な確認・通知ダイアログの共通化

- ユーザーが作成したDialogSimple.ktのdialogOk/dialogConfirmで単純なダイアログを共通化。Booleanの結果型を明示し、表示時のアプリ言語で解決するStringResource・書式引数・ボタン名・動的確定可否のオーバーロードを追加した。タイトル付きのClose通知も既存体裁を維持して表示可能。
- 表初期化、単一/複数画像削除、セル設定初期化、結合・移動上書き、一時作業データ削除、アーカイブ確認、結合/移動/既定値エラー通知の11個別ファイルを廃止し、呼び出し側から共通suspend関数を直接使用する。Desktopドロップの結合解除・上書き確認と失敗履歴の詳細も移行。操作対象と確定処理は呼び出し側に保持し、独自入力・複数操作・状態駆動の特殊表示は維持。
- 共通Desktop全271件成功（共通ダイアログの書式文言、動的な確定可否、取消・確定・Closeの結果試験を追加）。Android・Desktopコンパイル、デバッグAPKと試験APK生成、Kotlin宣言順351ファイル成功。前回保留していた全体ビルドも除外なしで成功（/tmp/pictsumu-simple-dialog-final.log、/tmp/pictsumu-simple-dialog-migration.log）。
- Pixel 7a Android 17実機で10クラス16件成功。移動・結合セル・行列編集・アーカイブ確認・一時作業データ削除・保存ログ・画面回転・ファイル名/保存先のActivity再生成・親子カラーピッカーを確認（/tmp/pictsumu-simple-dialog-android.log）。試験プロセスを回収し終了後の非残留を確認。配布版デプロイ・コミットなし。

## 2026-12-05 ダイアログコルーチンの例外計測と通知

- common/ui/DialogCoroutineScope.kt を追加し、所有者のCoroutineContextに従属するSupervisorJobと共通CoroutineExceptionHandlerを用意した。AndroidはMainViewModel.viewModelScopeの子、DesktopはMain dispatcher上のコントローラ所有スコープ、単独Compose部品はComposition所有スコープの子を利用する。Registryの子ダイアログにもハンドラを継承する。
- 未捕捉のlaunch例外をLogTag("DialogScope")と既存Telemetry.eに一度渡し、両OSの既存ErrorDialogへ翻訳済みの操作失敗通知を出す。通常のCancellationExceptionは通知・計測せず、Telemetry側の送信設定とIOException除外方針を維持。計測や通知側の例外でハンドラが再失敗しないよう隔離する。プロセス全体の未捕捉例外処理は従来どおり。
- 共通Desktop全273件、appJvmの例外記録試験2件成功。モック計測の例外でも画面通知と兄弟・後続操作が継続し、子ダイアログの結果処理例外が一度通知され親が維持されること、所有者終了・通常取消で計測されないことを検証。Android/Desktopコンパイル、宣言順353ファイル、デバッグAPK生成成功（/tmp/pictsumu-dialog-exception-final-retry.log、/tmp/pictsumu-dialog-exception-android-build.log）。途中のFullWidthTextButtonへの改名にAndroidの旧呼出し名も合わせた。
- Pixel 7a Android 17 MainActivityTest全4件成功。試験用プロジェクトと送信OFFを使用して合成例外を発生させ、Activityが終了せず翻訳済みエラーダイアログと後続処理を維持することを確認。送信設定はfinallyで復元し、合成例外を外部送信しない状態で検証した。試験PIDを追跡・回収し非残留確認（/tmp/pictsumu-dialog-exception-android.log）。配布版デプロイ・コミットなし。

## 2026-12-05 ダイアログ関連変更のコミット前確認

- カラーピッカー初期値、設定ダイアログのセクション化、ダイアログ抽出、全画面進捗の同一ウィンドウ化、AndroidのconfigChanges、ContentRegistryによる非同期待機と共通確認・通知、例外計測および関連試験・文書をまとめてコミットする。
- コミット対象の最新ワークツリーで共通Desktop全273件、appJvmの例外記録試験2件、Androidコンパイル、Kotlin宣言順353ファイルを再確認し成功（/tmp/pictsumu-precommit-verification.log）。実機結果と未検証事項は各作業節に記録済み。今回はデプロイ・pushを行わない。

## 2026-12-05 OSS情報の再生成

- `python3 scripts/generate-oss-info.py --offline-gradle` と `python3 scripts/generate-renderer-oss-info.py` を実行し、Android・Linux Desktop・CLIのGradle/Rust/ネイティブ依存情報9ファイルを再生成した。Gradle runtime依存はAndroid 189、Desktop 134、CLI 142件で既存JSONと一致し、POMライセンス情報未記載は0件。
- Rust依存にmemmap2 0.9.12（MIT OR Apache-2.0）が3製品とも追加された。Rust依存はAndroid 22、Desktop/CLI各36件。ネイティブ依存情報はAndroid 6、Linux Desktop/CLI各10件で差分なし。Linuxの既存3件（libc6、libgcc-s1、libjpeg-turbo8）のライセンス欄未記載も維持。Windows配布用の個別生成は本環境で実施していない。
- OSS生成スクリプトの単体テスト2件成功、生成したJSON9ファイルの構文と依存同一性の重複なしを確認。変更はRust依存情報3ファイルと本記録のみ。配布版デプロイ・pushなし。

## 2026-12-05 Detekt 1.x の導入と全ルール検査

- Detekt 1.23.8 をルートの Gradle プラグインとして導入し、標準ルールと公式追加プラグイン formatting、rules-libraries、rules-ruleauthors を設定した。allRules=true、buildUponDefaultConfig=true、autoCorrect=false とし、baseline は設けない。全5モジュールのソースセット、tools、手書きの Gradle スクリプトを検査し、生成ソースは対象外。製品の実行時依存は変更しない。
- `./gradlew detekt` で検査を実施。初回16025件、作業中の別途行われた import 整理を反映した最終検査は345ファイル16023件（登録ルール296、12ルールセット）。内訳は formatting 11781、style 3507、libraries 388、complexity 173、exceptions 96、naming 71、performance 5、empty-blocks 2。類似ルールの重複指摘を含む。指摘件数によりタスクは失敗したが、HTML・Markdown・XML・SARIF・TXT のレポートを正常生成した。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue` で再検査し、既存の宣言順検査は353ファイル合格（/tmp/pictsumu-detekt-1x-final.log）。全体検査は型解決なし。試験的に cliJvm main だけコンパイルクラスパスを指定すると64件から68件に増加し、型解決を要する4件の指摘を確認した。現行 Kotlin 2.4.21 / Gradle 9.9.3 は Detekt 1.x の公式対応表の検証済み構成より新しく、全ソースセットの型解決は未検証。今回は指摘の修正・製品ビルド・デプロイ・コミットは行わない。

## 2026-12-05 Detekt formatting 指摘の全解消

- 安定版 Detekt 1.23.8 を維持し、formatting プラグインのみを一時的な Gradle init script で自動修正対象にして複数回整形した。全ルール検査の設定、既定の autoCorrect=false、ルールの有効状態は変更していない。baseline・抑制や閾値変更による除外なし。
- 自動修正の残りは明示 import への展開、120文字以内の折り返し（文字列・SQL・JSONの値は維持）、改行、括弧・波括弧などを修正。ワイルドカード import 展開の不足・衝突は Kotlin コンパイルで検出して修正した。ユーザーが別途変更した ArgbPickerDialog.kt の import 整理を保持。
- 全ルールを再検査し、formatting 11781件から0件、全指摘16023件から3024件に減少（style 2276、libraries 388、complexity 188、exceptions 96、naming 71、performance 5）。未修正の別ルールにより detekt タスクは失敗扱いとなる。残存の指摘は今回対象外。
- 最終確認: `./gradlew detekt :common:desktopTest :appJvm:compileTestKotlin :cliJvm:compileTestKotlin :appAndroid:compileDebugAndroidTestKotlin checkKotlinDeclarationOrder --offline --continue`（/tmp/pictsumu-format-final.log）。共通Desktop全273件成功、Desktop/CLI/Android全試験ソースのコンパイル成功、宣言順353ファイル合格。実機試験・Desktop/CLIの試験実行・製品配布・コミットなし。

## 2026-12-05 Detekt 全体検査の型解決化

- 1.23.8 と全ルール有効化を維持し、ルートの detekt から12の JVM/Android コンパイル単位（common の Android/Desktop main/test、appAndroid の debug/release と debug JVM/実機試験、appJvm/cliJvm の main/test）に分けて検査する。各 KotlinCompile の libraries・friendPaths・出力クラス・jvmTarget を利用。生成ソースそのものは対象外とし、生成された型はコンパイル済み出力から参照する。build-logic と tools もそれぞれのクラスパスを指定した。
- Gradle の .kts を型解決付きで実行すると Detekt/Kotlin コンパイラ内部の NoDescriptorForDeclarationException が発生した（/tmp/pictsumu-detekt-typed-all.log）。8本の手書きスクリプトのみ構文検査で継続する。現行 Kotlin 2.4.21 と Detekt 1.x の公式互換性範囲の違いは引き続き留保する。
- 14の型解決検査と1つのスクリプト検査に個別レポート名を割り当てた。全体 XML は同じファイル・行・列・ルールの指摘を重複排除、SARIF は各ターゲットの結果を結合する。全検査終了後に指摘があればルートタスクを失敗させる。別の検査のレポートを上書きせず、統合タスクの入力にも個別レポートを登録した。
- 最終確認（/tmp/pictsumu-detekt-typed-final3.log）では全通常 Kotlin ソース354ファイルの網羅性を一時的な検査タスクで照合し、欠落・生成ソース混入なし。全15レポート生成、重複込み5892件、重複排除後3464件（style 2288、libraries 678、complexity 188、exceptions 96、naming 78、coroutines 76、potential-bugs 55、performance 5）。formatting は0件を維持。宣言順353ファイル合格。ルート detekt は指摘により期待どおり失敗した。今回は解析設定・文書のみ追加変更し、指摘の修正・実機テスト・コミットは行わない。

## 2026-12-05 Detekt style 指摘の整理

- 型解決付きの全ルール検査で style 2288件（MagicNumber 2201件を含む）から0件にした。色集合6 object は指示どおり各 object の @Suppress("MagicNumber") のみで色値を維持。MagicNumber の設定は既定の試験除外に desktopTest/androidHostTest を追加し、Material Symbols のベクター座標と enum エントリのデータも対象外とした。ReturnCount/ThrowsCount は早期ガード節を計数から外し、上限値自体は変更しない。他のルールはすべて有効のまま。
- 表の寸法・画像数・出力形式の範囲、ファイル名やパス、描画要求、タイムアウト、バッファ長、表示倍率・インターバル等を意味のある定数にまとめた。Android API レベルの定数は SDK の VERSION_CODES を使用し、ARGB の書式検査・変換を共通化した。I/O の不変条件検査を checkIo/checkIoNotNull に集約し、従来の IOException とメッセージを維持。移動・交換、編集予約、ドラッグ、回収処理、テレメトリ送信の早期退出、重複条件、関数分割を整理した。不要変数、orEmpty、check/error、長い行なども修正。
- 回帰試験の途中で、PlatformFreeSpec を非抽象化すると Kotest が基底型を試験として発見して失敗することを確認した。abstract に戻し該当クラス3個だけ UnnecessaryAbstractClass を理由付きで抑制。JSON fixture の改行時の余分な引用符と、共通 JVM target 21 の inline 関数を Android target 11 へ展開できない問題を修正し、最終状態で再試験した。
- 最終型解決検査結果は重複排除1183件（libraries 687、complexity 185、exceptions 102、coroutines 76、naming 76、potential-bugs 52、performance 5）。style 0件、formatting 0件。残存の別ルールにより detekt は失敗扱い。全ルールの統合 XML/SARIF と個別レポートを再生成した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest --offline --continue`（/tmp/pictsumu-style-final.log）で共通Desktop 273、Androidホスト109、appJvm 123、CLI 7、Android JVM 37、計549件すべて成功。宣言順354ファイル合格、Android実機試験ソースもコンパイル成功。試験プロセス非残留を確認し、既存ユーザー起動のデスクトップアプリは停止していない。実機再試験・デプロイ・コミットなし。

## 2026-12-05 テストコードの MagicNumber 抑制を明示

- 全テストソースセットの181 Kotlinファイルに `@file:Suppress("MagicNumber")` を付けた。Detekt設定からテストパス単位のMagicNumber除外を削除し、テストの意図的な数値をソース上で明示する。色集合のobject単位抑制とMaterial Symbolsの座標除外は既存どおり。他ルールは変更なし。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue` を実行（/tmp/pictsumu-detekt-test-suppress.log）。型解決付き全15レポート、重複排除1183件、style/formatting 0件を維持し、テストソースのコンパイルおよび宣言順354ファイル合格。今回は注釈・設定のみの変更なので試験の再実行、コミットは行わない。

## 2026-12-05 Detekt exceptions 指摘の整理

- 型解決付き全体検査の exceptions 102件から0件にした。既知のI/O・不正JSON/保存データ・ストリームの失敗を具体的な例外型に整理し、保存データの検査失敗は原因を保持したIOExceptionへ変換する。テレメトリの不正JSON破棄はデコード失敗に限定した。取消と割込みは専用catch、保存や画像取込みの中止は従来の状態遷移と区別する。コルーチンの取消を伝播し、キューの独立した操作は引き続き隔離する。
- 広い例外捕捉が必要なUI/CLI処理境界、プラットフォーム・外部コールバック、後始末、永続化・計測キューでは、個別のcatch引数に理由付き `@Suppress("TooGenericExceptionCaught")` を付ける。グローバルな無効化・除外設定なし。
- 共通JVMのFailureCleanup.ktにwithCleanup/addCleanupFailureを追加。CLI一時ディレクトリ、Desktop共有リース復元、Androidの原子的保存・アーカイブ回収、実機ストレス試験などで、後始末の失敗が元の例外を上書きしないよう整理した。OSS読込み失敗はログに残し、試験診断・範囲外例外には原因や引数を保持。CLIの標準エラーへのスタックトレース出力と終了コードを維持した。
- 最終検査は重複排除1083件（libraries 691、complexity 184、coroutines 76、naming 76、potential-bugs 51、performance 5）。exceptions/style/formattingはいずれも0件。全ルールの統合XML/SARIFを再生成した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest --offline --continue`（/tmp/pictsumu-exception-final.log）で共通Desktop 280（新規7件を含む）、Androidホスト109、appJvm 123、CLI 7、Android JVM 37、計556件すべて成功。宣言順356ファイルとAndroid実機試験ソースのコンパイルも成功。試験プロセス非残留を確認。実機再試験・デプロイ・コミットなし。

## 2026-12-05 Detekt potential-bugs の整理

- 型解決付き検査のpotential-bugs 51件（UnreachableCode 34、UnsafeCallOnNullableType 13、UnnecessarySafeCall 4）を0件にした。通常動作する到達不能指摘は、ジェネリック型・nullable型・Composeのポインターイベント型を明示し、ラベル付きreturnやファイル名予約の汎用処理を読みやすい分岐・ループへ変更した。実際にnullとなるswapSelectionのsafe callは維持。Kotlin 2.4向けでないDetekt 1.xの推論誤りに合わせて実行されるコードを削除していない。潜在不具合ルールのSuppress・除外追加なし。
- セル設定は検証済みのImageSettingsがある場合にだけ確定可能にし、失敗履歴は不変のローカル変数でnull判定する。Material SymbolsのAdd/Remove/List/SelectAllは既存の他アイコンと同じlazy初期化に統一し、Builder以下の図柄データはHEADと空白除去後に完全一致することを確認した。
- Androidの実測用ファイル計測は消滅したFDなどのErrnoException/SecurityExceptionだけを無視する。Androidの中断取込み回収とDesktopアーカイブ入力予約は元の検査・回収・一意名制約を維持した。セル設定に無効な色・余白から確定可能になるまでを検証する新規UI試験を追加。
- 最終検査（/tmp/pictsumu-potential-final.log）は重複排除1034件（libraries 692、complexity 185、coroutines 76、naming 76、performance 5）。potential-bugs/formatting/style/exceptionsはいずれも0件。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest --offline --continue` で共通Desktop281（新規1件を含む）、Androidホスト109、appJvm123、CLI7、Android JVM37、計557件すべて合格。宣言順357ファイルとAndroid実機試験ソースのコンパイル成功。試験プロセス非残留を確認。Android実機での巨大画像測定・デプロイ・コミットは未実施。

## 2026-12-05 Detekt complexity の閾値見直し

- 設定を指定どおり `.config/detekt.yaml` に移動し、ルートと全型解決タスクで同じファイルを利用する。既存のstyle設定はそのまま移行。
- 宣言的Compose UIやコールバック・リポジトリの引数数を考慮し、CyclomaticComplexMethod 15→30、ComplexCondition 4→8、LongMethod 60→120、LongParameterList 関数6→12/コンストラクター7→16、NestedBlockDepth 4→6、LargeClass 600→1200、TooManyFunctions ファイル11→25/クラス11→40/インタフェース11→20/object11→30/enum11→25 に変更した。指摘が残る大規模関数は後続の整理対象とし、ルール自体の無効化や個別抑制は追加しない。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue`（/tmp/pictsumu-detekt-complexity-thresholds.log）で再検査。complexity 185→39件、全体1034→888件、formatting/style/exceptions/potential-bugsは0件のまま。宣言順357ファイル合格、全対象コンパイル成功。設定・文書のみ変更したためホスト試験の再実行、コミットは行わない。

## 2026-12-05 テストクラスの可視性を internal に統一

- Detekt の LibraryEntitiesShouldNotBePublic に該当するテストクラス180個（180ファイル）を internal に変更した。共通の PlatformFreeSpec は expect/actual とも internal に統一。アプリ本体の宣言や検査ルールは変更していない。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:assembleDebug :appAndroid:assembleDebugAndroidTest --offline --continue`（/tmp/pictsumu-test-internal-final.log）を実行。型解決付き15レポートの全指摘888→691件、LibraryEntitiesShouldNotBePublic 353→173件（テスト180→0件）。残りの指摘により detekt のみ失敗。宣言順357ファイル合格、共通Desktop281、Androidホスト109、appJvm123、CLI7、Android JVM37、計557件が従来と同数ですべて合格。両 APK の生成成功。
- javap で internal の AndroidLogPrinterTest が JVM の public クラスおよび public コンストラクターを持つことを確認。Pixel 7a（Android 17）に既存データ保持の上でデバッグ APK とテスト APK を更新し、AndroidJUnitRunner の log-only モードで60クラスを発見、AndroidLogPrinterTest・AndroidProjectStoreTest・AndroidImportControlTest の実行9件がすべて合格。全実機試験の再実行はしていない。ホスト試験プロセスおよび実機側の試験プロセス・ウィンドウの非残留を確認。コミットなし。

## 2026-12-05 アプリに不要なライブラリ公開範囲ルールの無効化

- 指示に従い、`.config/detekt.yaml` で LibraryEntitiesShouldNotBePublic のみ無効にした。公開ライブラリの API を最小化するためのルールであり、PicTsumu のアプリ実装には適用しない。他のルールと既存の internal 化は維持する。README の検査方針も更新。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-public-disabled.log）で型解決付き全15レポートを再生成。全指摘691→518件、対象ルール173→0件。残存指摘により detekt は失敗扱い。宣言順検査合格。設定・文書のみの変更なのでホスト/実機試験は再実行していない。コミットなし。

## 2026-12-05 Detekt LongParameterList の無効化

- 指示に従い `.config/detekt.yaml` の LongParameterList を無効にした。Compose の明示的な引数・コールバックを一律の数で制限しない。従来の関数・コンストラクターの閾値設定は削除し、他のルールは維持。README の検査方針も更新。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-parameter-list-disabled.log）で型解決付き全15レポートを再生成。LongParameterList 6→0件、complexity 39→33件、全指摘518→512件。残存指摘により detekt は失敗扱い。宣言順357ファイル合格。設定・文書のみの変更のためホスト/実機試験は再実行していない。コミットなし。

## 2026-12-05 表のドラッグ操作を PicTsumuUiState に移動

- PicTsumuUiState に読み取り専用 StateFlow<DragControl> と setDragControl を設けた。生成時は AppPref の保存値を読み、切替時は設定への書込みと StateFlow の更新を同じ関数で行う。Android/desktop の Koin 定義から実際の AppPref を注入し、TableScreen が状態を直接監視・更新する。PicTsumuApp/ TableScreen 間のモード引数と変更コールバックを削除した。移動・交換先選択中の一時 Pan は表示・操作だけに適用し、状態と設定を書き換えない。
- 設定復元と StateFlow/設定の同期を確認する共通試験を追加し、既存の矩形選択 UI 試験も StateFlow の値を確認するよう更新した。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-drag-control-state.log）成功。共通Desktop282、Androidホスト110、appJvm123、CLI7、Android JVM37、計559件すべて合格。宣言順357ファイル合格、Android 実機試験コンパイル成功、試験プロセス非残留。実機再試験・デプロイ・コミットなし。

## 2026-12-05 TableScreen のコールバックをデータクラスに集約

- ui.table に TableScreenCallbacks を追加し、画像選択・配置・削除、セル設定、表編集、サムネイル読込み、ドロップターゲットなど15個のラムダを集約した。TableScreen は state、preferences、callbacks、canChooseImage、sharedImagePending の5引数に整理した。PicTsumuApp はコールバックをキーに remember して集合を再利用し、キャプチャが変わったときだけ更新する。プラットフォーム側の既存コールバック契約と操作挙動は維持した。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-table-callbacks.log）成功。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件合格。宣言順358ファイル合格、Android実機試験ソースのコンパイル成功。CLI試験・実機再試験・デプロイ・コミットなし。

## 2026-12-05 PicTsumuApp の表コールバック引数を集約

- PicTsumuApp の15個の表操作ラムダを tableCallbacks: TableScreenCallbacks に置き換え、TableScreen まで集合をそのまま渡す。TableScreenCallbacks をモジュール間で共有可能な公開データクラスにした。Android では ViewModel をキーに集合を保持し、画像選択時には最新の共有画像状態を StateFlow から読む。Desktop ではコントローラー・ウィンドウ・フォルダ・ローカライズ済み文言をキーに保持する。Android のドロップターゲットなしという従来の既定値は維持。共通テスト用の呼び出しも更新。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-app-table-callbacks.log）成功。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件合格。宣言順358ファイル合格、Android実機試験ソースのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 SaveScreen のコールバックを集約

- ui.save に SaveScreenCallbacks を追加し、出力名・フォルダ・設定の変更、保存・プレビュー、入力の可読性と空き容量・保存先のファイル存在検査、Desktopフォルダ選択の10個のラムダを集約した。PicTsumuApp は saveCallbacks を受け取り、分解・再構成せず SaveScreen に渡す。画面の動的な値と全体の取消・結果ダイアログ用コールバックは従来どおり。Android の ViewModel と Desktop のコントローラー・ウィンドウ・保存先・表示言語文言をキーに呼び出し元で集合を保持し、従来のプラットフォーム別既定値も維持した。共通UI試験ヘルパーも更新。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-save-callbacks.log）成功。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件合格。宣言順359ファイル合格、Android実機試験ソースのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 SettingsScreen のコールバックを集約

- ui.settings に SettingsScreenCallbacks を追加し、OSSカタログの読込み、作業領域の更新・削除、プラットフォーム固有設定・外観設定の5個のラムダを集約した。PicTsumuApp は呼び出し元で生成済みの集合を SettingsScreen にそのまま渡す。OSSダイアログの表示・非同期待機は SettingsScreen 側の共通UI処理とし、失敗履歴は保存結果やエラーからも開くアプリ共通処理なので従来の共有ダイアログ制御を維持した。
- Android/desktop と試験ヘルパーを更新。設定画面試験では実際のOSSダイアログを開き、読込みと閉じる操作を検証するよう変更。既存の作業ツリーで進められていた DeveloperScreen→AdvancedScreen の改名に対して、PicTsumuApp の残っていた2参照も整合させた。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-settings-callbacks.log）成功。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件合格。宣言順360ファイル合格、実機試験ソースのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 AdvancedScreen のコールバックを集約

- ui.advanced に AdvancedScreenCallbacks を追加し、エクスポートとインポートの2個のラムダを集約した。PicTsumuApp は Android/desktop 呼び出し元で生成済みの advancedCallbacks を分解せず AdvancedScreen に渡す。アーカイブ確認・結果通知はアプリ全体の状態に連動する従来の処理を維持し、テスト用呼び出しも更新した。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-advanced-callbacks.log）成功。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件合格。宣言順361ファイル合格、実機試験ソースのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 PicTsumuApp の引数を責務別に整理

- PicTsumuApp の53引数を17引数に削減。既存の4タブのコールバック集合を維持し、AppPlatformConfig（プラットフォーム構成）、AppInteractionState（プラットフォーム固有の操作可否と保存先）、AppOperationCallbacks（中止）、AppDialogCallbacks（通知・ダイアログ操作）、ImageImportProgress（取り込み進捗）、AppDialogState（表示状態）、SavedImagePresentation（保存済み画像の文言と操作）を追加。Android/desktop 側では固定コールバック集合を remember し、変動する状態は独立して構築する。
- プレビューの画像・進捗状態・エラー、一時領域の容量、保存状態・進捗・ログ、アーカイブ確認待ち・通知は PicTsumuUiState の既存 StateFlow から直接取得。保存中かどうか、失敗履歴の利用可否も保存状態から導出し、これらを個別引数で重複して受け取らない。共有画像、権限、保存済み画像のプラットフォーム依存表示は既存の責務を維持。UI試験も保存・プレビュー状態を実際の StateFlow から取得するよう変更した。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-app-arg-groups.log）成功。最終整形後に同コマンドへ detekt を加えて再実行（/tmp/pictsumu-app-arg-groups-final.log）。共通Desktop282、Androidホスト110、appJvm123、Android JVM37の計552件すべて合格、宣言順368ファイル合格、実機試験ソースのコンパイル成功。型解決付き Detekt は527件（既存の公開ライブラリ用ルールを含む）で失敗、今回の集約コードの整形指摘は解消した。他の既存ファイルの import 指摘3件は維持。実機再試験・デプロイ・コミットなし。

## 2026-12-05 Detekt 再検査

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-recheck.log）で型解決付き全15レポートを再生成。重複排除527件（libraries 334、naming 76、coroutines 76、complexity 33、performance 5、formatting 3）。style/exceptions/potential-bugs は0件。宣言順368ファイル合格。残存指摘により detekt のみ失敗。コード変更・テスト再実行・コミットなし。

## 2026-12-05 Android の固定コールバックを Activity に保持

- MainActivity の SettingsScreenCallbacks、AdvancedScreenCallbacks、AppDialogCallbacks、TableScreenCallbacks、SaveScreenCallbacks、AppOperationCallbacks を Composition 内の remember から Activity の private val by lazy に移動した。Activity ごとに一度だけ生成し、ViewModel に Activity を捕捉するラムダを持たせない。
- 設定タブの画像閲覧権限ランチャーを既存の他のランチャーと同じ registerForActivityResult に変更し、権限状態を Activity の mutableStateOf で保持する。onCreate、権限要求結果、onResume で更新し、固定の Composable ラムダから最新の状態を読む。Compose の権限用 remember と LifecycleEventObserver は廃止した。
- `./gradlew checkKotlinDeclarationOrder :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-android-lazy-callbacks.log）成功。Android JVM37件合格、宣言順368ファイル合格、実機試験ソースのコンパイル成功。実機での権限要求再試験・デプロイ・コミットなし。

## 2026-12-05 失敗履歴データベースを必須依存に変更

- Android/desktop とも Koin から必須の FailureDatabase を取得しているため、PicTsumuApp の failureDatabase: FailureDatabase? = null を非nullableの必須引数へ変更。null のガードと SettingsScreen の showFailureHistory フラグを廃止し、設定からの失敗履歴導線を常に表示する。保存エラーだけに導線を出す従来の条件は維持。
- UI試験では Room のインメモリ FailureDatabase を生成し、Compose 破棄時に close する。設定から実際に空の失敗履歴を開き、閉じる試験を追加。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-required-failure-db.log）成功。共通Desktop283、Androidホスト110、appJvm123、Android JVM37の計553件合格、宣言順368ファイル合格、実機試験コードのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 OperationError の表示リソースを共通化

- OperationError を専用ファイルに分離し、拡張プロパティ `val OperationError.textId: StringResource` を追加した。MainActivity の13分岐の対応表をそのまま移し、`uiState.operationError?.let { stringResource(it.textId) }` で参照する。エラーの表示優先順位、リソースID、enum 値は維持。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-operation-error-textid.log）成功。共通Desktop283、Androidホスト110、Android JVM37の計430件合格。宣言順369ファイル合格、実機試験コードのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 Activity の派生 State を PicTsumuApp に直接渡す

- MainActivity の collectAsState を委譲プロパティから State インスタンスに変更。ロード状態・ビジー理由・共有/選択待ち・保存/取込み中・戻る操作の制限など、Activity が必要とする値だけを structuralEqualityPolicy 付き derivedStateOf として監視する。取込みバイト数などの変化ごとに Activity ルートの処理を再実行しない。既存の起動時・ピッカー結果・共有エラー・ライフサイクル処理の条件は維持。
- PicTsumuApp の interactionState、imageImport、dialogState、savedImage を State<T> 引数に変更し、MainActivity と Desktop の派生 State を値に展開せず渡す。定常のコールバックとプラットフォーム構成は従来の引数。UI では必要なスコープで State.value を参照する。文字列解決は派生計算の外で行うため UiText（リテラル、StringResource と書式引数）を追加し、エラーメッセージと保存結果を表示時の言語で解決する。
- AppDerivedStateUiTest で派生 State の変更による翻訳済みエラー表示・消去と、親 Composition の SideEffect 回数が増えないことを検証した。試験ヘルパーも State を渡すよう変更。
- `./gradlew checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-derived-state-final.log）成功。共通Desktop284、Androidホスト110、appJvm123、Android JVM37の計554件合格、宣言順371ファイル合格、実機試験コードのコンパイル成功。実機再試験・再コンポーズの実機計測・デプロイ・コミットなし。

## 2026-12-05 Detekt performance 指摘の確認

- `./gradlew detekt --offline --continue --console=plain`（/tmp/pictsumu-detekt-performance-recheck.log）で最新の型解決付きレポートを生成し、performance 指摘箇所を確認。コード修正・コミットなし。

## 2026-12-05 Detekt performance の指摘を解消

- Android/Desktop の回収アクションを vararg から Iterable<() -> Unit> へ変更。既存の回収順、独立処理の継続、例外集約、割込み・キャンセル処理は維持し、4箇所の toTypedArray/スプレッドを除去した。固定アクションの呼び出しも listOf に変更。
- TelemetryEventDao.deleteByUuid を Collection<String> に変更し、PostHogSender から既存の UUID 集合を直接渡す。Android/Desktop の Room 生成コードが集合の size と直接イテレーションでバインドすることを確認。UiText.resolve は Compose Resources の API が vararg を要求するため、理由を明記して関数単位で SpreadOperator を抑制した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-performance-final.log）で型解決付き全15レポートを再生成。performance 6→0件、全指摘525件。残存指摘により detekt のみ失敗。共通Desktop284、Androidホスト110、appJvm123、CLI7、Android JVM37の計561件すべて合格、宣言順371ファイル合格、実機試験コードのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 Detekt の安全に修正できる指摘を整理

- formatting/style 計4件を修正。FunctionNaming は Compose の命名規約に合わせて `ignoreAnnotated: [Composable]` とし、通常の命名検査は維持した。NoNameShadowing の6箇所を役割が分かる名称へ変更、TableMovement.kt→TableMove.kt、TableGridEdit.kt→GridEdit.kt として型名に一致させた。naming 76→0件。
- suspend のテスト本体内で待機していた21箇所の Thread.sleep を delay に置換し、非 suspend ヘルパー等の待機は維持。冗長 suspend 指摘の UI試験ヘルパーは翻訳済みラベルを先に取得し通常関数にした。共有画像受付と保存前検査の長い条件式2件を責務別の条件に分け、保存前検査では一つの EditorSnapshot から状態を確認する。
- 公開ライブラリ用の戻り値型・data class 規則（336件）、Dispatcher 注入方式（54件）、大規模構造変更が必要な complexity（31件）は今回変更しない。他のルールの無効化や一括Suppressは行っていない。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-detekt-safe-final.log）で型解決付き15レポートを再生成。全指摘525→421件。formatting/style/naming/exceptions/potential-bugs/performance は0件。残存指摘により detekt のみ失敗。共通Desktop284、Androidホスト110、appJvm123、CLI7、Android JVM37の計561件合格、宣言順371ファイル合格、実機試験ソースのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 LibraryCodeMustSpecifyReturnType の無効化

- 指示に従い、`.config/detekt.yaml` で公開ライブラリの関数・プロパティに戻り値型の明示を要求する LibraryCodeMustSpecifyReturnType を無効にした。アプリでの型推論を許容し、他のルールは維持。README の検査方針も更新。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-return-type-disabled.log）で型解決付き全15レポートを再生成。対象ルール281→0件、全指摘421→140件。残存指摘により detekt のみ失敗。宣言順371ファイル合格。設定・文書のみ変更したため試験の再実行、コミットなし。

## 2026-12-05 ForbiddenPublicDataClass の無効化

- 指示に従い公開ライブラリのバイナリ互換性を目的とする ForbiddenPublicDataClass を `.config/detekt.yaml` で無効にした。アプリ内部の状態・コールバック集合で data class を許容し、他のルールは維持。README も更新。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-public-data-class-disabled.log）で型解決付き全15レポートを再生成。対象ルール55→0件、全指摘140→85件。残存指摘により detekt のみ失敗。宣言順371ファイル合格。設定・文書のみ変更したため試験の再実行、コミットなし。

## 2026-12-05 DispatcherProvider による Dispatcher 注入

- DispatcherProvider に default/unconfined を追加し、実際の Dispatcher を選ぶ責務は DispatcherProviderImpl に集約（DIの実装だけ InjectDispatcher を理由付き抑制）。CLIのProviderはこの実装へ委譲し、Main非対応の契約を保持する。Androidの前景追跡スコープ・保存失敗スコープはKoin初期化後に遅延生成する。
- 保存画面、OSS読込み、サムネイル読込みは LocalDispatcherProvider の Koin バインディングから IO を取得する。Roomの失敗履歴/テレメトリDBは注入された Provider の IO をクエリコンテキストに使用し、ローカルKoinモジュールも get() で明示注入する。独立UI/DB/並行処理試験には実際のDispatcherを返すテストProviderを渡し、グローバルKoinの競合を作らない。既存の専用IO executorやMainコンテキストの制約は維持。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-detekt-dispatcher.log）で共通Desktop284、Androidホスト110、appJvm123、CLI7、Android JVM37の計561件すべて合格。宣言順374ファイル、実機試験コードのコンパイル成功。整形修正後 `./gradlew detekt :common:desktopTest --offline --continue --console=plain`（/tmp/pictsumu-detekt-dispatcher-clean.log）もDesktop284件合格。型解決付き全15レポートで InjectDispatcher 54→0件、全指摘85→31件（complexityのみ）。残存指摘によりdetektのみ失敗。実機再試験・デプロイ・コミットなし。

## 2026-12-05 NativeRenderTest の FreeSpec 移行を完成

- NativeRenderTest の単一用途の旧テストメソッドを FreeSpec のテスト本文へ移し、描画基礎10件・色空間/HDR 15件（外部資料によるopt-in 2件を含む）・中止/失敗10件の3クラス（NativeRenderTest、NativeRenderColorTest、NativeRenderCancellationTest）に分割した。3種類の複数ケース共通処理はパラメータをループして名前付きテストとして直接登録する。試験名、入力、期待値、opt-in引数を維持。NativeRenderFixture に作業ディレクトリの開始・回収と描画要求生成・イベント記録を集約。ネイティブスレッドの一時FD観測の実時間ポーリングは共有非suspendヘルパーにして従来の1ms間隔を維持。
- README.md と自動試験計画のクラス指定手順を更新。以前の実績記録は当時のクラス名のまま残した。
- `./gradlew detekt checkKotlinDeclarationOrder :appAndroid:assembleDebug :appAndroid:assembleDebugAndroidTest --offline --continue --console=plain`（/tmp/pictsumu-native-render-split-final.log）で両 APK 生成、宣言順377ファイル合格。LargeClass 1→0件、NativeRender系列の指摘6→0件、全指摘31→25件（別のcomplexityのみ）。残存指摘により detekt のみ失敗。
- Pixel 7a/Android 17 に既存データを保持してデバッグAPK/試験APKを導入し、AndroidJUnitRunnerで3クラスの既定33試験すべて合格（12.131秒、/tmp/pictsumu-native-render-split-device.log）。開始PID・時刻を記録し、終了時に試験プロセスとウィンドウの非残留を確認。外部HDR資料を使用するopt-in 2件は再実行していない。ホスト試験再実行、コミットなし。

## 2026-12-05 PicTsumuUiState の拡張関数への責務分離

- セル選択4関数、表更新2関数、出力設定3関数をそれぞれ PicTsumuUiStateSelection.kt、PicTsumuUiStateTable.kt、PicTsumuUiStateOutput.kt の拡張関数へ移動した。編集可否の検査も EditorSnapshot の内部拡張関数とした。
- MutableStateFlow は非公開のままとし、状態更新は internal な updateEditorSnapshot を経由して原子的に行う。既存の検証、選択解除、出力設定の下書き保持、ビジー制約は維持し、呼び出し側の import を更新した。キュー・ライフサイクル管理は本体に残した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-state-extensions.log）を実行。型解決付き15レポートで PicTsumuUiState の TooManyFunctions を解消し、全指摘25→24件。残存の TooManyFunctions は DesktopController（54関数）のみ。残存指摘により detekt のみ失敗。共通Desktop284、Androidホスト110、appJvm123、CLI7、Android JVM37の計561件合格。宣言順380ファイル合格、実機試験コードのコンパイル成功。実機再試験・デプロイ・コミットなし。

## 2026-12-05 EDT 通知・直接スレッド起動のコルーチン移行

- DesktopController に寿命を管理する CoroutineScope を置き、ダイアログ・進捗監視・回収再試行・終了処理をその子コルーチンで管理する。SwingUtilities.invokeLater をなくし、非 suspend な進捗等の通知は所有者の Main コルーチンに橋渡しし、suspend な処理の画面反映は withContext(main) を使う。Main のファイルピッカーもダイアログスコープの Main 上で起動する。回収タイマーと進捗ポーリングの待機には delay を使用する。
- 受付済みの独立 IO 作業を子スコープに移し、既存の直列 IO Executor は CoroutineDispatcher として維持する。設定書込み完了待ちは CompletableDeferred と withTimeoutOrNull を使用する。終了時に操作スコープを中止・待機し、renderer と受付済み IO・設定書込みを回収してから入力リースを解放する。
- DesktopRender は所有スコープでプロセスの stdout/stderr 読取り、stdin 送信、終了監視、中止通知を実行する。入出力を coroutineScope の子として完了まで待ち、出力読取り／進捗コールバック失敗時もプロセスを回収する。強制終了を含む既存の中止制御を維持し、close は所有スコープの完了まで待機する。Android の画像プロバイダー中止は取込みごとの IO スコープを所有し、取込み完了時に受付済みの通知を完了させる。DispatcherProvider は製品の DI から渡す。
- テスト中の kotlin.concurrent.thread も coroutineScope/launch/CompletableDeferred/delay に移行。巨大画像計測の sampler は試験の子とし、計測終了を待ってから native ハンドルを解放する。JVM API が Thread を引数に要求する shutdown hook のみ明示的 Thread 生成を維持した。PLAN と README を更新。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-coroutine-verified2.log）を実行。進捗コールバック失敗時の子プロセス回収試験を追加し、共通Desktop284、Androidホスト110、appJvm124、CLI7、Android JVM37の計562件合格。宣言順380ファイル合格、Android実機試験コードのコンパイル成功。型解決付き15レポートの Detekt 指摘は既存の complexity 24件のみで、detekt のみ失敗。
- デバッグAPK/試験APKの生成成功（/tmp/pictsumu-coroutine-device-build.log）。Pixel 7a/Android 17 に既存データを保持して導入し AndroidImportControlTest の3件すべて合格（0.667秒、/tmp/pictsumu-coroutine-device.log）。試験PIDを記録し終了後の試験プロセス・ウィンドウの非残留を確認。opt-in巨大画像計測、Windows実機、Desktop配布版のデプロイ、コミットは未実施。

## 2026-12-05 Desktop の Swing EDT ディスパッチャー明示化

- Desktop では元から kotlinx-coroutines-swing が実行時依存にあり Dispatchers.Main は EDT で動作していた。DesktopDispatcherProvider を追加して main/mainImmediate を Dispatchers.Swing と Swing.immediate に明示的に固定し、Koin のバインディング・DesktopController の既定値・共通 UI キューへ適用した。既存依存を runtimeOnly から implementation に変更しただけなので配布時の依存集合は変わらない。
- 保存の開始・最終進捗反映を withContext(main) にし、進捗監視を保存コルーチンの子として終了前に cancelAndJoin する。取込みの同期コールバックは withContext(ioDispatcher) の子として Main に launch し、取込み完了までに待機する。汎用 launchUi ヘルパーを廃止。非suspend のリポジトリ回収通知のみ所有者スコープへ直接 launch する。クローズ時の通知抑制も維持した。
- Swing の compile classpath 追加に伴う Detekt の誤検出を避けるため、JvmPrefStore の受信結果の型を SaveRequest と明示した。実行時の動作は変更していない。
- `./gradlew detekt checkKotlinDeclarationOrder :appJvm:test --offline --continue --console=plain`（/tmp/pictsumu-explicit-swing-verified.log）を実行。Desktop124件すべて合格。Koin の Provider の型・Swing と Swing.immediate の同一性、io→main→io のスレッド遷移、共通UIキューのEDT実行を確認。宣言順381ファイル合格。型解決付き15レポートの既存 complexity 24件のみ、detekt のみ失敗。DesktopController の関数数54→52。PLAN 更新。Androidには変更なし、実機再試験・デプロイ・コミットなし。

## 2026-12-05 DesktopController の専用 IO Executor 廃止

- 共通操作キューが表の読込み・取込み・編集・設定書込み・描画を逐次実行するため、専用の newSingleThreadExecutor と asCoroutineDispatcher は不要と判断し廃止した。I/O は注入された DispatcherProvider.io 上で実行する。独立したファイル操作は IO の limitedParallelism(1) 上の子スコープで同時実行数を制限するが、専用スレッドは作成しない。
- 終了時は renderer の中止・回収、最後の受付済み設定書込み完了を待った後、uiState.closeQueue() で操作と回収コールバックの終了を待ち、独立ファイル操作の Job も完了させてからアーカイブと入力リースを回収する。Executor の shutdown/awaitTermination/shutdownNow を廃止。確認取消済みアーカイブの一時領域回収は、終了時のキャンセルによって失われないようにした。
- PLAN と DesktopInputLease の説明を更新。新規回帰試験で、操作キューのキャンセル後の回収が完了するまで終了コールバックを呼ばず入力リースを保持し、完了後は再取得できることを検証した。
- `./gradlew detekt checkKotlinDeclarationOrder :appJvm:test --offline --continue --console=plain`（/tmp/pictsumu-remove-io-executor-final.log）で Desktop125件すべて合格、宣言順381ファイル合格。型解決付き15レポートの既存 complexity 24件のみ、detekt のみ失敗。appJvm 製品ソースの Executor 生成・asCoroutineDispatcher・awaitTermination・shutdownNow は0件。Android変更なし、実機再試験・デプロイ・コミットなし。

## 2026-12-05 DesktopParentDeathTest のブロッキング処理整理

- ファイル生成・記録・要求準備・パイプ読取りを注入された IO ディスパッチャー上で実行。親 JVM の出力読取りは専用 Executor/Future.get ではなく supervisorScope の async と withTimeout に変更し、プロセス終了は Process.onExit().await() で待つ。ハーネスの Thread.sleep も delay に移行した。
- renderer の ProcessHandle は val とし、起動済み親プロセスの子であることを確認してから所有集合に追加。PID と開始時刻を記録する。正常終了・失敗・タイムアウト・キャンセルでは NonCancellable + IO で所有プロセスを回収し、出力読取りの Job を待ってから作業領域を削除する。既存の Gradle システムプロパティ pictsumu.test.root/classpath は名前を維持した。Detekt 1.x による supervisorScope の suspend 誤検出のみ理由付きで関数単位の抑制を追加。
- `./gradlew detekt checkKotlinDeclarationOrder :appJvm:test --tests '*DesktopParentDeathTest*' --offline --continue --console=plain`（/tmp/pictsumu-parent-death-coroutines-verified.log）で Linux の render/thumbnail 両試験合格（計2件）、宣言順381ファイル合格、型解決付き15レポートの既存 complexity 24件のみ。試験が起動したプロセスの終了・作業ディレクトリ回収を確認。IDE の個別 Inspection の再実行、Windows 実機・全ホスト試験・コミットは未実施。

## 2026-12-05 Kotest と kotlinx-coroutines-test の DispatcherProvider 連携

- 共通Desktop試験に製品の coroutines と同バージョンの kotlinx-coroutines-test-jvm を明示依存として追加。Kotest 6.2.7 の coroutineTestScope = true と testScheduler を利用する CoroutineTestDispatcherProvider、TestScope.testDispatcherProvider を追加した。main/io/default は StandardTestDispatcher、unconfined は UnconfinedTestDispatcher とし、すべて同一のテストごとの TestCoroutineScheduler を共有する。仮想ディスパッチャーには実 EDT の immediate 区別がないため mainImmediate は main とする。Dispatchers.setMain によるグローバルな置換は行わない。
- UiQueueTest の決定的な18試験を Kotest の仮想時間とテスト所有 Scope へ移した。実際の並行競合を検証する4試験だけ coroutineTestScope = false を明示し、実 Dispatcher 上の coroutineScope/async/CompletableDeferred を使う。専用 Executor・CountDownLatch・Future.get を廃止し、withTimeout の時間指定を Duration に統一。カウンター/フラグは val の Atomic 型に変更。受信開始前の中止は StandardTestDispatcher のスケジューリングで決定的に検査する。
- PostHogCaptureApiTest は Room・ローカル HTTP・実時間 Retry-After を検証するため、仮想時間を適用せず実 IO で実行。受信開始前の close 試験にはスレッドを占有せず dispatch を保留するゲートを用い、専用 Executor・ラッチを除去した。capture は suspend API を直接呼び、runBlocking の二重使用を廃止。HTTP ハンドラーと試験間のフラグ・カウンターに Atomic 型を使い、例外ファイルの時刻の parse 結果も検証する。製品コードと送信先は変更なし。
- README に実時間／仮想時間の選択方針と実行手順を記載。新規 Provider 試験で全5ディスパッチャーの同一 scheduler と合計5時間の仮想経過を検証（実時間約16ms）。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest --offline --continue --console=plain`（/tmp/pictsumu-test-dispatchers-verified.log）を実行。共通Desktop285件すべて合格（UiQueue22、PostHogCapture18、新規Provider1を含む）。宣言順382ファイル合格。型解決付き15レポートで既存 complexity 24件のみ、detekt のみ失敗。IDE 個別Inspection・Android実機・その他ホスト試験の再実行・コミットなし。

## 2026-12-05 PostHogCaptureApiTest の実 IO 境界の明示

- IDE が独自 DispatcherProvider.io の実 IO 性質を判定できない可能性に対応し、実 I/O 統合試験の外側を withContext(Dispatchers.IO) で明示した。テスト対象の DI は維持し、テストクラスの InjectDispatcher のみ理由付き抑制。冗長な修飾名を除去し、HTTP ハンドラーと試験本体で共有する記録リストを同期化した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest --tests '*PostHogCaptureApiTest*' --offline --continue --console=plain`（/tmp/pictsumu-posthog-inspection.log）で18件合格、宣言順382ファイル合格。対象ファイルの Detekt 指摘0件。全体は既存の complexity 24件と別ファイルの RedundantSuspendModifier 1件で detekt のみ失敗。IDE 固有の Inspection 再実行・コミットなし。

## 2026-12-05 PostHogCaptureApiTest の Kotest 仮想時間移行

- 18試験すべて coroutineTestScope = true とし、各試験の testDispatcherProvider を Koin と Room のクエリコンテキストへ注入した。送信時刻も同一 testScheduler の経過に連動する仮想 Clock を使用する。HTTPサーバー・ファイル等の実IO境界と外部I/Oを待つタイムアウトは既存の実IOを維持する。
- PostHogEventQueue に受付済み書込みを suspend で待てる closeSuspending() を追加し、AutoCloseable.close() は同期境界として委譲する。テストは suspend 版を使用する。専用 PausedIoDispatcher を廃止し、StandardTestDispatcher と CoroutineStart.UNDISPATCHED、testScheduler.runCurrent() で受付済みなのに未実行のイベントの終了競合を決定的に検証する。
- 送信許可待ちでの実時間sleepを scheduler の実行制御へ変更。lazyDuration の終了時フラッシュが仮想30秒を経過せず完了すること、Retry-After: 1 が仮想時計上で正確に1秒となることを検証する。HTTP通信そのものは127.0.0.1の実サーバーを維持し、本番送信先は変更しない。README の試験指針を更新。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-posthog-virtual-verified.log）を実行。共通Desktop285（PostHogCaptureApiTest 18件、実時間約1.0秒）、Androidホスト110、appJvm125、CLI7、Android JVM37の計564件すべて合格。宣言順382ファイル合格、実機試験ソースのコンパイル成功。変更対象の Detekt 指摘0件、全体は既存の complexity 24件と別ファイルの RedundantSuspendModifier 1件で detekt のみ失敗。実機再試験・コミットなし。

## 2026-12-05 Detekt 再検査と JVM テスト環境の修復

- 共通 DispatcherProviderImpl の削除と各プラットフォーム Provider の新設に対し、残存参照を AndroidDispatcherProvider、SwingDispatcherProvider、独立した CLI Provider、共通Desktop試験用実 Provider に揃えた。DesktopRender の単独コンストラクターは Swing Provider を既定値とし、アプリの明示 DI を維持しながら Koin 未初期化の単独試験・親JVMハーネスでも動作するようにした。
- 途中のホスト試験で Java 25（class major 69）の生成物が Java 21 JVM（major 65）へ混入し UnsupportedClassVersionError が発生した。common/appJvm/cliJvm に jvmToolchain(21) を指定し、Kotlin 出力を非インクリメンタルに再生成。古い Android Main runtime/aar/full の中間JARと appAndroid runtime JARもタスク単位で再生成した。README にJDK要件を追記。
- `./gradlew :common:bundleAndroidMainClassesToRuntimeJar --rerun :common:syncAndroidMainLibJars --rerun :common:createFullJarAndroidMain --rerun :appAndroid:bundleDebugClassesToRuntimeJar --rerun :appJvm:test :common:desktopTest :cliJvm:test :common:testAndroidHostTest :appAndroid:testDebugUnitTest detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-jvm21-final.log）で共通Desktop285、Androidホスト110、appJvm125、CLI7、Android JVM37の計564件すべて合格。共通コンパイル対象と中間JARのclass major 65を確認。全15型解決付きDetektレポートで26件（complexity24、NoMultipleSpaces1、RedundantSuspendModifier1）残存、detekt のみ失敗。宣言順383ファイル合格、実機試験ソースのコンパイル成功。実機・デプロイ・コミットなし。

## 2026-12-05 DesktopRender の DispatcherProvider 明示注入

- DesktopRender の既定 Provider を廃止し、全コンストラクターで DispatcherProvider を必須引数とした。アプリ本体は従来通り Koin DI を受けた DesktopController から渡す。単独試験・親プロセス試験ハーネスではグローバル Koin に依存せずテスト側から明示注入する。
- appJvm のテスト依存に kotlinx-coroutines-test-jvm を明示追加し、TestCoroutineScheduler に由来する RendererTestDispatcherProvider を実装。main/default/unconfined は仮想ディスパッチャー、実際の Process.waitFor・パイプ読み取りを実行する io は実 IO を使用する。全ての直接 Renderer 生成試験をテスト用 Provider の注入へ変更。DesktopRenderTest は runTest、DesktopCancellationTest は Kotest coroutineTestScope = true で試験の testScheduler を使う。OS の終了待機／タイムアウトは実時間を維持する。
- README 更新。`./gradlew :appJvm:test detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-renderer-test-inject-final.log）で Desktop125件合格、宣言順384ファイル合格。型解決付き15レポートの既存26件のみ、detekt のみ失敗。実機・デプロイ・コミットなし。

## 2026-12-05 Detekt 再検査

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-latest.log）を実行。型解決付き15レポートの集計結果は26件で前回と同じ（LongMethod 13、CyclomaticComplexMethod 9、TooManyFunctions 1、NestedBlockDepth 1、NoMultipleSpaces 1、RedundantSuspendModifier 1）。宣言順384ファイル合格。入力変更のない個別解析はGradleのUP-TO-DATE判定を使用。コード修正・試験再実行・コミットなし。

## 2026-12-05 TableScreen と SaveScreen の責務分割

- TableScreen を画面の組み立てに限定し、操作・ダイアログ待機を TableActions、ツールバーを TableToolbar、表示範囲とズーム・スクロール状態を TableViewport / TableViewportState、ジェスチャーを TableViewportGestures、セル描画を TableGridContent / TableGridContext / TableCell に分離した。選択・移動・交換・長押し・右クリック・ドラッグ操作、結合セルの描画と座標判定を維持した。矩形確定コールバックの rememberUpdatedState はイベント時に参照し、再コンポーズ中に参照して更新ループを作らないようにした。
- SaveScreen は画面の組み立てに限定し、出力名・寸法・ディスク容量・入力読取り可否と保存直前の再検査を SaveInspection、ツールバーを SaveToolbar、プレビュー要求と表示を SavePreviewPanel、出力情報と設定項目を SaveOutputInformation / SaveOutputSettings に分離した。プレビューの再利用条件・保存の可否判定・既存コールバックを維持した。
- 型解決付き15レポートの Detekt 指摘は19件（LongMethod 10、CyclomaticComplexMethod 6、TooManyFunctions 1、NestedBlockDepth 1、RedundantSuspendModifier 1）。分割対象のファイルに指摘なし。ルール・しきい値・抑制の追加変更なし。宣言順397ファイル合格。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-screen-split-verified.log）で共通Desktop285、Androidホスト110、appJvm125、CLI7、Android JVM37の計564件すべて合格。Android実機試験ソースのコンパイルも成功。既存指摘による detekt のみ失敗。今回の試験子プロセスの終了を確認。実機再試験・デプロイ・コミットなし。

## 2026-12-06 Desktop の画面状態を Controller の StateFlow に集約

- DesktopMainContent から editorSnapshot の直接購読と derivedStateOf による画面状態の組み立てを除去。DesktopController は共通 editorSnapshot の同一 StateFlow を公開し、loadStatus、interactionState、dialogState、savedImagePresentation、imageImport、desktopOutputFolder、shutdownState を公開する。Desktop が持つドロップ待機・通知・取込み進捗・終了状態は MutableStateFlow を唯一の値として保持し、旧来の同期アクセスも同じ値を参照する。派生 Flow は DesktopMain のライフサイクルスコープで Eagerly に維持する。保存完了の操作ラムダは安定したインスタンスとし、文字列は Compose 時に解決する。
- 保存先 Flow の所有も DesktopMain から Controller に移動し、UIを購読していない間も更新する。作業中の保存先 State API と明示ライフサイクル注入への移行で残っていた SaveScreen、Android・共通UI試験の接続、および Desktop 試験のコンストラクター／保存先引数を整合させた。
- `./gradlew :common:desktopTest :common:testAndroidHostTest :appAndroid:compileDebugKotlin :appJvm:test :appJvm:detektCompileKotlin :appJvm:detektCompileTestKotlin checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-desktop-stateflow-verified.log）を実行。共通Desktop285、Androidホスト110、Desktop126件の計521件合格、Androidコンパイル成功。最終版の Desktop126件・宣言順401ファイル等も再検査（/tmp/pictsumu-desktop-stateflow-final.log）。Desktop の型解決付き Detekt の既存指摘9件（今回追加の派生状態・試験コードに指摘なし）。新規の仮想時間試験で Composition や購読なしのロード状態・ビジー・ドロップ待機・保存完了操作・通知・保存先更新を検査（/tmp/pictsumu-desktop-stateflow-regression.log）。実機・デプロイ・コミットなし。

## 2026-12-06 Desktop の AppInteractionState の算出条件を明示

- 初期値と combine の更新値を同じ desktopInteractionState 関数で生成し、4項目すべて明示した。canChooseImage はロード済み・アイドル・ドロップ確認待ちでない場合のみ true。sharedImagePending は Android 固有の共有画像待機なので false、canEditOutputName と previewEnabled は Desktop の機能許可として true とする。実際の保存メタデータ編集・プレビュー起動の操作可否は既存の共通編集状態で制御する。
- 仮想時間試験に初期値・ロード失敗・ロード完了時の4項目を検証するケースを追加。`./gradlew :appJvm:test checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-interaction-state.log）で Desktop126件、宣言順401ファイル合格。実機・コミットなし。

## 2026-12-06 DesktopController のライフサイクル・画面操作の所有権統合

- Controller が自身の DispatcherProvider.main から lifecycleScope を生成し、PicTsumuUiState も同じスコープを queueScope として構築する。DesktopMain のスコープ・Koin の UI state singleton を廃止。ダイアログ、独立ファイル操作、派生 StateFlow、操作キューは Controller の所有スコープに属する。終了時は従来の回収順序を守ってから所有スコープをキャンセルし、DesktopMain の finally から closeAndJoin() で終了を待つ。既に終了要求済みでも二重に処理しない。
- DesktopMain に残っていた各種画面コールバックを Controller 所有の DesktopScreenCallbacks へ移し、画像選択・アーカイブ選択・保存先選択とウィンドウ弱参照を DesktopFilePicker へ分離。Window の DisposableEffect で参照を登録・解除する。既存のファイル選択予約・言語解決・画像選択フォルダ記憶を維持し、作業領域の容量検査は Controller の root を利用する。Controller のテスト用ライフサイクル外部注入を廃止し、テストは DispatcherProvider を供給する。
- DesktopPresentationStateTest で仮想時間による owned queue の実行、コールバック同一性、二重終了要求、ダイアログ子スコープ終了、終了後キュー受付停止を確認。Koin 経由の EDT 試験は Controller が所有する状態を用いる。PLAN・README 更新。`./gradlew :appJvm:test :appJvm:detektCompileKotlin :appJvm:detektCompileTestKotlin checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-controller-owned-clean.log）で Desktop126件・宣言順402ファイル合格。新規ファイルに Detekt 指摘なし。closeAndJoin の suspend 誤検出は理由付き関数単位抑制。DesktopController は終了待機関数追加により53関数。実機・ネイティブピッカーの手動操作・デプロイ・コミットなし。

## 2026-12-06 Desktop の単一用途コールバック委譲関数を削減

- 表編集の12個の薄い Controller メソッドを廃止し、DesktopScreenCallbacks のラムダに個別のリポジトリー操作とエラーリソース・回収指定を直接記述した。editTable は共通のビジー予約・直列キュー・IO・エラー通知境界として維持し、操作を DesktopProjectRepository のレシーバーラムダで受ける。
- 出力名・出力設定変更もコールバックに移し、persistOutputSettings は共通の書込み・終了待機境界として維持。単一用途の通知解除と保存／取込み中断も直接ラムダ化し、Controller の private な状態は外部公開しない。保存・プレビュー・アーカイブ処理、および保存開始でも使う dismissSavedImage は独立操作として維持。Controller メソッド数は53→35となり、TooManyFunctions の検出が解消した。
- テストは廃止した委譲メソッドではなく製品と同じコールバックを実行するよう変更。既存の Main.kt のトップレベル宣言の末尾カンマを修正し、先行変更の desktopPrefModule 必須プリンター引数を試験側へ反映した。
- `./gradlew :appJvm:test :appJvm:detektCompileKotlin :appJvm:detektCompileTestKotlin checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-desktop-callback-inline-final.log）で Desktop126件・宣言順402ファイル合格、型解決付きDesktop Detekt は既存指摘7件のみ。実機・デプロイ・コミットなし。

## 2026-12-06 Detekt 再検査

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-20261206.log）で全15レポートを集計。重複除外後44件（Indentation 11、LongMethod 9、TooGenericExceptionCaught 6、CyclomaticComplexMethod 5、ArgumentListWrapping 5、NoUnusedImports 3、MaximumLineLength 1、MaxLineLength 1、NestedBlockDepth 1、UnusedPrivateProperty 1、RedundantSuspendModifier 1）。TooManyFunctions 0件。MainActivity.kt が20件。宣言順402ファイル合格、コンパイル成功。検査のみでコード修正・テスト実行・コミットなし。

## 2026-12-06 Detekt 再検査（28件）

- 現行 Controller の直接コールバックプロパティへの移行に伴うテストの旧 screenCallbacks 参照を更新。`./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-20261206-recheck-final.log）で型解決付き15レポートを集計し28件（LongMethod 9、TooGenericExceptionCaught 6、CyclomaticComplexMethod 5、NoUnusedImports 3、LargeClass 1、UnusedPrivateProperty 1、NestedBlockDepth 1、EmptyKtFile 1、RedundantSuspendModifier 1）。TooManyFunctions 0件。宣言順402ファイル合格。LargeClass は DesktopController、EmptyKtFile は DesktopScreenCallbacks.kt。
- `./gradlew :appJvm:test --offline --console=plain`（/tmp/pictsumu-detekt-recheck-desktop-test.log）で126件合格。製品コードの修正・コミットなし。

## 2026-12-06 TooGenericExceptionCaught の無効化

- Kotlin では検査例外による契約がなく、アプリケーション境界では広い例外捕捉が必要なため、`.config/detekt.yaml` の exceptions.TooGenericExceptionCaught を無効化した。他の例外処理ルールと製品コードは変更しない。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-no-generic-catch.log）で型解決付き15レポートの指摘28→22件、対象ルール0件、宣言順401ファイル合格。テスト再実行・コミットなし。

## 2026-12-06 容易に修正できる Detekt 指摘の整理

- 未使用import3箇所とアーカイブ名のリトライ未使用変数を除去。DesktopInputLease の排他ロック下の初期化・回収を独立関数に分離し、ロックの取得と解放順序を維持。DesktopParentDeathTest の supervisorScope に対する suspend 誤検出は既存の理由コメントに対応する関数単位抑制を追加した。先行変更で削除済みの DesktopScreenCallbacks.kt の古い EmptyKtFile 指摘も全再検査で消失。
- PreviewViewport のズームボタン、FileNameDialog のプリセット選択、CellSettingsDialog のプレビュー・寸法表示、BulkCellSettingsDialog・OutputLayoutDialog の確定値組み立てを独立関数に分離。画面の体裁・状態所有・入力検証とジェスチャーを維持する。TableLayout.plan の最終スケール計算、runCli の出力形式／プレビューオプション検証と不足寸法の取得を分離し、計算・実行順を維持した。
- 先行変更で AppTheme が PicTsumuApp の呼び出し側へ移動したため、共通Desktop試験の TestPicTsumuApp も製品と同じテーマ適用境界に変更。初回の色検査5件の失敗は再検証で解消した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-easy-detekt-fixes-final.log）で共通Desktop285、Androidホスト110、appJvm126、CLI7、Android JVM37の計565件すべて合格、宣言順401ファイル合格、Android実機試験コードのコンパイル成功。型解決付き15レポートの指摘22→6件（LongMethod 2、CyclomaticComplexMethod 3、LargeClass 1）。残課題は MainActivity.onCreate、PicTsumuApp、TableMove.prepareMove、DesktopController の大規模な責務分割。実機・手動表示試験・デプロイ・コミットなし。

## 2026-12-06 PicTsumuApp.kt の単一関数化

- ProjectLoadStatus を ProjectLoadStatus.kt、shortSnackbarMessage とその文字数定数を SnackbarMessage.kt、ナビゲーションのタブストリップと最小タブ幅定数を AppTabStrip.kt へ移動した。履歴ダイアログを開くローカル関数は同じ状態・スコープを参照するコールバックラムダへ変更。PicTsumuApp.kt の関数宣言は PicTsumuApp の1つのみ。表示順序、幅、スクロール、無効化条件、Snackbar の切り詰め、ダイアログ制御は維持。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:compileKotlin :appAndroid:compileDebugKotlin --offline --continue --console=plain`（/tmp/pictsumu-app-single-function.log）で共通Desktop285・Androidホスト110の計395件合格、宣言順404ファイル合格、双方のアプリコンパイル成功。ユーザー変更後のしきい値で残るDetekt指摘は3件（MainActivity.onCreate、TableMove.prepareMove の CyclomaticComplexMethod、DesktopController の LargeClass）。分離ファイルに指摘なし。実機・デプロイ・コミットなし。

## 2026-12-06 Android MainActivityContent のファイル分離

- MainActivity.onCreate の setContent 内の画面構築を MainActivityContent.kt のトップレベル Composable へ抽出。ViewModel、Lifecycle、Window/WindowManager、各画面コールバック、保存済み画像の外部起動コールバックを明示引数とし、Activity の private な OS 操作やコールバックを公開しない。各状態購読、LaunchedEffect、戻る操作抑止、テーマとシステムバー、画像共有・保存結果表示の条件を維持。
- `./gradlew detekt checkKotlinDeclarationOrder :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-main-activity-content.log）で Android JVM37件合格、宣言順405ファイル合格、実機試験コードのコンパイル成功。型解決付きDetektは3件のまま（MainActivityContent の complexity44、TableMove の complexity44、DesktopController の LargeClass）。MainActivity.onCreate の指摘は解消。最終import整理後も Android試験・コンパイル成功（/tmp/pictsumu-main-activity-content-final.log）。実機・デプロイ・コミットなし。

## 2026-12-06 Android の派生画面状態を ViewModel の StateFlow に移行

- MainViewModel が viewModelScope 上の AndroidPresentationState を所有し、ロード・ビジー・保存・取込み・保留画像・全画面進捗・操作可否・ダイアログ・保存済み画像の StateFlow を公開する。元の StateFlow から map/combine/stateIn(Eagerly) で生成し、初期値にも同じ投影を使用。MainActivityContent の remember/derivedStateOf による派生状態構築を除去し、collectAsState で共通 UI に State を渡す。ライフサイクル依存の LaunchedEffect と既存の受入・エラー消費条件は維持。
- 保存完了の表示文言は UiText.Resource、操作は AndroidSavedImageActions と LocalPublishedImageLauncher に分離。ViewModel に Activity の参照を保持させず、現在の Activity を外部起動のコールバックとして Composition から提供する。Android 固有の共有画像待機と通知優先順位は維持。
- Android JVM試験に kotlinx-coroutines-test-jvm を追加し、AndroidPresentationStateTest で Composition なし・仮想時間による2試験を実施。ロード・ビジー・保留画像・取込みの中断可否・全画面進捗・通知の優先順位・保存完了文言の更新を検証。PLAN・README 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-android-presentation-flow-verified.log）で Android JVM39件合格、宣言順408ファイル合格、Android実機試験コードのコンパイル成功。型解決付き15レポートの指摘3→2件で MainActivityContent の complexity が解消し、残りは DesktopController の LargeClass と TableMove.prepareMove の complexity44。実機・デプロイ・コミットなし。

## 2026-12-06 DesktopController の処理責務分離

- DesktopController を改名せず、画像取込み・ドロップ確認・中断・進捗を DesktopImageImportController、プレビュー・出力・保存結果・履歴・出力中断を DesktopOutputController、アーカイブの検証・復元・エクスポート・一時データ回収を DesktopArchiveController に移動した。各処理オブジェクトは DesktopController が所有し、同じ PicTsumuUiState・操作キュー・既存スコープを利用する。処理の状態も担当オブジェクトに移し、画面コールバック・ファイルピッカー・テストは担当オブジェクトの操作を直接参照する。
- DesktopController は共有資源・画面への状態提供・プロジェクト起動・終了順序・表編集と設定書込み・一時領域管理の調整を維持。renderer の終了、受付済み設定書込み、共通キュー、独立ファイル操作、保留アーカイブの回収、入力リース解放の順序を変更しない。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :appJvm:test --offline --continue --console=plain`（/tmp/pictsumu-desktop-processing-groups-clean.log）で Desktop 126件合格、宣言順411ファイル合格。DesktopController の LargeClass は解消し、Desktop の指摘は0件。全体の残りは AndroidPresentationState の NoBlankLineBeforeRbrace、MainActivityContent の MagicNumber、TableMove.prepareMove の CyclomaticComplexMethod の3件。実機・デプロイ・コミットなし。

## 2026-12-06 MainViewModel の処理責務分離

- MainViewModel は改名せず、AndroidImageImportController（画像選択・共有 Intent・保留画像・取込み）、AndroidOutputController（出力設定の永続化・JNI プレビュー・保存開始・権限要求と結果処理）、AndroidArchiveController（ZIP 選択・検証・復元・出力）、AndroidProjectController（初期読込み・表編集・一時領域回収）を所有する構成に変更。MainViewModel は共通状態・画面状態・ダイアログスコープ・Bundle の保存復元・終了時設定書込みの調整を担当する。
- Activity の Context、画像・ZIP ピッカー起動、保存権限確認・要求のコールバックは同期関数の引数で渡し、処理オブジェクトや非同期キューに保持しない。表編集操作は repository をレシーバとするラムダに変更して Activity の保持を避ける。プロセス共通キュー、AndroidSaveJob と AndroidImportJob、既存の保存権限・取込み中断・初期回復の寿命は維持。PLAN・README 更新。
- JVM 回帰試験4件を追加（画像ピッカー予約・結果の保留・起動失敗時の解除、保存権限要求の別 Context からの結果処理・起動失敗時の要求回収）。`./gradlew detekt checkKotlinDeclarationOrder :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-android-processing-groups-final.log）で Android JVM43件すべて合格、宣言順417ファイル合格、Android 実機試験コードのコンパイル成功。型解決付き15レポートの既存指摘3件は変わらず、分割で新規指摘なし。実機・デプロイ・コミットなし。

## 2026-12-06 Detekt 再検査

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-recheck.log）を実行。型解決付き15レポートで既存3件（AndroidPresentationState の NoBlankLineBeforeRbrace、MainActivityContent の MagicNumber、TableMove.prepareMove の CyclomaticComplexMethod 44/40）。新規指摘なし。Kotlin 宣言順417ファイル合格。コード変更・テスト再実行・コミットなし。

## 2026-12-06 Detekt MagicNumber の無効化

- .config/detekt.yaml の style.MagicNumber を active: false とし、全ソースセットで無効化。README の説明を更新。既存の Suppress は変更しない。
- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-no-magic-number.log）で型解決付き15レポートを再検査。MagicNumber 0件、残る指摘は TableMove.prepareMove の CyclomaticComplexMethod 1件、宣言順417ファイル合格。テスト再実行・コミットなし。

## 2026-12-06 行・列設定とセル配置方式の変更案の検討

- 未確定の案として、表外周の tune 操作、行・列の自動／固定／最低寸法、共通画像余白、セルごとの拡縮・配置率を現行の表モデル・描画コマンド・編集 UI と照合。結合セルへの余白・間隔の配分、クリップの描画契約、空行・列の扱い、座標変更時の設定の追従、既存データの移行を検討事項として整理した。
- 仕様確定・実装・テスト実行は行っていない。

## 2026-12-06 Desktop の表の Ctrl＋ホイールズーム

- 共通表ビューポートのマウス入力に Ctrl＋縦ホイールを追加。上で拡大、下で縮小し、ポインター下のセル座標を縦横とも可能な範囲で維持する。修飾キーなしのホイールは既存スクロールに渡す。処理中はズームしない。Android のタッチ・ピンチ実装は変更せず、既存50〜250dpの範囲を共有する。検討中の tune ボタン・96dp下限・出力レイアウト変更は未実装。
- `TableWheelZoomUiTest` 2件（ズーム中心・通常スクロール・上下限）、既存 `TableVisibleColumnsTest` 4件、`TableCenteringUiTest` 4件、計10件合格。:appJvm:compileKotlin、共通Androidコンパイル、宣言順418ファイル合格。`./gradlew :common:desktopTest --tests '*TableWheelZoomUiTest' --tests '*TableVisibleColumnsTest' --tests '*TableCenteringUiTest' :appJvm:compileKotlin checkKotlinDeclarationOrder detekt --offline --continue --console=plain`（/tmp/pictsumu-wheel-recheck.log）で Detekt は従来の TableMove.prepareMove の複雑度1件のみ。試験プロセスの残留なし。実ウィンドウ、Windows 実機、Android 実機、デプロイは未実施。IDEA・README・アプリ仕様・自動試験計画を更新。

## 2026-12-06 レイアウト変更案の文書化

- docs/layout.md に検討中の行・列寸法、共通画像余白、リサイズトグル・11段階の拡縮／配置比率、クリップと全体リサイズ、page_info ボタンと削除時検証、データ移行の案を追記。結合セルへの寸法配分は原案と代替案を区別し、未決事項を明記した。現行仕様・コードは変更せず、テストは実行していない。

## 2026-12-06 レイアウト変更案の互換性方針

- 未リリースのため旧仕様の保存データ・既定値・アーカイブの移行や旧描画プロトコルとの後方互換性は不要とする方針を docs/layout.md に反映した。実装変更・テスト実行なし。

## 2026-12-06 Detekt 再検査（処理責務分離後）

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-recheck-latest.log）で型解決付き15レポートを検査。残りは TableMove.prepareMove の CyclomaticComplexMethod（44/40）1件。宣言順418ファイル合格。AndroidTemporaryWork.kt:132 に Kotlin コンパイラーの未使用式警告あり。コード修正・テスト再実行・コミットなし。

## 2026-12-06 TableMove の選択判定クラス抽出

- TableSelection を追加し、明示選択座標のスナップショット、選択された結合セル、飛び地を維持する isSelected、外接矩形、単一論理セルの代表座標を集約。prepareMove と TableMove.apply が同一の選択範囲を参照するよう変更。移動先検証・上書き確認・正規化の仕様は維持。
- TableMovementTest に結合セルの選択範囲と飛び地・元集合変更後の判定保持の回帰試験を追加。`./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest --offline --continue --console=plain`（/tmp/pictsumu-table-selection-final.log）で型解決付き Detekt 0件、宣言順419ファイル、共通Desktop288件・Androidホスト111件合格。実機・デプロイ・コミットなし。

## 2026-12-06 静的検査・責務分離のコミット前確認

- `./gradlew detekt checkKotlinDeclarationOrder --offline --continue --console=plain`（/tmp/pictsumu-detekt-precommit.log）を再実行し、型解決付き Detekt 指摘0件、Kotlin 宣言順419ファイル合格を確認。ここまでのワークツリーをまとめてコミットする。今回の検査ではテストの再実行・実機・デプロイは行わない。

## 2026-12-06 MainViewModel の Activity 弱参照

- MainViewModel.activity を MutableStateFlow<WeakReference<MainActivity>?>(null) として追加。onCreate から loadOrRestore(this, savedInstanceState) で再生成のたびに登録し、onDestroy では同一 Activity のみ解除し、onCleared でも参照を解除する。既存の画面コールバック構築とプロセス共有操作キューは変更しない。PLAN 更新。
- Activity 再生成・古い Activity の解除・最終終了での参照解除の実機回帰試験を追加。型解決付き Detekt、Kotlin 宣言順検査、Android JVM テスト、Android実機試験コードのコンパイルに成功（/tmp/pictsumu-activity-weak-reference.log）。実機試験・コミットなし。

## 2026-12-06 Android の画面コールバックを ViewModel 所有へ移行

- AndroidScreenCallbacks を MainViewModel が所有し、表・保存・設定・特殊・ダイアログ・中断操作、保存済み画像の外部起動を ViewModel 側に移した。MainActivityContent は ViewModel から直接コールバックを取得する。画像閲覧権限は ViewModel 側の StateFlow で管理。OS 操作の開始時だけ現在の Activity の弱参照を解決し、Launcher を使う同期処理以外には強参照を渡さない。
- MainActivity は ViewModel の取得、ActivityResultLauncher の登録と結果通知、ライフサイクルと Compose ホスト接続に限定。初回 Intent と ZIP 選択結果の処理、終了時の権限要求回収は ViewModel に移動。再生成時のコールバック所有者の同一性も実機試験で検査する。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-viewmodel-callbacks-final.log）で Detekt 0件、宣言順420ファイル合格、Android JVM43件合格、実機試験コードのコンパイル成功。実機・コミットなし。

## 2026-12-06 PicTsumuScreen へのリネーム

- 共通画面の Composable とファイルを PicTsumuApp から PicTsumuScreen に改名。Android・Desktop の呼出し側、テスト用 TestPicTsumuScreen、関連文書を更新した。画面の挙動・引数は変更なし。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-screen-rename-verified.log）で Detekt 0件、宣言順420ファイル合格、共通Desktop288件・Androidホスト111件合格、実機試験コードのコンパイル成功。実機・コミットなし。

## 2026-12-06 共通 PicTsumuController を導入

- common.model に PicTsumuController を追加。MainViewModel と DesktopController がそれぞれ所有し、共通編集状態・ContentRegistry・ダイアログスコープを集約する。Android のプロセス共有状態と Desktop の既存キュー・終了処理を維持し、画面と試験は共通オブジェクトを参照する。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-common-controller.log）で Detekt 0件、宣言順421ファイル合格、Desktop126件・Android JVM43件合格、実機試験コードのコンパイル成功。実機・コミットなし。

## 2026-12-06 PicTsumuScreen の共通 Controller 引数

- PicTsumuScreen は PicTsumuController を必須引数として受け取り、uiState・ContentRegistry・dialogScope をそこから取得する。3つの個別引数と暗黙の画面内生成を除去し、Android・Desktop とテスト用ホストを更新。既存の画面状態とスコープ寿命を維持。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-screen-controller.log）で Detekt 0件、宣言順421ファイル合格、共通Desktop288件・Androidホスト111件合格、実機試験コードのコンパイル成功。実機・コミットなし。

## 2026-12-06 TableController の遅延生成

- common.model に HasPicTsumuController と TableController を追加。MainViewModel・DesktopController・TableController が共通親の参照契約を実装。PicTsumuController の createTableController ファクトリーから子を遅延生成し、TableScreen は TableController を受け取る。PicTsumuScreen の個別表コールバック引数は廃止。プラットフォーム固有の操作は既存コールバックを使用する。
- ファクトリーの遅延生成、1回生成、親・コールバックの同一性を検査する試験を追加。初回共通Desktop試験では既存の未捕捉例外試験が PostHogCaptureApiTest に干渉したため、同期的な新規試験で不要な runTest を除去し再試験成功。型解決付き Detekt 0件、宣言順424ファイル、共通Desktop289件・Androidホスト111件・Desktop126件・Android JVM43件合格。Android実機試験コードのコンパイル成功（/tmp/pictsumu-table-controller.log、/tmp/pictsumu-table-controller-final.log）。PLAN・README 更新。実機・コミットなし。

## 2026-12-06 TableController のプラットフォーム派生クラス

- TableController を abstract class とし、従来の TableScreenCallbacks の画像選択・表編集・サムネイル・ドロップ対象操作を抽象関数に移行。AndroidTableController / DesktopTableController が既存の実装を引き継ぎ、createTableController が派生インスタンスを返す。共通表画面、ツールバー、ビューポート、操作管理は TableController を直接参照する。テスト専用 TestTableController に操作スタブを隔離。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-platform-table-controller.log）で共通Desktop289・Androidホスト111・Desktop126・Android JVM43の計569件合格、実機試験コードのコンパイル成功。最終行折返し修正後の型解決付き Detekt・宣言順検査も成功（/tmp/pictsumu-platform-table-controller-final.log）。実機・コミットなし。

## 2026-12-06 AppInteractionState の不要なフラグを削除

- 両プラットフォームで常に true だった canEditOutputName / previewEnabled を削除。保存タブは EditorSnapshot.canEditOutputMetadata を直接使用し、AppInteractionState を引数に取らない。非空表の現在のプレビュー生成・保存前のプレビュー完了検査は必須とし、テスト専用ホストで簡易プレビューをスタブ生成する。canChooseImage と sharedImagePending の条件は維持した。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-interaction-references.log）で Detekt 0件、宣言順426ファイル、共通Desktop289件・Androidホスト111件・Desktop126件・Android JVM43件合格、実機試験コードのコンパイル成功。実機・コミットなし。

## 2026-12-06 PicTsumuController に AppPref を集約

- 非Nullable の preferences を PicTsumuController が保持し、PicTsumuScreen／TableScreen／表ツールバー・操作オブジェクトへの個別の設定引数を廃止。共通画面は親から設定を参照し、表設定の表示可否を null で切り替える分岐も除去。Android・Desktop の既存設定インスタンスを渡す。所有関係の単体試験には MockK、実際の設定読書きを検証する UI 試験には PrefStoreMock を維持。PLAN 更新。
- `./gradlew detekt checkKotlinDeclarationOrder :common:desktopTest :common:testAndroidHostTest :appJvm:test :appAndroid:testDebugUnitTest :appAndroid:compileDebugAndroidTestKotlin --offline --continue --console=plain`（/tmp/pictsumu-controller-preferences.log）で計569件合格、実機試験コードのコンパイル成功。最終整形後の Detekt 0件、宣言順426ファイル合格（/tmp/pictsumu-controller-preferences-final.log）。実機・コミットなし。

## 2026-12-06 TableScreen の引数を2つに削減

- PicTsumuController に操作状態 StateFlow の遅延取得ファクトリーを追加し、PicTsumuScreen の interactionState 引数を廃止。TableScreen は TableController と WindowProgressKind? のみ受け取り、親から canChooseImage・sharedImagePending を取得し全画面進捗時の無効条件を維持する。PLAN 更新。
- 大規模リファクタリング中はビルド確認のみとする最新指示に従い、開始済み全体検査を中断。 `./gradlew :appJvm:compileKotlin :appAndroid:compileDebugKotlin --offline --console=plain`（/tmp/pictsumu-table-screen-arguments-build.log）成功。Detekt・単体テストの完了検証は延期。

## 2026-12-06 表編集の共通化

- TableController に editTable の共通直列キュー・IO実行・結果反映処理と12種類の表編集具体関数を移動。派生クラスは画像選択・サムネイル・ドロップ、永続化トランザクション・操作エラー・回収警告の境界のみを実装する。OperationError.textId による Desktop のエラー文言を維持する。
- TableEdits.kt に編集対象の整合性検査、画像設定更新、空表化、既定値復旧記録準備を集約し、既存 Repository の直接編集 API も同じ純粋変換と排他保存処理を利用する。保存後の参照回収・設定書込み復旧の順序を維持する。新しい Repository インタフェースは追加しない。PLAN 更新。
- `./gradlew :appJvm:compileKotlin :appAndroid:compileDebugKotlin :common:compileTestKotlinDesktop :appJvm:compileTestKotlin :appAndroid:compileDebugAndroidTestKotlin --offline --console=plain`（/tmp/pictsumu-shared-table-edit-build.log）成功。大規模リファクタリング中のため Detekt・単体テストの実行・実機試験は省略。コミットなし。

## 2026-12-06 表編集例外の共通報告

- common.stats.OperationFailure.kt にトップレベルの reportFailure を定義し、Desktop の reportFailure と Android の recordEx を統合。TableController.reportEditFailure は具体関数とし、型と詳細を共通 EditorSnapshot に一括記録する。Desktop のダイアログは共通エラーを購読し、従来の詳細付き表示を維持。Android の従来のエラー分類表示は変更しない。エラー消去時は詳細も解除する。PLAN 更新。
- Android・Desktop 本体、共通Desktop・Desktop・Android実機試験コードのコンパイル成功（/tmp/pictsumu-common-edit-failure-final.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。コミットなし。

## 2026-12-06 AndroidTableController の Activity 参照の遅延評価

- AndroidTableController.activity を保持プロパティから getter に変更。生成時に MainViewModel の未初期化プロパティを読み取る可能性を除去する。
- `./gradlew :appAndroid:compileDebugKotlin --offline --console=plain`（/tmp/pictsumu-android-table-activity-getter.log）成功。Detekt・単体テスト実行なし。

## 2026-12-06 保存タブの Controller 分離

- common.model に SaveController（HasPicTsumuController）を追加。PicTsumuController は createSaveController ファクトリーで遅延生成・所有する。AndroidSaveController と DesktopSaveController に保存タブ固有の操作を移し、SaveScreenCallbacks を廃止。
- SaveScreen は SaveController、画面寸法、表示領域高さのみ受け取り、編集状態・設定・プレビュー・処理ログは親から、保存先表示条件と Desktop 保存先 StateFlow は SaveController から取得する。Desktop 保存先の監視は従来の lifecycleScope に従う。Android の権限要求は操作時に Activity 弱参照を解決し、既存の権限結果処理と出力 Controller の描画・保存処理を維持する。
- Android・Desktop 本体、共通Desktop・Desktop・Android実機試験コードのコンパイル成功（/tmp/pictsumu-save-controller-final.log）。大規模リファクタリング中のため Detekt・単体テスト実行・実機試験は省略。コミットなし。

## 2026-12-06 保存先指定方式の enum 化

- SaveController の独立した二つの Boolean を廃止し、非Nullableな OutputFolderType（Desktop / Android）に置換。保存先表示、名前・容量検査も種別から分岐し、保存先が常に必要であることを反映する。
- UI 試験の両方式同時表示を廃止し、プレビュー中の保存設定編集を両方式それぞれで検証する構成に変更。
- Android・Desktop 本体とテストコードのコンパイル成功（/tmp/pictsumu-output-folder-type-final.log）。Detekt・単体テスト実行は省略。

## 2026-12-06 保存先のアプリ設定への統合

- Android 保存先を AppPref.androidOutputFolder に移行。空文字は Pictures 直下とし、Desktop の既存設定キーは維持。SaveController.outputFolder: StateFlow<String?> で双方の保存先を公開し、SaveScreen の取得時のプラットフォーム分岐を廃止。
- ProjectTable.OutputSettings.androidRelativeFolder と EditorSnapshot.outputFolder、関連する下書き・表編集・保存処理を削除。Android は確定時に設定を更新し、保存要求時に設定値を取得する。プレビュー中の編集と保存権限要求時のスナップショットの維持、保存直前の保存先再検査は継続。
- AndroidProjectStore の読込み時に旧 JSON の相対保存先を未設定時のみ移行する。AndroidPrefStore.updateDurably は commit の成功を確認するよう修正。移行・アーカイブ・保存先編集に関するテストコードと IDEA、PLAN、README を更新。
- Android・Desktop 本体、共通Desktop・Desktop・Android実機・Android単体テストコードのコンパイル成功（/tmp/pictsumu-output-folder-pref-complete.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。

## 2026-12-06 保存先の旧データ移行処理を削除

- 未リリースのため Android の旧プロジェクトから保存先を移す互換処理、専用テスト、ストアの AppPref 依存を削除。Android の未設定時は Pictures 直下とする。PLAN 更新。
- Android・Desktop 本体およびテストコードのコンパイル成功（/tmp/pictsumu-remove-folder-migration.log）。Detekt・単体テスト実行は省略。

## 2026-12-06 保存可否の条件式の整理

- SaveScreen の canSave を条件ごとに false を返す when 式へ変更。検査順序・保存可否の条件は変更しない。
- `./gradlew :common:compileKotlinDesktop :common:compileAndroidMain --offline --console=plain`（/tmp/pictsumu-can-save-when.log）成功。Detekt・単体テスト実行は省略。

- SaveScreen.canSave の判定を単純な状態・null・検査結果の確認から先に行い、文字列の分割・UTF-8 変換が必要な Android 保存先形式検査を最後に変更した。判定結果は同じ。Android・Desktop 共通コードのコンパイル成功（/tmp/pictsumu-can-save-order.log）。

## 2026-12-06 保存タブの処理を共通化

- SaveController に出力先の StateFlow と設定更新、出力名・出力設定の更新と直列永続化、失敗報告・名前保存再試行・受付済み設定書込みの完了管理を集約する。Android の項目別書込み、Desktop の表スナップショット書込みと終了時の完了待機を維持する。設定書込みエラーには共通 OperationError.SAVE_SETTINGS を使用する。
- プレビューの予約、設定取得、描画計画、IO dispatcher、結果反映とエラー処理を SaveController に移す。CLI/JNI 実行・一時作業領域の寿命・画像デコードのみ派生側の renderPreview 境界に残す。保存開始の条件確認と SaveJobRequest を共通化し、ファイル名・拡張子と最終描画計画の生成も共有する。Android の権限待ち・Foreground Service、Desktop の進捗・キャンセル・終了処理は維持する。
- jvmSharedMain に JvmSaveController を追加し、入力ファイル検査、作業領域・保存先容量検査手順、Desktop 保存先の正規化とファイル名重複検査を共通化する。Android の StatFs/MediaStore に対応する実パス・容量取得、Desktop のフォルダピッカーはプラットフォーム境界に残す。
- 呼出し側とテストコード、PLAN を更新。Android・Desktop 本体および共通Desktop・Desktop・Android単体・Android実機テストコードのコンパイル成功（/tmp/pictsumu-shared-save-complete.log）。指示どおり Detekt、単体テスト実行、実機試験は省略。

## 2026-12-06 設定タブの Controller 分離と共通化

- PicTsumuController に SettingsController の遅延生成ファクトリーを追加。SettingsScreenCallbacks を廃止し、SettingsScreen は SettingsController と WindowProgressKind? のみ受け取る。設定、一時作業データ量、操作可否は親の状態を参照する。
- SettingsController に一時作業の測定・削除の直列キュー、IO 実行、結果反映、例外計測を集約。Android の保存・取込みとの排他と警告回収、Desktop の入力リース・回収延期警告は維持する。JvmSettingsController に OSS カタログの一覧・ストリーム読込みを共有し、Android raw リソース／Desktop classloader の差を取得関数に分離する。回収失敗集約も JVM 共通の runCleanupActions に統合。
- 失敗履歴の多重表示防止と表示状態を SettingsController に移し、PicTsumuScreen のコールバック・FailureDatabase 引数を削除。Android の画像アクセス権の状態・要求・設定画面起動を AndroidSettingsController、外観設定を DesktopSettingsController に移管。
- 呼出し側・テストコード・PLAN 更新。Android・Desktop 本体および共通Desktop・Desktop・Android単体・Android実機テストコードのコンパイル成功（/tmp/pictsumu-settings-controller-final.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。

## 2026-12-06 設定タブのダイアログ開始制御を Controller に移管

- SettingsScreen の dialogRegistry・dialogScope を廃止し、OSS 情報と一時作業削除確認を SettingsController に委譲する。プレビュー画素数上限編集も同様に移し、共通数値設定行の表示関数を抽出。ダイアログ文言は開始時に解決し、確定可否は最新の編集状態を参照する。
- 単独の設定画面テストでも親 Controller の ContentRegistry を表示する構成に変更。PLAN 更新。
- Android・Desktop 本体およびテストコードのコンパイル成功（/tmp/pictsumu-settings-dialog-controller-final.log）。Detekt・単体テスト実行は省略。

## 2026-12-06 特殊タブの Controller 分離とアーカイブ処理共通化

- PicTsumuController に AdvancedController の遅延生成ファクトリーを追加し、AdvancedScreenCallbacks を廃止。AdvancedScreen は AdvancedController と WindowProgressKind? のみを受け取る。
- AdvancedController にアーカイブの排他予約、検証・復元と出力の直列キュー、表スナップショット、エラー報告、復元失敗時の再読込み、一時領域の所有権と確認ダイアログ待機を集約。PicTsumuScreen は保留状態を監視して Controller に委譲するだけとし、AppDialogCallbacks のアーカイブ3項目を廃止。
- JvmAdvancedController に一時ディレクトリ生成・回収を共有。旧 AndroidArchiveController／DesktopArchiveController を対応する AdvancedController 派生クラスに置換し、URI コピーの上限、MediaStore の公開、Desktop のピッカー・排他回収と終了順序を維持。アーカイブ名生成も OutputName.archiveCandidate に共通化。
- 呼出し側・テストコード・PLAN 更新。Android・Desktop 本体および共通Desktop・Desktop・Android単体・Android実機テストコードのコンパイル成功（/tmp/pictsumu-advanced-controller-final.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。

## 2026-12-06 タブ Controller の DispatcherProvider 所有統一

- PicTsumuController に DispatcherProvider を所有させ、Table／Save／Settings／Advanced Controller と各派生・JVM 共有クラスの重複コンストラクタ引数を削除。各操作は親の dispatchers を参照する。テスト側も親の生成時に testDispatchers を渡す。PLAN 更新。
- Android・Desktop 本体およびテストコードのコンパイル成功（/tmp/pictsumu-controller-dispatchers.log）。Detekt・単体テスト実行は省略。

## 2026-12-06 DialogController へのダイアログ操作集約

- PicTsumuController に DialogController の遅延生成ファクトリーを追加し、AppDialogCallbacks を廃止。AndroidDialogController／DesktopDialogController がダイアログ状態と保存済み画像表示の StateFlow を提供する。PicTsumuScreen の dialogCallbacks、dialogState、savedImage 引数を削除し、進捗中でない場合の表示を DialogController.ComposeDialogs に委譲する。
- 失敗履歴への遷移、共通エラーの優先順位と消去処理を共通化。Android の権限拒否・通知要求の処理、Desktop のスナックバー・保存済み画像操作は維持。Android の画像閲覧・共有も DialogController に移し、Activity 弱参照を操作時に解決する。LocalPublishedImageLauncher は廃止。
- AndroidDialogPresentation に派生 StateFlow を分離し、Desktop の状態組み立ても担当 Controller に移す。テストコードの接続と PLAN を更新。
- Android・Desktop 本体および共通Desktop・Desktop・Android単体・Android実機テストコードのコンパイル成功（/tmp/pictsumu-dialog-controller-final.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。

## 2026-12-06 OperationController への処理状態・中止操作集約

- PicTsumuController に OperationController の遅延生成ファクトリーを追加。AppOperationCallbacks、PicTsumuScreen の operationCallbacks と imageImport 引数、独立した createInteractionState を廃止。操作可否と画像取込み進捗は OperationController が提供し、親の interactionState は同じ StateFlow を参照する。
- 共通のウィンドウ進捗種別・優先順位と Android の戻る操作抑止を同じ StateFlow から提供し、進捗レイヤー描画も OperationController に移す。Android／Desktop の共有画像取消・保存中止・取込み中止は既存ジョブへ接続する。
- AndroidPresentationState を AndroidOperationController が所有し、残っていた AndroidScreenCallbacks の保存権限結果処理を AndroidSaveController に移して同クラスを廃止する。Desktop の操作可否組み立ても DesktopOperationController に移す。テストコードと PLAN 更新。
- Android・Desktop 本体および共通Desktop・Desktop・Android単体・Android実機テストコードのコンパイル成功（/tmp/pictsumu-operation-controller-final2.log）。指示どおり Detekt・単体テスト実行・実機試験は省略。

## 2026-12-06 Controller リファクタリング後の全単体テスト・静的解析

- Desktop の失敗記録・競合試験を共通の OperationFailure ログタグに合わせ、Android 実機試験の表示状態参照を AndroidOperationController に移行した。未捕捉例外ハンドラーの試験では CoroutineExceptionHandler で試験対象のスレッド例外ハンドラーへ明示的に委譲し、kotlinx-coroutines-test の全体例外収集に意図的な例外が混入する問題を解消した。
- Detekt の書式、名前のシャドーイング、冗長な suspend、return 数、プラットフォーム型の明示を修正した。Activity 弱参照の取得は型を明示し、null 判定を分離して型解決時の到達不能コード誤検出を解消した。ルール設定や baseline による指摘の除外は追加していない。
- `xvfb-run -a -s '-screen 0 1920x1080x24' ./gradlew :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder detekt --offline --continue --console=plain` が成功。共通 Desktop 290件、共通 Android ホスト110件、appJvm 126件、cliJvm 7件、appAndroid 43件、合計576件で失敗・エラー・スキップ0件。全体 Detekt 15レポートの統合指摘0件、Kotlin 宣言順検査も成功。Android 実機テストはコンパイルおよび型解決のみで、実機実行はしていない。README に再実行手順を追記した。

## 2026-12-06 DesktopController のコンストラクター引数整理

- 初期化・子 Controller への依存供給にのみ使う preferences、failures、openImage、copyImage、copyImagePath を通常のコンストラクター引数とし、不要なプロパティ宣言を削除した。メンバー関数で使う root と dispatchers は維持した。

## 2026-12-06 Desktop の画像出力・取込み Controller の統合

- DesktopOutputController の保存・プレビュー・中止・保存結果管理を DesktopSaveController へ、DesktopImageImportController の画像取込み・ドロップ確認・中止・進捗管理を DesktopTableController へ統合し、旧２クラスを廃止した。双方とも PicTsumuController の遅延生成ファクトリーを通じて所有する。
- DesktopDialogController／DesktopOperationController、ファイルピッカー、終了処理は担当 Controller を親から参照する。既存の操作キュー、レンダラー、コルーチンスコープ、終了時回収順序を維持し、テストの参照先も変更した。PLAN を更新。
- `xvfb-run -a -s '-screen 0 1920x1080x24' ./gradlew :appJvm:test checkKotlinDeclarationOrder detekt --offline --continue --console=plain` 成功。Desktop 単体テスト126件全合格、型解決付き全体 Detekt 指摘0件、Kotlin 宣言順検査合格。他ターゲットの単体テスト・実機試験は今回未実行。

## 2026-12-06 プロジェクトリポジトリと永続化・取込みの JVM 共通化

- common.repository.JvmProjectRepository に表の読込み・保存、編集と参照回収のトランザクション、出力設定更新、既定値復旧、単一画像の確定、アーカイブ復元を集約。各 OS のリポジトリはファイル回収・サムネイル生成・中止境界を担当し、Desktop の入力リースと複数ドロップの部分確定を維持した。
- ProjectDocument に文書形式、UTF-8、サイズ上限、バージョン・表内容検証を集約。AndroidProjectStore は AtomicFile と旧 sourceId 変換、DesktopProjectStore は原子的なファイル置換を担当する。ManagedImageFiles に逐次コピー・上限・管理名予約・中断回復候補の判定を集約した。通常取込みとアーカイブ復元でサムネイル生成・ステージングを再利用する。
- Desktop の出力名／出力設定の永続化も最新の確定表に対する部分更新に統一した。保存の際にコミット開始済みの管理コピーを誤って削除しないことと、回復時に参照を失わないことを維持する。PLAN を更新。
- 共通文書の往復・不正入力拒否、保存名の部分更新、中断回収判定、コピーサイズ上限の共通試験4件を追加。`xvfb-run -a -s '-screen 0 1920x1080x24' ./gradlew :common:desktopTest :common:testAndroidHostTest :appJvm:test :cliJvm:test :appAndroid:testDebugUnitTest checkKotlinDeclarationOrder detekt --offline --continue --console=plain` 成功。合計580件（294＋110＋126＋7＋43）のホスト単体テストが全合格、型解決付き全体 Detekt 指摘0件、Kotlin 宣言順検査合格。Android 実機試験コードはコンパイル済み、端末では未実行。


## 2026-12-06 Controller・Repository リファクタリングの確定

- 共通 UI を PicTsumuScreen と PicTsumuController の契約に整理し、6種類の担当 Controller に操作・状態・ダイアログを集約した。DesktopController から出力・画像取込みの独立 Controller を廃止し、Android と Desktop の永続化・編集・取込みの重複を JVM 共通リポジトリに集約した。
- 本プロジェクトの Repository はデータソースの切替抽象化ではなく、永続化された表と管理画像・サムネイルの参照整合性を保つトランザクション境界とする。Controller は操作の調停、ProjectTable とその拡張は表編集規則、Store は OS 固有のアトミックな読書きを担当する。
- 直近の全ホスト単体テスト580件・型解決付き Detekt 指摘0件・宣言順検査合格を確認済みの状態としてまとめる。実機試験の実行は別途必要。

## 2026-12-06 行・列寸法とセル内配置の実装着手

- 共通モデルに軸寸法・共通画像余白・リサイズと配置比率を追加。自動寸法はユーザー原案の元寸法÷結合数＋共通余白を採用し、空セル最低寸法を維持する。固定値が余白以下では背景のみ描画する。既存設定の撤去、UI・永続化・グリッド操作の接続は継続作業。
- KMP 描画命令と Rust の画像描画にクリップ矩形を追加し、サンプリングは元の描画矩形、描画範囲はそのクリップとの交差で処理する。プレビューもクリップを変倍する。検証は継続作業。

## 2026-12-07 レイアウト変更案の基盤作業

- 軸設定を挿入・除去・正規化・ドロップ・移動・交換・結合解除に追従させ、アーカイブに軸設定と画像余白を保存する。Rust のクリップ画素試験を追加し draw 7件合格。共通 Desktop コンパイル成功。AxisLayoutTest を追加したが Gradle の実行許可がなく未実行。旧設定の撤去、UI、関連試験・ドキュメントは継続課題。

## 2026-12-07 レイアウト設定 UI の接続

- page_info の公式ベクターを取得して表の四辺に設定ボタンを追加、96dpのズーム下限、変更済みバッジ、軸設定ダイアログと削除時の検証を実装。従来セルメニューから行列操作を移した。
- セル設定と既定値・一括編集を拡縮トグル、比率スライダー、配置比率に変更し、出力レイアウトの共通画像余白を追加。旧セル余白・個別サイズ制限のモデルと既定値を撤去。関連テストの更新と全体検証は継続する。

## 2026-12-07 新レイアウトの回帰試験更新

- 共通・Desktop・Android の新モデルと UI のコンパイル、全テストコードのコンパイル、宣言順455ファイル合格。最初の全ホスト回帰試験では旧仕様に依存する17件の失敗を確認し、行列挿入・交換時の設定追従・余白と配置の試験を修正した。新しい軸 UI 試験も追加。静的解析の整形指摘と回帰試験再実行は継続。

## 2026-12-07 新レイアウトの描画境界・テスト整備

- 旧仕様の回帰試験を更新して、2回目のホスト全体試験では Desktop 共通2件以外が合格。軸設定 Spinner のテーマ未設定とスクロール試験を修正し、再検査中。Kotlinの整形指摘は変更ファイルだけ対象に整形した。
- CLI／JNIで同じ3画素の独立画像を固定幅・共通余白・等倍配置で描画するクリップ試験を追加。結合・最低寸法・アーカイブ往復と余白以下の固定値の共通試験も追加。現行の設計判断を layout.md、IDEA.md、app.md、プロトコル文書に記載。

## 2026-12-07 新レイアウト検証環境

- Rust workspace の通常試験全合格（巨大ストレスの ignored は未実行）。3回目のホスト全体試験は全テスト合格、Detekt は PreviewPlan の整形4件・LayoutRenderTest の空行1件のみ。両件を修正し、追加のクリップ／軸試験を含む再検査を行う。
- Androidのアプリ・計測試験APK生成成功。接続端末なし・/dev/kvmなし。読み取り専用の API 36 Small Phone を TCG ソフトウェアエミュレーションで起動（ポート5580、PID 545827、2026-12-07 14:32:31 JST、exec session 16725）。通常 -accel off は TCG 明示環境変数が必要で失敗。起動完了を確認して対象試験を実行し、本試験のインスタンスのみ終了する。

## 2026-12-07 レイアウト変更の最終ホスト回帰試験

- `-Pkotlin.incremental=false` で共通 Desktop・Android Host・appJvm・cliJvm・appAndroid のホスト試験を実施。592件（300＋114＋128＋7＋43）すべて合格、Android 計測試験コードのコンパイル、Kotlin 宣言順457ファイル、型解決付き全体 Detekt も合格。軸設定と共通余白のリポジトリ往復、両端の設定ボタン、busy 時の行列操作禁止と解除後の行列挿入・削除を含む。通常の incremental compile でのみ発生した Kotlin DirtyData エラーは非増分コンパイルで回避した。
- Rust workspace の通常全試験、cargo fmt --check、全ターゲットの clippy -D warnings 合格。巨大ストレス試験は今回未実行。
- API 36 TCG エミュレーターの対象計測試験5件中4件合格（JNI クリップ3画素、二重外枠、画像取込み時の既定値、セル既定値 UI）。行列編集 UI は最初の挿入後の15秒待機でタイムアウトし、ログには試験プロセスの914フレーム落ちが記録された。Desktop で同じ操作の試験が合格したことを確認し、Android の待機上限を60秒に変更して再実行する。
- Android 行列編集 UI の再試験は1件合格（約106秒）：busy 中の無効化、解除後の行・列挿入と空行・空列削除、管理画像の保持、永続化と Activity 再生成後の復元を確認した。対象5件がすべて合格したことを確認。エミュレーターは `adb -s emulator-5580 emu kill` で終了要求し、セッション終了（終了処理で exit 139）、PID 545827 の消失と ADB 接続端末なしを確認した。物理 Android 端末・Windows での今回の変更の検証は未実施。

## 2026-12-07 Room KMP の expect/actual 警告

- common モジュールの Kotlin コンパイラーに `-Xexpect-actual-classes` を指定し、Room KSP が生成する actual object と対応する expect object の Beta 警告のみを抑制した。`./gradlew :common:compileKotlinDesktop :common:compileAndroidMain detekt --offline --console=plain` 成功。対象警告は消失し、別種の既存警告は抑制していない。実行時の変更はないため単体試験の再実行は省略。

## 2026-12-07 Room KMP の IDE 検査警告

- Android 向けの FailureDatabaseConstructor・TelemetryDatabaseConstructor の actual が KSP の生成先に存在することを確認。Android Studio の誤検出への公式案内に従い、両 expect object の既存 Suppress に `KotlinNoActualForExpect` を追加した。`./gradlew :common:compileAndroidMain :common:compileKotlinDesktop checkKotlinDeclarationOrder detekt --offline --console=plain` 合格。IDE の表示自体は未確認、実行時の変更なし。

## 2026-12-07 プラットフォーム固有設定行の共通化

- Android の PlatformSettings は呼出し元の PreferenceTab が保持する単一の PreferencePanel を利用し、重複パネル付きの SettingsInfoRow／SettingsActionRow を廃止。共通の PreferenceInfo／PreferenceAction を直接利用する。権限要求・システム設定への遷移と有効条件は維持した。
- 既存の設定部品分割時のコンパイル不整合（PreferenceTab の content の型、不要な PreferenceButton import）を修正し、作業領域の更新行は従来のインライン更新アイコンのみとした。関連ファイルの末尾余白も整形した。
- `./gradlew :common:desktopTest --tests '*SettingsSectionsUiTest' :appAndroid:compileDebugKotlin checkKotlinDeclarationOrder detekt --offline --continue --console=plain` 合格。設定画面 UI 4件（320dp/800dp で共通行とプラットフォーム固有情報行の左位置一致、操作行のクリックを含む）、Android コンパイル、宣言順・Detekt 合格。Android 実画面は未確認。

## 2026-12-07 設定ダイアログのパネル境界

- ScrollableSettingsDialog がスクロール内容全体（タイトル・全セクション・各設定行）を一つの PreferencePanel で囲む構成に統一。背景は Surface の色を残すためパネルを透明にし、固定フッターは範囲外とする。OutputLayoutDialog と AxisSettingsDialog の個々のスピナー用パネルを撤去し、他の設定ダイアログにも共通の設定テーマ・利用可能幅を提供する。
- 廃止済みの SizeLimitModePreference を参照していた試験を現在の PreferenceSpinner に更新し、320dp/800dp の本文全体とフッターに対するパネル適用範囲を試験した。既存の背景画素・スクロール位置・固定フッターも確認。
- Desktop 対象 UI 試験16件（OutputLayoutMinimumsUiTest、ScrollIndicatorUiTest、AxisSettingsUiTest、CellSettingsValidationUiTest、NewImageDefaultsUiTest、PreferenceComponentsUiTest）すべて合格、Android コンパイル、Kotlin 宣言順検査、Detekt 合格。実機画面は未確認。

## 2026-12-07 保存タブのパネル境界

- SaveScreen のプレビュー下の幅最大500dpの領域を単一の PreferencePanel として、SaveOutputSettings、FileNameField、OutputFolderField、OutputQualityField の個別パネルを撤去した。保存先・名前・形式・品質の操作、設定値、固定ツールバーとプレビューの範囲を維持する。
- 同じ問題が DesktopAppearanceSettings にも残っていたため、親 PreferenceTab のパネルを利用するよう統一。全本番 Kotlin の PreferencePanel 呼出しを確認し、PreferenceTab・SaveScreen・ScrollableSettingsDialog の3箇所に集約した。
- 保存端末別の保存先・名前・形式の水平位置一致を SaveToolbarUiTest に追加し、単体の FileNameFieldUiTest はテスト側で単一のパネルを提供するよう更新。関連 Desktop UI 11件、Android/Desktop コンパイル、宣言順、Detekt 合格。実機画面は未確認。

## 2026-12-07 PreferencePanel 呼出しの全体監査

- 作業ツリー全 Kotlin を検索し、本番の直接呼出しは PreferenceTab（設定・特殊）、SaveScreen（プレビュー下）、ScrollableSettingsDialog（本文）の3箇所のみと確認。試験側には PreferenceComponentsUiTest 2箇所、FileNameFieldUiTest 1箇所、NewImageDefaultsUiTest 1箇所の独立テスト用パネルがある。個別行でのパネル作成はない。
- Git index には変更前の OutputQualityField 等の呼出しが残っていることを別途確認。ステージング状態は利用者の操作を保持するため変更せず、作業ツリーとの差を説明する。コード変更・追加試験はなし。

## 2026-12-07 設定・特殊・保存タブのスクロール共通化

- 両タブで重複していた全幅縦スクロール、中央配置、最大500dp・内側16dp余白を PreferenceTab に統一した。保存タブ固有の全幅プレビューは空デフォルトの beforeContent スロットに渡し、表示時の設定領域上余白0dpと固定ツールバーを維持。PreferencePanel の本番呼出しは PreferenceTab と ScrollableSettingsDialog の2箇所に集約。
- Desktop 対象 UI 16件（SaveToolbar・SettingsSections・AdvancedPreferences・DragScroll・PreviewOutputMetadata・SaveQualityDefaults・PreviewReuse）全合格。Android/Desktop コンパイル、Kotlin 宣言順検査、Detekt 合格。実機画面は未確認。

## 2026-12-07 Desktop の Ctrl+C 終了

- JVM shutdown hook がログ出力のみであったため、Ctrl+C で Compose の通常終了経路と main の finally を通らず終了していた。hook から EDT へウィンドウの通常の閉じ要求（現在矩形採取を含む）を送り、Controller の中止・レンダラー停止・設定書込み・操作キュー・ファイル操作・アーカイブ・入力リース解放、Compose 破棄後のウィンドウ設定永続化と Telemetry クローズまで待機する。起動途中の終了にも対応し、DesktopShutdown で初期化済み資源を逆順かつ一度だけ閉じる。未捕捉例外での JVM 終了要求は Desktop のみ別スレッドから行い EDT をブロックしない。
- DesktopShutdownTest で順序・処理失敗時の継続・同時終了の排他を2件検証。appJvm 130件、共通 Android Host 114件、cliJvm 7件、共通 Desktop 関連9件すべて合格。Android コンパイル、配布物生成、Kotlin 宣言順464ファイル、Detekt 合格。並行中の色設定部品引数変更・import 整形のコンパイル／静的検査阻害も必要範囲で修正した。
- Linux Xvfb の実アプリで試験用 renderer の実行中に独立プロセスグループへ SIGINT を送信。終了処理の全段階が一度ずつ実施され、子終了・作業領域回収・入力保持・ウィンドウ消失、終了コード130を確認した（app PID 714956、renderer PID 715105、`test-reports/desktop-shutdown-aixqcfr9-sigint.log`）。通常のウィンドウ終了も同一配布物で合格（app PID 715172、renderer PID 715321、`test-reports/desktop-shutdown-5lkjk_cv.png`）。初回は旧固定座標のためプレビュー開始できず、隔離ウィンドウの実座標と現行タブ順を使うよう試験を修正した。全試験プロセスの終了を確認済み。Windows の Ctrl+C 実測は未実施。

## 2026-12-07 行・列削除の設定行

- AxisSettingsDialog の「行を削除」「列を削除」を共通の PreferenceAction 体裁に変更。通常時の選択可能条件と選択後の削除検証、他の操作は変更しない。
- `./gradlew :common:desktopTest --tests '*AxisSettingsUiTest' :appAndroid:compileDebugKotlin checkKotlinDeclarationOrder detekt --offline --continue --console=plain` 相当の検証で UI 2件（双方の先頭アクションアイコン、削除不能エラー、挿入・削除）、コンパイル、宣言順、Detekt 合格。Android 実画面は未確認。

## 2026-12-07 軸寸法の指定値欄

- AxisSettingsDialog の指定値欄を常時表示し、自動モードと編集禁止時は無効化する。自動モードでは指定値のエラー表示・確定制限を適用せず、ダイアログ内で切り替える際は入力ドラフトを保持する。
- `./gradlew :common:desktopTest --tests '*AxisSettingsUiTest' :appAndroid:compileDebugKotlin checkKotlinDeclarationOrder detekt --offline --continue --console=plain` 相当で3件合格。行・列双方の固定／指定値以上／自動切替、不正値・無効化・確定を確認。Android 実画面は未確認。

## 2026-12-07 行・列追加の設定行

- AxisSettingsDialog の内部境界への行・列追加を削除と同じ PreferenceAction に統一し、操作行の直前の HorizontalDivider を撤去した。表示・有効条件と挿入位置は従来どおり。
- AxisSettingsUiTest 3件（追加／削除のアクションアイコン数と操作を含む）、Android コンパイル、宣言順、Detekt 合格。Android 実画面は未確認。

## 2026-12-07 セルの拡大・縮小許可の分離

- セル ImageSettings の resize を allowUpscale（既定 false）・allowDownscale（既定 true）に分割した。余白最小～画像全体の要求倍率を従来どおり補間し、拡大不許可なら1を上限、縮小不許可なら1を下限とする。両方OFFは等倍とし、配置・クリップには既存規則を適用。画像全体の後段サイズ制限とは独立する。
- セル設定・新規画像既定値・既存画像への既定値変更反映・一括編集・既定値リセット・アーカイブ・設定ストアを独立2項目に対応。両方OFF時は個別セル／既定値ダイアログの拡縮比率スライダーを無効化するが入力値は保持する。一括部分変更は各許可フラグを個別選択可能。旧データの移行は行わない。
- 非増分コンパイルの全ホスト600件（304＋116＋130＋7＋43）合格。その後、一括選択を検証するUI1件を追加し対象21件＋Android Host 116件再合格。固定寸法の大小と許可4組合せ、アーカイブ往復、設定保存・部分反映、UIの独立トグルとスライダー無効化を確認。Android計測試験コードコンパイル、宣言順・Detekt合格。実機での変更後の確認は未実施。

## 2026-12-07 拡大・縮小の既定値を両方 ON に変更

- ImageSettings、AppPref、新規一括編集の allowUpscale の既定値を true に変更した。allowDownscale は従来の true のまま。個別に保存済みの設定は上書きしない。仕様・アーカイブ文書を更新。
- 全ホスト回帰601件の初回実行では、既定値で拡大されるようになったため等倍前提の Desktop 保存画素試験1件が失敗した。両フラグを明示的にOFFにするよう試験を修正し、appJvm全130件、AxisLayoutTest、Android Host 116件を再実行して合格。他の初回試験は全合格。Android計測試験コード、Kotlin宣言順・Detektも合格。実機は未実行。

## 2026-12-07 保存プレビューの拡縮操作順

- 全体表示が縮小の下限なので、プレビュー右下の操作を左から全体表示（select_all）、縮小（remove）、拡大（add）に変更。倍率や有効条件は維持。
- PreviewReuseUiTest に左からの順序検証を追加。PreviewReuseUiTest と DragScrollUiTest の6件、Android コンパイル、宣言順、Detekt 合格。Android実画面は未確認。

## 2026-12-07 プレビュー全体表示の図柄

- 保存プレビューの全体表示ボタンを既存 CropFreeIcon に置換。並び順・操作・読み上げ名は維持し、デザインガイドを更新。PreviewReuseUiTest 2件、Androidコンパイル、宣言順・Detekt合格。実機画面は未確認。

## 2026-12-07 保存プレビューの拡大上限

- プレビューの相対拡大上限を全体表示の5倍から32倍に拡張。ボタンの1.5倍ステップ・縮小下限・ピンチの共通制限は維持し、新しい画像生成は行わない。
- PreviewReuseUiTest、DragScrollUiTest、PreviewViewportTest の10件と Android Host 117件、Androidコンパイル、宣言順・Detekt 合格。＋9回で上限到達し全体表示で戻れることを確認した。実機画面は未確認。

## 2026-12-07 レイアウト刷新と関連改善のまとめ

同日の個別記録を踏まえた作業終了時点の仕様・構成の要約。中間段階の仕様や試験結果は上の各記録に残す。

- 表・描画：四辺の page_info と＋、非自動設定の fgAccent バッジ、100dp 基準・96〜250dp の表ズーム、行高・列幅の自動／固定／指定値以上と座標追従を実装。個別の画像余白・サイズ制限を廃止し、共通画像余白と軸寸法を使用する。元画像の寸法と結合数から軸を計算し、セル内リサイズ・配置・クリップ、画像全体のサイズ制限を順に適用して KMP Common から Rust renderer へ描画命令を渡す。
- セル設定：旧リサイズトグルを拡大許可・縮小許可に分離し、最終的な既定値は**両方 ON**。11段階の拡縮・垂直・水平配置比率、両方 OFF 時の等倍と拡縮スライダー無効化、既定値・部分編集・アーカイブ保存を整備。旧データ移行は対象外。
- 軸ダイアログ：指定値欄は常時表示、自動時は無効化・検証対象外。追加・削除操作を PreferenceAction で統一し、余計な区切り線を除去。削除は選択後に可否を検証し、結合を跨ぐ境界への挿入は禁止する。
- 設定 UI：PreferencePanel の重複を解消し、本番の直接呼出しを PreferenceTab と ScrollableSettingsDialog に限定。設定・特殊・保存タブのスクロール、最大500dpの設定領域を共有し、保存のプレビューは前置きスロット、ツールバーとダイアログのフッターは固定。セクションの論理的グループは維持するが、設定パネルを重ねない。Android の権限設定、Desktop の外観設定、保存先・ファイル名・出力形式・品質も共通設定行を使用する。
- 保存プレビュー：操作バーは左から全体表示（CropFreeIcon）、縮小、拡大。全体表示を1倍として1〜32倍、ボタンの倍率は1.5倍／逆数、ピンチも同じ範囲。ズームとパンは生成済みプレビューの表示操作のみであり、論理出力寸法と画素数上限は変更しない。
- Desktop 終了：Ctrl+C を通常のウィンドウ終了経路に合流させ、Compose 破棄・処理中の renderer と操作キュー・設定保存・入力リース・Telemetry の終了を待つ。初期化済み資源の終了処理を一度に限定した。Room KMP の expect/actual に関するコンパイラー警告と IDE 誤検出も対象箇所のみ抑制した。
- 検証：軸・クリップ刷新時にはホスト592件と Rust 通常試験、API 36 TCG エミュレーターの対象5件（行列編集は再試験で合格）を確認。拡大縮小許可の導入・既定値変更後はホスト601件を検証し、等倍前提の保存試験修正後に再試験合格。最後のプレビュー変更は共通 Desktop 対象10件、Android Host 117件、Android コンパイル、Kotlin 宣言順、Detekt 合格。Ctrl+C と通常のウィンドウ終了は Linux Xvfb の実アプリ・試験用 renderer で実証し、子・ウィンドウの残存なしを確認。後続の UI 改定を含む物理 Android・Windows の実画面／終了イベント、巨大画像ストレスは未実施。個別の検証時点・条件は前述の記録を参照する。
- 現行のレイアウト・設定・プレビュー表示仕様を `docs/layout.md` に反映した。今回の記録と仕様書更新のみの作業では追加のビルド・試験を実行していない。

## 2026-12-08 移動・交換先の2ステップ選択

- 表内・四辺の候補を選択した時点では表を変更せず、実際の目的地を fgDestination の3dp枠で持続表示する。元範囲は fgSelection。別の有効な候補へ選び直せ、上部中央の「選択色の四角 → 目的地色の四角」ボタンで確定する。未選択時は確定を無効化し、右端の close で取り消す。移動の上書き確認は確定操作後だけ発生する。
- 左外側は選択範囲の右上、上外側は左下を基準にして全体を外側に置く。その他は左上基準。単一画像・結合セルの既存処理は保ち、移動・交換のモデル計画から正規化前の論理矩形を得て、飛び地を含む実際の範囲を描画する。表外には選択中だけスクロール可能な領域を確保し、縦方向の表外領域も LazyColumn の仮想項目として扱う。
- Desktop の対象UI・モデル試験およびAndroidの機器試験コードを2ステップに変更。左・上の表外の飛び地を選び直す場合の目的地色を画素単位で確認する試験を追加。Android の機器試験コードはコンパイル確認済み、実機・エミュレーター上の画面検証は未実施。
- 共通 Desktop 309件、共通 Android Host 118件、appJvm 130件、appAndroid Host 43件の計600件が成功。Kotlin 宣言順463ファイルを検査した。
- プレビュー描画関数の整理後に対象Desktop UI 16件を再試験し、Android 機器試験コードのコンパイル、Kotlin 宣言順、全Detekt（指摘0件）が成功。

## 2026-12-08 移動・交換の案内と確定ボタンの分離

- 移動・交換先のツールバーには「移動先を選択」「交換対象を選択」の案内とその右の取消アイコンを復元し、確定ボタンをツールバー直下の独立した行の左右中央に移した。確定可否、プレビュー、上書き確認の動作は維持した。
- Desktop UI 対象18件成功。ツールバー内の案内・取消と確定行の位置、モード別の表示、表外プレビューへのスクロールを確認した。Android 機器試験コードのコンパイルと Kotlin 宣言順463ファイルの検査も成功した。Androidの実画面は未確認。
- import順の修正後、全Detekt（指摘0件）が成功した。

## 2026-12-08 確定ボタンの矢印

- 移動は →、交換は ↔ の文字で区別する。図柄以外の操作は変更しない。Desktop UI 対象8件と Kotlin 宣言順の検査が成功。Android実画面は未確認。

## 2026-12-08 移動・交換の確定ボタンを背景付きに変更

- 保存ボタンと同じMaterial 3 Buttonを使用し、色付きの四角にはfgSelection/bgSelectionとfgDestination/bgDestinationのペアを適用した。矢印・無効状態と処理フローは維持。
- Desktop UI対象12件成功（4テーマで背景・選択色・目的地色を画素で確認）。Androidコンパイル、Kotlin宣言順、Detektも成功。Android実画面は未確認。

## 2026-12-08 確定ボタンへの実行ラベル追加

- 移動・交換の確定ボタンの図柄に「実行」（英語はExecute）の翻訳リソースを併記。両モードのラベルをDesktop UIテストで確認した。対象8件とKotlin宣言順の検査が成功。Android実画面は未確認。

## 2026-12-08 実行ボタンをOutlinedButtonに変更

- 移動・交換の実行ボタンをMaterial 3 OutlinedButtonへ変更。図柄・実行ラベル・有効条件は維持。4テーマの外枠と四角の配色を含むDesktop UI対象8件、Kotlin宣言順の検査が成功。Android実画面は未確認。

## 2026-12-08 実行ボタンのフロート表示

- 移動・交換の実行ボタンを専用行から表ビューポート上部中央のオーバーレイに移動。OutlinedButtonの形状と図柄を維持し、背後の表が透けないようbgMainの不透明背景にした。表のスクロール領域を縮めず、スクロール中も位置を固定する。
- Desktop UI対象18件、スクロール中のボタン位置固定の追加検証、Androidコンパイル、Kotlin宣言順、Detektが成功。Android実画面は未確認。

## 2026-12-08 移動と交換の候補表示の統一

- 移動にも選択元ごとの候補判定キャッシュを導入し、通常セル・結合セル・表外の四辺で有効な目的地だけにlocation_onを表示する。移動計画と候補判定の部分上書き検査を共有し、表の寸法上限に近い場合のみ正規化結果を検査する。移動元との重複・結合全体の上書きは従来どおり許可し、既存の上書き確認は維持する。
- ホスト605件成功。書式修正と寸法上限による外周の非表示試験を追加後、対象Desktop UI・モデル25件再試験、Kotlin宣言順463ファイル、全Detekt（指摘0件）が成功。Androidコンパイル・機器試験コードのコンパイル確認済み、Android実画面は未確認。

## 2026-12-08 重複する移動元・移動先の二重枠

- 選択枠と目的地枠の線幅を3dpで共通化し、目的地枠を各辺でその線幅分だけ内側に寄せた。通常セルと結合セルの緑の外枠・紫の内枠を同時に表示し、表外プレビューも同じinsetとする。端数の画素密度では線幅を切り上げて揃える。
- Desktop UI対象17件（通常セル・結合セルの重複枠の画素検証を含む）、Androidコンパイル、Kotlin宣言順、Detektが成功。Android実画面は未確認。

## 2026-12-09 Android ランチャーアイコン

- Android の仮アイコンを icons/ の3枚タイルの Adaptive Icon に置き換えた。108dpレイヤーの中心を固定してカラー・モノクロ図柄を1.10倍とし、API 33以降のテーマアイコンにも対応する。Web・ストア・スプラッシュ資産は変更しない。
- Vector Drawable の図柄を1080pxでラスター化し、両図柄の最大半径が35.7dp以下で直径72dpの円形マスクに収まることを確認した。直径66dpの安全領域は一部超える。Android リソースのコンパイル・リンク成功。実機での表示と動的効果は未確認。

## 2026-12-09 Android の表の＋で複数画像選択

- Android の Photo Picker を PickMultipleVisualMedia に変更し、全画像権限時の ACTION_GET_CONTENT chooser に EXTRA_ALLOW_MULTIPLE を指定。ClipData の順序を保持し、単一 data にも対応する。保留・復元も URI 一覧に対応し、確認中の再選択を禁止する。
- Desktop D&D と Android のピッカー結果で配置計画・折返し列数入力・結合解除・上書き確認、一括取込みトランザクションを共通化。1〜5枚は横一列、6枚以上は折返し列数を指定（既定5）。画像ごとにコピーとサムネイルを準備し、中断は完成分のみ確定、その他の失敗は元表を保持する。Android の単一画像共有の従来動作は保持。
- Android ホスト44件、Desktop アプリ130件、共通配置モデル・UI10件の合計184件が合格。Android 計測試験のコンパイル、Kotlin 宣言順463ファイル、全Detektも成功。Android の複数 URI の順序と不正画像の一括ロールバック、chooser 結果検証の計測試験を追加したが、実機上での選択操作と計測試験実行は未確認。

## 2026-12-09 保存時の通知権限説明

- 通知権限が未許可の場合、AndroidSaveController から共通の dialogConfirm で保存中・完了時の通知に必要な権限であることを説明する。「続ける」で権限を再確認してOSの要求へ進む。キャンセル・画面破棄時は保存とOS要求を行わず予約を解放する。既許可の場合は従来どおり直接保存し、OS側の拒否時の処理も維持する。
- 説明待機中は SAVE_PERMISSION の編集禁止を維持し、Activity の強参照を保持せずOS要求時に現在の弱参照を解決する。ホスト保存状態試験14件、Android計測試験コンパイル、Kotlin宣言順、全Detektが成功。AndroidSavePermissionTest と SavePermissionSnapshotTest を説明経由に更新したが、実機実行は未確認。

## 2026-12-09 Android の描画完了ログ

- Render started のみが保存タブに残るのは、開始ログは Rust Core、Render completed は CLI 固有の標準出力だったため。処理未完了を意味しない。完了ログを Core の成功結果通知へ移動し、ファイル／バイト要求と CLI／JNI の両方で出力確定後に1回だけ出す。失敗・中止には完了ログを出さない。Android の MediaStore 公開はレンダラー完了後であり、保存全体の成否は保存結果で判定する。
- Rust の描画8件、CLI描画23件、Android C ABI イベント1件の合計32件成功。cargo fmt・Clippy合格。Android arm64-v8a／x86_64 の Rust・JNI 再ビルド、デバッグ APK と計測 APK ビルド、Kotlin宣言順、Detektも成功。JNI と保存サービスの完了ログ検証を追加したが、実機実行は未確認。

## 2026-12-09 複数画像取込みの全体進捗

- Android・Desktop の取込み進捗を共通 ImageImportProgress に集約。取込み受付時から総枚数を保持し、コピー量は全画像の累計とする。共通リポジトリでコピーとサムネイル準備が成功した直後に準備完了枚数を進め、中断時の未完成画像は数えない。
- 複数枚の場合は読み込み済み枚数／総枚数、累計コピー量、枚数ベースの1本の進捗バーを表示し、個別画像のサムネイル行進捗へ切り替えない。全画像準備後は表の一括確定まで後処理中と表示する。単一画像の行進捗・中止は従来どおり。
- Android ホスト47件、Desktop アプリ130件、共通進捗UI・モデル8件の計185件成功。import順修正後に対象試験、Android計測試験コンパイル、Kotlin宣言順463ファイル、全Detektが成功。実機表示は未確認。

## 2026-12-09 行列のウェイト指定

- 行高・列幅の新しい既定をウェイト100とし、ウェイト（正の有限実数）、従来の自動、指定値固定、指定値以上を選択可能にした。ウェイトの入力欄は「ウェイト」・小数入力、ピクセル指定欄は正の整数とし、切替時のドラフトを別々に保持する。自動では指定値欄が無効で入力不正に関係なく確定可能。既定ウェイト100以外は両端にバッジを表示する。
- 全論理セルの画像元寸法＋共通余白を結合数で割った値の最大を、幅・高さ別にウェイト100基準とした。空セルは画像寸法0として含める。各軸は基準×ウェイト÷100とし、固定・自動・指定値以上は従来の方式を維持。空行列の最低寸法は自動系に適用する旨を明示した。論理寸法の非有限・表現不能を検査し、全体リサイズは後から適用する。既定値の軸設定は省略し、明示自動や実数ウェイトを保存・アーカイブに保持する。旧データ移行なし。
- 共通Desktop318件・Androidホスト123件・appJvm131件・appAndroid47件の計619件成功。空論理セルの追加試験と説明文変更後に共通Desktop33件・Androidホスト124件・CLI統合11件の計168件を再検証し成功。ウェイト配置の実CLI画素照合、Android APK・計測APKビルド、Kotlin宣言順463ファイル、全Detektも成功。JNI計測試験を追加したが実機実行は未確認。

## 2026-12-09 ウェイトの集計範囲を2種類に分離

- 行・列のウェイトを「ウェイト(該当行/列)」（既定100）と「ウェイト(全セル基準)」に分離した。各論理セルの画像元寸法＋余白を結合数で配分する式は共通。該当行列はその軸だけの最大値、全セル基準は全軸の最大値を採用する。空セル・空結合も集計し、画像も余白もない空軸の該当行列基準は0とする。従来の自動・固定・指定値以上は維持した。
- 両ウェイトモードは同じ実数入力欄を使い、モード切替時も入力値を保持する。既定の該当行列基準100以外を保存・バッジ表示する。レイアウト文書、アーカイブ仕様、試験計画を更新した。
- ホスト623件成功。書式修正・両モードのCLI/JNI画素試験拡充後、共通モデルとUI14件・Androidホスト125件・CLI統合11件の計150件再試験成功。Android APK・計測APK、Kotlin宣言順463ファイル、全Detekt成功。JNI実機は未実行。

## 2026-12-09 入力画像基準の出力サイズ

- 全体サイズ制限の「制限なし」を「入力画像」に変更。既定は拡大なし、21段階で最小〜拡大なし〜縮小なしを指定する。比率のテキストは左右それぞれの端点を含む形で表示し、選択値を表・アーカイブに保存する。旧データ移行なし。
- セル画像の配置・クリップと拡縮許可を反映した実倍率を共通レイアウトで求め、中央は最大倍率の逆数、右端は最小倍率の逆数、左端は短辺16px相当（中央以下）として線形補間する。非描画画像を除外し、全体の外枠・描画・クリップも同じ倍率で変換する。数値制限モードは維持。
- 共通レイアウト・スライダー・既存の軸設定とCLI/JNIの画素試験を更新。
- 共通Desktop324件・Androidホスト128件・appJvm131件・appAndroid47件の計630件成功。Android計測試験Kotlinコンパイル、Kotlin宣言順464ファイル、全Detekt成功。Android実機での操作・JNI実行は未確認。

## 2026-12-09 入力画像スライダーの出力寸法表示

- 画像全体のレイアウトダイアログに表のスナップショットを渡し、編集中のスライダー・外枠・余白・画像間隔・空行列の最低寸法を反映した出力寸法を保存画面と同じ非同期レイアウト計算で取得する。
- スライダーの上に全幅の折り返し可能なテキストを置き、比率と出力寸法をまとめて表示する。未確定・計算中・出力寸法エラーを表示し、エラーはfgErrorを使う。
- Desktop対象UI試験11件（320dp相当の狭幅での専用行配置、スライダー値と外枠入力による寸法更新を含む）、Androidホスト128件、Android計測試験コンパイル、Kotlin宣言順464ファイル、全Detekt成功。実機表示・フルアプリのスクリーンショット確認は未実施。

## 2026-12-09 行高・列幅をウェイト分配比率に変更

- 「ウェイト(該当行/列)」「ウェイト(全セル基準)」を「ウェイト」に統合した。既定100の正の有限実数を、ウェイト指定軸間の分配比率として扱う。
- 行・列ごとに余白込み画像元寸法を結合数で配分した最大値から、ウェイト指定軸だけの自然寸法総和を分配可能寸法として決める。ウェイトを正規化して分配し、比率が同じなら同じレイアウトになる。自動・固定・指定値以上は個別に確定し、外枠・余白・画像間隔・固定値は従来どおり論理ピクセル数とする。論理配置後に入力画像基準の全体倍率などを適用するため循環参照は生じない。
- 既定の軸設定は保存省略し、旧ウェイトモードの互換対応は行わない。仕様・アーカイブ文書・試験計画を更新。
- 共通Desktop324件・Androidホスト128件・appJvm131件・appAndroid47件の計630件成功。CLIで実画素を検証、Android計測試験コンパイル、Kotlin宣言順464ファイル、全Detekt成功。Android実機は未実行。
- 論理固定値と共通余白を保持したウェイト分配に入力画像モードの中央／右端を適用する試験を追加し、共通Desktop対象21件・Androidホスト129件の計150件、宣言順・Detektを再検証して成功。

## 2026-12-09 整数のカンマ区切り表示

- FormatUtils の Long.toCommaString を実装。文字列の桁を３桁ずつ区切り、負号と Long.MIN_VALUE を含む全範囲に対応する。保存画面の使用箇所に合わせて Int 版の委譲関数と import を追加した。
- Desktop対象試験3件・Androidホスト132件とKotlin宣言順検査成功。Detektは別途編集中の SaveScreen の既存の複雑度・空行違反2件で失敗（FormatUtils の指摘なし）。

## 2026-12-09 保存画面のテキスト始端調整

- SaveScreen の出力寸法、処理ログ・警告、空き容量のテキストを PreferenceTheme の左右パディングに合わせた。設定行の高さ・縦余白は適用せず、既存の情報表示順序を保持する。状態表示を同ファイル内の private composable に分離。
- 狭幅320dp・広幅800dpおよび4テーマで出力寸法と保存形式タイトルの実測座標が一致することをUI試験に追加。既存の保存先下の容量表示順序に合わせて試験を更新。関連Desktop UI試験、Androidホスト、Android計測試験コンパイル、宣言順・Detekt成功。実機・全アプリのスクリーンショット確認未実施。

## 2026-12-09 出力画像の縦横区切り線

- 全体レイアウトに区切り線(縦)・区切り線(横)の独立した太さ（非負論理px）・ARGB色を追加。既定は太さ0・透明であり、設定を表とアーカイブに保持する。
- 列間・行間は各画像間隔と対応する区切り線の太さの最大値で確保。太さが正かつ不透明度が0より大きい場合に中央の塗りつぶし矩形を描画し、結合領域の内側では区切り線を中断する。交点は横線が後。全体拡縮・プレビュー・編集中の寸法にも反映する。
- 区切り線の独立したUI編集、透明・結合・全体倍率・シリアライズのモデル試験とCLI/JNIの期待画素試験を追加した。
- 共通Desktop333件・Androidホスト137件・appJvm132件・appAndroid47件の計649件成功。CLI実画素照合、Android計測試験Kotlinコンパイル、Kotlin宣言順466ファイル、全Detekt成功。Android実機・フルアプリのスクリーンショット確認は未実施。

## 2026-12-09 外枠内側の四辺にも区切り線を追加

- 外枠2の内側の左右に縦区切り線の太さ、上下に横区切り線の太さの領域を確保する。透明色でも領域は確保し、画像間隔は外周に加えない。単一セルでも適用する。
- 縦横の線が外周・内側で接続するよう描画範囲を拡張。交点は横線が後、結合セルの内部境界は従来どおり中断する。四辺の領域・全体倍率を含めた寸法計算、独立した二重外枠・単一セル、CLI/JNI期待画素の試験を更新した。
- 共通Desktop334件・Androidホスト138件・appJvm132件・appAndroid47件の計651件成功。CLI実画素照合、Android計測試験コンパイル、Kotlin宣言順466ファイル、全Detekt成功。Android実機は未実行。

## 2026-12-09 結合セル境界のT字区切り線修正

- 縦横境界ごとの区切り線領域を交点矩形として共有し、連続した有効な行・列の線分を交点端まで描画する。画像間隔が線幅より広い場合に結合セルの端まで伸びていた突出を解消。前後が結合で遮られた孤立した交点も描かない。色と交差時の描画順、論理寸法は維持。
- 縦横のT字端点、空結合・連続結合、縮小プレビューの座標とCLI/JNIのT字付近の期待画素試験を追加・更新した。
- 共通Desktop335件・Androidホスト139件・appJvm132件・appAndroid47件の計653件成功。CLIでT字先端と余白の実画素を検証、Android計測試験コンパイル、Kotlin宣言順466ファイル、全Detekt成功。Android実機は未実行。

## 2026-12-10 軸別の余白削減

- 行・列の設定に「余白を削減する」トグル（既定OFF）を追加。固定時は無効・OFFで保存し、ウェイト／自動／指定値以上では独立指定できる。ONなら既定値との差をバッジと保存データに反映。
- 基本レイアウトでのセル倍率・表示領域を保持する制約で、対象軸の余分な論理寸法を削減。共通画像余白・画像間隔・区切り線・枠・指定された最低寸法を維持し、結合セルの制約は対象範囲の削減可能量に比例して適用。縮小後は同じ倍率で画像の位置・クリップを再計算し、最後に全体サイズ制限を適用する。
- 共通Desktop341件・Androidホスト144件・appJvm132件・appAndroid47件の計664件成功。追加の縮小プレビュー・空軸・CLI/JNI期待画素検証と書式修正後、関連Desktop9件・Androidホスト144件・CLI統合12件、Android計測試験コンパイル、宣言順468ファイル、全Detekt成功。Android実機・フルアプリのスクリーンショット確認は未実施。

## 2026-12-10 行・列の余白削減の既定値をONに変更

- 余白削減の既定値を固定以外はONとし、軸設定が保存されていない既定軸にも削減処理を適用する。OFFを明示した軸は保存・バッジ表示し、ONへの復帰で既定設定を省略する。固定は無効・OFFのまま。
- 既存の基本寸法試験は余白削減を明示OFFとし、既定ON・明示OFFのシリアライズ・UIバッジと結合寸法を検証した。共通Desktop341件・Androidホスト144件・appJvm132件・appAndroid47件の計664件、Android計測試験コンパイル、宣言順468ファイル、全Detekt成功。

## 2026-12-10 レイアウト計算文書の整理

- docs/layout.md を最新の実装に合わせて整理し、基本寸法・基本配置・既定ONの余白削減・論理確定・全体サイズ制限・描画のフェーズを明記した。余白削減可能量、軸の下限、結合範囲の比例制約、数値制限7モード、論理pxと実出力pxの関係を式・例で補足。区切り線・交点・プレビュー、バッジと保存時の既定値も照合した。
- IDEA.md の適用順序・受入条件とデザインガイドのバッジ条件を同期した。文書のみの変更のためビルド・自動テストは再実行せず、実装との照合・git diff --check を実施。

## 2026-12-10 オフライン対応の日英ヘルプ

- webSite/help にトップ、使い方、レイアウト計算、画像サイズの限界の4ページ、共通CSS・言語切替スクリプトを作成した。相対URLのみを使用し、外部フォント・配信サービスを必要としない。公開トップの使い方からヘルプへ同じ言語で遷移する。
- 最新デバッグAPKをビルド・導入し、USB接続したPixel 7aの Pictures/PicTsumu-samples の花4枚を実際に取り込んだ。テーブル、移動先選択、軸設定、セル設定、保存、出力レイアウト、設定、特殊の8画面を日英それぞれ元解像度1080×2400pxで撮影し、本文言語に対応する16枚を配置した。撮影用の旧形式表はバックアップして現行形式に合わせ、端末全体の言語は変更せずアプリ単体の一時言語設定を撮影後に復元。撮影用アプリは終了し、表と元画像は保持した。
- ネットワークを遮断したローカルChromeで、4ページ×2言語×2画面幅（420／1280px）の全16条件について画像の読込み、言語、リンク、横はみ出しなしを確認した。実際の言語切替ボタン・ページ間移動・製品トップからのヘルプ遷移も確認。代表2画面を目視し、すべての画像参照・元解像度とJS構文を検査した。サイトのデプロイ、Android/JVMアプリへのヘルプ組込み自体は未実施。

## 2026-12-11 ヘルプのスクリーンショット注記

- ヘルプ4ページの注記を「スクリーンショットはAndroid版です」に統一し、英語も同じ内容に変更した。画像の拡大リンクは変更していない。

## 2026-12-11 ヘルプの明暗テーマと設定保持

- ヘルプ全4ページにシステム／ライト／ダークの選択を追加し、CSS変数で配色を切り替える。スクリーンショットの画素は変更しない。
- 有効なクエリ指定、localStorage、既定値の優先順位でテーマと言語を解決する共通JSを追加。既定言語はnavigator.languagesの先頭が日本語なら日本語、それ以外は英語。既定テーマはシステム。localStorageの失敗時もページ間のURLに両設定を引き継ぎ、製品トップからのリンクにも適用する。
- JS構文とNodeによる優先順位・不正値・ストレージ失敗の試験、ネットワークを遮断したChromeによるfile://での4ページ×2言語×2明暗テーマ×3画面幅（320・420・1280px）、同一ページでの復元、システム設定の追従、切替操作とページ遷移を検証。ダークテーマの代表画面を目視し、横はみ出しがないことを確認した。

## 2026-12-11 ヘルプ本文の日英併記構造

- ヘルプ全4ページを単一のarticleと共通section・リスト・表の構造に整理し、対応する日本語・英語の見出し、段落、画像、リンク内の文言を隣接させた。dispJa／dispEnでhtmlのlang属性に応じてCSS表示を切り替える。ネイティブselectの選択肢は既存の翻訳方式を維持した。
- 変更前後で各言語の本文・画像・リンクと要素数の一致を確認。Chromeで4ページ×2言語×2テーマ×3画面幅の表示、適切な画像、設定復元・切替・リンクを確認した。

- ヘルプの画像追加手順に表タブを明記し、6枚以上の配置を横一列の枚数と次の行への折り返しで説明するよう日英の文言を修正。元画像を変更しない旨の重複説明は削除した。

- 画像追加の折り返し説明を、指定枚数を超えると選択位置の下に折り返す表現に修正（日英）。

## 2026-12-11 複数選択メニューの削除操作

- 表UIの複数選択メニューをセル設定（一括）、既定値への復帰、結合、移動、交換、区切り線、削除の順に変更。削除の有効条件と確認処理は維持した。
- TableToolbarUiTestで4テーマのメニュー項目と区切り線の垂直順序を検証し成功。Kotlin宣言順468ファイルも成功。実機・フルアプリでの目視確認は未実施。

- ヘルプの日本語本文で「結合」と表記していたセル連結関連の用語を、アプリの操作名に合わせて「連結」に統一した。

## 2026-12-11 ヘルプの見出し・段落の共通化

- 全4ページの見出し・段落・注記38組を日英で同一要素にまとめ、文章部分だけ隣接するdispJa／dispEnのspanで切り替えるよう変更。言語別の画像・リンク属性を持つfigureは従来どおり。
- 日英の本文・表示要素・画像・リンクを変更前後で照合し、Chromeで4ページ×2言語×2明暗テーマ×3画面幅と切替・遷移・設定保持を検証した。

## 2026-12-11 ヘルプの使い方ページの再構成

- 画面の見方（4タブ）、画像の追加、表の編集（パン・ズーム、セル選択、複数選択、移動・交換、連結、行／列設定、セル設定の既定値）の3章に整理し、14件の階層付きアンカー目次を日英で追加した。従来の複数画像追加の折り返し説明も維持した。重複する3-1の番号は連番に整理し、既定値の新リソース名を反映した。
- USB接続端末の提供サンプルの花4枚を利用し、Galaxy上の表を編集せず読み取り専用Pixel 9 AVDを起動。最新デバッグAPKで表・保存タブを更新し、画像セルメニュー、複数選択メニュー、複数セルの移動先選択、連結例、上下の行追加を表示した中間行の設定、セル設定の既定値と反映確認を日英で撮影。全9種×2言語（1080×2424px）の原寸PNGを使い方ページに設定し、撮影用AVDを終了した。
- APKビルド、全目次アンカー・画像ファイルの検査、Chromeで14目次リンクのクリックとクエリ維持、全18画面の読み込み、4ページ×2言語×2テーマ×3画面幅および切替・遷移を検証した。スマートフォンの目次表示も目視確認した。

## 2026-12-11 既定値UI試験のsuspend文脈

- NewImageDefaultsUiTestのsuspendテストのfinallyからcloseQueueを直接呼び、不要なrunBlockingを削除。既定値ボタンとダイアログタイトルの共通リソース化に伴う同名判定は、クリック可能なボタンに限定することで整合させた。
- 対象Desktop UI試験2件とKotlin宣言順468ファイルの検査に成功。

- ヘルプ全4ページのフッターを「PicTsumu - ヘルプ」（英語は「PicTsumu - Help」）に変更した。

- 使い方ページの日英目次・見出しの章番号を削除し、階層・アンカー・本文は維持した。

- 使い方ページに「UI設定」「画像の保存」の章と日英目次リンクを追加し、5章構成にした。

- 使い方ページのUI設定章の説明を指定の文言に変更（日英）。

- 使い方ページの画面の見方に不足していた設定タブ・特殊タブの日英スクリーンショットをUSB接続のPixel 7aで再撮影し、拡大リンクとキャプションを追加した。アプリの一時言語設定は復元し、表データは変更していない。全4タブの日英画像の参照・PNG読込みを確認した。

- ヘルプ全4ページの左側ナビゲーションからヘルプトップの項目を削除。ヘッダーのPicTsumu Helpリンクは維持した。

## 2026-12-11 完全透明の区切り線の実効線幅

- 太さ0または完全透明の区切り線の実効線幅を0とし、内部の実効間隔、外枠内側の領域、交点座標を統一して計算する。太さ設定は維持し、アルファが正なら設定値を適用する。レイアウト仕様（docs/layout.md、IDEA.md）、アプリ文書、日英ヘルプを更新した。
- 完全透明の線と線なしの描画要求・プレビューの同一性、設定往復・再表示、片軸だけ有効な線、単一セルの外枠、T字の直交方向が透明な場合、色変更に追従するダイアログ出力寸法を検証。CLI・JNIの小画像による期待画素試験も追加した。
- 共通Desktop342件・Androidホスト145件・appJvm132件・appAndroid47件の計666件、Pixel 9の一時エミュレーター上のLayoutRenderTest 5件、APK生成、Kotlin宣言順468ファイルが成功。関連試験の書式修正後も対象Desktop15件成功。全Detektは今回の変更と無関係のTableToolbar.ktの既存InstanceOfCheckForException指摘1件のみ残り、未合格。

## 2026-12-11 レイアウトの仕組みヘルプの構成変更

- 日英のレイアウトヘルプに6つの計算フェーズと階層付き目次を追加し、章見出しの番号を削除した。
- 行・列の寸法の配下に「幅の指定」と「余白を削減する」を設け、4つの寸法モードを表に整理し、余白削減のON/OFFの効果を別段落で説明した。出力画像サイズの7つのモードも表に整理した。
- Chromeで全4ヘルプページ×2言語×2テーマ×3画面幅の表示、レイアウト目次7項目の日英クリックとクエリ維持、計算フェーズ数・モード表の行数、テーマ・言語設定の回帰を検証した。

## 2026-12-11 Detektのコンソール出力

- ルートのdetektで統合XMLの重複排除済み指摘をファイル名・行・列・重大度・メッセージ・ルール名付きでコンソールに出力してから、従来通り失敗させる。READMEの実行説明を更新した。
- `./gradlew detekt --offline --console=plain` を2回実行し、既存のTableToolbar.kt:372のInstanceOfCheckForException 1件が集約結果として毎回表示されることを確認した。検査自体は既存指摘により失敗（新規指摘なし）。

## 2026-12-11 Detektの例外型判定ルール

- `.config/detekt.yaml` でInstanceOfCheckForExceptionを無効化し、READMEのルール説明を更新した。
- `./gradlew detekt --offline --console=plain` が成功し、統合レポートの指摘が0件であることを確認した。

## 2026-12-11 Android・Desktopへのヘルプコンテンツ組み込み

- `webSite/help/` を原本とし、Androidの各ビルドバリアントではGradleの生成アセットとして `assets/help/` に、DesktopではprocessResourcesからJAR内の `help/` に全ファイルを組み込む。Windowsでもシンボリックリンクや手動コピーは不要。READMEとdocs/WebSite.mdにリソースの参照方法を記載した。
- Debug/ReleaseのAndroidマージ済みアセット、Debug APK、appJvm通常JARとLinux x64 Uber JARに含まれる全38ファイルを原本と照合し、パスとSHA-256がすべて一致した。Kotlin宣言順469ファイルと全Detekt検査（指摘0件）も成功。署名済みRelease APK・Windows配布物での確認とヘルプ表示UIは別作業。

- ヘルプ全4ページのフッターの「PicTsumu」を公式サイトへのリンクに変更し、全ページのリンク先を確認した。

## 2026-12-11 ヘルプのWeb公開

- docs/WebSite.mdの既存手順（wrangler 4.164.0、認証プロファイルpictsumu）でdry-run後にWorker pictsumuをデプロイ。Version IDは1dbaadff-afc0-4aa3-9fd7-6709d26ce818。
- 公開トップとヘルプ全38ファイルのHTTP応答内容が原本と一致し、未認証の試作ページ2 URLが引き続きHTTP 302を返すことを確認。docs/WebSite.mdを更新した。

- ヘルプのプレビュー表示倍率に関する説明を「レイアウトの仕組み」から「使い方」の「画像の保存」に移動した（日英）。

- ヘルプ「使い方」の「画像の保存」に出力画像のレイアウトの案内、日英スクリーンショットと「詳細はこちら」リンクを追加。Chromeで2言語×3テーマの画像表示とクエリ・アンカーを維持したリンク遷移を確認した。

- 「画像の保存」の「詳細はこちら」リンクをスクリーンショットの下から案内文と同じ段落の直後へ移動した（日英）。

## 2026-12-11 特殊タブのヘルプとブラウザ起動

- 特殊タブ先頭のヘルプセクションに埋め込みヘルプ、オンラインヘルプ、PicTsumu公式サイト、ponkotuapps.devの4項目を共通PreferenceActionで追加した。日英リソースを用いる。
- PicTsumuController.openBrowser(uri, inAppBrowser = false)でOS別のブラウザ起動を共有する。Androidの埋め込みヘルプのみtrueで非公開HelpActivityを開き、ローカルWebViewからの外部リンクも既定ブラウザに委譲する。Desktopは同梱ヘルプの資源をアプリデータ領域に展開し、外部サイトとともに既定ブラウザを使用する。
- 共通コントローラ2件、特殊タブ1件、Desktopの資源展開3件の試験とDebug APK生成、Kotlin宣言順473ファイル、Detekt（指摘0件）が成功。ユーザー指示に従いWebViewのUX試験は中止し、試験用エミュレーターを終了した。実際のWebView操作・外部ブラウザー起動の目視確認は未実施。READMEと関連仕様文書を更新した。

- AndroidのToastUtils.showToastのTODOを実装し、メインスレッドで指定の長さのToastを表示するようにした。ユーザー指示によりビルド・試験は未実施。

- JVM共有ソースのLocalRenderer.ktでAndroid API 34以降のPath.of(URI)をAPI 26以降のPaths.get(URI)に置き換えた。Android SDKのAPI定義でminSdk 29への適合を確認した。ビルド・試験は未実施。

## 2026-12-11 ブラウザ起動変更後の全体検査

- AdvancedScreenからの起動をURIスキーム・テンプレート置換で処理する新仕様に合わせ、PicTsumuControllerTestの設定ストアとAdvancedPreferencesUiTestの期待値を更新（埋め込みURIを含む4件の実引数を検証）。MainViewModelのブラウザー起動ラムダの早期returnを同等の条件分岐に変更し、未使用importと試験の書式を修正した。docs/app.md、docs/WebSite.mdも更新。
- `./gradlew check lint detekt --continue --offline --console=plain` の再実行が成功。共通Desktop343件、共通Androidホスト145件、appJvm135件、cliJvm7件、appAndroid47件の計677件が成功。Kotlin宣言順474ファイル、Detekt指摘0件、Android Lint 0エラー・20警告。WebViewの実機UX検査は行っていない。

## 2026-12-11 折りたたみ端末のヘルプレイアウト

- ヘルプの左右分割の切替を固定720pxから64emへ変更し、主入力がcoarseの場合は80em以下でも縦配置にする。ナビゲーション・本文の最大幅をrem指定とし、トップの画面例も縦配置にする。
- Chromeで標準文字サイズ16pxの8条件、既定文字サイズ24pxの5条件について、全4ページの日英表示で縦横配置の切替と横はみ出しがないことを検証した。Android WebView実機でのUX試験、アプリ再ビルド・Web再デプロイは行っていない。

## 2026-12-11 アプリ内ブラウザのCompose化

- InAppBrowserActivityでEdge-to-Edge、共通AppTheme、システムバーの明暗反映、WebViewのMATCH_PARENTとWebChromeClientによるページタイトル更新を実装した。InAppBrowserContentはScaffoldのTopAppBarに左から戻る・再読み込み・タイトルを置き、innerPaddingを適用したAndroidViewでWebViewを表示する。システムの戻る操作も共通のonBackへ接続し、onPause時のWebViewライフサイクル呼出しを修正した。
- 画面タイトルの代替表示と操作の読み上げ名を日英リソースで扱う。戻る図柄を追加し、既存のRefreshIconを再利用した。docs/app.mdを更新した。
- `./gradlew :appAndroid:compileDebugKotlin checkKotlinDeclarationOrder detekt --offline` と `./gradlew :appAndroid:lintDebug --offline` が成功（宣言順476ファイル、Detekt指摘0、Lintエラー0・警告20）。WebViewのUX試験は未実施。

## 2026-12-11 ヘルプのテーマ選択ポップアップ

- Android WebViewのselectポップアップの位置移動を避けるため、ヘルプ全4ページのテーマ選択をHTMLのdetails/summaryとボタンによるドロップダウンへ変更した。テーマ選択・クエリ・localStorage・日英表示を維持し、Escapeと外側クリックで閉じるようにした。
- Chromeでヘルプ4ページ×2言語×2テーマについて、標準文字サイズ3画面幅と拡大文字サイズ2画面幅の計80条件で、ボタン直下への表示、画面内に収まること、フォーカス、選択と設定復元を確認した。Android WebViewのUX試験、APK再ビルド、Web再デプロイは未実施。

- ヘルプトップの重複ナビゲーションを削除し、説明付きカードと画面例を中央配置した。個別ページのナビゲーションは維持し、Chromeで日英×3画面幅の配置、テーマ切替、全カードのリンクとクエリ維持を確認した。

- ヘルプトップの英語リード文をユーザー指定の日本語文に対応する英訳へ変更した。

- ヘルプ全4ページのスクリーンショット注記を本文からページフッターに移動した（日英）。

## 2026-12-11 複数画像の折返し列数指定

- Androidの複数ピッカー結果とDesktopのD&Dで共通のconfirmImagePlacementを使用し、画像数が2枚以上なら常に折返し列数の入力を求める。単一画像は従来通り。初期値はmin(5,画像数)、入力範囲は1〜画像数のまま。日英の使い方ヘルプ、IDEA.md、docs/app.md、試験計画を更新した。
- 共通UIで1〜5枚の条件、取消、1列への折返しを検証し、共通UI・配置計画・Desktop一括取込みの計12件成功。Android実機試験コードを新しい確認操作に対応させコンパイル成功（実機試験は未実施）。最新Uber JARを一時Xvfbで起動し、desktop_drag_drop.pyの全シナリオが成功。Kotlin宣言順476ファイル合格。Detektは今回の変更外のTableViewportGestures.kt:246の既存インデント指摘1件により失敗。Web再デプロイは未実施。

## 2026-12-11 表の行・列・画像数上限の調査

- 表モデルの固定上限（行・列それぞれ1,024、配置画像1,000枚）と、画像取込み・配置・行列挿入・移動／交換・アーカイブ読込みでの検証箇所を確認した。総マス数に独立した上限はないが、検証・連結・移動などでは表の面積に比例する配列を使用している。固定上限はIDEA.mdの初期提案に由来する。実装は変更せず、ビルド・試験は未実施。

## 2026-12-11 保存プレビューからのセル設定

- 保存タブで描画済みプレビューの画像部分をタップ／左クリックすると、対応する単一セルの既存CellSettingsDialogを開くようにした。TableLayoutが画像のセル座標と描画コマンドの対応を提供し、プレビュー用の縮小計画と描画範囲（クリップおよび画素中心での整数化）を使ってヒット判定する。表示倍率、パン、連結セル、同じ画像パスの複数配置に対応し、余白・区切り線・空セル・ズーム操作やドラッグ／ピンチでは開かない。処理中・古いプレビューからの編集を防ぎ、確定時は既存の表編集処理を使う。
- IDEA.md、docs/app.md、README.md、日英ヘルプを更新。Desktopのヒット判定、ダイアログの確定／取消、タッチ・マウス・パン・ピンチ・ズームおよび既存プレビュー回帰試験は計15件成功。Android Debug KotlinコンパイルとKotlin宣言順478ファイル合格。最終共通Android／Desktop Detektでは今回の変更箇所に指摘なし（既存のTableViewportGestures.kt:246のインデント指摘1件は残存）。Android実機試験、Web再デプロイは未実施。

## 2026-12-11 表・メタデータ・描画命令の固定上限撤廃

- 表の行数・列数各1,024、配置画像1,000件の固定上限をKMPモデル、行列挿入・単一／一括配置・移動・交換、Androidピッカー結果、Desktop D&D、ZIPエントリ検証から削除した。表面積に比例する検証・連結・移動／交換の配列を撤廃し、矩形の交差・面積（Long）、実際の選択点・候補の疎な構造で処理する。整数表現可能範囲、正規化、連結の重複など構造検証は維持した。
- プロジェクト文書とアーカイブのmanifestの1 MiB上限、描画要求の1 MiB・100,000命令上限をKotlinとRustの両方、Desktopの送受信、Rustの共通ファイル読込みから削除した。ZIP画像名は6桁以上を許容する。Rustは固定上限の代わりに要求受信・命令変換の確保失敗を可能な範囲でエラーにし、標準JSONを効率的に解析する（JSON5互換も維持）。既存形式・座標・パス・JSONの入れ子検証、画像データ固有の資源制限・Desktopフレームの32bit長は変更しない。すべての割当失敗やOSによる強制終了からの復旧を保証するものではなく、直近の確定済み表を維持した再開・同時保持の削減を継続検討する。
- 仕様・プロトコル・試験計画・日英ドロップ時の表示を更新。共通Desktop試験128件成功（旧上限を超える表編集、100,000×100,000の疎な表、1,100枚の配置・アーカイブ、1 MiB超の文書・マニフェスト・描画要求、100,001命令など）。Rust CLI/coreの要求関連10件成功（100,001命令をファイルと標準入力の両方で処理、JSON5互換、途中切断・不正入力・中止）。Android/desktop Kotlinコンパイル、宣言順478ファイル、cargo fmt確認成功。端末実機のJNI・極端なメモリ不足時の復旧試験は未実施。

## 2026-12-13 変更のコミット整理

- 前回のコミット以降の実装・テスト・仕様文書・ヘルプ素材をコミット対象として確認した。ビルド生成物と未参照のローカルインストール補助スクリプトは対象外とした。ソースの追加修正やテストの再実行は行わない。
