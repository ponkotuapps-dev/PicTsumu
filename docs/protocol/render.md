# 単発レンダリングの出力設定

`render` の UTF-8 JSON5 要求は `version`、`output`、`workDir`、`drawCommands` を持ち、サイズに固定上限を設けず、入れ子は最大 128 層とする。通常の JSON も受け付ける。CLI と Android JNI は同じ要求を使用する。各矩形・画像コマンドの描画範囲は `left`, `top`, `right`, `bottom` で指定し、右端と下端は含まない。座標は小数や負数を取れるが、NaN と無限大は拒否する。画像に `clipBounds` がある場合は描画矩形との交差を使用し、出力サイズは可視範囲の右端と下端の最大値をそれぞれ `roundToInt` で整数化して求める。text を含む場合、Rust がフォントの実描画範囲を計測し、矩形・画像と合わせて最大値を求める。KMP の `outputSize()` は text を含む場合 `null` を返す。`output.filePath` は出力先、`output.format` は `png`、`jpeg`（`jpg` も可）、`webp` のいずれか。

手動試験用の例（`pictsumu-renderer-cli render request.json5`）：

```json5
{
  version: 1,
  output: { filePath: 'output.png', format: 'png' },
  workDir: '.',
  drawCommands: [
    // 左上に半透明の矩形を描画する。
    { type: 'rectFill', left: 0, top: 0, right: 320, bottom: 240, color: '#80FF0000' },
  ],
}
```

将来の版互換は、要求形式の変更時に変更内容と利用実態に応じて判断する。外部利用者への互換性を約束する場合は公開時に方針を定める。

`version` は現在 `1`、`workDir` は一時作業領域の親フォルダ。`drawCommands` は指定順に合成し、件数に固定上限を設けない。各コマンドは次のように指定する。

```json5
// いずれも left, top, right, bottom は必須。
{ type: 'rectFill', left: 0, top: 0, right: 100, bottom: 80, color: '#80FF0000' }
{ type: 'rectStroke', left: 0, top: 0, right: 100, bottom: 80, color: '#FF000000',
  strokeTop: 2, strokeBottom: 2, strokeLeft: 2, strokeRight: 2 }
{ type: 'image', left: 5, top: 5, right: 95, bottom: 75, filePath: '/path/to/image',
  clipBounds: { left: 10, top: 10, right: 90, bottom: 70 } }
```

`rectStroke` の太さは矩形の内側に適用する有限の非負数。`image` は指定範囲にリサイズして合成する。任意の `clipBounds` は有限・正の矩形で、画像の描画矩形との交差が正の面積を持つ必要がある。クリップ後もサンプリングは元の画像描画矩形に従い、画像全体の再拡縮は行わない。色は `#AARRGGBB`、パスは空文字と NUL を拒否する。出力サイズは正でなければならず、出力範囲外はクリップする。

- PNG: `compressionLevel` は任意の整数 0〜9。指定がなければ libpng の既定。無劣化でアルファを保持する。
- JPEG: `quality` は整数 1〜100（省略時 92、数字または数字の文字列）。`background` は透過を合成する不透明な `#AARRGGBB`（省略時 `#FFFFFFFF`）。baseline・Huffman 最適化なしで行単位に出力する。
- WebP: `quality` は 0〜100（省略時 85、数字または数字の文字列）。品質 0 以上 100 未満は非可逆、100 は可逆で、透明画素の RGB も保持する。幅・高さは最大 16383。

WebP のエンコードは入力画素全体の ARGB と libwebp 内部の作業領域を一時的に使用する。入力画素だけで最大約 1 GiB、ピークはそれより大きくなり得る。エンコード本体と WebP デコードはプロセス内で直列化するが、WebP 出力用の画素バッファは行描画中から存在するため、WebP 入力のデコード中にも重なる。全体の最大メモリは未検証。中止時・エラー時は出力を公開せず、エンコーダーと一時出力を解放する。

PNG に `quality`、JPEG／WebP に `compressionLevel` を指定するなど、不適切な設定は拒否する。

PNG の未対応色指定、JPEG の APP2 と WebP の ICCP にある ICC プロファイル、および PNG／JPEG／WebP の EXIF ColorSpace が sRGB 以外または解析不能な場合は、RGB 値を変換せずに処理し、CLI の `WARNING` 行または JNI の警告コールバックで通知する。ICC プロファイルは、行列とトーンカーブから sRGB と認識できる場合、または ICC 公開の sRGB v4 preference・display-class・Appearance と同じ色変換タグを持つ場合は警告しない。その他の対応する RGB LUT は赤・緑・青・グレー各16段階の64パターンと３つのレンダリング意図で参照 sRGB と数値比較し、成分差が 2/255 以下なら警告しない。標本外の色差は見逃し得る。未対応・不正・上限超過のプロファイルは判定不能として警告する。WebP の XMP に Adobe HDR gain map 名前空間または Apple HDR gain map 名前空間・補助画像識別子があれば HDR を再現しない可能性を警告する。色空間情報がない PNG／JPEG／WebP は sRGB として扱い、警告しない。PNG の cICP が PQ／HLG を示す場合、mDCV／cLLI がある場合、または Skia の `gmAP`／`gdAT` か PNG WG 提案の `gMAP`／`gDAT` がある場合は HDR 関連メタデータを警告する。gain map の内容は復元・検証しない。JPEG は EOI までマーカーを逐次走査し、標準・拡張 XMP の Adobe HDR gain map 名前空間、Apple HDR gain map 名前空間・補助画像識別子、または APP2 の ISO 21496-1 識別子を検出すると、gain map を含む可能性を警告する。拡張 XMP は未参照の GUID も保守的に走査し、断片の欠落・不正やサイズ／件数上限超過は判定不能として別に警告する。識別子の存在は形式の完全な検証ではなく、その他の HDR 拡張の検出範囲は未確定。JPEG の EXIF 情報検査は従来どおり最初のスキャン前までとする。

PNG の XMP `iTXt` も圧縮・非圧縮を問わず gain map の識別子を検査する。破損またはサイズ上限により検査できない場合は、その旨を警告する。詳細は [Rust レンダラー](../renderer.md) の R-63 を参照する。

`text` コマンドは `text`, `alignment`, `color`, `fontSize`, `fontPath` と、配置 Box の `left`, `top`, `right`, `bottom` を指定する。Box は半開矩形で、その幅を整数に切り捨てた値を `textBounds` と同じ折り返し処理へ渡す。拡張書記素クラスタ単位で折り返し、幅を超える１クラスタもその行に置く。先頭行を Box 上端から配置し、Box の外はクリップする。`alignment` は `start`・`center`・`end` で、各行の描画範囲を Box の左・中央・右に揃える。`lineStarts` 等の事前指定は不要。

```json5
{ type: 'text', text: 'Example text', left: 10, top: 10, right: 200, bottom: 100,
  alignment: 'center', color: '#FFFFFFFF', fontSize: 24, fontPath: '/path/to/font.ttf' }
```

`fontSize` はピクセル単位（1/64〜4096）、`color` は `#AARRGGBB`。FreeType で文字をラスタライズし、指示順にアルファ合成する。空文字・制御文字・未収録文字は拒否する。文字列は最大 10,000 Unicode スカラー、フォントは最大 32 MiB、全コマンドのグリフ画素は最大 32 MiB。双方向テキスト・複雑な文字組版やフォント選択 UI は未対応。
