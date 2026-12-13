# 検証・設計記録

[文書一覧](../README.md) · [現行仕様](../spec.md) · [将来の計画](../plans/README.md)

実機やビルドごとの測定条件、試験結果、設計判断の根拠を収録する。未解決の項目は [残作業](../../PLAN.md) と [自動試験計画](../plans/自動試験計画.md) で管理する。

## 試験と性能測定

- [開発時の試験記録](試験記録.md) — Windows 11、Android 17、画面とレイアウトの回帰試験。
- [Android 実機検証](Android実機検証.md) — Pixel 7a での巨大画像処理、メモリ使用量、タイル読出しの再測定。
- [ベンチマーク記録](ベンチマーク記録.md) — リサイズ、画像読出し、プレビュー、最終保存の条件と測定値。
- [サイト素材の生成と試作の確認](WebSite.md)

## 設計判断と当時の提案

| 分野 | 記録 |
| --- | --- |
| 編集と描画の分担 | [言語別の初期案](言語別作業分担.md) · [KMP 編集モデル](../decisions/0001-kmp-model.md) |
| レンダラー | [ICC の LUT 判定](../decisions/0002-icc-lut-comparison.md) · [タイルのメモリマップ](../decisions/0004-tile-band-mapping.md) |
| 保存 | [Desktop の一時出力と回収](../decisions/0003-desktop-output-recovery.md) |
| 設定と計測 | [設定 UI の移行計画](../decisions/0005-compose-preference-ui.md) · [計測の確認案](telemetry-proposal.md) |
