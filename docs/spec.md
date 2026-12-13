# 現行仕様

[文書一覧](README.md) · [検証・設計記録](history/README.md) · [将来の計画](plans/README.md)

## アプリの操作とデータ

[アプリの現行仕様](app.md) では、Android と JVM Desktop の共通動作と環境ごとの違いを説明する。

- [表の編集とセル選択](app.md#画面と編集) · [画像の取込み](app.md#入力画像)
- [プレビューと保存](app.md#保存とプレビュー) · [状態の保存と不要ファイルの回収](app.md#状態永続化回収)
- [表のエクスポートとインポート](app.md#表データのエクスポートインポート) · [ZIP とマニフェスト](protocol/archive.md)
- [利用状況と例外の計測](telemetry.md) · [製品サイトと埋め込みヘルプ](WebSite.md#ユーザーヘルプ)

## 画像が出力されるまで

1. アプリが選択画像を管理領域にコピーし、Rust が向きを補正した寸法とサムネイルを返す。[入力画像の管理](protocol/import-image.md) · [Android の取込み](protocol/android-import.md)
2. KMP Common が表から行・列の論理寸法とセル内の配置を計算する。余白削減と出力サイズの調整を反映して描画命令を作る。[レイアウト計算](layout.md) · [描画要求](protocol/render.md)
3. Desktop は単発 CLI、Android は JNI で Rust の共通レンダラーを呼ぶ。Rust が命令を検証し、画素処理とエンコードを行う。[言語別の分担](言語別作業分担.md) · [レンダラー仕様と受入条件](renderer.md)

## 外部インターフェース

- 表データから画像を生成する場合は [PicTsumu CLI](PicTsumuCli.md) を使う。
- アプリとレンダラー間の呼出しには [CLI／JNI の契約](protocol/cli-jni.md)、[Android の中止ハンドル](protocol/android-cancel.md)、[文字領域の計測](protocol/text-bounds.md) を参照する。

未採用案と検討事項は [IDEA.md](../IDEA.md) にまとめている。環境ごとの検証結果は [試験記録](history/試験記録.md) に記載している。
