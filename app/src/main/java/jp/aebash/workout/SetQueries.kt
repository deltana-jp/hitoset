package jp.aebash.workout

import java.time.LocalDate

// rows here and below are in the database's order: newest day first, each day in the order its sets were added.

fun lastSet(
    rows: List<SetRecord>,
    exerciseId: String,
    side: Side?,
    onOrBefore: LocalDate? = null
): SetRecord? {
    val sets = rows.filter {
        it.exerciseId == exerciseId && it.side == side &&
            (onOrBefore == null || it.date <= onOrBefore)
    }
    return sets.lastOrNull { it.date == sets.first().date }
}

// Unit follows the exercise's equipment regardless of side: the latest weighted set on or before the date.
fun lastWeightUnit(
    rows: List<SetRecord>,
    exerciseId: String,
    onOrBefore: LocalDate? = null
): WeightUnit? {
    val sets = rows.filter {
        it.exerciseId == exerciseId && it.weightUnit != null &&
            (onOrBefore == null || it.date <= onOrBefore)
    }
    return sets.lastOrNull { it.date == sets.first().date }?.weightUnit
}

// rows are ordered date DESC, createdAt ASC, rowid ASC, so scanning each date block backwards visits the most
// recently recorded exercise first in a single O(N) pass, followed by unrecorded exercises.
fun exercisesByLastRecorded(rows: List<SetRecord>, exercises: List<Exercise>): List<Exercise> {
    val catalog = exercises.associateBy { it.id }
    val seen = HashSet<String>(exercises.size)
    val ordered = ArrayList<Exercise>(exercises.size)
    var start = 0
    while (start < rows.size) {
        val day = rows[start].date
        var end = start + 1
        while (end < rows.size && rows[end].date == day) end++
        for (i in end - 1 downTo start) {
            val id = rows[i].exerciseId
            if (seen.add(id)) ordered.add(catalog.getValue(id))
        }
        start = end
    }
    for (e in exercises) {
        if (seen.add(e.id)) ordered.add(e)
    }
    return ordered
}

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

fun sideNumbers(sets: List<SetRecord>): List<Int> {
    val counts = mutableMapOf<Side?, Int>()
    return sets.map { s -> (counts.getOrDefault(s.side, 0) + 1).also { counts[s.side] = it } }
}

class DayExercise(val exercise: Exercise, val sets: List<SetRecord>)

fun dayExercises(
    rows: List<SetRecord>,
    date: LocalDate,
    catalog: Map<String, Exercise>
): List<DayExercise> = rows.filter { it.date == date }.groupBy { it.exerciseId }
    .map { (id, sets) -> DayExercise(catalog.getValue(id), sets) }

fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: LocalDate): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val last = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == last }
}
