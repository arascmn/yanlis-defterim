package tr.yanlisdefterim

import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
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
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    val due = dueQuestions(entries, today.toEpochDay())
    val learned = entries.count { it.hasAnswer && it.dueDay == null }
    val pending = entries.count { !it.hasAnswer }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(today.format(dateFormat), style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text("Bugün", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        }
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)) {
                val lineColor = colors.onPrimaryContainer.copy(alpha = 0.10f)
                Canvas(Modifier.matchParentSize()) {
                    val lineSpacing = 16.dp.toPx()
                    var vertical = size.height % lineSpacing
                    while (vertical < size.height) {
                        drawLine(lineColor, Offset(size.width * 0.73f, vertical), Offset(size.width, vertical))
                        vertical += lineSpacing
                    }
                    drawLine(lineColor, Offset(size.width * 0.78f, 0f), Offset(size.width * 0.78f, size.height))
                }
                Column(
                    Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        if (due.isEmpty()) Icons.Default.Check else Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        if (due.isEmpty()) "Bugün tekrar yok" else "Bugün ${due.size} soru hazır",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (entries.isEmpty()) {
                            "İlk sorunu ekle ve kendi tekrar defterini oluştur."
                        } else if (due.isEmpty()) {
                            "Sıradaki tekrarların hazır olduğunda burada görünecek."
                        } else {
                            "Soruyu yeniden çöz, ardından cevabını kontrol et."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (resumeReview != null) {
                        Button(onClick = resumeReview, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Oturuma devam et")
                        }
                    } else if (due.isNotEmpty()) {
                        ReviewChoices(due.size, onStart = onReview)
                    }
                    if (due.isEmpty()) {
                        QuickAddActions(onCamera, onAdd, hasPhotoDraft)
                    }
                }
            }
        }
        if (due.isNotEmpty()) QuickAddActions(onCamera, onAdd, hasPhotoDraft)
        if (onSelfTest != null) {
            OutlinedButton(
                onClick = onSelfTest,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Kendini Sına") }
        }
        if (onStudy != null) {
            OutlinedButton(onClick = onStudy, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Genel Bakış")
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
        OutlinedButton(onClick = if (hasPhotoDraft) onWrite else onCamera, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Default.Add, contentDescription = null, Modifier.padding(end = 6.dp))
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
            Text(count.toString(), style = MaterialTheme.typography.headlineMedium)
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
