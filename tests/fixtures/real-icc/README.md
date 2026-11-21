# 実プロファイルを埋め込んだ試験画像

Ubuntu `colord-data` 1.4.7-1build2 の `data/profiles` から、sRGB、Adobe RGB、ProPhoto RGB、Rec.709、赤緑入替の各 ICC を使用した。colord のプロファイルは CC0-1.0 で提供される（パッケージの copyright 情報）。画像は `tests/stress/generate_real_icc_fixtures.py` と Pillow 10.2.0 で生成し、`manifest.json` の RGB 値は ICC 色変換を行わない Pillow デコード結果である。

`malformed-sRGB` は sRGB ICC の説明タグを範囲外へ向けた破損試験用プロファイルを埋め込んでおり、警告を期待する。
`device-link-sRGB` と `unknown-version-sRGB` はそれぞれプロファイル種別と主バージョンだけを変更した不正または対象外の入力で、警告を期待する。
`d2b-sRGB` は `../icc/generated-srgb-d2b.icc` を埋め込み、`d2b-altered` はその D2B1 を変更した試料である。前者は警告なし、後者は警告を期待する。
`d2b-matrix-sRGB` と `d2b-matrix-altered` は CLUT に続く行列を持つ同様の試料である。`d2b-curve`、`d2b-lab`、`d2b-fallback`、`d2b-mixed`、`d2b-equal`、`d2b-equal-sampled`、`d2b-four-channel`、`d2b-four-clut` の正常・改変試料も各３形式に埋め込む。

```sh
python3 tests/stress/generate_real_icc_fixtures.py \
  --profiles /usr/share/color/icc/colord --output tests/fixtures/real-icc
```

gainmap 系の小さな PNG は４種類のチャンクを IDAT 前後に挿入した合成試料であり、実際の gain map データの妥当性は持たない。通常 PNG も対照として生成する。ファイル名の英数字はチャンク名の ASCII バイトを16進数で表し、大文字・小文字を区別しないファイルシステムでも衝突しない。

異なる Pillow／コーデックやプロファイルの版では出力が変わり得るため、再生成時は変更を確認する。
