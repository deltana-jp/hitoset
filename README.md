# ひとセット — Android筋トレ記録

Kotlin / Jetpack Compose / Room の端末内アプリ。Android 8.0 (API 26) 以上。
AI、ログイン、クラウド同期、INTERNET権限はありません。1.1.0で明示操作による端末内Health Connect書込みを追加しました。操作・対応表・制約は[HEALTH_CONNECT.md](HEALTH_CONNECT.md)を参照。

## 使い方

1. debug APKをAndroid端末へ移し、ファイルアプリから開く。取得方法は[APK配布と検証](#apk配布と検証)参照。
2. 端末から求められた場合、そのファイルアプリに「不明なアプリのインストール」を許可する。
3. 「今日」で種目カードを押し、26種目から選ぶ。記録したことのある種目は「最近つかった種目」として最大6件、最後に記録した順で先頭に並ぶ。検索するとすべての種目から絞り込む。
4. 下の「＋ セット追加」で重量・回数または秒数を入力し、「保存する」。重量は±2.5kg、回数は±1、時間は±30秒のボタンも使える。
5. 同じ内容を続けるときは「前セット複製」。選択種目の、選択日以前で最後に記録したセットを複製する。連打抑止は700ms。
6. 各セットの「訂正」「削除」で修正。履歴タブでは記録日チップまたは日付ボタンで日を選ぶ。過去日への追加もできる。
7. バックアップタブからJSONを書き出す。端末内の保存先を選ぶ。端末故障への備えとして、ユーザー自身でPC等へコピーして保管する。

入力のキャンセル／戻るでは破棄確認を表示し、保存しない。保存成功前に入力画面は閉じない。
保存した記録はRoom/SQLiteに残り、再起動後も使用できる。アプリ削除はデータ削除になるため、先にJSONを書き出す。

## 表示言語

日本語と英語に対応。端末の言語が日本語なら日本語、それ以外は英語で表示する。Android 13以降は「設定 > アプリ > ひとセット > 言語」でアプリだけ切り替えられる。
UI文言は `app/src/main/res/values/strings.xml`（英語・既定）と `values-ja/strings.xml`（日本語）。キーは両方にそろえる（lintのMissingTranslationで検出）。種目名と部位は `Model.kt` の辞書に両言語で持つ。検索はどちらの言語でもできる。
JSONバックアップの形式は言語に依存しない。

## データの意味

- 独立したUUIDを各セットに割り当て、日付と明示的なpositionで順序を保持する。
- 日付は端末のローカル日付。今日画面は日付変更を追従する。開いている入力画面の日付は固定し、保存日を勝手に切り替えない。
- 重量はkgを1000倍した整数（グラム相当）で保存。最大小数3桁。浮動小数点丸めを避ける。
- `kg` / `bodyweight` / `unknown` を別区分にし、自重と未入力を混同しない。
- ダンベルの重量は片手分。左右チェック時の回数は片側分。
- 時間・有酸素は秒数。開始／終了の実時刻を捏造しない。
- 回数1〜10000、秒数1〜86400、重量0より大きく2000kg以下。これは誤入力・破損防止のアプリ上限であり、運動推奨値ではない。
- 同日内の複数セッション区分、自由種目、メモ、傾斜・速度、タイマーは初版に含まない。

## バックアップ／復元

`format: hitoset`, `version: 1`, `sets` のJSON。5MiB・20000セットまで。
全件を検証した後、単一トランザクションで追加する。破損・不正な値・未知種目・重複ID・同日順序の重複を拒否する。
既存IDと内容が同じならスキップ（position差は無視）。同じIDで内容が異なれば、途中で追加した分も含め全体をロールバックする。
元のpositionが空いていれば維持する。別IDでそのpositionが使用済みの場合は、その日の末尾へ追加する。
既存記録を削除・全置換しない。異なる内容のバックアップで古い編集へ戻す機能ではない。
ファイル書込みに失敗した場合、保存先に不完全なJSONが残る可能性がある。再度書き出し、不要ファイルは削除する。DBは変わらない。
Androidの自動クラウドバックアップ・端末転送は無効化。Health Connectへの書き込みは個別の確認操作で行う。
全件出力が5MiBまたは20000セットを超える場合の分割バックアップは未対応。

## ビルド

JDK 17以上、Android SDK platform 36 / build-tools 35.0.0を用意する。
`local.properties` に `sdk.dir=/path/to/android-sdk` を設定するか `ANDROID_HOME` を設定。

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

- AGP 8.13.2 / Gradle 8.13 / Kotlin・Compose compiler plugin 2.2.21
- Compose BOM 2025.10.01 / Activity 1.11.0 / Lifecycle 2.9.4 / Room 2.8.3
- target/compile SDK 36、min SDK 26
- バージョンを固定し、Room schema v1とv2を `app/schemas` に出力。破壊的migrationは使用しない。
- 初回ビルドとRobolectricテストはGoogle Maven/Maven Central等から依存を取得する。

debugビルドはGit管理された、このアプリ専用の `signing/debug.keystore` を使います。Actions・Android Studio・ローカルCLIのすべてで同じapplicationId `jp.aebash.hitoset` と鍵を使うため、環境をまたいで上書きインストールできます。鍵の個別配置やSecrets設定は不要です。この鍵とパスワードは公開前提の開発用であり、誰でも同じ署名のAPKを作れます。信頼するソース・Actions runから取得したAPKだけをインストールしてください。本番署名や他アプリには絶対に流用せず、release用の秘密鍵は別途Git管理外で保管してください。releaseビルドにこの鍵は設定していません。

実機へUSB接続してローカル版をインストールする場合は `./gradlew installDebug`（Windowsは `.\gradlew.bat installDebug`）を実行します。`versionCode` はリポジトリで共通管理し、配布更新時に増やしてください。端末に入っている版より低い値のAPKは通常インストールできません。

以前の配布APK・環境別debug鍵でインストールしたAPKは、今回の共通鍵と異なるため上書きできない場合があります。初回の入れ替え前にJSONを書き出し、必要ならアンインストールしてから新APKを入れて復元してください。アンインストールすると端末内の記録が消えます。旧 `jp.aebash.hitoset.review` は別アプリなので、必要な記録をJSONで移してください。Health Connectに送信済みの記録がある場合は、旧アプリを削除する前に整理してください。

成果物: `app/build/outputs/apk/debug/app-debug.apk`
テスト: `app/build/reports/tests/testDebugUnitTest/index.html`
lint: `app/build/reports/lint-results-debug.html`

## 構成

- `Model.kt`: 種目（日英名）、セット、入力検証、表示。
- `Text.kt`: 表示時に解決する文字列（`UiText`）と、文字列リソースを持つ検証エラー。
- `Database.kt`: Room Entity/DAO/DB、保存・復元トランザクション。
- `Backup.kt`: JSON出力、サイズ上限、厳格な型検証。
- `WorkoutViewModel.kt`: 保存状態、エラー、バックアップ処理。
- `MainActivity.kt`: Composeの今日・履歴・入力・バックアップUI。
- `HealthSync.kt` / `HealthUi.kt`: Health Connectの対応状態・変換・書き込みと確認画面。
- `app/src/test`: JVM/Robolectric・Composeテスト。

## Health Connect

1.1.0では1セットに実時刻を入力・確認した場合に限り書き込む。Roomを正本にして変更/削除の反映待ちを保持し、再送は固定client IDでupsertする。重量など対応しない項目は送らない。詳細は[HEALTH_CONNECT.md](HEALTH_CONNECT.md)。

## APK配布と検証

mainへのpush、main宛てPR、手動実行で「Android debug APK」が動きます。成功したActions runから、Artifactsの `hitoset-debug-<SHA>` をダウンロードしてください。保持期間は7日。APK、SHA256SUMS.txt、COMMIT.txt、署名証明書情報、Health Connectの操作説明を含みます。テスト・lintレポートは同じrunの `reports-<SHA>` にあります。継続利用するAPKはmainの成功runから取得することを推奨します。

Actionsもローカルも同じdebugアプリであり、上書きすると同じ端末内DBを使います。PR版も普段の記録へ影響するため、インストール前にJSONバックアップを取ってください。APKの配布を行うだけで、端末への自動インストールは行いません。

テストはJVM/Robolectric・Compose UI test。実機のHealth Connect、OSのファイル選択・戻るジェスチャー・プロセス終了からの復帰は別途実機で確認する。
