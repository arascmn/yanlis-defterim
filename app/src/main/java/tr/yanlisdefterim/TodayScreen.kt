package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("d MMMM EEEE", Locale.forLanguageTag("tr-TR"))

@Composable
fun TodayScreen(
    entries: List<Question>?,
    today: LocalDate,
    onAdd: () -> Unit,
    onCamera: () -> Unit,
    onReview: (Int) -> Unit,
    onPending: () -> Unit,
    saves: Long?,
    onAppearance: () -> Unit,
    resumeReview: (() -> Unit)? = null,
    onStudy: (() -> Unit)? = null,
    credits: Long = 0,
    hasPhotoDraft: Boolean = false,
    onSelfTest: (() -> Unit)? = null,
    reviews: List<ReviewEvent> = emptyList(),
    onRetry: ((List<Question>) -> Unit)? = null,
    reviewBusy: Boolean = false,
    reviewError: String? = null,
    remaining: Int = 0,
    practice: Boolean = false,
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    val dueCount = remember(entries, today) { entries.count { it.isDue(today.toEpochDay()) } }
    val week = remember(entries, reviews, today) { studyWeek(entries, reviews, today.toEpochDay()) }
    val learned = entries.count { it.hasAnswer && it.dueDay == null }
    val pending = entries.count { !it.hasAnswer }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Bugün", style = MaterialTheme.typography.headlineLarge)
            Text(today.format(dateFormat), Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
        }
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            resumeReview != null && practice -> "Prova devam ediyor"
                            resumeReview != null -> "Tekrara devam"
                            dueCount > 0 -> "Bugün $dueCount soru hazır"
                            week.dailyCounts.last() > 0 -> "Bugünkü tekrarlar bitti"
                            else -> "Bugün tekrar yok"
                        },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    NotebookSketch(Modifier.size(86.dp))
                }
                when {
                    resumeReview != null -> {
                        if (remaining > 0) Text("Bu oturumda $remaining kart kaldı.")
                        Button(onClick = resumeReview, enabled = !reviewBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Oturuma devam et")
                        }
                    }
                    dueCount > 0 -> {
                        Text("Kaç kartla başlamak istersin?", style = MaterialTheme.typography.bodyMedium)
                        ReviewChoices(dueCount, enabled = !reviewBusy, onStart = onReview)
                    }
                    entries.isEmpty() -> Text("İlk sorunu fotoğrafla ya da yazarak ekle.")
                    week.nextDay != null -> {
                        val date = LocalDate.ofEpochDay(week.nextDay)
                        val label = if (date == today.plusDays(1)) "Yarın" else date.format(dateFormat)
                        Text("$label · ${week.nextCount} kart sırada")
                    }
                    pending > 0 -> Text("Cevap eklediğin sorular tekrar sırasına girer.")
                    else -> Text("Tüm kartlarını öğrendin. Kendini Sına ile yeniden çözebilirsin.")
                }
            }
        }
        reviewError?.let { Text(it, color = colors.error) }
        QuickAddActions(onCamera, onAdd, hasPhotoDraft)
        if (onSelfTest != null || onStudy != null) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onSelfTest != null) OutlinedButton(
                    onClick = onSelfTest, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Kendini Sına") }
                if (onStudy != null) OutlinedButton(
                    onClick = onStudy, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Genel Bakış") }
            }
        }
        if (pending > 0) {
            Surface(
                onClick = onPending,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Cevap bekleyenler", style = MaterialTheme.typography.titleMedium)
                    Text("$pending soru · Cevap ekle", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (week.total > 0) {
            StudyWeekPanel(week, today, if (resumeReview == null) onRetry else null, !reviewBusy)
        }
        if (entries.isNotEmpty()) {
            Text("Defter özeti", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryCard("Kayıtlı soru", entries.size, Modifier.weight(1f))
                SummaryCard("Öğrenildi", learned, Modifier.weight(1f))
            }
        }
        saves?.let { RewardProgressCard(it, onAppearance, credits) }
        ReminderCard()
    }
}

@Composable
private fun QuickAddActions(onCamera: () -> Unit, onWrite: () -> Unit, hasPhotoDraft: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = if (hasPhotoDraft) onWrite else onCamera, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
            if (!hasPhotoDraft) CameraGlyph()
            Text(if (hasPhotoDraft) "Taslağa dön" else "Fotoğrafla ekle")
        }
        if (!hasPhotoDraft) TextButton(onClick = onWrite, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("Soru yaz")
        }
    }
}

@Composable
private fun SummaryCard(label: String, count: Int, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(count.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun LoadingPage() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
