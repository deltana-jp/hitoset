package jp.co.deltana.hitoset.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import jp.co.deltana.hitoset.R
import jp.co.deltana.hitoset.model.DayExercise
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.dayExercises
import jp.co.deltana.hitoset.model.sideNumbers

@Composable fun DayScreen(
    rows: List<SetRecord>,
    catalog: Map<String, Exercise>,
    date: LocalDate,
    onProgress: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val day = remember(rows, date, catalog) { dayExercises(rows, date, catalog) }
    LazyColumn(
        modifier.testTag("records"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (day.isEmpty()) emptyItem(R.string.empty_day)
        items(day, key = { it.exercise.id }) { ExerciseCard(it, onProgress) }
    }
}

@Composable private fun ExerciseCard(item: DayExercise, onProgress: (String) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.exercise.label(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                ProgressButton(item.exercise, onProgress)
            }
            Spacer(Modifier.height(4.dp))
            val numbers = sideNumbers(item.sets)
            item.sets.forEachIndexed { index, set ->
                HorizontalDivider(
                    Modifier.padding(end = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                SetRow(item.exercise, set, numbers[index], onEdit = null)
            }
        }
    }
}
