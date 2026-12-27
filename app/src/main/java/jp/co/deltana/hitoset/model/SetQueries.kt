package jp.co.deltana.hitoset.model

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

// Unit follows the exercise's equipment regardless of side: the latest weighted set on or before the date,
// or across all exercises when exerciseId is null.
fun lastWeightedSet(
    rows: List<SetRecord>,
    exerciseId: String? = null,
    onOrBefore: LocalDate? = null
): SetRecord? = rows.filter {
    (exerciseId == null || it.exerciseId == exerciseId) &&
        it.weightUnit != null &&
        (onOrBefore == null || it.date <= onOrBefore)
}.latestInNewestDay()

fun inheritedWeightUnit(
    rows: List<SetRecord>,
    exerciseId: String,
    onOrBefore: LocalDate,
    fallback: WeightUnit = WeightUnit.KG
): WeightUnit = lastWeightedSet(rows, exerciseId, onOrBefore)?.weightUnit
    ?: lastWeightedSet(rows, exerciseId)?.weightUnit
    ?: lastWeightedSet(rows)?.weightUnit
    ?: fallback

private fun newestFirst(rows: List<SetRecord>): Sequence<SetRecord> = sequence {
    var blockStart = 0
    while (blockStart < rows.size) {
        val day = rows[blockStart].date
        var blockEnd = blockStart + 1
        while (blockEnd < rows.size && rows[blockEnd].date == day) blockEnd++
        for (i in blockEnd - 1 downTo blockStart) yield(rows[i])
        blockStart = blockEnd
    }
}

fun recentWeights(
    rows: List<SetRecord>,
    exercise: Exercise,
    onOrBefore: LocalDate,
    unit: WeightUnit,
    limit: Int
): List<Pair<Long, WeightUnit>> {
    if (exercise.kind.timed) return emptyList()
    return newestFirst(rows)
        .filter { it.exerciseId == exercise.id && it.date <= onOrBefore && it.weightUnit == unit }
        .mapNotNull { it.weightMilli?.let { milli -> milli to unit } }
        .distinct()
        .take(limit)
        .toList()
}

private const val DEFAULT_RECENT_LIMIT = 6

// rows are ordered date DESC, createdAt ASC, rowid ASC, so scanning each date block backwards visits the most
// recently recorded exercise id first in a single O(N) pass.
private fun recentExerciseIds(
    rows: List<SetRecord>,
    limit: Int = Int.MAX_VALUE,
    excludeDate: LocalDate? = null
): List<String> {
    if (limit <= 0) return emptyList()
    val seen = HashSet<String>()
    val ordered = ArrayList<String>()
    var blockStart = 0
    while (blockStart < rows.size && ordered.size < limit) {
        val day = rows[blockStart].date
        var blockEnd = blockStart + 1
        while (blockEnd < rows.size && rows[blockEnd].date == day) blockEnd++
        if (day != excludeDate) {
            for (i in blockEnd - 1 downTo blockStart) {
                val id = rows[i].exerciseId
                if (seen.add(id)) {
                    ordered.add(id)
                    if (ordered.size == limit) break
                }
            }
        }
        blockStart = blockEnd
    }
    return ordered
}

// Most recently recorded exercises first, followed by unrecorded exercises in their given order.
fun exercisesByLastRecorded(rows: List<SetRecord>, exercises: List<Exercise>): List<Exercise> {
    val catalog = exercises.associateBy { it.id }
    val recordedIds = recentExerciseIds(rows)
    val recorded = recordedIds.toHashSet()
    val ordered = ArrayList<Exercise>(exercises.size)
    for (id in recordedIds) ordered.add(catalog.getValue(id))
    for (exercise in exercises) {
        if (exercise.id !in recorded) ordered.add(exercise)
    }
    return ordered
}

fun recentExercises(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    limit: Int = DEFAULT_RECENT_LIMIT
): List<Exercise> = recentExerciseIds(rows, limit).map(catalog::getValue)

// The recent exercises leave out the day's own sets, so recording never reorders them.
fun recordChoices(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate
): List<Exercise> = recentExerciseIds(rows.filter { it.date < date }, limit = DEFAULT_RECENT_LIMIT)
    .ifEmpty { recentExerciseIds(rows, limit = DEFAULT_RECENT_LIMIT, excludeDate = date) }
    .map(catalog::getValue)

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
