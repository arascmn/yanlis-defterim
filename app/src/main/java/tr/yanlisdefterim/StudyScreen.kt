package tr.yanlisdefterim

import android.content.Context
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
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
    onCoachStart: (List<Question>, Boolean) -> Unit,
    onAdd: () -> Unit,
    resumeReview: (() -> Unit)?,
    reviewBusy: Boolean = false,
    reviewError: String? = null,
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    var showTeacherList by rememberSaveable { mutableStateOf(false) }
    var teacherPreview by rememberSaveable { mutableStateOf<String?>(null) }
    var noteIds by rememberSaveable { mutableStateOf(arrayListOf<Long>()) }
    var mixedTopics by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val context = LocalContext.current
    val coachSettings = remember(context) { context.getSharedPreferences("study-coach", Context.MODE_PRIVATE) }
    var subject by remember(coachSettings) {
        mutableStateOf(coachSettings.getString("subject", "").orEmpty())
    }
    var budget by remember(coachSettings) {
        mutableStateOf(StudyBudget.fromMinutes(coachSettings.getInt("minutes", StudyBudget.STANDARD.minutes)))
    }
    val signals = remember(reviews, today) { summarizeStudyReviews(reviews, today) }
    val cards = remember(entries, subject) { if (subject.isEmpty()) entries else entries.filter { it.subject == subject } }
    val dailyPlan = remember(cards, signals, today) { dailyStudyPlan(cards, signals.unresolvedMisses, today) }
    val answered = remember(cards) { cards.filter(Question::hasAnswer) }
    val byId = remember(cards) { cards.associateBy(Question::id) }
    val history = remember(reviews, byId) { reviews.filter { it.questionId in byId } }
    val misses = signals.recentMisses
    val topics = remember(cards, misses, today) { topicProgress(cards, misses, today) }
    val difficult = remember(topics, misses) {
        topics.flatMap(TopicProgress::difficult).sortedByDescending { misses[it.id] }
    }
    val mathTopics = remember(topics) {
        topics.filter { it.subject == Subject.MATEMATIK.name &&
            it.cards.any { card -> card.hasAnswer && card.topic.isNotBlank() } }
    }
    val mixed = remember(mathTopics, mixedTopics) { mixedPractice(mathTopics.filter { it.key in mixedTopics }) }
    val laterSuccesses = remember(history, today) { laterSuccessesThisWeek(history, today) }
    val askTeacher = remember(difficult, cards) { (difficult + cards.filterNot(Question::hasAnswer)).take(20) }
    val practice = remember(answered, misses) {
        answered.sortedWith(
            compareByDescending<Question> { misses.getOrDefault(it.id, 0) }.thenByDescending(Question::id),
        ).take(PRACTICE_LIMIT)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DailyStudyPlanCard(
                dailyPlan.forBudget(budget), subject, budget, onOpen, onCoachStart, onAdd, resumeReview,
                reviewBusy, reviewError,
                onSubject = { choice ->
                    subject = choice
                    coachSettings.edit { putString("subject", choice) }
                },
                onBudget = { choice ->
                    budget = choice
                    coachSettings.edit { putInt("minutes", choice.minutes) }
                },
            )
        }
        if (cards.isEmpty()) {
            item { EmptyPanel("Bu derste soru yok", "Soru eklediğinde çalışma özetin burada görünecek.") }
            return@LazyColumn
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudyHeading("Ders özeti")
                Text("${cards.size} kayıtlı soru · ${answered.count { it.dueDay == null }} öğrenildi")
                Text("${dailyPlan.dueCount} tekrar hazır · ${cards.size - answered.size} cevap bekliyor")
                StudyHeading("Son 7 gün")
                Text("$laterSuccesses soru daha sonraki bir günde çözüldü.")
                Text("${topics.count { it.difficult.isNotEmpty() }} konu son 30 günde yeniden zorladı.")
            }
        }
        if (practice.isNotEmpty() && resumeReview == null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudyHeading("Sınav provası")
                    Text("Cevaplı kartları çalış. Normal tekrar tarihlerin aynı kalır.")
                    Button(
                        onClick = { onPractice(practice) },
                        enabled = !reviewBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("${practice.size} kartla prova yap") }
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
                        enabled = mixed.isNotEmpty() && resumeReview == null && !reviewBusy,
                    ) { Text(if (mixed.isEmpty()) "Karışık prova başlat" else "${mixed.size} kartla karışık prova") }
                }
            }
        }
        if (difficult.isNotEmpty()) {
            item {
                StudyHeading("Zayıf konular")
                Button(
                    onClick = { onPractice(difficult.take(PRACTICE_LIMIT)) },
                    enabled = resumeReview == null && !reviewBusy,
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
                    teacherPreview = null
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
    val preview = teacherPreview
    if (showTeacherList && (askTeacher.isNotEmpty() || preview != null)) {
        val goBack = {
            if (preview == null || askTeacher.isEmpty()) showTeacherList = false
            teacherPreview = null
        }
        AlertDialog(
            onDismissRequest = goBack,
            title = { Text(if (preview != null) "Paylaşım önizlemesi" else "Öğretmene sorulacaklar") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (preview != null) {
                        Text(preview)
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
                    if (preview != null) {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, preview)
                        }
                        context.startActivity(Intent.createChooser(share, "Soru listesini paylaş"))
                    } else {
                        val list = askTeacher.joinToString("\n") { card ->
                            val label = "${Subject.labelFor(card.subject)} · ${card.topic.ifBlank { "Konu eklenmemiş" }}"
                            val note = if (card.id in noteIds) card.shareableNote() else ""
                            if (note.isBlank()) "• $label" else "• $label\n  $note"
                        }
                        teacherPreview = "Öğretmenime sormak istediğim sorular\n$list"
                    }
                }) { Text(if (preview != null) "Paylaş" else "Önizle") }
            },
            dismissButton = {
                TextButton(onClick = goBack) {
                    Text(if (preview != null) "Geri" else "Kapat")
                }
            },
        )
    }
}

