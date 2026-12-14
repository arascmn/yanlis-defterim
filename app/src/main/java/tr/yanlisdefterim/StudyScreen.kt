package tr.yanlisdefterim

import android.content.Intent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val historyDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("tr-TR"))
private const val PRACTICE_LIMIT = 10

@Composable
fun StudyScreen(
    entries: List<Question>?,
    reviews: List<ReviewEvent>,
    today: Long,
    onOpen: (Long) -> Unit,
    onPractice: (List<Question>) -> Unit,
    resumeReview: (() -> Unit)?,
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    var subject by rememberSaveable { mutableStateOf("") }
    var showTeacherList by rememberSaveable { mutableStateOf(false) }
    var previewTeacherList by rememberSaveable { mutableStateOf(false) }
    var noteIds by rememberSaveable { mutableStateOf(arrayListOf<Long>()) }
    var mixedTopics by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val context = LocalContext.current
    val dailyPlan = remember(entries, reviews, today) { dailyStudyPlan(entries, reviews, today) }
    val cards = entries.filter { subject.isEmpty() || it.subject == subject }
    val answered = cards.filter(Question::hasAnswer)
    val byId = cards.associateBy(Question::id)
    val history = reviews.filter { it.questionId in byId }
    val misses = recentMistakes(history, today)
    val topics = topicProgress(cards, misses, today)
    val difficult = topics.flatMap(TopicProgress::difficult).sortedByDescending { misses[it.id] }
    val mathTopics = topics.filter { it.subject == Subject.MATEMATIK.name &&
        it.cards.any { card -> card.hasAnswer && card.topic.isNotBlank() } }
    val mixed = mixedPractice(mathTopics.filter { it.key in mixedTopics })
    val laterSuccesses = laterSuccessesThisWeek(history, today)
    val askTeacher = (difficult + cards.filterNot(Question::hasAnswer)).take(20)
    val practice = answered.sortedWith(
        compareByDescending<Question> { misses.getOrDefault(it.id, 0) }.thenByDescending(Question::id),
    ).take(PRACTICE_LIMIT)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DailyStudyPlanCard(dailyPlan, onOpen, onPractice, resumeReview)
        }
        item {
            SubjectFilter(subject) { subject = it }
        }
        if (cards.isEmpty()) {
            item { EmptyPanel("Bu derste soru yok", "Soru eklediğinde çalışma özetin burada görünecek.") }
            return@LazyColumn
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudyHeading("Ders özeti")
                Text("${cards.size} kayıtlı soru · ${answered.count { it.dueDay == null }} öğrenildi")
                Text("${dueQuestions(cards, today).size} tekrar hazır · ${cards.size - answered.size} cevap bekliyor")
                StudyHeading("Son 7 gün")
                Text("$laterSuccesses soru daha sonraki bir günde çözüldü.")
                Text("${topics.count { it.difficult.isNotEmpty() }} konu son 30 günde yeniden zorladı.")
            }
        }
        if (practice.isNotEmpty() || resumeReview != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudyHeading("Sınav provası")
                    Text("Cevaplı kartları çalış. Normal tekrar tarihlerin aynı kalır.")
                    Button(
                        onClick = resumeReview ?: { onPractice(practice) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (resumeReview != null) "Oturuma devam et" else "${practice.size} kartla prova yap") }
                }
            }
        }
        item { StudyHeading("Konu durumu") }
        items(topics, key = { it.key }) { topic ->
            ListItem(
                headlineContent = { Text(topic.label) },
                supportingContent = {
                    Column {
                        Text(Subject.labelFor(topic.subject))
                        Text("${topic.unanswered} cevap bekliyor · ${topic.due} tekrar hazır · ${topic.difficult.size} yeniden zorladı")
                    }
                },
            )
        }
        if (mathTopics.size >= 2) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudyHeading("Karışık matematik provası")
                    Text("En az iki konu seç. Tekrar tarihlerin aynı kalır.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        mathTopics.forEach { topic ->
                            FilterChip(
                                selected = topic.key in mixedTopics,
                                onClick = {
                                    mixedTopics = ArrayList(
                                        if (topic.key in mixedTopics) mixedTopics - topic.key else mixedTopics + topic.key,
                                    )
                                },
                                label = { Text(topic.label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onPractice(mixed) },
                        enabled = mixed.isNotEmpty() && resumeReview == null,
                    ) { Text(if (mixed.isEmpty()) "Karışık prova başlat" else "${mixed.size} kartla karışık prova") }
                }
            }
        }
        if (difficult.isNotEmpty()) {
            item {
                StudyHeading("Zayıf konular")
                Button(
                    onClick = { onPractice(difficult.take(PRACTICE_LIMIT)) },
                    enabled = resumeReview == null,
                ) { Text("Zorlandığım kartları çalış") }
            }
            items(difficult.take(5), key = { "difficult-${it.id}" }) { card ->
                TextButton(onClick = { onOpen(card.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${card.title} · ${misses[card.id]} kez tekrar gerekli")
                }
            }
        }
        if (askTeacher.isNotEmpty()) {
            item {
                TextButton(onClick = {
                    noteIds = arrayListOf()
                    showTeacherList = true
                }) {
                    Text("Öğretmene sorulacaklar (${askTeacher.size})")
                }
            }
        }
        item { StudyHeading("Son tekrarlar") }
        if (history.isEmpty()) {
            item { Text("Bu güncellemeden sonraki değerlendirmeler burada birikir.") }
        }
        items(history.take(15), key = { it.key }) { review ->
            val card = byId.getValue(review.questionId)
            ListItem(
                headlineContent = { Text(card.title) },
                supportingContent = {
                    val result = if (review.result == ReviewResult.SOLVED.name) "Çözdüm" else "Tekrar gerekli"
                    Text("${LocalDate.ofEpochDay(review.day).format(historyDate)} · $result")
                },
            )
        }
    }
    if (showTeacherList && askTeacher.isNotEmpty()) {
        val list = askTeacher.joinToString("\n") { card ->
            val label = "${Subject.labelFor(card.subject)} · ${card.topic.ifBlank { "Konu eklenmemiş" }}"
            val note = if (card.id in noteIds) card.shareableNote() else ""
            if (note.isBlank()) "• $label" else "• $label\n  $note"
        }
        val shareText = "Öğretmenime sormak istediğim sorular\n$list"
        val close = {
            showTeacherList = false
            previewTeacherList = false
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(if (previewTeacherList) "Paylaşım önizlemesi" else "Öğretmene sorulacaklar") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (previewTeacherList) {
                        Text(shareText)
                    } else {
                        Text("Ders ve konu başlıkları paylaşılır. Paylaşmak istediğin notları seç.")
                        askTeacher.forEach { card ->
                            val label = "${Subject.labelFor(card.subject)} · ${card.topic.ifBlank { "Konu eklenmemiş" }}"
                            val note = card.shareableNote()
                            if (note.isBlank()) Text(label) else Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                    value = card.id in noteIds,
                                    role = Role.Checkbox,
                                    onValueChange = { include ->
                                        noteIds = ArrayList(if (include) noteIds + card.id else noteIds - card.id)
                                    },
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(card.id in noteIds, onCheckedChange = null)
                                Column {
                                    Text(label)
                                    Text(note, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (previewTeacherList) {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(share, "Soru listesini paylaş"))
                    } else previewTeacherList = true
                }) { Text(if (previewTeacherList) "Paylaş" else "Önizle") }
            },
            dismissButton = {
                TextButton(onClick = { if (previewTeacherList) previewTeacherList = false else close() }) {
                    Text(if (previewTeacherList) "Geri" else "Kapat")
                }
            },
        )
    }
}

