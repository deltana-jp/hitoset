package jp.aebash.workout

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

// What one day of an exercise is measured by. Warm-up sets never count toward it.
enum class Metric(@param:StringRes val label: Int) {
    MAX_WEIGHT(R.string.metric_max_weight),
    MAX_REPS(R.string.metric_max_reps),
    LONGEST_DURATION(R.string.metric_longest_duration),
    TOTAL_DURATION(R.string.metric_total_duration)
}
fun Metric.text(value: Long): UiText = when (this) {
    Metric.MAX_WEIGHT -> text(R.string.weight_kg, kgText(value))
    Metric.MAX_REPS -> text(R.string.reps_count, value.toInt())
    else -> durationText(value)
}

// value is null on a day with nothing to measure, e.g. only warm-ups or no weight entered.
data class DayStat(val date: LocalDate, val sets: List<SetRecord>, val value: Long?)
class Progress(val metric: Metric, val days: List<DayStat>) {
    val points = days.filter { it.value != null }

    // The first day the best value was reached.
    val best = points.maxByOrNull { it.value!! }
}

// days are oldest first.
fun progress(rows: List<SetRecord>, ex: Exercise, side: Side? = null): Progress {
    val sets = rows.filter { it.exerciseId == ex.id && it.side == side }
    // The exercise's kind decides, not single sets: one weighted set must not hide every bodyweight day.
    val metric = when (ex.kind) {
        Kind.TIME -> Metric.LONGEST_DURATION
        Kind.CARDIO -> Metric.TOTAL_DURATION
        Kind.WEIGHT -> Metric.MAX_WEIGHT
        Kind.BODYWEIGHT -> Metric.MAX_REPS
    }
    return Progress(
        metric,
        sets.groupBy { it.date }.toSortedMap().map { (date, list) ->
            val work = list.filter { !it.warmup }
            DayStat(
                date,
                list,
                when (metric) {
                    Metric.MAX_WEIGHT -> work.mapNotNull { it.weightGrams }.maxOrNull()

                    Metric.MAX_REPS -> work.mapNotNull { it.reps?.toLong() }.maxOrNull()

                    Metric.LONGEST_DURATION -> work.mapNotNull { it.seconds?.toLong() }.maxOrNull()

                    Metric.TOTAL_DURATION -> work.mapNotNull {
                        it.seconds?.toLong()
                    }.takeIf { it.isNotEmpty() }?.sum()
                }
            )
        }
    )
}

// Epley estimate in grams, with the set it comes from. Limited to 12 reps, beyond which the formula overstates;
// a single is the lift itself. Only meaningful where the entered weight is the whole load, i.e. Metric.MAX_WEIGHT:
// added weight on a bodyweight exercise leaves out the body.
fun estimateOneRepMax(sets: List<SetRecord>): Pair<Long, SetRecord>? =
    sets.filter { !it.warmup && it.weightGrams != null && (it.reps ?: 0) in 1..12 }
        .map {
            (if (it.reps == 1) it.weightGrams!! else it.weightGrams!! * (30 + it.reps!!) / 30) to
                it
        }
        .maxByOrNull { it.first }

