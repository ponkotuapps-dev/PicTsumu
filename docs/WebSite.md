# 製品サイトとヘルプ

[素材生成と表示確認の記録](history/WebSite.md)

## デプロイ
- プロジェクトルートで `./deployWebSite.sh --dry-run` を実行すると公開せずに検証する。`./deployWebSite.sh` は検証に成功した場合のみ `webSite/` の内容を本番に公開する。PATH 上の Wrangler と認証済みの `pictsumu` プロファイルを使用する。
- ChatGPTアプリに Cloudflare Skills プラグイン導入済
- wrangler.jsonc 記載済。サイトのドメイン名やコピー元フォルダの記載あり
- 認証プロファイル
 - default 認証プロファイルはログアウト済
 - `wrangler auth create pictsumu` で作成/認証済

### Cloudflare の構成と検証
- Workers Static Assets を使用する。`wrangler.jsonc` の Worker 名は `pictsumu`、カスタムドメインは `pictsumu.ponkotuapps.dev`。Worker 名とドメインは別であり、Wrangler 4.164.0 は Worker 名のドットを拒否した。`account_id` は対象アカウントを固定する。新ドメインへデプロイ済み。
- デプロイ前に `wrangler deploy --dry-run --profile pictsumu`、デプロイには `wrangler deploy --profile pictsumu` を使用する。通常のサンドボックス環境では Wrangler のログ書込みや Cloudflare API への接続が制限される場合がある。
- 2026-12-11、ヘルプを含むサイトを同じ認証プロファイルで本番デプロイした（Version ID: `1dbaadff-afc0-4aa3-9fd7-6709d26ce818`）。公開トップとヘルプ全38ファイルがHTTP 200かつ原本と完全一致し、試作URLとindex.htmlは引き続きHTTP 302でAccess認証先に転送されることを確認した。
- Zero Trust 組織を作成済み。Cloudflare Access アプリ `PicTsumu prototypes` は旧ドメインの `pictsumu.jinz.dev/proto-*` を対象とする。新ドメインの `pictsumu.ponkotuapps.dev/proto-*` には別の Access アプリ `PicTsumu prototypes (ponkotuapps.dev)` を作成し、同じ認証方法と所有者のメールアドレスを許可する再利用ポリシーを適用した。セッション期間は 24 時間。
- 旧ドメインでは未認証の試作 URL と `index.html` が Access のログイン先に転送され、公開ルートが HTTP 200 を返すことを確認した。認証後の試作閲覧は未検証。公開ルートには認証がなく、現時点では試作と同じ基本内容を公開している。
- 新ドメインでも公開ルートが HTTP 200、未認証の試作 URL と `index.html` が Access のログイン先へ HTTP 302 を返すことを確認した。認証後の試作閲覧は未検証。
- Cloudflare プラグインの接続で Access アプリ・ポリシーを操作するには、`access.read` と `access.write` が必要だった。`access-app.*` や `access-policy.*` だけでは対象 API の権限を満たさなかった。権限不足でも Codex に接続期限切れと表示される場合がある。

#### Cloudflare プラグインの接続スコープ

今回の接続時に認可画面の Advanced → Edit base scopes へ指定した一覧。これは作業時の記録であり、全項目が常に必要、または最小権限であると検証したものではない。再接続時は実行する操作と Cloudflare の現行仕様に応じて必要な権限を確認する。Wrangler の `pictsumu` 認証プロファイルとは別の接続。

```text
access-acct.read
access-acct.write
access-app.read
access-app.write
access-policy.read
access-policy.write
access-idp.read
access-idp.write
access.read
access.write
```

## リリースの追加

公開サイトの原本は Git で管理する。配布用の Cloudflare R2 バケット `ponkotuapps-dl` は複数の製品で共有する。PicTsumu の配布ファイルは `pictsumu/` 配下に置き、`https://dl.ponkotuapps.dev/pictsumu/` で公開する。サイトのデプロイと配布物のアップロードは独立している。

### クリーンビルドとタグの公開

[Ubuntu](BuildOnUbuntu.md) または [Windows](BuildOnWindows.md) のビルド環境と Python 3.10 以降を用意する。R2 の更新時だけ Wrangler が必要。以下はプロジェクトルートで実行する。

