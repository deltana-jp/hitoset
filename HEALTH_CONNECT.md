# Health Connect連携（1.1.0）

Roomのセット記録が元データで、Health Connect（HC）は明示操作で送信するコピーです。SDKは安定版 `androidx.health.connect:connect-client:1.1.0`。読み取り権限なし、要求は `WRITE_EXERCISE` のみです。

## 送信の単位と対応表

**1セットを1件のExerciseSessionRecordとして送ります。** 日別セッションや複数セットを推定集約しません。開始終了にはそのセットの実際の時刻を入力します。日付だけでは送れません。受信先アプリでは1セットごとに運動1件として表示されるため、通常の「ジム滞在1回」単位とは異なります。

| ローカル | HCへの対応 |
|---|---|
| セットUUID | 端末内health_linksに対応づけ。HC用clientRecordIdは初回時刻設定時に生成し維持 |
| 開始・終了 | ユーザーが入力・確認したOffsetDateTimeをInstantと各ZoneOffsetへ分解 |
| 実施日 | 開始時刻のオフセットで表す日付と一致必須 |
| 種目名 | titleに「種目名（1セット）」。英語表示では「Exercise (1 set)」。送信時の表示言語で書き、言語を切り替えただけでは再送待ちにしない |
| 筋トレ種目 | session exerciseType = STRENGTH_TRAINING |
| 散歩・プールウォーキング | WALKING（プールの区別はtitleのみ） |
| バイク | BIKING（屋内外を推測しない） |
| トレッドミル・平泳ぎ | OTHER_WORKOUT。歩行/走行や屋内/屋外を推測しない。平泳ぎの泳法はsegmentへ |
| 対応する種目・回数 | 1つのExerciseSegment、同じ実時刻。片側指定なら回数は未指定の0 |
| 非対応種目・回数 | segmentなし、回数も送信しない。種目名はtitleに保持 |
| 追加した種目（1.2.0） | segmentなし。記録方法が有酸素ならOTHER_WORKOUT、それ以外はSTRENGTH_TRAINING。改名するとtitleが変わるため、その種目の送信済みセットはすべて反映待ちになる。編集画面で件数を知らせる |
| 時間種目の秒数 | 入力時刻の差と秒単位で一致必須。休憩を含めない |
| 重量、自重/不明、左右、warmup | 送信しない。体重用WeightRecordやnotesへ詰め替えない |
| 出所 | HCがパッケージに基づいて付与。通常版jp.aebash.hitoset。Metadata.manualEntryで手動入力と明示 |

segment対応: ベンチプレス→BENCH_PRESS、デッドリフト→DEADLIFT、ラットプルダウン→LAT_PULL_DOWN、レッグプレス→LEG_PRESS、レッグエクステンション→LEG_EXTENSION、シーテッドレッグカール→LEG_CURL、スクワット2種→SQUAT、ショルダープレス→SHOULDER_PRESS、サイドレイズ→LATERAL_RAISE、ワンハンドダンベルロウ→DUMBBELL_ROW、バーベルカール→ARM_CURL、プランク→PLANK、腹筋→CRUNCH、散歩→WALKING、バイク→BIKING、平泳ぎ→SWIMMING_BREASTSTROKE。器具や姿勢など固有の詳細はtitleだけで、一般分類へ対応します。それ以外はsegmentなし。

## 操作

1. 設定→「連携・送信状態を確認」を開く。未対応端末、未導入・更新待ち、拒否・取消でも通常の記録機能は使える。
2. 「書き込み権限を確認」で運動の書き込みだけ許可する。権限許可だけでは送信しない。
3. 対象セットの「時刻・送信内容を確認」を押す。開始・終了を選び、秒と実施当時のUTC差を確認する。初期UTC差は現在の端末値。旅行や夏時間の変更があったときは、UTC差をそれぞれ修正する。時刻は自動補完しない。
4. 開始日は実施日と一致、開始＜終了、24時間以内、未来不可。時間種目は実秒数との一致が必要。不明ならキャンセル。
5. 最終確認でsession/segmentの型・時刻・回数・落ちる項目・出所を確認し、「この内容で送信」を押す。1件だけ送る。
6. 編集後は再度確認して送信する。ローカル削除後は連携画面の「HC削除を再試行」でHCへ反映する。ローカルを残してHCだけ削除することも可能。

## 整合と復元

- Room v1→v2はsetsを変更せず、health_linksだけ追加する。旧JSON v1のencode/decodeと復元仕様は変更しない。
- 送信前にclientRecordIdと増加version、試行済みをRoomへ永続化。HC成功後に応答やRoom更新が失敗しても、同IDのupsertで再試行する。新IDを毎回生成しない。
- 同一ViewModelの同期を直列化し、外部IO後に保存状態を再確認する。送信途中のローカル編集は未反映、ローカル削除は削除待ちとして残る。
- 画面のclient IDとHC IDは送信先との対応を確認する診断情報。HC IDは成功応答で得た値を表示し、再送・削除には固定client IDを使う。
- 反映待ち判定はHCへ送る内容だけを比較する。重量・warmup・並び順など送らない項目だけの訂正では再送不要。
- 送信成功表示は最終API応答の記録。HC側で別途削除されたかを監視・照合しない。必要時の明示再送は再作成になる。
- 削除意図は権限確認前に保持。取消・IPC失敗・プロセス中断でも対応IDを残す。既に存在しないIDを再削除してエラーとなるHC実装もあるため、HC設定で該当記録がないと確認した場合だけ「削除済みを確認・待ち状態を解除」を利用できる。これはHC操作ではない。
- JSONにはHC ID・client ID・送信状態・今回入力した時刻を含めない。同じ端末の既存セット復元は元の対応を保持。別端末・再インストール後は時刻未設定・未送信として扱う。古いHC記録を自動で探したり削除したりしないので、再送前にHC側で重複を確認する。アプリを消す前に必要なHC記録整理を行う。
- 権限取消だけではHCデータは消えない。HC設定側のデータ削除とアプリのローカル削除は別操作。

## テスト用データでの実機確認手順

個人の実記録を使わず、過去日のベンチプレス22.5kg・8回を1件作る。実時刻にテスト値であることを認識した短い区間を入れて送信し、HCのデータとアクセスで出所・title・時刻・回数を確認する。同内容再送で1件、8→6回訂正再送で1件更新、権限取消でローカル保存可、再許可後再送、ローカル削除→HC削除を確認する。最後にテスト記録を削除する。

時刻を知らない既存記録は送らない。

## 一次資料（2026-10-10確認）

- [安定版とalphaの区別](https://developer.android.com/jetpack/androidx/releases/health-connect)
- [1.1.0固定版ソース](https://dl.google.com/dl/android/maven2/androidx/health/connect/connect-client/1.1.0/connect-client-1.1.0-sources.jar)
- [書込み・client ID upsert](https://developer.android.com/health-and-fitness/health-connect/write-data)
- [削除API](https://developer.android.com/health-and-fitness/health-connect/delete-data)
- [同期](https://developer.android.com/health-and-fitness/health-connect/sync-data)
