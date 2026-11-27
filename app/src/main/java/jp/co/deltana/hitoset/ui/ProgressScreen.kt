package jp.co.deltana.hitoset.ui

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
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.DayPoint
import jp.co.deltana.hitoset.model.DayStat
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Metric
import jp.co.deltana.hitoset.model.Progress
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.estimateOneRepMax
import jp.co.deltana.hitoset.model.progress
import jp.co.deltana.hitoset.model.summary
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.weightText
import kotlin.math.abs

private val ChartHeight = 180.dp
private val ChartPadding = 8.dp
private const val MAX_MARKED_POINTS = 40

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    ex: Exercise,
    rows: List<SetRecord>,
    modifier: Modifier = Modifier,
    defaultUnit: WeightUnit = WeightUnit.KG
) {
    var side by rememberSaveable(ex.id, stateSaver = nullableEnumSaver<Side>()) {
        mutableStateOf(if (ex.unilateral) Side.LEFT else null)
    }
    val progress = remember(ex, rows, side, defaultUnit) { progress(rows, ex, side, defaultUnit) }
    LazyColumn(
        modifier.testTag("progress"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        side?.let { current ->
            item { SideSelector(current, { side = it }, Modifier.fillMaxWidth()) }
        }
        if (progress.days.isEmpty()) item { Text(stringResource(R.string.no_records_yet)) }
        progress.best?.let { best ->
            item { BestSummary(progress, best) }
        }
        if (progress.points.size >= 2) {
            item { ProgressChart(progress.metric, progress.points) }
        } else if (progress.days.isNotEmpty()) {
            item {
                Text(
                    stringResource(R.string.chart_needs_two_days),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (progress.days.isNotEmpty()) {
            item {
                Text(
                    pluralStringResource(
                        R.plurals.days_recorded,
                        progress.days.size,
                        progress.days.size
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
            }
        }
        items(progress.days.asReversed(), key = { it.date.toString() }) { day ->
            DayHistoryCard(ex, day)
        }
    }
}

@Composable
private fun BestSummary(progress: Progress, best: DayPoint) {
    Text(
        stringResource(R.string.best_title, stringResource(progress.metric.label)),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.semantics { heading() }
    )
    Text(
        best.text.str(),
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold
    )
    Text(
        dateText(best.date),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (progress.metric == Metric.MAX_WEIGHT) {
        val estimate = remember(progress) {
            estimateOneRepMax(progress.days.flatMap { it.sets }, progress.displayUnit)
        }
        estimate?.let { est ->
            // Rounded down to 0.1 unit: an estimate should not look exact.
            val roundedDownMilli = est.milli / 100 * 100
            val reps = est.set.reps ?: 0
            Text(
                pluralStringResource(
                    R.plurals.estimated_max,
                    reps,
                    weightText(roundedDownMilli),
                    stringResource(est.unit.label),
                    dateText(est.set.date),
                    weightText(est.set.weightMilli!!),
                    stringResource(est.set.weightUnit!!.label),
                    reps
                ),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun DayHistoryCard(exercise: Exercise, day: DayStat) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(dateText(day.date), style = MaterialTheme.typography.labelLarge)
            day.sets.forEach { set ->
                val warmupSuffix = if (set.warmup) stringResource(R.string.warmup_suffix) else ""
                Text(set.summary(exercise.kind).str() + warmupSuffix)
            }
        }
    }
}

// One series, so no legend: the heading names it. Tap picks a day; the list below is the table view.
@Composable
fun ProgressChart(metric: Metric, points: List<DayPoint>, modifier: Modifier = Modifier) {
    val values = points.map { it.value }
    val epochDays = points.map { it.date.toEpochDay() }
    val lowPoint = points.minBy { it.value }
    val highPoint = points.maxBy { it.value }
    val low = lowPoint.value
    val high = highPoint.value
    var picked by remember(points) { mutableIntStateOf(points.lastIndex) }
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val surfaceColor = MaterialTheme.colorScheme.surface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    // Dates are placed by calendar distance, so a long break shows as a gap.
    val daySpan = (epochDays.last() - epochDays.first()).coerceAtLeast(1)
    fun xForIndex(index: Int, width: Float, pad: Float) =
        pad + (width - 2 * pad) * (epochDays[index] - epochDays.first()) / daySpan

    val label = stringResource(metric.label)
    val description = stringResource(
        R.string.chart_description,
        label,
        pluralStringResource(R.plurals.count_days, points.size, points.size),
        points.first().text.str(),
        points.last().text.str(),
        highPoint.text.str()
    )
    Column(modifier.fillMaxWidth().semantics { contentDescription = description }) {
        Text(
            stringResource(R.string.chart_title, label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            stringResource(
                R.string.day_summary,
                dateText(points[picked].date),
                points[picked].text.str()
            ),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        // The dates sit in the plot's own column, so each lines up with its end of the line.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(
                Modifier.height(ChartHeight).padding(end = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    highPoint.text.str(),
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedColor
                )
                if (low != high) {
                    Text(
                        lowPoint.text.str(),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(
                    Modifier.fillMaxWidth().height(ChartHeight).testTag("chart")
                        .pointerInput(points) {
                            detectTapGestures { tap ->
                                val pad = ChartPadding.toPx()
                                picked = points.indices.minBy {
                                    abs(xForIndex(it, size.width.toFloat(), pad) - tap.x)
                                }
                            }
                        }
                ) {
                    val pad = ChartPadding.toPx()
                    fun yForValue(value: Long) = if (high == low) {
                        size.height / 2
                    } else {
                        pad + (size.height - 2 * pad) * (high - value) / (high - low)
                    }
                    listOf(pad, size.height / 2, size.height - pad).forEach { y ->
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    val coordinates = points.indices.map { i ->
                        Offset(xForIndex(i, size.width, pad), yForValue(values[i]))
                    }
                    val pickedOffset = coordinates[picked]
                    drawLine(
                        gridColor,
                        Offset(pickedOffset.x, 0f),
                        Offset(pickedOffset.x, size.height),
                        1.dp.toPx()
                    )
                    drawPath(
                        Path().apply {
                            moveTo(coordinates[0].x, coordinates[0].y)
                            coordinates.drop(1).forEach { lineTo(it.x, it.y) }
                        },
                        lineColor,
                        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Markers crowd into a band past a few dozen days; the line alone reads better then.
                    if (points.size <= MAX_MARKED_POINTS) {
                        coordinates.forEach { offset ->
                            drawCircle(surfaceColor, 6.dp.toPx(), offset)
                            drawCircle(lineColor, 4.dp.toPx(), offset)
                        }
                    }
                    drawCircle(surfaceColor, 8.dp.toPx(), pickedOffset)
                    drawCircle(lineColor, 6.dp.toPx(), pickedOffset)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        dateText(points.first().date),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                    Text(
                        dateText(points.last().date),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                }
            }
        }
    }
}