1. `AppVersion.kt` の `versionName` を配布する版に合わせ、Android の `versionCode` を更新する。`CHANGELOG.md` に `## 1.0.0` 形式の見出しと変更内容を書き、main にコミットして origin に push する。
2. 最初の OS で `./releasePackage 1.0.0` を実行する。**`--upload` がなくてもタグを作成し、origin に push する。** 同時に R2 にアップロードする場合だけ `--upload` を付ける。
3. 別の OS では `git fetch --all --tags` の後に `git switch --detach v1.0.0` で同じ版を取得し、`--existingTag` を指定してビルドする。タグは作り直さない。

```sh
# Linux x64 で署名済み ARM64 APK と Ubuntu amd64 DEB を作成し、タグを公開して配布物と .sha256、.commitHash を送信
./releasePackage 1.0.0 --upload

# Windows x64 で公開済みのタグから MSI を作成し、配布物を追加
python releasePackage 1.0.0 --existingTag --upload

# 両方の送信完了後、任意の1台で安定版を公開して一覧を更新
./uploadPackage 1.0.0 --production=true
```

`releasePackage` は `git fetch --all --tags` を実行する。新規リリースではタグが未作成で、HEAD、ローカル main、origin/main が同じコミットであることを確認する。`--existingTag` では手元と origin のタグが一致し、HEAD がそのコミットであることを確認する。いずれもビルド前に版と変更履歴を照合し、ビルド前後に未追跡ファイルを含む作業ツリーの状態と HEAD を確認する。

Cargo の `renderer/target` と対象 Gradle モジュールのビルド出力を clean し、Gradle のビルドキャッシュを使わずにビルドする。禁止語検査に合格したら新規タグだけを origin に push する。タグの push に失敗して手元にタグが残った場合は origin の状態を確認し、未反映なら `git push origin refs/tags/v1.0.0` で対象のタグを送り、`--existingTag` で再実行する。

### 配布物の再送と公開状態の変更

`uploadPackage` はビルドやタグ作成を行わない。`releasePackage` の成果物を再検査して送信するか、R2 の登録情報だけを変更する。

```sh
# タグ公開後の配布ファイル送信。通信障害後の再試行にも使える
./uploadPackage 1.0.0

# プレリリースとして公開、または安定版から戻して一覧を更新
./uploadPackage 1.0.0 --production=false

# R2 上の各版の info.json を集めて一覧だけ再生成
./uploadPackage --updateToc
```

