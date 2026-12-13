package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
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
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    var answered by rememberSaveable(today) { mutableIntStateOf(0) }
    var lastAnswered by rememberSaveable(today) { mutableStateOf<Long?>(null) }
    val due = remember(entries, today, lastAnswered) {
        dueQuestions(entries, today).filter { it.id != lastAnswered }
    }
    val question = due.firstOrNull()
    if (question == null) {
        Box(Modifier.fillMaxSize().padding(20.dp)) {
            EmptyPanel(
                title = if (answered > 0) "Tekrar tamamlandı" else "Tekrar sırası boş",
                detail = if (answered > 0) {
                    "Bugün $answered soru tekrar ettin."
                } else if (entries.isEmpty()) {
                    "İlk sorunu eklediğinde hemen tekrar edebilirsin."
                } else {
                    "Tekrar zamanı gelen sorular burada görünecek."
                },
                action = if (entries.isEmpty()) {
                    { Button(onClick = onAdd) { Text("Soru ekle") } }
                } else null,
            )
        }
        return
    }

    key(question.id) {
        ReviewQuestion(
            question = question,
            number = answered + 1,
            total = answered + due.size,
            notebook = notebook,
        ) { result ->
            if (notebook.review(question, result)) {
                lastAnswered = question.id
                answered++
            }
        }
    }
}

@Composable
private fun ReviewQuestion(
    question: Question,
    number: Int,
    total: Int,
    notebook: Notebook,
    onReview: suspend (ReviewResult) -> Unit,
) {
    var revealed by rememberSaveable(question.id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Soru $number / $total", style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(
                progress = { (number - 1).toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(Subject.labelFor(question.subject), color = MaterialTheme.colorScheme.primary)
                    Text(question.topic, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    if (question.prompt.isNotBlank()) {
                        Text(question.prompt, style = MaterialTheme.typography.bodyLarge)
                    }
                    question.photoName?.let { QuestionPhoto(notebook.photos.saved(it)) }
                }
            }
            if (revealed) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Doğru cevap", style = MaterialTheme.typography.labelLarge)
                        Text(question.correctAnswer, style = MaterialTheme.typography.titleLarge)
                        if (question.originalAnswer.isNotBlank()) Text("Önceki cevabın: ${question.originalAnswer}")
                        if (question.reason.isNotBlank()) Text("Hata notu: ${question.reason}")
                    }
                }
            }
            if (failure) {
                Text("Tekrar sonucu kaydedilemedi. Yeniden dene.", color = MaterialTheme.colorScheme.error)
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (revealed) {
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
                ) { Text("Cevabı göster") }
            }
        }
    }
}
