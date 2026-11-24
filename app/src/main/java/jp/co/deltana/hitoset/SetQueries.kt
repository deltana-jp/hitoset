package jp.co.deltana.hitoset

import java.time.LocalDate

// rows here and below are in the database's order: newest day first, each day in the order its sets were added.

private fun List<SetRecord>.latestInNewestDay(): SetRecord? {
    val newestDate = firstOrNull()?.date ?: return null
    return lastOrNull { it.date == newestDate }
}

fun lastSet(
    rows: List<SetRecord>,
    exerciseId: String,
    side: Side?,
    onOrBefore: LocalDate? = null
): SetRecord? = rows.filter {
    it.exerciseId == exerciseId && it.side == side &&
        (onOrBefore == null || it.date <= onOrBefore)
}.latestInNewestDay()

// Unit follows the exercise's equipment regardless of side: the latest weighted set on or before the date.
fun lastWeightedSet(
    rows: List<SetRecord>,
    exerciseId: String,
    onOrBefore: LocalDate? = null
): SetRecord? = rows.filter {
    it.exerciseId == exerciseId && it.weightUnit != null &&
        (onOrBefore == null || it.date <= onOrBefore)
}.latestInNewestDay()

// rows are ordered date DESC, createdAt ASC, rowid ASC, so scanning each date block backwards visits the most
// recently recorded exercise first in a single O(N) pass, followed by unrecorded exercises.
fun exercisesByLastRecorded(rows: List<SetRecord>, exercises: List<Exercise>): List<Exercise> {
    val catalog = exercises.associateBy { it.id }
    val seen = HashSet<String>(exercises.size)
    val ordered = ArrayList<Exercise>(exercises.size)
    var blockStart = 0
    while (blockStart < rows.size) {
        val day = rows[blockStart].date
        var blockEnd = blockStart + 1
        while (blockEnd < rows.size && rows[blockEnd].date == day) blockEnd++
        for (i in blockEnd - 1 downTo blockStart) {
            val id = rows[i].exerciseId
            if (seen.add(id)) ordered.add(catalog.getValue(id))
        }
        blockStart = blockEnd
    }
    for (exercise in exercises) {
        if (seen.add(exercise.id)) ordered.add(exercise)
    }
    return ordered
}

// Reversing before a stable sort by date DESC puts the latest-added set of each day first.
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
    val dayExercises = rows.filter { it.date == date }
        .map { it.exerciseId }
        .distinct()
        .map(catalog::getValue)
    return recent + dayExercises.filter { it !in recent }
}

fun sideNumbers(sets: List<SetRecord>): List<Int> {
    val counts = mutableMapOf<Side?, Int>()
    return sets.map { set ->
        val nextNumber = counts.getOrDefault(set.side, 0) + 1
        counts[set.side] = nextNumber
        nextNumber
    }
}

class DayExercise(val exercise: Exercise, val sets: List<SetRecord>)

fun dayExercises(
    rows: List<SetRecord>,
    date: LocalDate,
    catalog: Map<String, Exercise>
): List<DayExercise> = rows.filter { it.date == date }
    .groupBy { it.exerciseId }
    .map { (id, sets) -> DayExercise(catalog.getValue(id), sets) }

fun referenceSets(rows: List<SetRecord>, exerciseId: String, date: LocalDate): List<SetRecord> {
    val earlier = rows.filter { it.exerciseId == exerciseId && it.date < date }
    val latestDate = earlier.maxOfOrNull { it.date } ?: return emptyList()
    return earlier.filter { it.date == latestDate }
}
