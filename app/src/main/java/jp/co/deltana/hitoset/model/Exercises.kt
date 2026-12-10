package jp.co.deltana.hitoset.model

object Exercises {
    val builtIn = listOf(
        // Chest
        Exercise("bench-press", "ベンチプレス", Kind.WEIGHT, "Bench press"),
        Exercise(
            "dumbbell-bench-press",
            "ダンベルベンチプレス",
            Kind.WEIGHT,
            "Dumbbell bench press"
        ),
        Exercise(
            "incline-dumbbell-press",
            "インクラインダンベルプレス",
            Kind.WEIGHT,
            "Incline dumbbell press"
        ),
        Exercise("chest-press", "チェストプレス", Kind.WEIGHT, "Chest press"),
        Exercise("chest-fly", "チェストフライ", Kind.WEIGHT, "Chest fly"),
        Exercise("push-up", "腕立て伏せ", Kind.BODYWEIGHT, "Push-up"),
        Exercise("dips", "ディップス", Kind.BODYWEIGHT, "Dips"),
        // Back
        Exercise("pull-up", "懸垂", Kind.BODYWEIGHT, "Pull-up"),
        Exercise("lat-pulldown", "ラットプルダウン", Kind.WEIGHT, "Lat pulldown"),
        Exercise(
            "reverse-grip-lat-pulldown",
            "逆手ラットプルダウン",
            Kind.WEIGHT,
            "Reverse-grip lat pulldown"
        ),
        Exercise(
            "behind-neck-lat-pulldown",
            "ビハインドネック・ラットプルダウン",
            Kind.WEIGHT,
            "Behind-the-neck lat pulldown"
        ),
        Exercise("barbell-row", "ベントオーバーロウ", Kind.WEIGHT, "Barbell row"),
        Exercise("seated-row", "シーテッドロウ", Kind.WEIGHT, "Seated row"),
        Exercise("vertical-row", "バーティカルロウ", Kind.WEIGHT, "Vertical row"),
        Exercise(
            "one-arm-dumbbell-row",
            "ワンハンドダンベルロウ",
            Kind.WEIGHT,
            "One-arm dumbbell row",
            unilateral = true
        ),
        Exercise("back-extension", "バックエクステンション", Kind.BODYWEIGHT, "Back extension"),
        // Shoulders
        Exercise("shoulder-press", "ショルダープレス", Kind.WEIGHT, "Shoulder press"),
        Exercise("side-raise", "サイドレイズ", Kind.WEIGHT, "Lateral raise"),
        Exercise("rear-delt-fly", "リアレイズ", Kind.WEIGHT, "Rear delt fly"),
        Exercise("front-raise", "フロントレイズ", Kind.WEIGHT, "Front raise"),
        // Arms
        Exercise("dumbbell-curl", "ダンベルカール", Kind.WEIGHT, "Dumbbell curl"),
        Exercise(
            "incline-dumbbell-curl",
            "インクラインダンベルカール",
            Kind.WEIGHT,
            "Incline dumbbell curl"
        ),
        Exercise("hammer-curl", "ハンマーカール", Kind.WEIGHT, "Hammer curl"),
        Exercise("barbell-curl", "バーベルカール", Kind.WEIGHT, "Barbell curl"),
        Exercise(
            "triceps-pushdown",
            "トライセプスプッシュダウン",
            Kind.WEIGHT,
            "Triceps pushdown"
        ),
        Exercise(
            "triceps-extension",
            "トライセプスエクステンション",
            Kind.WEIGHT,
            "Triceps extension"
        ),
        // Legs & glutes
        Exercise("barbell-squat", "バーベルスクワット", Kind.WEIGHT, "Barbell squat"),
        Exercise("bodyweight-squat", "自重スクワット", Kind.BODYWEIGHT, "Bodyweight squat"),
        Exercise("deadlift", "デッドリフト", Kind.WEIGHT, "Deadlift"),
        Exercise(
            "romanian-deadlift",
            "ルーマニアンデッドリフト",
            Kind.WEIGHT,
            "Romanian deadlift"
        ),
        Exercise("leg-press", "レッグプレス", Kind.WEIGHT, "Leg press"),
        Exercise("lunge", "ランジ", Kind.BODYWEIGHT, "Lunge"),
        Exercise(
            "bulgarian-split-squat",
            "ブルガリアンスクワット",
            Kind.BODYWEIGHT,
            "Bulgarian split squat",
            unilateral = true
        ),
        Exercise("leg-extension", "レッグエクステンション", Kind.WEIGHT, "Leg extension"),
        Exercise("leg-curl", "レッグカール", Kind.WEIGHT, "Leg curl"),
        Exercise("hip-thrust", "ヒップスラスト", Kind.WEIGHT, "Hip thrust"),
        Exercise("glute-bridge", "ヒップリフト", Kind.BODYWEIGHT, "Glute bridge"),
        Exercise("hip-abduction", "ヒップアブダクション", Kind.WEIGHT, "Hip abduction"),
        Exercise("hip-adduction", "ヒップアダクション", Kind.WEIGHT, "Hip adduction"),
        Exercise("calf-raise", "カーフレイズ", Kind.BODYWEIGHT, "Calf raise"),
        Exercise(
            "single-leg-calf-raise",
            "片脚カーフレイズ",
            Kind.BODYWEIGHT,
            "Single-leg calf raise",
            unilateral = true
        ),
        // Core
        Exercise("plank", "プランク", Kind.TIME, "Plank"),
        Exercise("side-plank", "サイドプランク", Kind.TIME, "Side plank", unilateral = true),
        Exercise("crunch", "クランチ（腹筋）", Kind.BODYWEIGHT, "Crunch"),
        Exercise("leg-raise", "レッグレイズ", Kind.BODYWEIGHT, "Leg raise"),
        Exercise("ab-wheel", "腹筋ローラー", Kind.BODYWEIGHT, "Ab wheel rollout"),
        // Cardio
        Exercise("running", "ランニング", Kind.CARDIO, "Running"),
        Exercise("walking", "ウォーキング", Kind.CARDIO, "Walking"),
        Exercise("treadmill", "トレッドミル", Kind.CARDIO, "Treadmill"),
        Exercise("bike", "フィットネスバイク", Kind.CARDIO, "Stationary bike"),
        Exercise("elliptical", "クロストレーナー", Kind.CARDIO, "Elliptical"),
        Exercise("swimming", "水泳", Kind.CARDIO, "Swimming"),
        Exercise("pool-walking", "プールウォーキング", Kind.CARDIO, "Pool walking")
    )

    private val builtInOrder = builtIn.withIndex().associate { (i, e) -> e.id to i }

    fun ordered(exercises: List<Exercise>): List<Exercise> =
        exercises.sortedBy { builtInOrder[it.id] ?: Int.MAX_VALUE }
}
