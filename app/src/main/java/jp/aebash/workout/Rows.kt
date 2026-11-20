package jp.aebash.workout

import java.time.LocalDate

// rows here and below are in the database's order: newest day first, each day in the order its sets were added.

// The newest set of that exercise and side, whatever its date.
fun lastSet(rows: List<SetRecord>, exerciseId: String, side: Side?): SetRecord? {
    val sets = rows.filter { it.exerciseId == exerciseId && it.side == side }
    return sets.lastOrNull { it.date == sets.first().date }
}

// Exercises already recorded, most recently used first.
fun recentExercises(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    limit: Int = 6
): List<Exercise> = rows.asReversed().sortedByDescending { it.date }
    .map { it.exerciseId }
    .distinct()
    .map(catalog::getValue)
    .take(limit)

// The recent exercises leave out the day's own sets, so recording never reorders them; the day's other exercises follow.
fun recordChoices(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate
): List<Exercise> {
    val recent = recentExercises(rows.filter { it.date != date }, catalog)
    val day = rows.filter { it.date == date }.map { it.exerciseId }.distinct()
        .map(catalog::getValue)
    return recent + day.filter { it !in recent }
}

// Each set's number within its side.
fun sideNumbers(sets: List<SetRecord>): List<Int> {
    val counts = mutableMapOf<Side?, Int>()
    return sets.map { s -> (counts.getOrDefault(s.side, 0) + 1).also { counts[s.side] = it } }
}

class DayExercise(val exercise: Exercise, val sets: List<SetRecord>)

// The day's exercises in the order they were first recorded.
fun dayExercises(
    rows: List<SetRecord>,
    date: LocalDate,
    catalog: Map<String, Exercise>
): List<DayExercise> = rows.filter { it.date == date }.groupBy { it.exerciseId }
    .map { (id, sets) -> DayExercise(catalog.getValue(id), sets) }

// The sets of the latest day before date: what the exercise was last time.
fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: LocalDate): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val last = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == last }
}
