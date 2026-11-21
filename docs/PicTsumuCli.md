# PicTsumu CLI

開発中の JVM CLI は、アプリからエクスポートした ZIP またはその展開フォルダーを入力とし、出力ファイルの拡張子から PNG・JPEG・WebP を選ぶ。入力形式は [アーカイブ仕様](protocol/archive.md) を参照。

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

パッケージ配布やシステムへのインストールは未定。