@Composable
private fun DailyStudyPlanCard(
    plan: DailyStudyPlan,
    subject: String,
    budget: StudyBudget,
    onOpen: (Long) -> Unit,
    onStart: (List<Question>, Boolean) -> Unit,
    onAdd: () -> Unit,
    resumeReview: (() -> Unit)?,
    busy: Boolean,
    error: String?,
    onSubject: (String) -> Unit,
    onBudget: (StudyBudget) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudyHeading("Bugünün çalışma planı")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (resumeReview != null) {
                Text("Başladığın oturum kaldığın yerden hazır.")
                Button(onClick = resumeReview, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Oturuma devam et")
                }
            }
            SubjectFilter(subject, onSubject)
            if (resumeReview != null) return@Column

            if (plan.cards.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudyBudget.entries.forEach { choice ->
                        FilterChip(
                            selected = budget == choice,
                            onClick = { onBudget(choice) },
                            label = { Text("${choice.minutes} dk") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            val pending = plan.unanswered
            when {
                plan.cards.isNotEmpty() -> {
                    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                        Text("${plan.cards.size} kart · yaklaşık ${plan.minutes} dk",
                            style = MaterialTheme.typography.titleSmall)
                        Text(plan.reason())
                        if (!plan.practice) {
                            val topics = plan.cards.distinctBy(Question::topicKey)
                            val extra = topics.size - 3
                            val preview = topics.take(3).map { it.coachTopicLabel(showSubject = subject.isEmpty()) }
                                .let { if (extra > 0) it + "+$extra konu" else it }
                            Text(preview.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            if (plan.remainingDue > 0) {
                                Text("Bu oturumdan sonra ${plan.remainingDue} kart sırada kalacak.")
                            }
                        }
                    }
                    Button(
                        onClick = { onStart(plan.cards, plan.practice) },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Çalışmaya başla") }
                }
                pending != null -> {
                    Text("Hazır kart yok. ${pending.title} sorusuna cevap ekleyerek başlayabilirsin.")
                    OutlinedButton(onClick = { onOpen(pending.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Cevap ekle")
                    }
                }
                else -> {
                    val nextDue = plan.nextDueDay
                    Text(when {
                        nextDue != null -> "Sıradaki tekrar: ${LocalDate.ofEpochDay(nextDue).format(historyDate)}."
                        subject.isNotEmpty() -> "Bu ders için bugün hazır kart yok."
                        else -> "Bugün için hazır bir öneri yok. Yeni bir yanlış soruyu defterine ekleyebilirsin."
                    })
                    if (subject.isNotEmpty()) {
                        OutlinedButton(onClick = { onSubject("") }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Tüm derslere bak")
                        }
                    } else if (nextDue == null) {
                        OutlinedButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) { Text("Soru ekle") }
                    }
                }
            }
        }
    }
}

private fun DailyStudyPlan.reason(): String {
    if (practice) {
        val card = cards.first()
        val topic = card.coachTopicLabel(showSubject = true)
        return "Bugün zamanı gelen kart yok. $topic için son 30 günde zorlandığın kartları çalışabilirsin. " +
            "Tekrar tarihlerin aynı kalır."
    }
    val due = "${cards.size} kartın tekrar zamanı geldi."
    return if (repeatedCards == 0) due else {
        val topic = cards.first().coachTopicLabel(showSubject = true)
        val reason = if (repeatedCards == 1) "Bu kartta farklı günlerde zorlandın."
            else "${repeatedCards} kartta farklı günlerde zorlandığın için bu kartlar öne alındı."
        "$due Önce $topic. $reason"
    }
}

private fun Question.coachTopicLabel(showSubject: Boolean): String {
    val subjectLabel = Subject.labelFor(subject)
    if (topic.isBlank()) return subjectLabel
    return if (showSubject) "$subjectLabel / $topic" else topic
}

private fun Question.shareableNote(): String =
    listOf(reason, nextStep).filter(String::isNotBlank).joinToString(" · ").trim().take(240)

@Composable
private fun StudyHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}
