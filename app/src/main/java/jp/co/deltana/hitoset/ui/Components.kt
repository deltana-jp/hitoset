package jp.co.deltana.hitoset.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.Lang
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.UiText
import jp.co.deltana.hitoset.model.summary

@Composable @ReadOnlyComposable
fun UiText.str(): String = resolve(LocalResources.current)

@Composable @ReadOnlyComposable
fun currentLang(): Lang = Lang.of(LocalConfiguration.current.locales[0])

@Composable @ReadOnlyComposable
fun Exercise.label(): String = nameIn(currentLang())

@Composable
fun IconTextButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(onClick = onClick, modifier = modifier) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize)
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label)
    }
}

@Composable
fun ProgressButton(ex: Exercise, onProgress: (String) -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.view_exercise_progress, ex.label())
    TextButton(
        onClick = { onProgress(ex.id) },
        modifier = modifier.semantics { contentDescription = description }
    ) { Text(stringResource(R.string.progress)) }
}

@Composable fun SetRow(
    ex: Exercise,
    set: SetRecord,
    number: Int,
    onEdit: ((SetRecord) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val numberLabel = stringResource(R.string.set_number, number)
    val editLabel = stringResource(R.string.edit_set_action, ex.label(), number)
    val clickModifier = if (onEdit != null) {
        Modifier.clickable(onClickLabel = editLabel) { onEdit(set) }
    } else {
        Modifier
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).then(clickModifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        set.side?.let {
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
            set.summary(ex.kind).str(),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (set.warmup) {
            Text(
                stringResource(R.string.warmup),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

fun LazyListScope.emptyItem(@StringRes text: Int) = item {
    Text(
        stringResource(text),
        modifier = Modifier.padding(vertical = 16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
