package tr.yanlisdefterim

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun NotebookScreen(
    entries: List<Question>?,
    photos: QuestionPhotos,
    today: Long,
    pendingOnly: Boolean = false,
    pdfSelection: LongArray? = null,
    onPdfSelection: ((LongArray?) -> Unit)? = null,
    onPdfPreview: (List<Long>) -> Unit = {},
    onSolveSelection: ((List<Long>) -> Unit)? = null,
    onSaveStudySet: ((List<Long>) -> Unit)? = null,
    onOpenStudySets: (() -> Unit)? = null,
    onOpen: (id: Long, subject: String, query: String) -> Unit,
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf(NotebookStatus.ALL) }
    var order by rememberSaveable { mutableStateOf(NotebookOrder.NEWEST) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    val topics = remember(entries, subject, pendingOnly) {
        if (pendingOnly) emptyMap() else notebookTopics(entries, subject)
    }
    val activeTopic = topic?.takeIf { it in topics }
    val finding = query.isNotBlank() || subject.isNotEmpty() || activeTopic != null || status != NotebookStatus.ALL
    val selected = remember(pdfSelection, entries) {
        pdfSelection?.filter { id -> entries.any { it.id == id } }
    }
    val selectedAnswered = remember(selected, entries) {
        if (selected.isNullOrEmpty()) emptyList() else {
            val answeredIds = entries.filter(Question::hasAnswer).mapTo(mutableSetOf(), Question::id)
            selected.filter { it in answeredIds }
        }
    }
    BackHandler(enabled = selected != null && onPdfSelection != null) { onPdfSelection?.invoke(null) }
    val filtered = remember(entries, query, subject, activeTopic, status, order, today, pendingOnly) {
        filterNotebook(
            entries, today, subject, activeTopic,
            if (pendingOnly) NotebookStatus.INCOMPLETE else status, query, order,
        )
    }
    val grouped = remember(filtered) { filtered.groupBy(Question::subject) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = if (selected == null) 100.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selected != null) {
            stickyHeader(key = "worksheet-selection") {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("${selected.size} / $MAX_WORKSHEET_QUESTIONS soru seçildi")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onSolveSelection != null) {
                                Button(
                                    onClick = { onSolveSelection(selectedAnswered) },
                                    enabled = selectedAnswered.isNotEmpty(),
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text("Seçtiklerini çöz") }
                            }
                            Button(
                                onClick = { onPdfPreview(selected) },
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("PDF önizle") }
                            if (onSaveStudySet != null) TextButton(
                                onClick = { onSaveStudySet(selected) },
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Liste olarak kaydet") }
                            TextButton(
                                onClick = { onPdfSelection?.invoke(null) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Seçimi iptal et") }
                        }
                        if (onSolveSelection != null && selected.size > selectedAnswered.size) {
                            Text("Kendini Sına için ${selectedAnswered.size} cevaplı soru hazır.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Defterde ara") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Aramayı temizle")
                        }
                    }
                },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubjectFilter(subject) {
                    if (subject != it) topic = null
                    subject = it
                }
                if (!pendingOnly && entries.isNotEmpty()) {
                    NotebookMenu(
                        "Durum", status.label, status != NotebookStatus.ALL,
                        NotebookStatus.entries, { it.label },
                    ) { status = it }
                    if (topics.keys.any { it.isNotEmpty() }) {
                        NotebookMenu(
                            "Konu", activeTopic?.let(topics::getValue) ?: "Tüm konular", activeTopic != null,
                            listOf(null) + topics.keys, { it?.let(topics::getValue) ?: "Tüm konular" },
                        ) { topic = it }
                    }
                    NotebookMenu(
                        "Sıralama", order.label, order != NotebookOrder.NEWEST,
                        NotebookOrder.entries, { it.label },
                    ) { order = it }
                }
            }
            if (finding || order != NotebookOrder.NEWEST) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "${filtered.size} sonuç",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                    TextButton(onClick = {
                        query = ""
                        subject = ""
                        topic = null
                        status = NotebookStatus.ALL
                        order = NotebookOrder.NEWEST
                    }) { Text("Filtreleri temizle") }
                }
            }
        }
        if (selected == null && (onPdfSelection != null || onOpenStudySets != null)) {
            item(key = "worksheet-entry") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPdfSelection != null && entries.isNotEmpty()) TextButton(
                        onClick = { onPdfSelection(longArrayOf()) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(if (onSolveSelection == null) "PDF için seç" else "Soru seç") }
                    if (onOpenStudySets != null) TextButton(
                        onClick = onOpenStudySets,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Çalışma listeleri") }
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyPanel(
                    title = when {
                        finding -> "Soru bulunamadı"
                        pendingOnly -> "Cevap bekleyen soru yok"
                        else -> "Defterin boş"
                    },
                    detail = when {
                        finding -> "Aramayı veya filtreleri değiştir."
                        pendingOnly -> "Cevapsız kaydettiğin sorular burada görünecek."
                        else -> "İlk yanlışını kaydetmek için Soru ekle’ye dokun."
                    },
                )
            }
        }
        val orderedSubjects = Subject.entries.map(Subject::name) + (grouped.keys - Subject.entries.map(Subject::name).toSet())
        orderedSubjects.forEach { group ->
            val questions = grouped[group].orEmpty()
            if (questions.isNotEmpty()) {
                item(key = "subject-$group") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            Subject.labelFor(group),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        Text("${questions.size} soru", style = MaterialTheme.typography.labelMedium)
                    }
                }
                items(questions, key = Question::id) { question ->
                    val checked = selected?.let { question.id in it }
                    QuestionRow(
                        question, photos, today,
                        checked = checked,
                        enabled = selected == null || checked == true || selected.size < MAX_WORKSHEET_QUESTIONS,
                    ) {
                        if (selected == null) {
                            onOpen(question.id, subject, query)
                        } else {
                            val next = when {
                                checked == true -> selected - question.id
                                selected.size < MAX_WORKSHEET_QUESTIONS -> selected + question.id
                                else -> selected
                            }
                            onPdfSelection?.invoke(next.toLongArray())
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SubjectFilter(subject: String, onSubject: (String) -> Unit) {
    NotebookMenu(
        "Ders", if (subject.isEmpty()) "Tüm dersler" else Subject.labelFor(subject), subject.isNotEmpty(),
        listOf("") + Subject.entries.map(Subject::name),
        { if (it.isEmpty()) "Tüm dersler" else Subject.labelFor(it) },
        onSubject,
    )
}

@Composable
private fun <T> NotebookMenu(
    title: String,
    value: String,
    active: Boolean,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active,
            onClick = { open = true },
            trailingIcon = { MenuChevron() },
            label = { Text(value, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "$title, $value" },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { item ->
                DropdownMenuItem(text = { Text(label(item)) }, onClick = {
                    onSelect(item)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun QuestionRow(
    question: Question,
    photos: QuestionPhotos,
    today: Long,
    checked: Boolean?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = if (checked == null) Modifier else Modifier.semantics {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
        },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ListItem(
            headlineContent = { Text(question.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (question.topic.isNotBlank() && question.prompt.isNotBlank()) {
                        Text(question.prompt, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Text(reviewStatus(question, today), style = MaterialTheme.typography.labelMedium,
                        color = if (question.hasAnswer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                }
            },
            leadingContent = question.photoName?.let { name ->
                { QuestionPhoto(photos.saved(name), thumbnail = true, modifier = Modifier.size(56.dp)) }
            },
            trailingContent = {
                if (checked != null) {
                    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                } else {
                    Icon(
                        if (question.hasAnswer && question.dueDay == null) Icons.Default.Check else Icons.Default.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        )
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("tr-TR"))

private fun reviewStatus(question: Question, today: Long): String {
    if (!question.hasAnswer) return "Cevap eksik"
    val due = question.dueDay ?: return "Öğrenildi"
    if (due <= today) return "Bekliyor · Bugün"
    return "Bekliyor · ${LocalDate.ofEpochDay(due).format(shortDate)}"
}

@Composable
fun EmptyPanel(title: String, detail: String, action: @Composable (() -> Unit)? = null) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            action?.invoke()
        }
    }
}
