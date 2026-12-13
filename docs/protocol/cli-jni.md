# Rust CLI と Android JNI

CLI と Android JNI は、UTF-8 JSON／JSON5 要求を同じ Rust core へ渡す単発処理。通常の CLI と JNI は要求ファイルを使用し、呼出し元は処理終了までファイルを保持し変更しない。Desktop アプリ内部の描画・サムネイルは同じ要求をパイプで渡す。要求のサイズに固定上限はなく、入れ子は最大 128 層。不正なフィールドや値は拒否する。外部 SDK・ビルドの準備は [Ubuntu でのビルド](../BuildOnUbuntu.md) を参照。

レンダラーの構成は [Rust レンダラー](../renderer.md)、描画要求と出力設定は [render](render.md) を参照。CLI の使い方は `renderer/target/debug/pictsumu-renderer-cli --help`、各コマンドの引数は `renderer/target/debug/pictsumu-renderer-cli render --help` などで確認できる。

## 共通操作

| 操作 | CLI | Android `NativeBridge` | 要求と結果 |
|---|---|---|---|
| 描画 | `pictsumu-renderer-cli render REQUEST` | `render(requestPath, handle, events)` | [render](render.md) |
| サムネイル | `pictsumu-renderer-cli thumbnail REQUEST` | `thumbnail(requestPath, handle, events)` | [thumbnail](import-image.md#renderer-サムネイル生成) |
| 文字計測 | `pictsumu-renderer-cli textBounds REQUEST`（別名 `text-bounds`） | `textBounds(requestPath, handle, events)` | [textBounds](text-bounds.md) |

CLI は `--help` と各サブコマンドの `--help` を提供する。画像情報だけの専用コマンドや常駐 worker は設けない。サムネイル成功時には Exif 正立後の元画像寸法とサムネイル寸法を返す。

Desktop 起動時には内部操作 `__recover-work DIRECTORY` を使い、アプリが所有する作業ディレクトリの直下にある中断済み描画タイルを回収する。所有マーカーと排他ロックを確認し、使用中・形式不明・リンクを含む領域は残す。結果は `RECOVERY <回収数> <スキップ数> <エラー数>` として返し、エラー数が０以外なら非ゼロで終了する。

新しいプレビュー領域は親アプリと描画 CLI がそれぞれ所有マーカーの共有ロックを保持する。起動時の内部操作 `__recover-preview DIRECTORY` は排他ロックを取得できた場合に限り、既知の中間ファイルとプレビューを回収する。未知の内容、マーカーのない旧領域、使用中の領域は保持する。入力画像や保存先の一時出力は対象外。Windows ではロック済みマーカーを削除後、ハンドルを閉じてからディレクトリを削除する。

旧試作の Desktop 要求 JSON とプレビュー作業領域の移行・回収は行わない。この判断だけを理由に旧形式の入力コピーや設定を削除しない。現行形式の一時データは、それぞれの回収手順に従う。

## CLI の出力と終了

- `render`・`thumbnail` は標準出力に `PROGRESS <row> <total>`、`WARNING <message>` を行単位で出力する。進捗は出力行の完了数と総行数。CLI/JNI共通で行処理中の初回の進捗は即時、その後は前回から1秒以上経過した場合だけ通知する。最終行はループ内で通知せず、ループ脱出後に row == total を必ず通知する。これはエンコード終了・出力確定前の後処理開始であり、成功・失敗・中止は終了コード／戻り値・RESULTで判定する。その他の標準出力は処理ログとして扱う。
- `thumbnail` と `textBounds` は成功時に `RESULT <JSON>` を１行出力する。`render` は共通 Core から開始ログ `Render started` と、レンダラーの出力確定成功時にのみ完了ログ `Render completed` を各1回配信する（CLI の標準出力／JNI のログコールバック）。Android の MediaStore 公開はレンダラー完了後に行うため、保存全体の成否はアプリ側の保存結果で判定する。失敗時の説明は標準エラーに出力される。libpng・libjpeg の診断はコールバックで取得し、処理ログとして標準出力へ出力する。
- render／thumbnail は終了コード 0 が成功、1 が処理失敗、4 が協調中止。中止は結果 JSON から判定しない。強制終了などでは別の終了状態となる。
- Unix では SIGINT／SIGTERM を協調中止に変換する。Windows では `CTRL_C_EVENT`／`CTRL_BREAK_EVENT` を中止要求へ変換する登録を行う。Windows 実機での実行は未検証。Wine 11.0 の補助試験では子専用コンソールでの `CTRL_C_EVENT` による描画・サムネイル中止は成功した一方、`CTRL_BREAK_EVENT` 送信後に CLI が中止せず、独立したコンソール制御の試験でも期待したハンドラーによる正常終了を確認できなかった。停止を即時に保証せず、呼出し元は子プロセスの終了を待つ。
- Windows Desktop は内部オプションで CLI に専用コンソールを確保させ、ハンドラー登録後の準備通知を受けてから、対象の PID と開始時刻を照合する補助 CLI から `CTRL_C_EVENT` を送る。通常の CLI 出力は変わらない。Wine ではこの制御経路の描画中止、異なる開始時刻の拒否、未完成出力と一時ファイルの回収を確認した。Windows JVM からの全経路と実機は未検証である。
- Desktop が起動する CLI は内部オプションで標準入力のパイプを監視し、親アプリの終了などによる EOF または読取り失敗を協調中止要求に変換する。処理の中止点までの時間は保証しない。一般の CLI 起動では標準入力を監視しない。Linux の親 JVM 強制終了試験と、Wine の Windows CLI パイプ切断試験は成功した。Windows JVM・実機は未検証。
- Desktop 内部の描画・サムネイルは、同じ標準入力に４バイトの符号なしビッグエンディアン長と UTF-8 JSON／JSON5 を一度送る。CLI はフレームに指定された長さを逐次読み取り、全体を読み取ってから EOF の監視を開始する。途中切断や確保失敗はエラーとし、要求ファイルを作らない。長さは既存の32ビット符号なし値で表現できる範囲に従う。送信は非同期であり、CLI が読まない場合も中止可能。通常の CLI と JNI のファイル指定は変わらない。

## Windows 実機での協調中止試験

Windows 11 実機で協調中止だけを確認する場合、[クロスビルドした](../plans/自動試験計画.md#実行手順) `windows_cancel-*.exe` と同じビルドの `pictsumu-renderer-cli.exe` を同じフォルダに置き、PowerShell のコンソールから次を実行する。テストは小さな入力画像を自分で生成し、進捗待ちと中止待ちにそれぞれ30秒の上限を設ける。下記のテスト実行ファイル名は実際の名前に置き換える。

```powershell
.\windows_cancel-xxxxxxxx.exe --exact silent_child_is_stopped_when_progress_times_out --nocapture
.\windows_cancel-xxxxxxxx.exe --exact control_c_cancels_render_and_thumbnail_without_publishing --nocapture
.\windows_cancel-xxxxxxxx.exe --exact control_break_cancels_render_and_thumbnail_without_publishing --nocapture
```

到達点をファイルに記録する場合は、PowerShell で `$env:PICTSUMU_CANCEL_TRACE = "C:\temp\pictsumu-cancel-trace.txt"` のように書込み可能なパスを指定し、記録された到達点・結果も確認する。既存ファイルには追記される。

各コマンドの終了コードとログ、Windows の版、ビルド対象、実行方法を記録する。`CTRL_BREAK_EVENT` の Wine における失敗を Windows 実機の成功と扱わない。

## Android JNI と C ABI

`NativeBridge` の処理は同期呼出しであり、Android メインスレッド以外で実行する。`Events` の `onProgress(row, total)`・`onWarning(message)`・`onLog(message)`・`onError(message)` は呼出しスレッドで同期的に通知される。thumbnail・textBounds の結果はそれぞれ専用コールバックで成功時に１回返る。thumbnail の結果は出力確定後に通知される。JNI の Java コールバック例外も呼出し元で扱う。

`recoverWork(directory)` は CLI の `__recover-work` と同じ所有マーカーと排他ロックの検査を用いて、中断した描画タイルを回収する。使用中や形式不明の領域は保持する。戻り値は 0 成功、1 回収エラー、2 不正引数、3 panic。Android の設定画面はサムネイル出力先の画像ディレクトリに対して呼び出す。

戻り値は 0 成功、1 処理失敗、2 不正引数、3 panic、4 中止、5 無効または使用済みハンドル。中止ハンドルの作成・要求・解放と制限は [android-cancel](android-cancel.md) を参照。

C ABI は `renderer/android/include/pictsumu_renderer_android.h` を使用する。パスは呼出し中有効な NUL 終端 UTF-8、イベント文字列はコールバック中のみ有効な UTF-16。textBounds の行配列もコールバック中のみ借用される。C のイベント種別は 0 進捗、1 警告、2 ログ、3 エラー。Kotlin 側に返す文字列・配列は JNI で作成する。
