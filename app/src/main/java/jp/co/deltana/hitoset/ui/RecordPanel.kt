package jp.co.deltana.hitoset.ui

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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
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
    val latestDraft = remember { arrayOf(draft) }
    SideEffect { latestDraft[0] = draft }
    var editing by rememberSaveable(ex.id, side) { mutableStateOf(false) }

    fun updateDraft(transform: (Draft) -> Draft) {
        val next = transform(latestDraft[0])
        latestDraft[0] = next
        onDraftChange(next)
    }

    Surface(
        Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ex.kind.timed) {
                DraftValueButton(
                    text = valueText(ex.kind, draft) ?: "—",
                    onClick = { editing = true }
                )
            } else {
                WeightStepper(
                    kind = ex.kind,
                    draft = draft,
                    updateDraft = ::updateDraft,
                    onEdit = { editing = true },
                    modifier = Modifier.fillMaxWidth()
                )
                RepsStepper(draft, ::updateDraft, Modifier.fillMaxWidth())
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (side != null) SideSelector(side, onSideChange, Modifier.width(120.dp))
                Button(
                    onClick = {
                        val record = runCatching {
                            latestDraft[0].form(date, side)
                                .toRecord(UUID.randomUUID().toString(), ex)
                        }.getOrNull()
                        if (record == null) editing = true else onRecord(record)
                    },
                    enabled = !recording,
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
            exercise = ex,
            side = side,
            date = date,
            initialDraft = latestDraft[0],
            onApply = { applied ->
                updateDraft { applied }
                editing = false
            },
            onDismiss = { editing = false }
        )
    }
}

@Composable
private fun DraftValueButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false
) {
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
            horizontalArrangement = if (singleLine) Arrangement.Center else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text,
                style = MaterialTheme.typography.titleLarge,
                textAlign = if (singleLine) TextAlign.Center else TextAlign.Unspecified,
                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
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
    onApply: (Draft) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(initialDraft) }
    var error by remember { mutableStateOf<FieldError?>(null) }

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
                    error = { field -> error?.textFor(field) }
                )
                error?.textFor(SetField.OTHER)?.let {
                    Text(it.str(), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun minimumWeight(kind: Kind, unit: WeightUnit): BigDecimal =
    if (kind == Kind.BODYWEIGHT) BigDecimal.ZERO else unit.step

private fun Draft.decreaseWeight(kind: Kind): Draft {
    val current = weight.trim().toBigDecimalOrNull()
    if (current == null || current <= minimumWeight(kind, weightUnit)) return this
    val next = current.subtract(weightUnit.step).max(BigDecimal.ZERO)
    return copy(weight = if (next.signum() == 0) "" else next.stripTrailingZeros().toPlainString())
}

private fun Draft.increaseWeight(): Draft {
    val current = weight.trim().toBigDecimalOrNull() ?: BigDecimal.ZERO
    val max = BigDecimal(weightUnit.maxUnits)
    val next = current.max(BigDecimal.ZERO).add(weightUnit.step).min(max)
    return copy(weight = next.stripTrailingZeros().toPlainString())
}

private fun Draft.decreaseReps(): Draft {
    val current = reps.trim().toIntOrNull()
    return if (current == null || current <= 1) this else copy(reps = (current - 1).toString())
}

private fun Draft.increaseReps(): Draft {
    val current = reps.trim().toIntOrNull() ?: 0
    return if (current >= Rules.MAX_REPS) this else copy(reps = (current + 1).toString())
}

@Composable
private fun WeightStepper(
    kind: Kind,
    draft: Draft,
    updateDraft: ((Draft) -> Draft) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current = draft.weight.trim().toBigDecimalOrNull()
    val step = draft.weightUnit.step
    val label = stringResource(
        if (kind == Kind.BODYWEIGHT) R.string.added_weight_label else R.string.weight_label,
        stringResource(draft.weightUnit.label)
    )
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedIconButtonText(
            text = "−",
            description = stringResource(R.string.decrease_value, label, step.toPlainString()),
            enabled = current != null && current > minimumWeight(kind, draft.weightUnit)
        ) { updateDraft { it.decreaseWeight(kind) } }
        DraftValueButton(
            text = valueText(kind, draft) ?: "—",
            onClick = onEdit,
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        OutlinedIconButtonText(
            text = "+",
            description = stringResource(R.string.increase_value, label, step.toPlainString()),
            enabled = current == null || current < BigDecimal(draft.weightUnit.maxUnits)
        ) { updateDraft { it.increaseWeight() } }
    }
}

@Composable
private fun RepsStepper(
    draft: Draft,
    updateDraft: ((Draft) -> Draft) -> Unit,
    modifier: Modifier = Modifier
) {
    val reps = draft.reps.trim().toIntOrNull()
    val label = stringResource(R.string.reps_label)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButtonText(
            text = "−",
            description = stringResource(R.string.decrease_value, label, "1"),
            enabled = reps != null && reps > 1
        ) { updateDraft { it.decreaseReps() } }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                reps?.toString() ?: "—",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 12.dp).semantics {
                    contentDescription = "$label ${reps ?: ""}"
                }
            )
            Text(stringResource(R.string.unit_reps), modifier = Modifier.padding(end = 12.dp))
        }
        OutlinedIconButtonText(
            text = "+",
            description = stringResource(R.string.increase_value, label, "1"),
            enabled = reps == null || reps < Rules.MAX_REPS
        ) { updateDraft { it.increaseReps() } }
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
