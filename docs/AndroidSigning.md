# Android アプリの署名

`appAndroid/signing/debug.properties` と `appAndroid/signing/release.properties` に、debug と release の署名設定をそれぞれ記載する。いずれも UTF-8 の Java properties 形式で、例えば次の４項目を指定する。

```properties
storeFile=release.jks
storePassword=キーストアのパスワード
keyAlias=鍵のエイリアス
keyPassword=鍵のパスワード
```

`storeFile` は設定ファイルがある `appAndroid/signing/` からの相対パス、または絶対パス。Windows ではパスの区切りに `/` を使える。properties 形式のバックスラッシュなどの特殊文字はエスケープする。設定ファイルと `*.jks` は Git の管理対象にしない。

debug の設定ファイルがない場合は、従来どおり Android Gradle Plugin の debug 鍵を使う。ファイルがある場合は指定した鍵で署名する。release には専用の設定ファイルと鍵が必要で、未設定では署名付き release の生成は失敗する。鍵とパスワードの作成・保管は開発者が行う。debug と release には別の鍵を使用する。

```sh
./gradlew :appAndroid:assembleDebug
./gradlew :appAndroid:assembleRelease
./gradlew :appAndroid:bundleRelease
```

## 配布 APK の署名確認

Linux で `releasePackage` を実行すると、次の Gradle タスクで ARM64 APK を生成し、署名を検証する。

```sh
./gradlew -PpictsumuArm64Only=true :appAndroid:verifyReleaseApkSignature
```

`appAndroid/signing/release.properties` の `storeFile` と `keyAlias` が指定する証明書を照合先とする。APK の署名が有効で、署名者が1名だけであり、その証明書の SHA-256 フィンガープリントが照合先と一致することを確認する。検証に失敗すると配布物の送信とタグ作成に進まない。
