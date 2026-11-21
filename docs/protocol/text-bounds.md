# textBounds

`textBounds` は `text`、フォントファイルのパス `font`、ピクセル単位の `fontSize` と、省略可能な `maxWidth`（非負整数または null、単位 px）を受け取る。UTF-8 の JSON／JSON5 要求を CLI と Android JNI の共通 Rust 処理で計測する。

```json5
{ text: 'Hé', font: '/path/to/font.ttf', fontSize: 24, maxWidth: null }
```

CLI は `pictsumu-renderer-cli textBounds request.json5`（`text-bounds` も可）で呼び出す。成功時は例えば `RESULT {"left":0,"top":-19,"right":26,"bottom":0,"lineHeight":28,"lastBaseLine":0,"lineStarts":[0],"lineEnds":[26]}` を標準出力に返す。エラーは標準エラーに出し、非ゼロで終了する。

Android は `NativeBridge.textBounds(requestPath, handle, events)` をバックグラウンドで同期呼出しする。成功時は `onTextBoundsResult(left, top, right, bottom, lineHeight, lastBaseLine, lineStarts, lineEnds)` を１回呼ぶ。配列は Kotlin の `IntArray` と `LongArray`。失敗は `onError`、中止はステータス 4 で返す。キャンセルハンドルは呼び出し元が解放する。

`maxWidth` を指定すると、文字単位で順に収まるか判定し、超える前に折り返す。文字の単位は ICU の文字 BreakIterator に相当する Unicode 拡張書記素クラスタで、結合文字などを分割しない。単語境界は考慮しない。幅には文字送りと描画範囲の両方を考慮し、１クラスタが幅を超えてもその行に置く。null または省略は折り返さない。

矩形と行座標はピクセル単位の整数、右端と下端は含まない。各行の x=0 は LTR の start 揃えの描画範囲の左端、y=0 は最初のベースライン。`lineHeight` はフォントメトリクスの行高、`lastBaseLine` は最後の行のベースラインの y 座標。`lineStarts`（i32）と `lineEnds`（i64）は各行の描画範囲の始端と終端で、同じ要素数・行順。空白だけの行はどちらも 0。矩形は全行のグリフのビットマップ矩形の合併で、描画画素がなければ全座標 0 の空矩形。行座標は文字送り幅ではない。

計測は LTR のみで、複雑な組版と RTL は未対応。描画コマンドも Box を指定すると同じ規則で折り返す。フォントサイズは 1/64〜4096 ピクセル、文字数は最大 10,000 Unicode スカラー、フォントは最大 32 MiB。空文字、制御文字、未収録文字、無効なフォント・サイズはエラーとなる。
