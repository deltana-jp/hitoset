# ひとセット — Android筋トレ記録

Kotlin / Jetpack Compose / Room の端末内アプリ。Android 8.0 (API 26) 以上。
AI、ログイン、クラウド同期、INTERNET権限はありません。1.1.0で明示操作による端末内Health Connect書込みを追加しました。操作・対応表・制約は[HEALTH_CONNECT.md](HEALTH_CONNECT.md)を参照。

## 使い方

1. レビュー対象のAPKをAndroid端末へ移し、ファイルアプリから開く。配布方式・通常版とレビュー版の違いは[レビューAPKと検証](#レビューapkと検証)参照。PRのChecksから成功runのActions artifactを取得する。
2. 端末から求められた場合、そのファイルアプリに「不明なアプリのインストール」を許可する。
3. 「今日」で種目カードを押し、25種目から選ぶ。
4. 下の「＋ セット追加」で重量・回数または秒数を入力し、「保存する」。重量は±2.5kg、回数は±1、時間は±30秒のボタンも使える。
5. 同じ内容を続けるときは「前セット複製」。選択種目の、選択日以前で最後に記録したセットを複製する。連打抑止は700ms。
6. 各セットの「訂正」「削除」で修正。履歴タブでは記録日チップまたは日付ボタンで日を選ぶ。過去日への追加もできる。
7. バックアップタブからJSONを書き出す。端末内の保存先を選ぶ。端末故障への備えとして、ユーザー自身でPC等へコピーして保管する。

入力のキャンセル／戻るでは破棄確認を表示し、保存しない。保存成功前に入力画面は閉じない。
保存した記録はRoom/SQLiteに残り、再起動後も使用できる。アプリ削除はデータ削除になるため、先にJSONを書き出す。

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

debugビルドはAndroid標準の署名設定を使います。署名鍵は各開発環境の `$HOME/.android/debug.keystore`（Windowsでは `%USERPROFILE%\.android\debug.keystore`）に自動生成されるため、プロジェクト内への鍵の配置は不要です。配布済みAPKと鍵が異なる場合は上書きインストールできません。アンインストールすると端末内の記録が消えるため、事前にJSONを書き出してください。データを残して上書き更新するには、同じapplicationIdと同じ署名鍵が必要です。debug署名は開発専用であり、本番署名には使用しないでください。

成果物: `app/build/outputs/apk/debug/app-debug.apk`
テスト: `app/build/reports/tests/testDebugUnitTest/index.html`
lint: `app/build/reports/lint-results-debug.html`

## 構成

- `Model.kt`: 種目、セット、入力検証、表示。
- `Database.kt`: Room Entity/DAO/DB、保存・復元トランザクション。
- `Backup.kt`: JSON出力、サイズ上限、厳格な型検証。
- `WorkoutViewModel.kt`: 保存状態、エラー、バックアップ処理。
- `MainActivity.kt`: Composeの今日・履歴・入力・バックアップUI。
- `HealthSync.kt` / `HealthUi.kt`: Health Connectの対応状態・変換・書き込みと確認画面。
- `app/src/test`: JVM/Robolectric・Composeテスト。

## Health Connect

1.1.0では1セットに実時刻を入力・確認した場合に限り書き込む。Roomを正本にして変更/削除の反映待ちを保持し、再送は固定client IDでupsertする。重量など対応しない項目は送らない。詳細は[HEALTH_CONNECT.md](HEALTH_CONNECT.md)。

## レビューAPKと検証

PRのChecksから成功したActions runを開き、Artifactsの `hitoset-1.1.0-review-<SHA>` をダウンロードする。保持期間は7日。APK、SHA256SUMS.txt、COMMIT.txt、Health Connectの操作説明を含む。テスト・lintレポートは同じrunの `reports-<SHA>` にある。実行結果はPRに記載する。

CIは `-PreviewBuild=true` で別ID `jp.aebash.hitoset.review` / 「ひとセット（レビュー）」を生成する。通常版は残してテストデータで試す。CIの署名鍵は毎回変わるため、別runのレビュー版へ上書き更新できない。再インストールには旧レビュー版の削除が必要で、その版の端末内データは消える。必要な記録は先にJSONへ退避し、HCへ送ったテスト記録も削除前に整理する。通常版を更新する場合は元の署名鍵が必要。

テストはJVM/Robolectric・Compose UI test。実機のHealth Connect、OSのファイル選択・戻るジェスチャー・プロセス終了からの復帰は別途実機で確認する。
