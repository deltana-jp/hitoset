package jp.aebash.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

// The recent exercises leave out the day's own sets, so recording never reorders them; the day's other exercises follow.
fun recordChoices(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate
): List<Exercise> {
    val recent = recentExercises(rows.filter { it.date != date }, catalog)
    val day = rows.filter {
        it.date == date
    }.map { it.exerciseId }.distinct().map(catalog::getValue)
    return recent + day.filter { it !in recent }
}

// Each set's number within its side.
fun sideNumbers(sets: List<SetRecord>): List<Int> {
    val counts = mutableMapOf<Side?, Int>()
    return sets.map { s -> (counts.getOrDefault(s.side, 0) + 1).also { counts[s.side] = it } }
}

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
    val ex = selectedId?.let(catalog::get)
    val side = ex?.let { if (it.unilateral) vm.sides[it.id] ?: Side.LEFT else null }
    val sets = ex?.let { e -> dayRows.filter { it.exerciseId == e.id } }.orEmpty()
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
                    if (choices.isNotEmpty()) {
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
            if (!vm.recentCollapsed && choices.isNotEmpty()) {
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
                        referenceSets(
                            rows.filter { it.side == side },
                            ex.id,
                            date
                        ),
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
        if (ex != null) RecordDock(vm, ex, side, date, rows)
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
            val progressLabel = stringResource(R.string.view_exercise_progress, ex.label())
            TextButton(
                onClick = { onProgress(ex.id) },
                modifier = Modifier.semantics { contentDescription = progressLabel }
            ) { Text(stringResource(R.string.progress)) }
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
                    reference.map {
                        it.summary(ex.kind).str()
                    }.joinToString(separator)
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

@Composable fun SetRow(ex: Exercise, s: SetRecord, number: Int, onEdit: ((SetRecord) -> Unit)?) {
    val numberLabel = stringResource(R.string.set_number, number)
    val editLabel = stringResource(R.string.edit_set_action, ex.label(), number)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).then(
            if (onEdit != null) {
                Modifier.clickable(onClickLabel = editLabel) { onEdit(s) }
            } else {
                Modifier
            }
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        s.side?.let {
            Text(
                stringResource(it.label),
                Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Text(
            "$number",
            Modifier.width(32.dp).semantics { contentDescription = numberLabel },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            s.summary(ex.kind).str(),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (s.warmup) {
            Text(
                stringResource(R.string.warmup),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

// What the dock shows of the values besides the reps; null while a value the kind needs is missing.
@Composable private fun valueText(kind: Kind, d: Draft): String? = when (kind) {
    Kind.WEIGHT -> d.weight.trim().takeIf {
        it.isNotEmpty()
    }?.let { stringResource(R.string.weight_kg, it) }

    Kind.BODYWEIGHT -> d.weight.trim().takeIf {
        it.isNotEmpty() && it.toBigDecimalOrNull()?.signum() != 0
    }
        ?.let { stringResource(R.string.weight_added, it) }
        ?: stringResource(R.string.weight_bodyweight)

    Kind.TIME -> d.seconds.trim().toLongOrNull()?.let { durationText(it).str() }

    Kind.CARDIO -> d.minutes.trim().toLongOrNull()?.let { m ->
        durationText(m * 60 + (d.cardioSeconds.trim().toLongOrNull() ?: 0)).str()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordDock(
    vm: WorkoutViewModel,
    ex: Exercise,
    side: Side?,
    date: LocalDate,
    rows: List<SetRecord>
) {
    val key = ex.id to side
    val initial = remember(rows, key) { Draft.start(rows, ex, side) }
    val draft = vm.drafts[key] ?: initial
    fun update(d: Draft) {
        vm.drafts[key] = d
    }
    var editing by rememberSaveable(key) { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val shown = valueText(ex.kind, draft)
                val changeLabel = stringResource(R.string.change_values)
                Surface(
                    onClick = { editing = true },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = changeLabel
                    }
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(shown ?: "—", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            painterResource(R.drawable.ic_edit),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!ex.kind.timed) RepsStepper(draft) { update(it) }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (side != null) {
                    SingleChoiceSegmentedButtonRow(Modifier.width(120.dp)) {
                        Side.entries.forEachIndexed { i, s ->
                            SegmentedButton(
                                selected = side == s,
                                onClick = { vm.chooseSide(ex.id, s) },
                                shape = SegmentedButtonDefaults.itemShape(i, Side.entries.size)
                            ) { Text(stringResource(s.label)) }
                        }
                    }
                }
                Button(
                    onClick = {
                        val record = runCatching {
                            draft.form(date, side).toRecord(UUID.randomUUID().toString(), ex)
                        }.getOrNull()
                        if (record == null) {
                            editing = true
                        } else {
                            update(draft)
                            vm.record(record)
                        }
                    },
                    enabled = !vm.recording,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) {
                    Text(
                        side?.let { stringResource(R.string.record_side, stringResource(it.label)) }
                            ?: stringResource(R.string.record)
                    )
                }
            }
        }
    }
    if (editing) {
        ValuesSheet(
            ex,
            side,
            date,
            draft,
            onDone = {
                update(it)
                editing = false
            },
            onDismiss = { editing = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ValuesSheet(
    ex: Exercise,
    side: Side?,
    date: LocalDate,
    start: Draft,
    onDone: (Draft) -> Unit,
    onDismiss: () -> Unit
) {
    var d by rememberSaveable { mutableStateOf(start) }
    var error by remember { mutableStateOf<Pair<SetField, String>?>(null) }
    fun err(f: SetField) = error?.takeIf { it.first == f }?.second
    val resources = LocalContext.current.resources
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val name =
                side?.let {
                    stringResource(R.string.side_set_count, ex.label(), stringResource(it.label))
                }
                    ?: ex.label()
            fun apply() {
                try {
                    d.form(date, side).toRecord("check", ex)
                    onDone(d)
                } catch (e: InvalidFieldException) {
                    error = e.field to e.text.resolve(resources)
                }
            }
            // Beside the title, so the keyboard never covers it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.values_title, name),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                Button(onClick = ::apply, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.apply))
                }
            }
            when (ex.kind) {
                Kind.WEIGHT -> {
                    NumberInput(
                        stringResource(R.string.weight_label),
                        d.weight,
                        { d = d.copy(weight = it) },
                        BigDecimal("2.5"),
                        true,
                        err(SetField.WEIGHT)
                    )
                    NumberInput(
                        stringResource(R.string.reps_label),
                        d.reps,
                        { d = d.copy(reps = it) },
                        BigDecimal.ONE,
                        false,
                        err(SetField.REPS)
                    )
                }

                Kind.BODYWEIGHT -> {
                    NumberInput(
                        stringResource(R.string.reps_label),
                        d.reps,
                        { d = d.copy(reps = it) },
                        BigDecimal.ONE,
                        false,
                        err(SetField.REPS)
                    )
                    NumberInput(
                        stringResource(R.string.added_weight_label),
                        d.weight,
                        { d = d.copy(weight = it) },
                        BigDecimal("2.5"),
                        true,
                        err(SetField.WEIGHT),
                        zeroIsEmpty = true
                    )
                }

                Kind.TIME -> NumberInput(
                    stringResource(R.string.seconds_label),
                    d.seconds,
                    { d = d.copy(seconds = it) },
                    BigDecimal(5),
                    false,
                    err(SetField.SECONDS)
                )

                Kind.CARDIO -> {
                    NumberInput(
                        stringResource(R.string.minutes_label),
                        d.minutes,
                        { d = d.copy(minutes = it) },
                        BigDecimal.ONE,
                        false,
                        err(SetField.MINUTES)
                    )
                    NumberInput(
                        stringResource(R.string.seconds_label),
                        d.cardioSeconds,
                        { d = d.copy(cardioSeconds = it) },
                        BigDecimal.ONE,
                        false,
                        err(SetField.CARDIO_SECONDS)
                    )
                }
            }
            err(SetField.OTHER)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable private fun RepsStepper(draft: Draft, update: (Draft) -> Unit) {
    val reps = draft.reps.trim().toIntOrNull()
    val label = stringResource(R.string.reps_label)
    OutlinedIconButtonText(
        "−",
        stringResource(R.string.decrease_value, label, "1"),
        reps != null && reps > 1
    ) { update(draft.copy(reps = (reps!! - 1).toString())) }
    Text(
        reps?.toString() ?: "—",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 12.dp).semantics {
            contentDescription = "$label ${reps ?: ""}"
        }
    )
    Text(stringResource(R.string.unit_reps), modifier = Modifier.padding(end = 12.dp))
    OutlinedIconButtonText(
        "+",
        stringResource(R.string.increase_value, label, "1"),
        reps == null || reps < 10000
    ) { update(draft.copy(reps = ((reps ?: 0) + 1).toString())) }
}

@Composable private fun OutlinedIconButtonText(
    text: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { contentDescription = description }
    ) { Text(text, style = MaterialTheme.typography.titleLarge) }
}
