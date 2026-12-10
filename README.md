# ひとセット (HitoSet)

[![CI](https://github.com/deltana-jp/hitoset/actions/workflows/ci.yml/badge.svg)](https://github.com/deltana-jp/hitoset/actions/workflows/ci.yml)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026--37)-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF)
![License](https://img.shields.io/badge/License-All%20Rights%20Reserved-555555)

1セットずつ淡々と記録するための、オフラインでも使える Android 筋トレ記録アプリです。  
Kotlin / Jetpack Compose / Room を用い、DI フレームワークに依存せず軽量かつ堅牢に設計しました。

> **HitoSet** is a calm, offline-first workout log app for Android built with Kotlin, Jetpack Compose, and Room. It focuses on fast one-tap set logging from previous values, exact unit-safe weight tracking, transactional JSON backup/restore, and full Japanese/English localization. *(Published by DELTANA LLC for reference purposes; All rights reserved.)*

- 開発・著作権: デルタナ合同会社（DELTANA LLC）
- 公開状況: [Google Play で公開中](https://play.google.com/store/apps/details?id=jp.co.deltana.hitoset)（v1.0.1）

## スクリーンショット

| 記録画面 | 推移グラフ | 履歴一覧 | ダークテーマ |
| :---: | :---: | :---: | :---: |
| <img src="docs/images/01-record.png" alt="記録画面" width="200" /> | <img src="docs/images/02-progress.png" alt="推移グラフ" width="200" /> | <img src="docs/images/03-history.png" alt="履歴一覧" width="200" /> | <img src="docs/images/04-dark.png" alt="ダークテーマ" width="200" /> |

## 主な特徴

- 種目を選ぶと前回のセット内容を自動で引き継ぎ、インターバル中に前回値から 1 タップで手早く記録できます。
- 記録画面ではその日に行った種目を重量・回数つきで一覧でき、日付を変えれば過去日もそのまま記録できます。セットは左スワイプで削除し、「元に戻す」で復元できます。
- 重量×回数、自重×回数（加重対応）、キープ時間、有酸素（分・秒）の 4 種類の記録形式に対応し、ワンハンド／片脚種目の左右別カウントも可能です。
- 履歴と推移を振り返る画面として、日付別・種目別の一覧に加え、自己ベスト・推移グラフ・推定 1RM（Epley 式）を表示します。過去日の追記やウォームアップ区分にも対応しています。
- オフラインでも記録でき、記録データは端末内（Room / SQLite）に保存します。アカウント登録不要で、アプリ改善のため Firebase Analytics / Crashlytics による匿名の利用統計・クラッシュ情報を収集します。JSON ファイルによる手動バックアップ・復元のほか、Android の自動バックアップにも対応しています。
- 日英 2 言語と Android 13 以降のアプリ別言語設定、ライト／ダークテーマ、テーマ付きアイコン、アクセシビリティ（TalkBack 向けの読み上げ案内）に対応しています。

## 設計・品質上の見どころ

1. 浮動小数点誤差を排した厳密な重量管理として、重量を選択単位の 1,000 倍整数（`weightMilli`）と単位（`weightUnit`）のペアで保存しています（[`model/Model.kt`](app/src/main/java/jp/co/deltana/hitoset/model/Model.kt)）。`kg` / `lb` が混在しても `1 lb = 453.59237 g` の厳密整数スケールで比較し、推定 1RM を算出します。
2. バックアップ復元では、読み込み時に 50 MiB サイズ制限を確認し、未知キー・未知種目・重複 ID・不正値を全件検証したうえで、単一トランザクションで安全に全置換します（[`data/Backup.kt`](app/src/main/java/jp/co/deltana/hitoset/data/Backup.kt), [`data/Records.kt`](app/src/main/java/jp/co/deltana/hitoset/data/Records.kt)）。失敗時は既存データを変更しません。
3. 障害や状態復帰に配慮した状態管理として、[`ui/WorkoutViewModel.kt`](app/src/main/java/jp/co/deltana/hitoset/ui/WorkoutViewModel.kt) の `SavedStateHandle` で選択中の種目・左右を保持するほか、DB 書込み失敗時の入力保持と再試行、二重タップ抑止、削除の「元に戻す」、日付境界、Activity 再生成を [`UiRecoveryTest.kt`](app/src/test/java/jp/co/deltana/hitoset/UiRecoveryTest.kt) などの自動テストで検証しています（OS のファイル選択・戻るジェスチャー・プロセス終了からの復帰は実機確認）。
4. 最小限の直接依存として、依存ライブラリを AndroidX / Compose / Room / `kotlinx.*` / Firebase（Analytics・Crashlytics）に抑え、JVM / Robolectric / Compose UI テスト、Android Lint、`ktlint`、および実機向け Instrumented テストのビルドを GitHub Actions（[`.github/workflows/ci.yml`](.github/workflows/ci.yml)）で継続検証しています（実機 UI テストの実行はエミュレーター／実機で実施）。
5. セキュアなリリースビルド自動化として、[`.github/workflows/android-release.yml`](.github/workflows/android-release.yml) で全 GitHub Actions のコミット SHA ピン留め、Environment Secrets、R8 縮小・難読化、`jarsigner` による署名検証、SHA-256 チェックサム出力、一時鍵ファイルの確実な削除までを自動化しています。

## アーキテクチャ概要

小規模アプリとして見通しの良さと保守性を優先し、過度なマルチモジュール化を避けた単一モジュール構成を採用しています。パッケージは `model`・`data`・`ui` の 3 層に分け、`model` は Compose に依存しないドメイン／ロジック層として一方向依存を保っています。

```mermaid
flowchart LR
    Entry["Entry<br/>MainActivity"] --> UI["ui<br/>Compose Screens / WorkoutViewModel / Dates"]
    UI --> Data["data<br/>Records / WorkoutDb (Room) / Backup"]
    UI --> Model["model<br/>Model / Rules / SetQueries / Progress / SetFormat"]
    Data --> Model
```

ファイル単位の構成やデータ仕様・操作仕様の詳細は [docs/SPEC.md](docs/SPEC.md) にまとめています。

## 技術スタック

| カテゴリ | 採用技術 |
| --- | --- |
| 言語・UI | Kotlin 2.4.21 / Jetpack Compose (BOM 2026.11.01) / Material 3 |
| 永続化・シリアライズ | Room 2.8.5 (KSP 2.3.14, Schema export) / kotlinx.serialization 1.13.0 |
| 非同期処理 | kotlinx.coroutines 1.11.0 / Lifecycle ViewModel 2.11.1 |
| 利用統計・クラッシュ報告 | Firebase Analytics / Firebase Crashlytics |
| テスト・品質 | JUnit 4 / Robolectric 4.18.1 / Compose UI Test / Android Lint / ktlint 1.8.0 |
| ビルド・CI | AGP 9.5.1 / Gradle 9.9.2 / GitHub Actions (CI & Signed AAB Release) |
| 対象環境 | minSdk 26 (Android 8.0) / targetSdk 37 / compileSdk 37.2 |

## ビルド・テスト

JDK 17 以上、Android SDK platform 37.2 / build-tools 37.0.0 を用意し、`ANDROID_HOME` または `local.properties`（`sdk.dir=...`）を設定したうえで実行します。

```sh
./gradlew assembleRelease testDebugUnitTest lintRelease assembleUiTestAndroidTest ktlintCheck
```

- フォーマット修正: `./gradlew ktlintFormat`
- 実機・エミュレーターでの UI テスト（専用アプリID `jp.co.deltana.hitoset.uitest` とインメモリ DB を使用）: `./gradlew connectedUiTestAndroidTest`
- リリースビルド・Google Play 向け署名手順: [docs/RELEASE.md](docs/RELEASE.md)

> [!NOTE]
> release 用のアップロード鍵はリポジトリに含めず、CI の Environment Secrets またはローカル環境変数からのみ注入する設計です。

## ドキュメント

- [docs/SPEC.md](docs/SPEC.md): 画面仕様・データ仕様・バックアップ形式・ファイル構成一覧
- [docs/RELEASE.md](docs/RELEASE.md): リリースビルド・署名・Play 配布手順
- [docs/privacy-policy.md](docs/privacy-policy.md): プライバシーポリシー（日英）

## ライセンス・開発体制

- 開発・運営: デルタナ合同会社（DELTANA LLC）
- お問い合わせ: `support@deltana.co.jp`
- ライセンス: **All Rights Reserved**（詳細は [LICENSE](LICENSE) を参照）
  - 本リポジトリは閲覧・参照目的で公開しています。GitHub 利用規約上の閲覧・fork および評価目的のローカルビルド・テスト実行を除き、事前の書面による許可なく複製・改変・再配布・商用利用（ビルド済み成果物や派生アプリの公開・配布を含む）はできません。
  - 外部からの Issue・Pull Request の受付は行っていません。
  - 利用している第三者オープンソースライブラリのライセンスは [`app/src/main/res/raw/licenses.txt`](app/src/main/res/raw/licenses.txt) に記載しています。
