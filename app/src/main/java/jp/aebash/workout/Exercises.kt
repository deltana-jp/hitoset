package jp.aebash.workout

object Exercises {
    val builtIn = listOf(
        Exercise("bench-press", "ベンチプレス", Kind.WEIGHT, "Bench press"),
        Exercise("incline-dumbbell-press", "インクラインダンベルプレス", Kind.WEIGHT, "Incline dumbbell press"),
        Exercise("chest-press", "チェストプレス", Kind.WEIGHT, "Chest press"),
        Exercise("push-up", "腕立て伏せ", Kind.BODYWEIGHT, "Push-up"),
        Exercise("side-raise", "サイドレイズ", Kind.WEIGHT, "Lateral raise"),
        Exercise(
            "one-arm-side-raise",
            "ワンハンドサイドレイズ",
            Kind.WEIGHT,
            "One-arm lateral raise",
            unilateral = true
        ),
        Exercise("shoulder-press", "ショルダープレス", Kind.WEIGHT, "Shoulder press"),
        Exercise("lat-pulldown", "ラットプルダウン", Kind.WEIGHT, "Lat pulldown"),
        Exercise("vertical-row", "バーティカルロウ", Kind.WEIGHT, "Vertical row"),
        Exercise(
            "one-arm-dumbbell-row",
            "ワンハンドダンベルロウ",
            Kind.WEIGHT,
            "One-arm dumbbell row",
            unilateral = true
        ),
        Exercise("dumbbell-curl", "ダンベルカール", Kind.WEIGHT, "Dumbbell curl"),
        Exercise(
            "one-arm-dumbbell-curl",
            "ワンハンドダンベルカール",
            Kind.WEIGHT,
            "One-arm dumbbell curl",
            unilateral = true
        ),
        Exercise("incline-dumbbell-curl", "インクラインダンベルカール", Kind.WEIGHT, "Incline dumbbell curl"),
        Exercise("barbell-curl", "バーベルカール", Kind.WEIGHT, "Barbell curl"),
        Exercise("barbell-squat", "バーベルスクワット", Kind.WEIGHT, "Barbell squat"),
        Exercise("bodyweight-squat", "パラレルスクワット", Kind.BODYWEIGHT, "Parallel squat"),
        Exercise(
            "bulgarian-split-squat",
            "ブルガリアンスクワット",
            Kind.BODYWEIGHT,
            "Bulgarian split squat",
            unilateral = true
        ),
        Exercise("deadlift", "デッドリフト", Kind.WEIGHT, "Deadlift"),
        Exercise("leg-press", "レッグプレス", Kind.WEIGHT, "Leg press"),
        Exercise("leg-extension", "レッグエクステンション", Kind.WEIGHT, "Leg extension"),
        Exercise("seated-leg-curl", "シーテッドレッグカール", Kind.WEIGHT, "Seated leg curl"),
        Exercise("calf-raise", "カーフレイズ", Kind.WEIGHT, "Calf raise"),
        Exercise(
            "single-leg-calf-raise",
            "片脚カーフレイズ",
            Kind.WEIGHT,
            "Single-leg calf raise",
            unilateral = true
        ),
        Exercise("plank", "プランク", Kind.TIME, "Plank"),
        Exercise("side-plank", "サイドプランク", Kind.TIME, "Side plank", unilateral = true),
        Exercise("crunch", "腹筋", Kind.BODYWEIGHT, "Crunch"),
        Exercise("treadmill", "トレッドミル", Kind.CARDIO, "Treadmill"),
        Exercise("pool-walking", "プールウォーキング", Kind.CARDIO, "Pool walking"),
        Exercise("bike", "バイク", Kind.CARDIO, "Bike"),
        Exercise("walking", "散歩", Kind.CARDIO, "Walking"),
        Exercise("breaststroke", "平泳ぎ", Kind.CARDIO, "Breaststroke")
    )
}
