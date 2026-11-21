
TITLE: 入力画像の取り扱い

---
# 入力画像のライフサイクル
- 画像ピッカーで選ばれる
- 受け取ったデータはいつまで開けるかわからないので、アプリ内ストレージに保存する
  - androidの場合アプリ内ストレージが複数のボリュームに渡ることがある
  - なるべくプライマリボリュームを使うべきだが、毎回使えるとは限らない
    - よってファイルパスはフルパスで保持する必要がある
  - ストレージ上のフォルダを決定する 
- アプリ内ストレージ上のファイル名を決定する
  - common/src/commonMain/java/dev/ponkotuapps/picTsumu/common/model/OutputName.kt と同じ規則
  - "${date}-${time}-${serial}"
  - 外部に出さないのでファイル拡張子は不要
  - 既存ファイルと衝突したらIDを生成し直す
- renderer層でサムネイル生成と画像メタデータ取得を行う
  - サムネイルのあるフォルダはアプリ内ストレージ上のデータと同じフォルダ。
  - サムネイルのファイルパスは 「アプリ内ストレージ上のファイル名」の末尾に ".thum" を追加するだけ
  - "$inFile.thum"
- 画像メタデータはテーブル情報にベタに書かれ、レイアウト時に利用される
- テーブル情報はこのアプリでは複数持てないし保存中に変更されることもない。
- テーブルから参照されなくなったらアプリ内ストレージから画像とサムネイルを削除する

---
# renderer サムネイル生成
CLI は `pictsumu-renderer-cli thumbnail REQUEST.json`、
Android は `NativeBridge.thumbnail(requestPath, handle, events)` を同期呼出しする。
どちらも同じ Rust core を使う。
リクエストは UTF-8 JSON5（最大 1 MiB、入れ子は最大 128 層）で次を指定する。通常の JSON も受け付ける。

- サムネイルの形式は可逆 WebP
- アルファチャネル維持
- `maxWidth`・`maxHeight` は正の整数。元画像の縦横比を保ち、拡大せず指定枠内に収める。寸法は `roundToInt` と同様に丸めて少なくとも 1 とする。
- 入力の色空間・HDR メタデータに関する警告は、[単発レンダリングの出力設定](render.md) と同じ検出・通知規則を使う。

## リクエストJSON例
```json5
{
  // 入力データ
  "inFile": "...",
  // 出力ファイル(サムネイル画像)
  "outFile": "...",
  // 幅の最大値
  "maxWidth":256,
  // 高さの最大値
  "maxHeight":256,
}
```
# レスポンス例
CLIはコンソール出力に、以下のようなJSONLを出力する
JNIでは同様の情報をコールバックで返す

```json5
// 実際には1行で出力されることに注意
RESULT {
  // Exif 正立後の元画像の寸法。
  "sourceWidth":...,
  "sourceHeight":...,
  "thumbnailWidth":...,
  "thumbnailHeight":...
}
```