@Composable
private fun DailyStudyPlanCard(
    plan: List<DailyStudyBlock>,
    onOpen: (Long) -> Unit,
    onPractice: (List<Question>) -> Unit,
    resumeReview: (() -> Unit)?,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudyHeading("Bugünün çalışma planı")
            if (plan.isEmpty()) {
                Text("İlk yanlış sorunu kaydettiğinde burada sana özel bir plan oluşacak.")
            } else {
                Text("Yaklaşık ${plan.sumOf(DailyStudyBlock::minutes)} dakika")
                Text("Konular, kayıtlı yanlışların ve son 30 gündeki tekrar sonuçlarına göre sıralanır.")
                if (resumeReview != null) {
                    Button(onClick = resumeReview) { Text("Oturuma devam et") }
                }
                plan.forEachIndexed { index, block ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StudyHeading("${index + 1}. ${block.topic.label}")
                        Text("${Subject.labelFor(block.topic.subject)} · yaklaşık ${block.minutes} dk")
                        Text("${block.topic.cards.size} kayıtlı yanlış · son 30 günde ${block.recentMisses} zorlanma")
                        if (block.cards.isEmpty()) {
                            Text("Önce bir soruyu çöz ve doğru cevabını ekle.")
                            OutlinedButton(onClick = { onOpen(block.topic.cards.first().id) }) {
                                Text("Cevap ekle")
                            }
                        } else {
                            Text("${block.cards.size} kartı yeniden çöz. Son 2 dakikada neyi farklı yapacağını not et.")
                            block.focus?.let { focus ->
                                Text(when (focus) {
                                    MistakeType.CONCEPT -> "Başlamadan önce kullanacağın kuralı kendi cümlenle açıkla."
                                    MistakeType.READING -> "Soruda verilenleri ve isteneni ayrı ayrı işaretle."
                                    MistakeType.CALCULATION -> "Çözümden sonra işlemleri bir kez kontrol et."
                                    MistakeType.TIME -> "Her karta ayırdığın süreyi not et. Takıldığın adımı belirle."
                                    MistakeType.GUESS -> "Cevabı seçmeden önce nedenini bir cümleyle açıkla."
                                })
                            }
                            OutlinedButton(
                                onClick = { onPractice(block.cards) },
                                enabled = resumeReview == null,
                            ) {
                                val label = if (block.topic.cards.first().topic.isBlank()) {
                                    "${Subject.labelFor(block.topic.subject)} sorularını çalış"
                                } else {
                                    "${block.topic.label} konusunu çalış"
                                }
                                Text(label)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Question.shareableNote(): String =
    listOf(reason, nextStep).filter(String::isNotBlank).joinToString(" · ").trim().take(240)

@Composable
private fun StudyHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
