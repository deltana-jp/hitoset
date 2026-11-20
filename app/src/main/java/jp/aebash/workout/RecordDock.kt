package jp.aebash.workout

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

// What the dock shows of the values besides the reps; null while a value the kind needs is missing.
@Composable private fun valueText(kind: Kind, d: Draft): String? = when (kind) {
    Kind.WEIGHT -> d.weight.trim().takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.weight_kg, it) }

    Kind.BODYWEIGHT -> d.weight.trim().takeIf {
        it.isNotEmpty() &&
            it.toBigDecimalOrNull()?.signum() != 0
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
fun RecordDock(
    ex: Exercise,
    side: Side?,
    date: LocalDate,
    rows: List<SetRecord>,
    saved: Draft?,
    recording: Boolean,
    onDraftChange: (Draft) -> Unit,
    onSideChange: (Side) -> Unit,
    onRecord: (SetRecord) -> Unit
) {
    val initial = remember(rows, ex.id, side) { Draft.start(rows, ex, side) }
    val draft = saved ?: initial
    var editing by rememberSaveable(ex.id, side) { mutableStateOf(false) }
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
                if (!ex.kind.timed) RepsStepper(draft, onDraftChange)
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
                        if (record == null) {
                            editing = true
                        } else {
                            onDraftChange(draft)
                            onRecord(record)
                        }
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
            ex,
            side,
            date,
            draft,
            onDone = {
                onDraftChange(it)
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
    val resources = LocalResources.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val name = side?.let {
                stringResource(R.string.side_set_count, ex.label(), stringResource(it.label))
            } ?: ex.label()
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
            SetValueFields(ex.kind, d, { d = it }, ::err, secondsStep = BigDecimal(5))
            err(SetField.OTHER)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable private fun RepsStepper(draft: Draft, onDraftChange: (Draft) -> Unit) {
    val reps = draft.reps.trim().toIntOrNull()
    val label = stringResource(R.string.reps_label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedIconButtonText(
            "−",
            stringResource(R.string.decrease_value, label, "1"),
            enabled = reps != null && reps > 1
        ) { onDraftChange(draft.copy(reps = (reps!! - 1).toString())) }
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
            enabled = reps == null || reps < 10000
        ) { onDraftChange(draft.copy(reps = ((reps ?: 0) + 1).toString())) }
    }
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