// The progress of one exercise, a page of its own: its best, a chart once there are two days, then every day.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressContent(ex: Exercise, rows: List<SetRecord>, modifier: Modifier = Modifier) {
    var side by rememberSaveable(ex.id) { mutableStateOf(if (ex.unilateral) Side.LEFT else null) }
    val p = remember(ex, rows, side) { progress(rows, ex, side) }
    LazyColumn(
        modifier.testTag("progress"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        side?.let { current ->
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Side.entries.forEachIndexed { i, s ->
                        SegmentedButton(
                            selected = current == s,
                            onClick = { side = s },
                            shape = SegmentedButtonDefaults.itemShape(i, Side.entries.size)
                        ) { Text(stringResource(s.label)) }
                    }
                }
            }
        }
        if (p.days.isEmpty()) item { Text(stringResource(R.string.no_records_yet)) }
        p.best?.let { best ->
            item {
                Text(
                    stringResource(R.string.best_title, stringResource(p.metric.label)),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    p.metric.text(best.value!!).str(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    dateText(best.date),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (p.metric == Metric.MAX_WEIGHT) {
                    estimateOneRepMax(p.days.flatMap { it.sets })?.let { (grams, set) ->
                        // Rounded down to 0.1 kg: an estimate should not look exact.
                        Text(
                            stringResource(
                                R.string.estimated_max,
                                kgText(grams / 100 * 100),
                                dateText(set.date),
                                kgText(set.weightGrams!!),
                                set.reps ?: 0
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
        if (p.points.size >= 2) {
            item { ProgressChart(p.metric, p.points) }
        } else if (p.days.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.chart_needs_two_days),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (p.days.isNotEmpty()) {
            item {
                Text(
                    pluralStringResource(R.plurals.days_recorded, p.days.size, p.days.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
            }
        }
        items(p.days.asReversed(), key = { it.date.toString() }) { day ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(dateText(day.date), style = MaterialTheme.typography.labelLarge)
                    day.sets.forEach {
                        Text(
                            it.summary(ex.kind).str() +
                                if (it.warmup) stringResource(R.string.warmup_suffix) else ""
                        )
                    }
                }
            }
        }
    }
}

// One series, so no legend: the heading names it. Tap picks a day; the list below is the table view.
@Composable fun ProgressChart(metric: Metric, points: List<DayStat>) {
    val values = points.map { it.value!! }
    val epochDays = points.map { it.date.toEpochDay() }
    val low = values.min()
    val high = values.max()
    var picked by remember(points) { mutableIntStateOf(points.lastIndex) }
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    // Dates are placed by calendar distance, so a long break shows as a gap.
    fun x(i: Int, width: Float, pad: Float) = pad +
        (width - 2 * pad) * (epochDays[i] - epochDays.first()) /
        (epochDays.last() - epochDays.first()).coerceAtLeast(1)
    val label = stringResource(metric.label)
    val description = stringResource(
        R.string.chart_description,
        label,
        points.size,
        metric.text(values.first()).str(),
        metric.text(values.last()).str(),
        metric.text(high).str()
    )
    Column(Modifier.fillMaxWidth().semantics { contentDescription = description }) {
        Text(
            stringResource(R.string.chart_title, label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(
                R.string.day_summary,
                dateText(points[picked].date),
                metric.text(values[picked]).str()
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        // The dates sit in the plot's own column, so each lines up with its end of the line.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(
                Modifier.height(180.dp).padding(end = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    metric.text(high).str(),
                    style = MaterialTheme.typography.labelSmall,
                    color = muted
                )
                if (low != high) {
                    Text(
                        metric.text(low).str(),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(
                    Modifier.fillMaxWidth().height(180.dp).testTag("chart").pointerInput(points) {
                        detectTapGestures { tap ->
                            picked =
                                points.indices.minBy {
                                    abs(x(it, size.width.toFloat(), 8.dp.toPx()) - tap.x)
                                }
                        }
                    }
                ) {
                    val pad = 8.dp.toPx()
                    fun y(v: Long) = if (high == low) {
                        size.height / 2
                    } else {
                        pad + (size.height - 2 * pad) * (high - v) / (high - low)
                    }
                    listOf(pad, size.height / 2, size.height - pad).forEach {
                        drawLine(grid, Offset(0f, it), Offset(size.width, it), 1.dp.toPx())
                    }
                    val at = points.indices.map { Offset(x(it, size.width, pad), y(values[it])) }
                    drawLine(
                        grid,
                        Offset(at[picked].x, 0f),
                        Offset(at[picked].x, size.height),
                        1.dp.toPx()
                    )
                    drawPath(
                        Path().apply {
                            moveTo(at[0].x, at[0].y)
                            at.drop(1).forEach { lineTo(it.x, it.y) }
                        },
                        line,
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Markers crowd into a band past a few dozen days; the line alone reads better then.
                    if (points.size <= 40) {
                        at.forEach {
                            drawCircle(surface, 6.dp.toPx(), it)
                            drawCircle(line, 4.dp.toPx(), it)
                        }
                    }
                    drawCircle(surface, 8.dp.toPx(), at[picked])
                    drawCircle(line, 6.dp.toPx(), at[picked])
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        dateText(points.first().date),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
                    )
                    Text(
                        dateText(points.last().date),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted
                    )
                }
            }
        }
    }
}