- タグの push 後は OS ごとに並行して送信できる。同じ版の同じファイルは1台だけが担当する。ビルド先は `build/uploadPackage/<版>/`。APK は release 署名設定、MSI は WiX と Windows レンダラーのビルド環境が必要。
- ビルド前にプロジェクトルートの `forbiddenWords.json5` を読み込む。各環境で空でない文字列の配列を用意する。二重引用符、コメント、末尾カンマは標準の Python で扱える。単一引用符など JSON5 の拡張構文を使う場合は Python の `json5` パッケージが必要。設定ファイルがない場合や読み取りに失敗した場合は中止する。
- R2 への接続前に今回ビルドした全パッケージのファイル名と内容を検査する。UTF-8、UTF-16LE、UTF-16BE の部分一致で、ASCII 英字の大小は区別しない。APK、DEB、MSI、内部の CAB や JAR も展開する。DEB は `dpkg-deb`、MSI は PATH 上の `7z` または `7zz` が必要。禁止語の検出時は該当箇所を表示し、全件の送信を中止する。
- Rust の release ビルドは `renderer/Cargo.toml` の `strip = "symbols"` でシンボルを除去する。実行時に使うソースパスは残るため、`releasePackage` ではホームディレクトリをソース位置情報上で `/home/build` に置き換える。
- 資格情報は `wrangler auth token --profile pictsumu --json` から取得する。各 PC は配布物と対応する `.sha256`、`.commitHash` だけを送る。送信直後から公開 URL で取得できる。同一コミットの再ビルドによる差し替えは、初めて安定版として公開するまで可能。
- 公開と一覧更新は1台ずつ行う。`--production=true`（安定版、3形式必須）または `--production=false`（プレリリース、1形式以上）で R2 上の配布物とダイジェスト、各ビルド元コミットと origin のタグを照合し、`info.json`、`toc.json`、`top.json` を順に更新する。再公開時は初回の `createdAt` を維持する。詳細は[配布物の管理](配布物の管理.md#複数-pc-からの送信と公開)を参照。
- 各版の `pictsumu/<版>/` に `PicTsumu-<版>-android-arm64.apk`、`PicTsumu-<版>-ubuntu-amd64.deb`、`PicTsumu-<版>-windows-amd64.msi` を置く。`info.json` は `version`、ISO 8601 の `createdAt`、`commitHash`、`production`、サイトルートからの相対パスを SHA-256 に対応させた `files` を持つ。
- `pictsumu/toc.json` は各版の `info.json` を `createdAt` の降順（同時刻ならバージョン番号の降順）に並べた JSON 配列で、1行に1リリースを記録する。リリース一覧は `https://dl.ponkotuapps.dev/pictsumu/toc.json` を取得する。
- 製品サイトのトップは `https://dl.ponkotuapps.dev/pictsumu/top.json` を取得する。`toc.json` の更新時に同じデータから生成し、`production` が `true` の最新の1件だけを配列に格納する。安定版がない場合は空配列を出力する。リリース更新時に製品サイトを再デプロイする必要はない。
- 共通バケット全体に CORS を設定し、全オリジン（`*`）からの `GET` と `HEAD` を許可する。公開配布用のファイルだけを置く。
- トップは最新安定版、リリース一覧は最新安定版・最新プレリリース・過去の安定版を表示する。サイトの本番デプロイは `webSite/` に Git 未追跡のファイルがあると停止する。

## サイト利用統計

- Cloudflare Web Analytics の自動挿入を利用する。`ponkotuapps.dev` ゾーンの全ホスト・全パスが対象で、EU からの訪問は除外する。PicTsumu の集計はホスト名 `pictsumu.ponkotuapps.dev` で絞り込む。
- 計測スクリプトは Cloudflare が HTML 配信時に挿入する。二重計測を避けるため原本には追加しない。アプリ同梱ヘルプには含まれず、画像や配布ファイルの内容も変わらない。ファイルのダウンロード完了件数はこの仕組みでは計測しない。
- 設定の参照に必要な Cloudflare プラグインのスコープは `account-settings.read`、変更には `account-settings.write`。動作確認はブラウザのネットワーク欄で `beacon.min.js` の読み込みと `/cdn-cgi/rum` への POST（HTTP 204）を確認する。

## ローカルフォルダ
- wrangler.jsonc 記載済 のフォルダ `./webSite` にサイトコンテンツを用意する
- 試作サイトは ./webSite/proto-{YYYYMMDD}-{serial}/ にサイトコンテンツを置く

## Skill, Plugin
- `frontend-design` と、UI モーション向けの `ui-animation` を個人用の Codex スキル領域にインストール済み。

## 公式トップのデザイン

- スマートフォン、折りたたみ端末、PC の幅に合わせて構成を切り替える。トップ専用のスタイルと操作は `webSite/site.css` と `webSite/site.js` に置き、ヘルプからは参照しない。
- 冒頭は `webSite/showcase/` の写真5枚を CSS Grid で配置し、ボタンで4種類のレイアウトを試せる。画像は `samples/` の cats/01、flowers/02・03・11、events/10 を縮小した WebP。アプリで保存した画像は「出力例」で紹介する。
- 概要では対応環境と実画面を並べ、特徴の説明は項目ごとに開閉できる。ダウンロードの提供前は準備中と表示する。

## 現在の試作と公開状況
- `webSite/proto-20261118-01/` に試作を作成し、`https://pictsumu.ponkotuapps.dev/proto-20261118-01/` にデプロイ済み。旧 URL `https://pictsumu.jinz.dev/proto-20261118-01/` でも以前デプロイした。フッターに更新日時を ISO 8601 形式で表示する。更新時には表示日時も更新する。
- `webSite/index.html` は試作をもとにした正式公開トップページ。承認済みのアイコンをページとファビコンに使う。公開トップと試作の更新日時はそれぞれの HTML で ISO 8601 形式で管理し、更新したページの日時を表示する。著作権表記にデベロッパーサイト `https://ponkotuapps.dev` へのリンクを設ける。試作への変更は自動的に反映されない。
- 表示言語は日本語と英語。公開トップでは `?la=ja` または `?la=en` がブラウザー設定に優先する。指定がないか値が無効な場合は、ヘルプと共通のlocalStorageに保存された言語を優先し、それもなければ優先言語一覧の先頭が日本語のときに日本語、それ以外は英語を表示する。ヘッダーの言語・テーマのドロップダウンは他のクエリパラメーターとフラグメントを保持して遷移する。試作はブラウザー設定で自動判定する。公開トップの見出し・本文・リンク・フッターはヘルプと同じく、隣接する日英の span を dispJa / dispEn と html の lang 属性で切り替える。公開トップでは JavaScript を無効にした場合も英語で表示する。
- 試作フォルダが配信対象になることは許容されている。現時点の試作に公開禁止情報はない。

## 共有画像と操作動画

- 公式トップの OGP と X の大画像カードに `webSite/ogp.jpg`（1200×630px）を使用する。日英共通の製品名、アイコン、Desktop 版で実際に保存した連結画像を掲載する。クローラーが取得できるように `index.html` の head に公開先の絶対 URL を直接記載する。
- 「画面例」の冒頭に、矩形選択からセルの連結、保存プレビューまでを収録した Desktop 版の操作動画を置く。`webSite/videos/demo-{ja,en}.mp4` は約15秒、1920×1080、30fps、H.264、音声なし。表示言語に合わせて動画と同名の WebP ポスターを切り替える。自動再生は行わない。

## 画面例と出力例

- 公式トップとヘルプは、それぞれの `thumbnails/` にある WebP を本文に表示し、タップすると `images/` の同名の原寸画像を開く。ヘルプの原寸画像は PNG。ヘッダーのアイコンはヘルプトップへのリンクを維持する。
- 公式トップの画面例は表示言語と配色に合わせて切り替える。出力例は日英・明暗で共通。絵文字の背景は透明のままにする。
- 画像を追加・更新したら、リポジトリ直下で `scripts/generate-web-thumbnails.sh` を実行する。ImageMagick の `convert` を使用し、縦横比を維持してデスクトップ画面と出力例は長辺800px、スマートフォン画面は長辺960px、ヘルプのアイコンは96pxに縮小する。

## ユーザーヘルプ

- `webSite/help/` はサイトとアプリ内配布で共有する静的コンテンツの原本とする。index.html、usage.html、layout-logic.html、performance.html、help.css/preferences.css/preferences.js/help.js、images/、thumbnails/を相対URLで参照し、ネットワークなしで閲覧できる。
- 日英の本文とAndroid実画面を同じHTML文書内に収録する。言語（`la=ja/en`）とテーマ（`theme=system/light/dark`）は有効なクエリパラメーター、localStorage（`pictsumu.help.la` / `pictsumu.help.theme`）、既定値の順に解決し、有効なクエリ設定は保存する。言語の既定値は `navigator.languages[0]` が日本語なら日本語、それ以外は英語。テーマの既定値はシステム（CSSの `prefers-color-scheme`）。ストレージが利用できない場合もヘルプ内リンクおよび公開トップからの導線に設定値を引き継ぐ。JavaScript無効時には英語本文とシステムテーマが表示される。アプリ内WebViewではJavaScriptによる切替を有効にし、localStorageを利用するならDOM Storageも有効化する。スクリーンショットの色はテーマに応じて加工しない。
- 公式トップとヘルプで言語・テーマ選択を共用する。共通のスクリプトとスタイルは `webSite/help/preferences.js` と `webSite/help/preferences.css` に置き、ヘルプ単独で file:// から動作するようにする。言語名は各言語の自称で表示する。どちらの選択にもWebViewのネイティブselectポップアップを使わず、HTMLのdetails/summaryとボタンのドロップダウンで表示する。選択状態、キーボード操作、外側クリックとEscapeでの閉鎖を扱う。
- ヘルプトップでは各ページへの説明付きカードをナビゲーションとして使うため、左パネルを表示せず本文を中央配置する。個別ページのナビゲーションは維持する。
- ヘルプは幅64em以下（標準文字サイズ16pxで1024 CSS px）、主入力がタッチ等の粗いポインターの場合は幅80em以下（同1280 CSS px）でナビゲーションを本文の上に配置する。左右分割時のナビゲーション幅・本文最大幅もrem指定とし、ブラウザーの既定文字サイズに対応する。
- 本文は各ページで単一のarticleを共有し、見出し・段落・リスト項目・表セル・リンクなども構造を共有する。対応する日英の文言は各要素内の隣接するspanで切り替える。言語ごとに属性や画像が異なるfigureは個別の要素を隣接させる。共通CSSの `dispJa` / `dispEn` はhtmlのlang属性に応じて表示を切り替える。
- Pixel 7aのPicTsumu-samples（実パス `/sdcard/Pictures/PicTsumu-samples`）にある花4枚を取り込み、実機のテーブル・目的地選択・列設定・セル設定・保存・出力レイアウト・設定・特殊のスクリーンショットを日英各8枚撮影した。画像は原寸PNGで、ヘルプの本文から拡大表示できる。
- 使い方ページは「画面の見方」「画像の追加」「表の編集」の3章・14項目の階層付き目次と見出しIDを共有する。2026-12-11に最新APKを撮影専用のPixel 9エミュレーターで動かし、同じ花4枚を使って表・保存画面を更新し、セルメニュー、複数選択メニュー、複数セルの移動先、連結例、上下追加を表示した中間行設定、セル設定の既定値と適用確認を日英で追加撮影した（1080×2424px）。
- アプリ内配布は Gradle が `webSite/help/` の全内容（HTML・CSS・JS・画像等）を原本から組み込む。Android は各ビルドバリアントの生成アセットとして `assets/help/` に格納し、WebView からは `file:///android_asset/help/index.html` で参照できる。Desktop は `processResources` で JAR の `help/` に格納し、classpath の `/help/index.html` 等から取得できる。シンボリックリンクや手動コピーは不要。外部ブラウザーで開く場合はディレクトリ構造を保ってファイルへ展開する必要がある。特殊タブ先頭のヘルプセクションに埋め込みヘルプ、オンラインヘルプ、PicTsumu公式サイト、ponkotuapps.devを配置する。外部サイトはAndroid・Desktopともに既定ブラウザーで開く。AndroidのInAppBrowserActivityはローカル資源のみWebViewで表示し、ネットワークアクセスを遮断して外部リンクを既定ブラウザーへ委譲する。Desktopはアプリデータ領域のhelp/に展開し、終了後もブラウザーから参照できるようにする。PicTsumuController.openBrowser(uri)がURI内の{lang}・{theme}を置換して初期クエリに渡す。ヘルプのWeb公開先は https://pictsumu.ponkotuapps.dev/help/ 。

## アプリアイコン
- ３枚の画像タイルを並べた案を、現時点のアイコンとして作者が了承した。詳細と生成手順は `icons/README.md` を参照する。
- 原本は `icons/foreground.svg`、`icons/background.svg`、`icons/monochrome.svg`。カラー合成版や PNG は派生物であり、原本の変更後に更新が必要。
- `icons/generate.py` で中央72×72座標を切り出し、角丸のレガシー画像と宣伝用画像、角丸なしの Play ストア提出用画像を生成済み。Play ストアへの提出は未実施。
- スプラッシュ用 AVD と静止版を `icons/splash/res/` に用意済み。Android リソースのコンパイル・リンクは確認したが、アプリへの組込み、端末での再生やランチャーマスクの確認は未実施。

## サンプル用画像素材の収集
- 保存フォルダ `./samples/{themeName}/`
- 枚数はテーマごとに12枚。
- 複数テーマ
  - 実写風の花ポトレ
  - 実写風の猫ポトレ
  - 集会イベント
  - AI生成のアニメ少女
  - 絵文字いろいろ（実在しない図柄も可。図柄の形に沿った透過と半透明を含める）
- すべてChatGPTに生成させる
- レビュー時に作者が以下の画像を削除し、不足分は再生成させる。画像生成プロンプトで以下を避けられないか検討する
  - 低品質な画像
  - テーマ中の他の画像と似通っている


### 生成・レビュー方法
- ChatGPT の画像生成で１画像ずつ独立して生成し、`samples/flowers/`、`samples/cats/`、`samples/events/`、`samples/anime/`、`samples/emoji/` に各12枚保存する。生成元の画像をそのまま残し、ファイル名で識別する。
- 各テーマで被写体・色・構図・距離・背景・光を変える。花と猫は実写風、イベントは様々な集まり、アニメ少女は架空の成人キャラクターとして制作する。文字やロゴを避け、破綻・ぼけ・不自然な形を抑えるよう指示する。
- 生成後にサムネイル一覧を作成して、同一テーマ内の重複・類似や品質を確認する。プロンプトによる指定は品質や差異を保証しないため、作者が画像を直接レビューする。
- 作者が不要画像を削除した後、各フォルダの不足枚数を数え、残った画像と異なる指定で追加生成する。既存画像は上書きしない。生成の状況と未確認事項を記録する。



#### 「やり直して」と言われたときの手順
1. 最新のユーザー指示と `samples/` の現状を確認する。画像が削除されていれば、そのテーマだけを12枚に補充する。指定した画像の作り直しは、その画像を対象にする。対象が不明で削除もなければ、既存画像を勝手に消さず対象を確認する。
2. 残っている画像と `samples/review/{theme}.jpg` を確認し、色・構図・被写体・背景・光・ポーズを変えたプロンプトを画像ごとに作る。一覧が古い可能性があるため、必要なら先に再生成する。花・猫は実写風、集会は架空のイベント、アニメは架空の成人女性。絵文字は図柄の外側が透明な PNG とし、縁や図柄に半透明を含め、アルファチャンネルと市松模様上の見た目を確認する。文字・ロゴ・透かし・複数コマを避け、形や手足の破綻を抑えるよう指定する。アニメは似たポーズに偏りやすいため、全身／横顔／動きのある構図も混ぜる。
3. `imagegen` スキルの組み込み画像生成ツールで１枚ずつ生成し、生成元ファイルを `samples/{theme}/` にコピーする。削除済みの番号を再利用できるが、既存ファイルは上書きしない。削除なしの明示的な作り直しでは別名で追加し、作者が比較・削除できるようにする。品質・構図の差はプロンプトだけでは保証できない。
4. `python3 samples/generate_review.py` を実行して件数と完全一致を確認し、`samples/review/` の一覧を更新する（Pillow が必要）。一覧を目視し、品質や類似性の懸念と解像度の不足を報告する。作者の確認後に必要なら補充を繰り返す。画像を削除しただけでは一覧は自動更新されない。

初回生成の題材（番号はファイル名に対応。`flowers/01-dahlia.png` が花の01）。補充時はこの一覧と残存画像を参考にし、同じ題材・構図を繰り返さない。これは初回の題材の記録であり、以後の差し替え履歴ではない。

| 番号 | flowers | cats | events | anime |
|---|---|---|---|---|
| 01 | 赤いダリア、朝 | 茶トラ、窓辺 | 公園のピクニック | 銀髪、海辺の駅 |
| 02 | 白いモクレン、青空 | 黒猫、横顔 | 屋内ジャズ演奏会 | 赤茶の巻き髪、温室 |
| 03 | ヒマワリ畑 | 白い長毛猫、雪景色 | 庭の食事会 | 黒髪、図書室 |
| 04 | 雨粒の紫のアヤメ | キジトラ、ソファで睡眠 | 夜のランタン祭り | 紫のボブ、雨の街 |
| 05 | 夕暮れのコスモス | 三毛猫、台所 | 陶芸ワークショップ | 金色の三つ編み、天文台 |
| 06 | 白いラン、暗い室内 | シャム猫、観葉植物 | 地域の運動会 | 茶髪のポニーテール、海辺のカフェ |
| 07 | 橙色のポピー、砂漠 | ハチワレ、雨の窓 | ボードゲームの集まり | 赤い短髪、画室 |
| 08 | 青いアジサイ、庭 | 銀色の縞猫、花畑 | 食品市場 | 青緑の髪と眼鏡、植物研究室 |
| 09 | 草地の白いデイジー | 箱から顔を出すクリーム色の猫 | 海岸清掃の集まり | 栗色の髪、秋の神社 |
| 10 | 温室の珊瑚色のバラ | 夕暮れの塀を歩く猫 | 屋外クラシック演奏会 | 白髪、雪の村 |
| 11 | ラベンダー、石壁 | 赤い毛糸で遊ぶ猫 | 図書室の読書会 | 藍色の髪、自転車と川辺 |
| 12 | 水面の黄色いスイレン | 茶トラ、秋の縁側 | 街の祭りと踊り | ピンクの髪、夕暮れの音楽祭 |

絵文字の初回題材（`samples/emoji/` の番号順）：太陽、クラゲ、カエル、ハート風船、流れ星、オレンジ、キノコ、泡、タコ、イチゴ、虹と雲、雪の結晶。

## 表示確認
試作やレイアウトを変更した際は、必要に応じて実機やブラウザーで表示を確認する。
