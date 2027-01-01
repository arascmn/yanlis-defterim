package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class ReviewRun(
    val remaining: List<Long>,
    val reviewed: Int = 0,
    val practice: Boolean = false,
    val ended: Boolean = false,
    val missed: List<Long> = emptyList(),
    val lastRatedId: Long? = null,
    val fromCoach: Boolean = false,
) : java.io.Serializable {
    fun advance(id: Long, result: ReviewResult) = copy(
        remaining = remaining - id,
        reviewed = reviewed + 1,
        missed = if (result == ReviewResult.AGAIN) missed + id else missed,
        lastRatedId = id,
    )

    fun undo(id: Long) = copy(
        remaining = listOf(id) + remaining,
        reviewed = reviewed - 1,
        missed = missed - id,
        lastRatedId = null,
        ended = false,
    )
}

@Composable
fun ReviewChoices(dueCount: Int, unitLabel: String = "kart", enabled: Boolean = true, onStart: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(3, 5, 10).map { minOf(it, dueCount) }.distinct().forEach { count ->
            Button(
                onClick = { onStart(count) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("$count $unitLabel") }
        }
    }
}

internal fun completedReviews(entries: List<Question>, reviews: List<ReviewEvent>, today: Long): List<Question> {
    val lastReviewDay = reviews.groupingBy(ReviewEvent::questionId)
        .fold(Long.MIN_VALUE) { day, review -> maxOf(day, review.day) }
    return entries.filter { card ->
        card.hasAnswer && (card.id in lastReviewDay || card.streak > 0 || (card.dueDay ?: today) > today)
    }.sortedWith(compareByDescending<Question> { lastReviewDay[it.id] }.thenByDescending(Question::id))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    entries: List<Question>?,
    notebook: Notebook,
    today: Long,
    run: ReviewRun?,
    busy: Boolean,
    error: String?,
    canUndo: Boolean,
    onStart: (List<Question>, Int) -> Unit,
    onRate: (Question, ReviewResult, ReviewCorrection?) -> Unit,
    onUndo: () -> Unit,
    onExit: () -> Unit,
    onReset: () -> Unit,
    onRetry: (List<Question>) -> Unit,
    onEnd: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    cardDesign: Reward? = null,
    reviews: List<ReviewEvent> = emptyList(),
    onOpenCoach: (() -> Unit)? = null,
) {
    if (entries == null) {
        LoadingPage()
        return
    }

    var showCompleted by rememberSaveable { mutableStateOf(false) }
    var completedSubject by rememberSaveable { mutableStateOf("") }
    var completedQuery by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    val remaining = remember(entries, run, today) {
        if (run == null || run.ended || run.remaining.isEmpty()) emptyList() else {
            val ids = run.remaining.toHashSet()
            val byId = entries.asSequence().filter { it.id in ids && it.hasAnswer && (run.practice || it.isDue(today)) }
                .associateBy(Question::id)
            run.remaining.mapNotNull(byId::get)
        }
    }
    val question = remaining.firstOrNull()
    if (question != null && run != null) {
        key(question.id, question.prompt, question.photoName, question.correctAnswer) {
            Flashcard(
                question = question,
                current = run.reviewed + 1,
                total = run.reviewed + remaining.size,
                notebook = notebook,
                cardDesign = cardDesign,
                busy = busy,
                error = error,
                canUndo = canUndo,
                practice = run.practice,
                onPause = onExit,
                onEnd = onEnd,
                onUndo = onUndo,
                onEdit = { onEdit(question.id) },
                onReview = { result, correction -> onRate(question, result, correction) },
            )
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = if (showCompleted) 1 else 0) {
                Tab(selected = !showCompleted, onClick = { showCompleted = false }, text = { Text("Sıradaki") })
                Tab(selected = showCompleted, onClick = { showCompleted = true }, text = {
                    Text("Tamamlanmış tekrarlar", textAlign = TextAlign.Center)
                })
            }
            if (showCompleted) {
                CompletedReviewList(
                    remember(entries, reviews, today) { completedReviews(entries, reviews, today) }, busy,
                    completedSubject, { completedSubject = it }, completedQuery, { completedQuery = it },
                ) { cards ->
                    showCompleted = false
                    onRetry(cards)
                }
            } else {
                val due = remember(entries, today, subject) {
                    dueQuestions(if (subject.isEmpty()) entries else entries.filter { it.subject == subject }, today)
                }
                ReviewQueue(
                    due, subject, { subject = it }, run, busy, error, canUndo,
                    onStart, onUndo, onExit, onReset, onRetry, onAdd, entries, onOpenCoach,
                )
            }
        }
    }
}

