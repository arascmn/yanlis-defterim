package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Status(val label: String) {
    ALL("Tümü"), WAITING("Bekliyor"), LEARNED("Öğrenildi")
}

@Composable
fun NotebookScreen(
    entries: List<Question>?,
    photos: QuestionPhotos,
    today: Long,
    onOpen: (Long) -> Unit,
) {
    if (entries == null) {
        LoadingPage()
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf(Status.ALL) }
    var showSubjects by remember { mutableStateOf(false) }
    val filtered = remember(entries, query, subject, status) {
        entries.filter { question ->
            (subject.isEmpty() || question.subject == subject) &&
                when (status) {
                    Status.ALL -> true
                    Status.WAITING -> question.dueDay != null
                    Status.LEARNED -> question.dueDay == null
                } && matchesSearch(question, query)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    FilterChip(
                        selected = subject.isNotEmpty(),
                        onClick = { showSubjects = true },
                        label = { Text(if (subject.isEmpty()) "Tüm dersler" else Subject.labelFor(subject)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    DropdownMenu(expanded = showSubjects, onDismissRequest = { showSubjects = false }) {
                        DropdownMenuItem(text = { Text("Tüm dersler") }, onClick = {
                            subject = ""
                            showSubjects = false
                        })
                        Subject.entries.forEach { item ->
                            DropdownMenuItem(text = { Text(item.label) }, onClick = {
                                subject = item.name
                                showSubjects = false
                            })
                        }
                    }
                }
                Status.entries.forEach { item ->
                    FilterChip(
                        selected = status == item,
                        onClick = { status = item },
                        label = { Text(item.label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                val finding = query.isNotBlank() || subject.isNotEmpty() || status != Status.ALL
                EmptyPanel(
                    title = if (finding) "Soru bulunamadı" else "Defterin boş",
                    detail = if (finding) "Aramayı veya filtreleri değiştir." else
                        "İlk yanlışını kaydetmek için Soru ekle’ye dokun.",
                )
            }
        }
        items(filtered, key = Question::id) { question ->
            Surface(
                onClick = { onOpen(question.id) },
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                ListItem(
                    headlineContent = { Text(question.topic, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    overlineContent = { Text(Subject.labelFor(question.subject)) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (question.prompt.isNotBlank()) {
                                Text(question.prompt, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(reviewStatus(question, today), color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    leadingContent = question.photoName?.let { name ->
                        { QuestionPhoto(photos.saved(name), thumbnail = true, modifier = Modifier.size(56.dp)) }
                    },
                    trailingContent = {
                        Icon(
                            if (question.dueDay == null) Icons.Default.Check else Icons.Default.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("tr-TR"))

private fun reviewStatus(question: Question, today: Long): String {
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
