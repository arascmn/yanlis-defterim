package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(
    entries: List<Question>?,
    notebook: Notebook,
    today: Long,
    onAdd: () -> Unit,
    cardDesign: Reward? = null,
) {
    if (entries == null) {
        LoadingPage()
        return
    }

    var subject by rememberSaveable { mutableStateOf("") }
    var answered by rememberSaveable(today, subject) { mutableIntStateOf(0) }
    var lastAnswered by rememberSaveable(today) { mutableStateOf<Long?>(null) }
    val due = remember(entries, today, lastAnswered, subject) {
        dueQuestions(entries, today).filter { it.id != lastAnswered && (subject.isEmpty() || it.subject == subject) }
    }
    val question = due.firstOrNull()
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (entries.isNotEmpty()) {
            SubjectFilter(subject) { subject = it }
        }
        if (question == null) {
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                EmptyPanel(
                    title = if (answered > 0) "Tekrar tamamlandı" else "Kart sırası boş",
                    detail = if (answered > 0) {
                        "Bu oturumda $answered kart çalıştın."
                    } else if (entries.isEmpty()) {
                        "İlk sorunu eklediğinde burada bir tekrar kartı oluşacak."
                    } else {
                        "Tekrar zamanı gelen kartlar burada görünecek."
                    },
                    action = if (entries.isEmpty()) {
                        { Button(onClick = onAdd) { Text("Soru ekle") } }
                    } else null,
                )
            }
        } else {
            key(question.id) {
                Flashcard(
                    question = question,
                    current = answered + 1,
                    total = answered + due.size,
                    notebook = notebook,
                    cardDesign = cardDesign,
                    modifier = Modifier.weight(1f),
                ) { result ->
                    if (notebook.review(question, result)) {
                        lastAnswered = question.id
                        answered++
                    }
                }
            }
        }
    }
}

@Composable
private fun Flashcard(
    question: Question,
    current: Int,
    total: Int,
    notebook: Notebook,
    cardDesign: Reward?,
    modifier: Modifier = Modifier,
    onReview: suspend (ReviewResult) -> Unit,
) {
    var revealed by rememberSaveable(question.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    fun submit(result: ReviewResult) {
        if (busy) return
        busy = true
        failure = false
        scope.launch {
            try {
                onReview(result)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failure = true
            } finally {
                busy = false
            }
        }
    }

    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Kart $current / $total", style = MaterialTheme.typography.labelLarge)
                Text(Subject.labelFor(question.subject), style = MaterialTheme.typography.labelMedium)
            }
            LinearProgressIndicator(
                progress = { (current - 1).toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Surface(
                color = if (revealed) colors.tertiaryContainer else colors.primaryContainer,
                contentColor = if (revealed) colors.onTertiaryContainer else colors.onPrimaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Box {
                    if (cardDesign != null) {
                        val line = if (revealed) colors.onTertiaryContainer else colors.onPrimaryContainer
                        CardPaper(cardDesign, line.copy(alpha = 0.12f), Modifier.matchParentSize())
                    }
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (revealed) "Arka yüz · Cevap" else "Ön yüz · Soru",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (revealed) {
                            Text(
                                question.correctAnswer,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (question.originalAnswer.isNotBlank()) Text("Önceki cevabın: ${question.originalAnswer}")
                            if (question.reason.isNotBlank()) Text("Hata notu: ${question.reason}")
                        } else {
                            val heading = question.topic.ifBlank { question.prompt.ifBlank { question.title } }
                            Text(
                                heading,
                                style = if (question.topic.isNotBlank()) MaterialTheme.typography.headlineSmall
                                    else MaterialTheme.typography.bodyLarge,
                                fontWeight = if (question.topic.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (question.topic.isNotBlank() && question.prompt.isNotBlank()) {
                                Text(question.prompt, style = MaterialTheme.typography.bodyLarge)
                            }
                            question.photoName?.let { QuestionPhoto(notebook.photos.saved(it)) }
                        }
                    }
                }
            }
            if (failure) {
                Text("Tekrar sonucu kaydedilemedi. Yeniden dene.", color = colors.error)
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (revealed) {
                TextButton(onClick = { revealed = false }, enabled = !busy) { Text("Soruyu göster") }
                Button(
                    onClick = { submit(ReviewResult.SOLVED) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Çözdüm") }
                OutlinedButton(
                    onClick = { submit(ReviewResult.AGAIN) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Tekrar gerekli") }
            } else {
                Button(
                    onClick = { revealed = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Kartı çevir") }
            }
        }
    }
}
