# PicTsumu 開発文書

| 読みたいこと | 入口 |
| --- | --- |
| 設計の根拠と、どの環境で何を確認したか | [検証・設計記録](history/README.md) |
| アプリの操作、レイアウト計算、保存形式、実装の分担 | [現行仕様](spec.md) |
| リリース前に残る作業、試験項目、その後の検討事項 | [将来の計画](plans/README.md) |
| 初回リリース後の検討候補 | [検討事項](../IDEA.md) |

## 開発と運用

- [開発環境と起動手順](../README.md) · [Ubuntu でのビルド](BuildOnUbuntu.md) · [Windows でのビルド](BuildOnWindows.md)
- [配布・検証・運用メモ（未整理）](未整理.md)
- [Android の署名](AndroidSigning.md) · [Linux の AddressSanitizer 試験](asan-c-dependencies.md)
- [UI デザインガイド](デザインガイド.md) · [製品サイトとヘルプの公開手順](WebSite.md)

## 文書の更新先

測定条件と検証結果は [検証・設計記録](history/README.md) に残す。動作を変更したら該当する仕様本文を更新し、残った作業は [PLAN.md](../PLAN.md) または [自動試験計画](plans/自動試験計画.md) に記載する。