@Composable
private fun ReviewQueue(
    due: List<Question>,
    subject: String,
    onSubject: (String) -> Unit,
    run: ReviewRun?,
    busy: Boolean,
    error: String?,
    canUndo: Boolean,
    onStart: (List<Question>, Int) -> Unit,
    onUndo: () -> Unit,
    onExit: () -> Unit,
    onReset: () -> Unit,
    onRetry: (List<Question>) -> Unit,
    onAdd: () -> Unit,
    entries: List<Question>,
    onOpenCoach: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (run == null && entries.isNotEmpty()) SubjectFilter(subject, onSubject)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (run != null) {
            EmptyPanel(
                title = if (run.ended && run.remaining.isNotEmpty()) "Oturum sonlandırıldı" else "Oturum tamamlandı",
                detail = if (run.reviewed == 0) {
                    "Bu oturumda kart değerlendirmedin."
                } else {
                    "${run.reviewed} kart · ${run.reviewed - run.missed.size} çözdün · ${run.missed.size} tekrar gerekli"
                },
            )
            if (canUndo) TextButton(onClick = onUndo, enabled = !busy) { Text("Son değerlendirmeyi geri al") }
            val answered = entries.filter(Question::hasAnswer).associateBy(Question::id)
            val retry = run.missed.mapNotNull(answered::get)
            if (retry.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Zor kartlar", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        retry.take(3).forEach { card ->
                            Text("${Subject.labelFor(card.subject)} · ${card.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (retry.size > 3) Text("+${retry.size - 3} kart")
                        Text("Bu prova tekrar tarihlerini değiştirmez.")
                        Button(
                            onClick = { onRetry(retry) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("${retry.size} zor kartla prova yap") }
                    }
                }
            }
            if (run.fromCoach && onOpenCoach != null) {
                OutlinedButton(onClick = onOpenCoach, enabled = !busy) { Text("Çalışma planına dön") }
            }
            if (!run.practice && !run.fromCoach && !run.ended && run.remaining.isEmpty() && run.reviewed > 0) {
                // The checkpoint and the refreshed due dates can reach Compose in either order.
                val next = due.filterNot { it.id == run.lastRatedId || it.id in run.missed }
                if (next.isNotEmpty()) {
                    val count = minOf(next.size, run.reviewed.coerceAtMost(10))
                    val scope = if (subject.isEmpty()) "Bugün" else Subject.labelFor(subject)
                    Text("$scope · ${next.size} kart daha hazır", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { onStart(next, count) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Sıradaki $count kartla devam et") }
                }
            }
            OutlinedButton(onClick = onReset, enabled = !busy) { Text("Yeni oturum") }
            TextButton(onClick = onExit) { Text("Bugün’e dön") }
        } else if (due.isEmpty()) {
            EmptyPanel(
                title = "Kart sırası boş",
                detail = if (entries.isEmpty()) {
                    "İlk sorunu eklediğinde burada bir tekrar kartı oluşacak."
                } else {
                    "Tekrar zamanı gelen kartlar burada görünecek."
                },
                action = if (entries.isEmpty()) {
                    { Button(onClick = onAdd) { Text("Soru ekle") } }
                } else null,
            )
        } else {
            Surface(
                Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${due.size} kart hazır", style = MaterialTheme.typography.headlineMedium)
                    Text("Kaç kartla başlamak istersin?", style = MaterialTheme.typography.bodyMedium)
                    ReviewChoices(due.size) { onStart(due, it) }
                }
            }
            Text("Sıradaki konular", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    due.take(10).forEachIndexed { index, card ->
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text((index + 1).toString().padStart(2, '0'), color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleMedium)
                            Column {
                                Text(card.topic.ifBlank { Subject.labelFor(card.subject) },
                                    style = MaterialTheme.typography.titleMedium)
                                if (card.topic.isNotBlank()) {
                                    Text(Subject.labelFor(card.subject), style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedReviewList(
    cards: List<Question>,
    busy: Boolean,
    subject: String,
    onSubject: (String) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onPractice: (List<Question>) -> Unit,
) {
    val matching = remember(cards, subject, query) {
        val search = NotebookSearch(query)
        cards.filter { (subject.isEmpty() || it.subject == subject) && search.matches(it) }
    }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        if (cards.isNotEmpty()) item {
            OutlinedTextField(
                query, onQuery,
                label = { Text("Tamamlanan kartlarda ara") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            SubjectFilter(subject, onSubject)
        }
        if (matching.isEmpty()) {
            item {
                if (cards.isEmpty()) {
                    EmptyPanel("Tamamlanmış kart yok", "Değerlendirdiğin kartları burada yeniden çalışabilirsin.")
                } else {
                    EmptyPanel("Eşleşen kart yok", "Aramayı veya ders filtresini değiştir.") {
                        OutlinedButton(
                            onClick = {
                                onQuery("")
                                onSubject("")
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Filtreleri temizle") }
                    }
                }
            }
        } else {
            item {
                Text("${matching.size} kart bulundu", Modifier.semantics { heading() })
                Text("Prova için kart sayısını seç. Tekrar tarihlerin aynı kalır.")
                ReviewChoices(matching.size, enabled = !busy) { count -> onPractice(matching.take(count)) }
            }
            items(matching, key = Question::id) { card ->
                OutlinedButton(
                    onClick = { onPractice(listOf(card)) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(card.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            Subject.labelFor(card.subject) + if (card.dueDay == null) " · Öğrenildi" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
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
    busy: Boolean,
    error: String?,
    canUndo: Boolean,
    practice: Boolean,
    onPause: () -> Unit,
    onEnd: () -> Unit,
    onUndo: () -> Unit,
    onEdit: () -> Unit,
    onReview: (ReviewResult, ReviewCorrection?) -> Unit,
) {
    var revealed by rememberSaveable(question.id, question.correctAnswer) { mutableStateOf(false) }
    var correctionOpen by rememberSaveable(question.id) { mutableStateOf(false) }
    var mistake by rememberSaveable(question.id) { mutableStateOf(MistakeType.entries.firstOrNull { it.name == question.mistakeType }) }
    var nextStep by rememberSaveable(question.id) { mutableStateOf(question.nextStep) }
    var endDialog by rememberSaveable(question.id) { mutableStateOf(false) }
    var showHint by rememberSaveable(question.id) { mutableStateOf(false) }
    var attempt by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    LaunchedEffect(revealed) {
        if (revealed) scroll.scrollTo(0)
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Kart $current / $total", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = {
                    revealed = false
                    showHint = false
                    onPause()
                }) { Text("Ara ver") }
            }
            if (practice) Text("Prova · Tekrar tarihlerini değiştirmez", style = MaterialTheme.typography.labelMedium)
            Text(Subject.labelFor(question.subject), style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(
                progress = { (current - 1).toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth(),
            )
            Surface(
                color = if (revealed) colors.tertiaryContainer else colors.surfaceContainerLow,
                contentColor = if (revealed) colors.onTertiaryContainer else colors.onSurface,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Box {
                    if (cardDesign != null) {
                        val line = if (revealed) colors.onTertiaryContainer else colors.onPrimaryContainer
                        CardPaper(cardDesign, line.copy(alpha = 0.12f), Modifier.matchParentSize())
                    }
                    Column(Modifier.fillMaxWidth().heightIn(min = 224.dp).padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            if (revealed) "Arka yüz · Cevap" else "Ön yüz · Soru",
                            color = if (revealed) colors.onTertiaryContainer else colors.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        if (revealed) {
                            Text(
                                question.correctAnswer,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.semantics { heading() },
                            )
                            if (attempt.isNotBlank()) {
                                Text("Senin cevabın: ${attempt.trim()}", style = MaterialTheme.typography.bodyLarge)
                            }
                            if (question.explanation.isNotBlank()) {
                                Text("Çözüm notu", style = MaterialTheme.typography.titleSmall)
                                Text(question.explanation, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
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
                        if (!revealed && question.hint.isNotBlank()) {
                            TextButton(
                                onClick = { showHint = !showHint },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text(if (showHint) "İpucunu gizle" else "İpucu göster") }
                            if (showHint) Text(question.hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        }
                        question.photoName?.let { QuestionPhoto(notebook.photos.saved(it)) }
                        if (revealed) {
                            if (question.originalAnswer.isNotBlank()) Text("Önceki cevabın: ${question.originalAnswer}")
                            MistakeType.labelFor(question.mistakeType)?.let { Text(it) }
                            if (question.reason.isNotBlank()) Text("Hata notu: ${question.reason}")
                            if (question.nextStep.isNotBlank()) Text("Bir dahaki sefere: ${question.nextStep}")
                        }
                    }
                }
            }
            if (!revealed) {
                OutlinedTextField(
                    value = attempt,
                    onValueChange = { attempt = it.take(1000) },
                    label = { Text("Cevabın (isteğe bağlı)") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                )
            }
            if (revealed) TextButton(onClick = {
                revealed = false
                showHint = false
                onEdit()
            }, enabled = !busy) { Text("Çözüm notlarını düzenle") }
            if (canUndo) TextButton(onClick = onUndo, enabled = !busy) { Text("Son değerlendirmeyi geri al") }
            TextButton(onClick = { endDialog = true }, enabled = !busy) { Text("Oturumu bitir") }
            error?.let { Text(it, color = colors.error) }
        }
        Column(
            Modifier.fillMaxWidth().padding(vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (revealed) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = { revealed = false },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Cevabı gizle") }
                    if (!practice) {
                        TextButton(
                            onClick = {
                                mistake = MistakeType.entries.firstOrNull { it.name == question.mistakeType }
                                nextStep = question.nextStep
                                correctionOpen = true
                            },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Notla tekrar planla") }
                    }
                }
                Button(
                    onClick = { onReview(ReviewResult.SOLVED, null) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Çözdüm") }
                OutlinedButton(
                    onClick = { onReview(ReviewResult.AGAIN, null) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Tekrar gerekli") }
            } else {
                Button(
                    onClick = {
                        focus.clearFocus()
                        showHint = false
                        revealed = true
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Kartı çevir") }
            }
        }
    }
    if (correctionOpen) {
        AlertDialog(
            onDismissRequest = { if (!busy) correctionOpen = false },
            title = { Text("Bir dahaki sefere") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("İstersen bir hata nedeni seç ve sonraki deneme için not yaz.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MistakeType.entries.forEach { type ->
                            FilterChip(selected = mistake == type, onClick = { mistake = type }, enabled = !busy,
                                label = { Text(type.label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(nextStep, { nextStep = it }, label = { Text("Bir dahaki sefere") }, enabled = !busy)
                    error?.let { Text(it, color = colors.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && (mistake != null || nextStep.isNotBlank()),
                    onClick = { onReview(ReviewResult.AGAIN, ReviewCorrection(mistake, nextStep)) },
                ) { Text("Kaydet ve tekrara al") }
            },
            dismissButton = {
                TextButton(onClick = { correctionOpen = false }, enabled = !busy) { Text("Vazgeç") }
            },
        )
    }
    if (endDialog) {
        AlertDialog(
            onDismissRequest = { endDialog = false },
            title = { Text("Oturum bitsin mi?") },
            text = {
                Text(if (practice) "Bu prova tekrar tarihlerini değiştirmez." else "Önceki değerlendirmeler kaydedildi.")
            },
            confirmButton = { TextButton(onClick = onEnd) { Text("Bitir") } },
            dismissButton = { TextButton(onClick = { endDialog = false }) { Text("Devam et") } },
        )
    }
}
