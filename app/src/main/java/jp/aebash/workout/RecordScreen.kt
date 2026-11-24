package jp.aebash.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable fun RecordScreen(
    vm: WorkoutViewModel,
    date: LocalDate,
    onPickOther: () -> Unit,
    onEdit: (SetRecord) -> Unit,
    onProgress: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = vm.rows
    val catalog = vm.catalog
    val choices = remember(rows, catalog, date) { recordChoices(rows, catalog, date) }
    val dayRows = remember(rows, date) { rows.filter { it.date == date } }
    val selectedId =
        vm.selected[date] ?: dayRows.lastOrNull()?.exerciseId ?: choices.firstOrNull()?.id
    val showChoices = choices.any { it.id != selectedId }
    val ex = selectedId?.let(catalog::get)
    val side = ex?.let { if (it.unilateral) vm.sides[it.id] ?: Side.LEFT else null }
    val sets = remember(dayRows, ex?.id) {
        ex?.let { e -> dayRows.filter { it.exerciseId == e.id } }.orEmpty()
    }
    val reference = remember(rows, ex?.id, side, date) {
        ex?.let { referenceSets(rows.filter { r -> r.side == side }, it.id, date) }.orEmpty()
    }
    val list = rememberLazyListState()
    // Only a new set brings the list to its end; choosing another exercise leaves the choices where they are.
    var seen by remember { mutableStateOf(ex?.id to sets.size) }
    LaunchedEffect(ex?.id, sets.size) {
        if (seen.first == ex?.id && sets.size > seen.second) {
            list.animateScrollToItem(list.layoutInfo.totalItemsCount - 1)
        }
        seen = ex?.id to sets.size
    }
    Column(modifier) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("records"), state = list) {
            item(key = "choices-head") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (showChoices) {
                        TextButton(onClick = vm::toggleRecent) {
                            Icon(
                                painterResource(
                                    if (vm.recentCollapsed) {
                                        R.drawable.ic_expand
                                    } else {
                                        R.drawable.ic_collapse
                                    }
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                            Text(stringResource(R.string.recent_exercises))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onPickOther) {
                        Icon(
                            painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.other_exercises))
                    }
                }
            }
            if (!vm.recentCollapsed && showChoices) {
                item(key = "choices") {
                    ChoiceGrid(choices, dayRows, selectedId) { vm.select(date, it) }
                }
            }
            if (ex == null) {
                item(key = "pick") {
                    Button(
                        onClick = onPickOther,
                        modifier = Modifier.fillMaxWidth().padding(
                            vertical = 16.dp
                        ).heightIn(min = 56.dp)
                    ) { Text(stringResource(R.string.picker_title)) }
                }
            } else {
                item(key = "header") {
                    ExerciseHeader(
                        ex,
                        sets,
                        reference,
                        onProgress
                    )
                }
                if (sets.isEmpty()) {
                    item(key = "none") {
                        Text(
                            stringResource(R.string.record_no_sets),
                            Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val numbers = sideNumbers(sets)
                itemsIndexed(sets, key = { _, s ->
                    s.id
                }) { i, s -> SetRow(ex, s, numbers[i], onEdit) }
            }
        }
        if (ex != null) {
            RecordDock(
                ex,
                side,
                date,
                rows,
                saved = vm.drafts[DraftKey(date, ex.id, side)],
                recording = vm.recording,
                defaultUnit = vm.defaultWeightUnit,
                onDraftChange = { vm.updateDraft(date, ex.id, side, it) },
                onSideChange = { vm.chooseSide(ex.id, it) },
                onRecord = vm::record
            )
        }
    }
}

@Composable private fun ChoiceGrid(
    choices: List<Exercise>,
    dayRows: List<SetRecord>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val counts = remember(dayRows) { dayRows.groupingBy { it.exerciseId }.eachCount() }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        choices.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { e ->
                    val selected = e.id == selectedId
                    val count = counts[e.id] ?: 0
                    Surface(
                        selected = selected,
                        onClick = { onSelect(e.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (selected) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        )
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                e.label(),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (count == 0) {
                                    stringResource(R.string.record_no_sets_short)
                                } else {
                                    pluralStringResource(R.plurals.set_count, count, count)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun ExerciseHeader(
    ex: Exercise,
    sets: List<SetRecord>,
    reference: List<SetRecord>,
    onProgress: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ex.label(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            ProgressButton(ex, onProgress)
        }
        val count = if (ex.unilateral) {
            Side.entries.map { s ->
                val n = sets.count { it.side == s }
                stringResource(
                    R.string.side_set_count,
                    stringResource(s.label),
                    pluralStringResource(R.plurals.set_count, n, n)
                )
            }.joinToString(stringResource(R.string.summary_separator))
        } else {
            pluralStringResource(R.plurals.set_count, sets.size, sets.size)
        }
        Text(count, style = MaterialTheme.typography.bodyMedium)
        if (reference.isNotEmpty()) {
            val separator = stringResource(R.string.list_separator)
            Text(
                stringResource(
                    R.string.reference_sets,
                    dateText(reference.first().date),
                    reference.map { it.summary(ex.kind).str() }.joinToString(separator)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(
            Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}
