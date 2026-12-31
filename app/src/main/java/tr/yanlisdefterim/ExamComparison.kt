package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

internal data class SectionChange(
    val section: ExamSection,
    val previousNet: Double,
    val latestNet: Double,
    val answers: ExamAnswers,
) {
    val blank get() = section.questions - answers.correct - answers.wrong
    val changeLabel: String get() {
        val delta = latestNet - previousNet
        return when {
            abs(delta) < 0.005 -> "Değişmedi"
            delta > 0 -> "+${formatNet(delta)} net"
            else -> "${formatNet(delta)} net"
        }
    }
}

internal fun sectionChanges(series: List<ExamResult>): List<SectionChange> {
    val latest = series.lastOrNull() ?: return emptyList()
    val previous = series.getOrNull(series.lastIndex - 1) ?: return emptyList()
    if (previous.template != latest.template) return emptyList()
    val divisor = latest.template.penaltyDivisor
    return latest.template.sections.mapIndexed { index, section ->
        val answers = latest.answers[index]
        SectionChange(section, previous.answers[index].net(divisor), answers.net(divisor), answers)
    }
}

@Composable
internal fun ExamComparison(series: List<ExamResult>) {
    val changes = remember(series) { sectionChanges(series) }
    if (changes.isEmpty()) return
    val latest = series.last()
    val previous = series[series.lastIndex - 1]
    var expanded by rememberSaveable(latest.id, previous.id) { mutableStateOf(false) }
    val type = MaterialTheme.typography
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Son iki deneme", Modifier.semantics { heading() }, style = type.titleMedium)
            Text("Önceki · ${previous.name} · ${LocalDate.ofEpochDay(previous.day).format(examDateFormat)}",
                style = type.bodyMedium)
            Text("Son · ${latest.name} · ${LocalDate.ofEpochDay(latest.day).format(examDateFormat)}",
                style = type.bodyMedium)
            if (expanded) {
                changes.forEach { change ->
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text("${change.section.name} · ${change.changeLabel}", style = type.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Text("Önceki ${formatNet(change.previousNet)} net · Son ${formatNet(change.latestNet)} net",
                            style = type.bodyMedium)
                        Text("${change.answers.correct} doğru · ${change.answers.wrong} yanlış · ${change.blank} boş",
                            style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (expanded) "Karşılaştırmayı gizle" else "Ders netlerini karşılaştır")
            }
        }
    }
}
