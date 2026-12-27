package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Draft
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.FieldError
import jp.co.deltana.hitoset.model.InvalidFieldException
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Rules
import jp.co.deltana.hitoset.model.SetField
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.durationText
import jp.co.deltana.hitoset.model.recentWeights
import jp.co.deltana.hitoset.model.text
import jp.co.deltana.hitoset.model.toRecord

@Composable private fun valueText(kind: Kind, draft: Draft): String? = when (kind) {
    Kind.WEIGHT -> draft.weight.trim().takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.weight_value, it, stringResource(draft.weightUnit.label)) }

    Kind.BODYWEIGHT -> if (Rules.hasNonZeroWeight(draft.weight)) {
        stringResource(
            R.string.weight_added,
            draft.weight.trim(),
            stringResource(draft.weightUnit.label)
        )
    } else {
        stringResource(R.string.weight_bodyweight)
    }

    Kind.TIME -> draft.seconds.trim().toLongOrNull()?.let { durationText(it).str() }

    Kind.CARDIO -> draft.minutes.trim().toLongOrNull()?.let { minutes ->
        val seconds = draft.cardioSeconds.trim().toLongOrNull() ?: 0
        durationText(minutes * 60 + seconds).str()
    }
}

@Composable private fun recordLabel(side: Side?, date: LocalDate): String {
    val sideLabel = side?.let { stringResource(it.label) }
    if (date == LocalToday.current) {
        return sideLabel?.let { stringResource(R.string.record_side, it) }
            ?: stringResource(R.string.record)
    }
    if (date == LocalToday.current.minusDays(1)) {
        return sideLabel?.let { stringResource(R.string.record_side_yesterday, it) }
            ?: stringResource(R.string.record_yesterday)
    }
    val day = dateText(date)
    return sideLabel?.let { stringResource(R.string.record_side_on_date, it, day) }
        ?: stringResource(R.string.record_on_date, day)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordPanel(
    ex: Exercise,
    side: Side?,
    date: LocalDate,
    rows: List<SetRecord>,
    saved: Draft?,
    recording: Boolean,
    defaultUnit: WeightUnit = WeightUnit.KG,
    onDraftChange: (Draft) -> Unit,
    onSideChange: (Side) -> Unit,
    onRecord: (SetRecord) -> Unit
) {
    val initial = remember(rows, ex.id, side, date, defaultUnit) {
        Draft.start(rows, ex, side, date, defaultUnit)
    }
    val draft = saved ?: initial
    var editing by rememberSaveable(ex.id, side) { mutableStateOf(false) }

    Surface(
        Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                DraftValueButton(
                    text = valueText(ex.kind, draft) ?: "—",
                    onClick = { editing = true },
                    modifier = if (ex.kind.timed) Modifier else Modifier.padding(end = 8.dp)
                )
                if (!ex.kind.timed) RepsStepper(draft, onDraftChange, onEdit = { editing = true })
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (side != null) SideSelector(side, onSideChange, Modifier.width(120.dp))
                Button(
                    onClick = {
                        val record = runCatching {
                            draft.form(date, side).toRecord(UUID.randomUUID().toString(), ex)
                        }.getOrNull()
                        if (record == null) editing = true else onRecord(record)
                    },
                    enabled = !recording,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                ) { Text(recordLabel(side, date), textAlign = TextAlign.Center) }
            }
        }
    }
    if (editing) {
        ValuesSheet(
            exercise = ex,
            side = side,
            date = date,
            initialDraft = draft,
            rows = rows,
            onApply = {
                onDraftChange(it)
                editing = false
            },
            onDismiss = { editing = false }
        )
    }
}

@Composable
private fun DraftValueButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val changeLabel = stringResource(R.string.change_values)
    val shape = RoundedCornerShape(8.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.heightIn(min = 48.dp)
            .clip(shape)
            .clickable(onClickLabel = changeLabel, role = Role.Button, onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                painterResource(R.drawable.ic_edit),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private const val VALIDATION_PLACEHOLDER_ID = "validation-check"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ValuesSheet(
    exercise: Exercise,
    side: Side?,
    date: LocalDate,
    initialDraft: Draft,
    rows: List<SetRecord>,
    onApply: (Draft) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(initialDraft) }
    var error by remember { mutableStateOf<FieldError?>(null) }
    val weights = remember(rows, exercise, date, draft.weightUnit) {
        val limit = if (exercise.kind == Kind.BODYWEIGHT) 3 else 4
        recentWeights(rows, exercise, date, draft.weightUnit, limit)
    }

    fun applyIfValid() {
        try {
            draft.form(date, side).toRecord(VALIDATION_PLACEHOLDER_ID, exercise)
            onApply(draft)
        } catch (e: InvalidFieldException) {
            error = FieldError(e.field, e.text)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val title = side?.let {
                stringResource(R.string.side_set_count, exercise.label(), stringResource(it.label))
            } ?: exercise.label()
            // Beside the title, so the keyboard never covers it.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() }
                )
                Button(onClick = ::applyIfValid, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.apply))
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SetValueFields(
                    kind = exercise.kind,
                    values = draft,
                    onChange = {
                        draft = it
                        error = null
                    },
                    error = { field -> error?.textFor(field) },
                    recentWeights = weights
                )
                error?.textFor(SetField.OTHER)?.let {
                    Text(it.str(), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun RepsStepper(draft: Draft, onDraftChange: (Draft) -> Unit, onEdit: () -> Unit) {
    val reps = draft.reps.trim().toIntOrNull()
    val label = stringResource(R.string.reps_label)
    val changeLabel = stringResource(R.string.change_reps)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButtonText(
            text = "−",
            description = stringResource(R.string.decrease_value, label, "1"),
            enabled = reps != null && reps > 1
        ) {
            if (reps != null && reps > 1) onDraftChange(draft.copy(reps = (reps - 1).toString()))
        }
        Row(
            Modifier.heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = changeLabel, role = Role.Button, onClick = onEdit)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                reps?.toString() ?: "—",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { contentDescription = "$label ${reps ?: ""}" }
            )
            Text(stringResource(R.string.unit_reps), modifier = Modifier.padding(start = 12.dp))
        }
        OutlinedIconButtonText(
            text = "+",
            description = stringResource(R.string.increase_value, label, "1"),
            enabled = reps == null || reps < Rules.MAX_REPS
        ) { onDraftChange(draft.copy(reps = ((reps ?: 0) + 1).toString())) }
    }
}

private const val DISABLED_OUTLINE_ALPHA = 0.38f

@Composable private fun OutlinedIconButtonText(
    text: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val borderColor = MaterialTheme.colorScheme.outline.let {
        if (enabled) it else it.copy(alpha = DISABLED_OUTLINE_ALPHA)
    }
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.semantics { contentDescription = description }
    ) { Text(text, style = MaterialTheme.typography.titleLarge) }
}
