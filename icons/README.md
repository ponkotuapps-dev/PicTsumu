# PicTsumu アイコン仕様

３枚の画像タイルを並べた現在の案は、作者が当面のアイコンとして了承済み。Web サイトの公開トップに組込み済み。Android のランチャーアイコンに組込み済み。

## SVG原本
- `foreground.svg`：透明背景のカラー前景。108×108 の座標系で図柄の範囲は x=28〜80、y=32〜76。
- `background.svg`：同じ座標系を覆う単色背景。
- `monochrome.svg`：テーマ対応用の単色図柄。画像内の模様は透明な抜きで表現する。
- `foreground_animated.svg`：未作成。スプラッシュ用 AVD は下記 `splash/res/` に別途用意。

`foreground.svg`・`background.svg`・`monochrome.svg` が編集用の原本。`icon.svg` は前景と背景を複製して合成した派生 SVG、`preview-1024.png` は以前の 108×108 全域を使うローカル確認画像で、Git の管理対象外。現在の中央72×72切り出し版とは範囲が異なる。前景・背景変更時は `icon.svg` と必要な PNG を、図柄変更時は手作業の単色版と AVD の図柄も更新・照合する。

SVGからVDへの変換は自動化できるが、AVDの生成にはアニメーションの設計が別途必要。

- https://github.com/c5inco/vdtoolkit

## 原本から生成
- `python3 icons/generate.py` で背景と前景の原本から生成する（Inkscape が必要）。出力先は `icons/generated/`。既存の生成物は上書きされる。
- 原本の `viewBox` は単位を持たない 108×108 座標。Android の 108×108 dp に対応させる。各ラスター出力は中央の x=18〜90、y=18〜90（72×72 座標）を共通で切り出す。
- 角丸版の半径は暫定で切り出し幅の20%（原本座標で14.4）。レガシー・宣伝用に適用し、Play提出用には適用しない。
- 重要な図柄の安全領域は中央の直径66 dpの円として確認する。矩形の中央66×66に入るだけでは四隅が保証されない。

### ランチャーアイコン(Vector Drawable)
- `appAndroid/src/main/res/drawable/ic_launcher_foreground.xml` と `ic_launcher_monochrome.xml` は原本の Vector Drawable 版。108×108 dp の中心を固定し、Android のランチャーに限って図柄を 1.10 倍（約57×48 dp）に拡大する。円形の直径72 dpの表示マスク内には収まるが、直径66 dpの安全領域を一部超えるため、機種固有のマスクや動的効果での端部の見え方は実機で確認する。背景色・図柄そのものは原本と同じ。
- 最低対応API 29のため Adaptive Icon を使用し、API 33以降はモノクロのテーマアイコンにも対応する。Web・Play・スプラッシュ用の原本および出力は変更しない。

### スプラッシュスクリーン (Animated Vector Drawable)
- `splash/res/drawable/pictsumu_splash_animated.xml` と同フォルダの vector、`splash/res/animator/` の３ファイルを Android リソースとして用意した。左のタイルは左から、右上・右下はそれぞれ斜め外側から定位置に集まる。移動は各550 ms、開始差は 0／50／100 ms、全体は650 ms。停止位置は `foreground.svg` の図柄を基準に手で変換しているため、原本変更時は更新・照合が必要。
- Android 12以降のスプラッシュ画面に用いる想定で、vector のサイズは 432×432 dp、viewport は原本と同じ108×108。背景色は `#173e38` を想定。`pictsumu_splash_static.xml` は定位置の静止版で、動きを抑える場合や非アニメ表示用。
- Android 12（API 31–32）での設定に必要なアニメーション時間は650 ms。ただし時間指定だけではスプラッシュ表示時間は延長されない。AndroidX SplashScreen では API 31 未満の起動画面に AVD のアニメーションは表示されないため、静止版を利用する。アプリへの接続、実機・エミュレーターでの再生、アニメーション無効設定での挙動は未検証。AVD リソースは Android SDK 36 の aapt2 でコンパイル・リンク済み。
- [Android スプラッシュ画面](https://developer.android.com/develop/ui/views/launch/splash-screen) / [AnimatedVectorDrawable](https://developer.android.com/reference/android/graphics/drawable/AnimatedVectorDrawable)

### 関連XML
- `appAndroid/src/main/res/mipmap-anydpi/ic_launcher.xml`、`mipmap-anydpi-v33/ic_launcher.xml`（モノクロ対応）
- リソースチェック: `./gradlew :appAndroid:processDebugResources`。

### Playストアアプリアイコン
- `generated/play-store.png`：原本の中央72×72座標を切り出した 512×512 px の PNG。
- 提出画像は角丸や外側の影を付けない正方形とする。Google Play が表示時に角丸と影を適用する。現在の背景は不透明なので、生成された PNG の四隅も不透明。
- [Google Play アイコン仕様](https://developer.android.com/distribute/google-play/resources/icon-design-specifications) を提出時に再確認する。

### Android mipmap アイコン
- `generated/legacy/mipmap-{density}/ic_launcher.png`：原本の中央72×72座標を切り出してから角丸化した、四隅が透明な PNG。Android の 108 dp レイヤーに対応させたときの中央72 dpに相当する。
- 出力の一辺は mdpi 48 px、hdpi 72 px、xhdpi 96 px、xxhdpi 144 px、xxxhdpi 192 px。
- 生成物はまだアプリに組み込んでいない。

### appJvm のデスクトップアイコン
- 配布形式が定まっていない
- Gnome用アイコンはどのような規格だっけ？

### 公式Webサイト用
- ファビコンには 192 px のレガシー版を `webSite/icon-192.png` にコピーする。公開トップには宣伝用の 1024 px 版を `webSite/wordmark-icon-1024.png` にコピーする。原本の変更時は再生成してコピーする。

### その他宣伝素材
- `generated/marketing-1024.png`：同じ範囲を切り出し、角丸化した透過 PNG（1024×1024 px）。

