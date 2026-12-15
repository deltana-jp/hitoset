# ひとセット (HitoSet)

[![CI](https://github.com/deltana-jp/hitoset/actions/workflows/ci.yml/badge.svg)](https://github.com/deltana-jp/hitoset/actions/workflows/ci.yml)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84)

1セットずつ淡々と記録するための、オフラインで使える Android 筋トレ記録アプリです。

> A calm, offline-first workout log app for Android built with Kotlin, Jetpack Compose, and Room.

<a href="https://play.google.com/store/apps/details?id=jp.co.deltana.hitoset">
  <img src="https://play.google.com/intl/en_us/badges/static/images/badges/ja_badge_web_generic.png" alt="Google Play で手に入れよう" height="60" />
</a>

## スクリーンショット

| 記録画面 | 推移グラフ | 履歴一覧 | ダークテーマ |
| :---: | :---: | :---: | :---: |
| <img src="docs/images/01-record.png" alt="記録画面" width="200" /> | <img src="docs/images/02-progress.png" alt="推移グラフ" width="200" /> | <img src="docs/images/03-history.png" alt="履歴一覧" width="200" /> | <img src="docs/images/04-dark.png" alt="ダークテーマ" width="200" /> |

## 主な機能

- 種目を選ぶと前回のセット内容を引き継ぎ、インターバル中に 1 タップで手早く記録できます。
- 記録画面にその日の他種目も一覧でき、日付を切り替えれば過去日もそのまま記録できます。セット行は左スワイプで削除でき、「元に戻す」に対応しています。
- 重量×回数、自重×回数（加重対応）、キープ時間、有酸素（分・秒）の 4 種類の記録形式に対応しています。ワンハンド／片脚種目の左右別記録やウォームアップ区分も扱えます。
- 日付別・種目別の履歴、自己ベスト、推移グラフ、推定 1RM（Epley 式）を表示します。
- 記録はオフラインで端末内（Room / SQLite）に保存され、アカウント登録は不要です。JSON ファイルでの手動バックアップ・復元と Android 自動バックアップに対応しています。
- 日本語／英語（Android 13 以降のアプリ別言語設定）、ライト／ダークテーマ、テーマ付きアイコン、TalkBack に対応しています。

## 構成

単一モジュールで `model`・`data`・`ui` の 3 層に分けています。`model` は Compose に依存しないドメイン／ロジック層です。

```mermaid
flowchart LR
    Entry["Entry<br/>MainActivity"] --> UI["ui<br/>Compose Screens / WorkoutViewModel / Dates"]
    UI --> Data["data<br/>Records / WorkoutDb (Room) / Backup"]
    UI --> Model["model<br/>Model / Rules / SetQueries / Progress / SetFormat"]
    Data --> Model
```

- 主な技術: Kotlin / Jetpack Compose (Material 3) / Room / kotlinx.serialization / kotlinx.coroutines / Firebase (Analytics・Crashlytics)
  ※ 各ライブラリのバージョンは [`gradle/libs.versions.toml`](gradle/libs.versions.toml) を参照してください。
- 重量管理: 選択単位の 1,000 倍整数（`weightMilli`）と単位（`weightUnit`）のペアで保持し、`kg` / `lb` 混在時も厳密な整数スケールで比較・推定 1RM を算出します（[`model/Model.kt`](app/src/main/java/jp/co/deltana/hitoset/model/Model.kt)）。
- バックアップ復元: サイズ上限（50 MiB）と全件バリデーションを通過した場合のみ、単一トランザクションで全置換します（[`data/Backup.kt`](app/src/main/java/jp/co/deltana/hitoset/data/Backup.kt), [`data/Records.kt`](app/src/main/java/jp/co/deltana/hitoset/data/Records.kt)）。
- テスト・CI: JUnit 4 / Robolectric / Compose UI Test / Android Lint / ktlint を [`.github/workflows/ci.yml`](.github/workflows/ci.yml) で検証しています。

## ビルド・テスト

JDK 17 以上と Android SDK（`ANDROID_HOME` または `local.properties`）を用意して実行します。

```sh
./gradlew assembleRelease testDebugUnitTest lintRelease assembleUiTestAndroidTest ktlintCheck
```

- フォーマット修正: `./gradlew ktlintFormat`
- 実機・エミュレーター UI テスト: `./gradlew connectedUiTestAndroidTest`
- リリースビルド・署名手順: [docs/RELEASE.md](docs/RELEASE.md)

## ドキュメント

- [docs/SPEC.md](docs/SPEC.md): 画面仕様・データ仕様・バックアップ形式・ファイル構成
- [docs/RELEASE.md](docs/RELEASE.md): リリースビルド・署名・配布手順
- [プライバシーポリシー](https://deltana.co.jp/products/hitoset/privacy)

## ライセンス

All Rights Reserved（詳細は [LICENSE](LICENSE) を参照）。  
利用している第三者オープンソースライブラリのライセンスは [`app/src/main/res/raw/licenses.txt`](app/src/main/res/raw/licenses.txt) に記載しています。

お問い合わせ: `support@deltana.co.jp`
