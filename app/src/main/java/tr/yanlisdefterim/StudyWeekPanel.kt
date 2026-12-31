package tr.yanlisdefterim

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayLabel = DateTimeFormatter.ofPattern("d MMMM EEEE", Locale.forLanguageTag("tr-TR"))

@Composable
internal fun StudyWeekPanel(
    week: StudyWeek,
    today: LocalDate,
    onRetry: ((List<Question>) -> Unit)?,
    enabled: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Son 7 gün", Modifier.semantics { heading() }, style = type.titleMedium)
            Text("${week.activeDays} gün çalıştın · ${week.total} tekrar", style = type.bodyMedium)
            val peak = week.dailyCounts.maxOrNull()?.coerceAtLeast(1) ?: 1
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                week.dailyCounts.forEachIndexed { i, count ->
                    val day = today.minusDays(6L - i)
                    val label = day.format(dayLabel)
                    val isToday = day == today
                    Column(
                        Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$label, $count tekrar" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(count.toString(), style = type.labelMedium, color = colors.onSurfaceVariant)
                        Box(Modifier.width(16.dp).height((3f + 48f * count / peak).dp).background(
                            when {
                                count == 0 -> colors.outlineVariant
                                isToday -> colors.primary
                                else -> colors.primary.copy(alpha = 0.62f)
                            },
                            shape = MaterialTheme.shapes.small,
                        ))
                        Text(day.dayOfMonth.toString(), style = type.labelLarge,
                            color = if (isToday) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
            Text("${week.solved} çözdüm · ${week.total - week.solved} tekrar gerekli", style = type.bodyMedium)
            if (week.retry.isNotEmpty() && onRetry != null) {
                val batch = week.retry.take(5)
                OutlinedButton(
                    onClick = { onRetry(batch) }, enabled = enabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("${batch.size} zor kartla prova yap") }
                Text("Son denemende zorlandığın kartlar. Prova, tekrar tarihlerini değiştirmez.",
                    style = type.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
