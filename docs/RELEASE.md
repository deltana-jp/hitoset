# リリース手順

Google Playへは署名済みAAB（Android App Bundle）を手動でアップロードする。署名はPlayアプリ署名を使い、手元とCIが持つのはアップロード鍵だけ。

## アップロード鍵

初回だけ作る。鍵とパスワードはリポジトリに入れず、組織のパスワード管理に保管する。Playアプリ署名を使うため、アップロード鍵を失ってもPlay Consoleから再設定できる。

```sh
keytool -genkeypair -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 upload.jks   # GitHub Secretsに登録する値
```

## ビルド

署名情報は環境変数（またはGradleプロパティ `hitoset.upload.*`）で渡す。未設定ならreleaseは無署名で出力される。

```sh
export HITOSET_UPLOAD_STORE_FILE=/path/to/upload.jks
export HITOSET_UPLOAD_STORE_PASSWORD=...
export HITOSET_UPLOAD_KEY_ALIAS=upload
export HITOSET_UPLOAD_KEY_PASSWORD=...
./gradlew testDebugUnitTest lintRelease bundleRelease
```

成果物：`app/build/outputs/bundle/release/app-release.aab`、R8の対応表：`app/build/outputs/mapping/release/mapping.txt`。対応表もPlay Consoleに上げる。

releaseはR8で縮小・難読化する。Robolectricテストはdebugで走るため、releaseの動作は実機で確かめる。`assembleRelease` で同じ設定のAPKができるので、それを実機に入れる。

## CI

`v*` タグのpush（または手動実行）で「Android release bundle」が署名済みAABを作り、Artifactsに30日間置く。GitHubのEnvironment `release` に次のSecretsを登録する。

| Secret | 値 |
| --- | --- |
| `UPLOAD_KEYSTORE_BASE64` | upload.jksをbase64にしたもの |
| `UPLOAD_STORE_PASSWORD` | キーストアのパスワード |
| `UPLOAD_KEY_ALIAS` | 鍵のエイリアス |
| `UPLOAD_KEY_PASSWORD` | 鍵のパスワード |
| `GOOGLE_SERVICES_JSON_BASE64` | app/google-services.jsonをbase64にしたもの |

ローカルでFirebaseを有効にしてビルドするときは、Firebase Consoleから取得した `app/google-services.json` を置く。未配置でも通常のビルドとテストは通る。

## バージョンを上げる

1. `develop`（大きな変更は `develop` から切った作業ブランチ）で `app/build.gradle.kts` の `versionCode` を増やし、`versionName` を決める。
2. `develop` から `main` へ PR を作成し、レビューと CI `verify` を通して通常マージ（Squash 不可）し、`main` に `git tag v<versionName>` を付けて push する。
3. CI の AAB と `mapping.txt` を Play Console の内部テストへ上げ、実機で確かめてから本番へ昇格する。
4. 緊急修正を `main` へ直接入れたときだけ、`main` から `develop` へ取り込む。

## 依存ライブラリを足したとき

`app/src/main/res/raw/licenses.txt` にライブラリと著作権者を追記する。追記した内容はアプリの「設定 > オープンソースライセンス」に表示される。Apache License 2.0以外のライブラリなら、そのライセンス本文も加える。
