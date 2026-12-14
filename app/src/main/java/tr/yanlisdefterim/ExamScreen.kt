package tr.yanlisdefterim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun ExamScreen(store: ExamStore, today: Long) {
    val notebook by store.notebook.collectAsStateWithLifecycle(initialValue = null)
    val data = notebook
    if (data == null) {
        LoadingPage()
        return
    }

    var selected by rememberSaveable { mutableStateOf("lgs") }
    var menuOpen by remember { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val templates = builtInExamTemplates + data.templates
    val template = templates.firstOrNull { it.id == selected } ?: builtInExamTemplates.first()
    val series = remember(data.results, template) { examSeries(data.results, template) }
    val insight = remember(series) { summarizeExams(series) }
    val scoreHistory = remember(series) { series.filter { it.score != null }.takeLast(8) }

    fun change(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Değişiklik kaydedilemedi. Yeniden dene."
            } finally {
                busy = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExamHeading("Deneme sonuçları")
                Box {
                    OutlinedButton(onClick = { menuOpen = true }) { Text(template.name) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        templates.forEach { item ->
                            DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                selected = item.id
                                menuOpen = false
                            })
                        }
                    }
                }
                Text("${template.questionCount} soru · " + if (template.penaltyDivisor == 0) {
                    "Yanlış cezası yok"
                } else {
                    "${template.penaltyDivisor} yanlış 1 doğruyu götürür"
                })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        error = null
                        form = "new"
                    }, enabled = !busy) { Text("Sonuç ekle") }
                    TextButton(onClick = {
                        error = null
                        form = "template"
                    }, enabled = !busy) { Text("Özel şablon oluştur") }
                }
                if (form == null && error != null) {
                    Text(requireNotNull(error), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (insight == null) {
            item {
                EmptyPanel("Henüz deneme yok", "İlk sonucu eklediğinde net grafiği ve özet burada görünür. Puan girersen puan grafiği de oluşur.")
            }
        } else {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExamHeading("Otomatik özet")
                        Text(insight.headline, style = MaterialTheme.typography.titleMedium)
                        Text(insight.detail)
                        Text(insight.nextStep)
                        Text("Bu özet telefonundaki deneme sonuçlarından oluşturulur.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { ExamChart("Net grafiği", series.takeLast(8).map(ExamResult::net), ::formatNet) }
            item { ExamScoreChart(scoreHistory) }
            item { ExamHeading("Geçmiş denemeler") }
            items(series.asReversed(), key = ExamResult::id) { result ->
                ListItem(
                    headlineContent = { Text(result.name) },
                    supportingContent = {
                        Text(buildString {
                            append("${LocalDate.ofEpochDay(result.day).format(examDateFormat)} · ${formatNet(result.net)} net · ${result.wrong} yanlış")
                            result.score?.let { append(" · ${formatNet(it)} puan") }
                        })
                    },
                    trailingContent = {
                        TextButton(onClick = { detailId = result.id }) { Text("Aç") }
                    },
                )
            }
        }
    }
    if (form == "template") {
        ExamTemplateForm(busy, error, onClose = { form = null }) { created ->
            change {
                store.addTemplate(created)
                selected = created.id
                form = null
            }
        }
    } else if (form != null) {
        val existing = data.results.firstOrNull { it.id == form }
        if (form == "new" || existing != null) key(form) {
            ExamResultForm(existing?.template ?: template, existing, today, busy, error, onClose = { form = null }) { changed ->
                change {
                    store.save(changed)
                    form = null
                }
            }
        }
    }

    data.results.firstOrNull { it.id == detailId }?.let { result ->
        AlertDialog(
            onDismissRequest = { detailId = null },
            title = { Text(result.name) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("${formatNet(result.net)} net · ${result.correct} doğru · ${result.wrong} yanlış · ${result.blank} boş")
                        result.score?.let { Text("${formatNet(it)} puan") }
                    }
                    items(result.template.sections.zip(result.answers)) { (section, answers) ->
                        Column {
                            Text(section.name, style = MaterialTheme.typography.titleSmall)
                            Text("${answers.correct} doğru · ${answers.wrong} yanlış · ${formatNet(answers.net(result.template.penaltyDivisor))} net")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    detailId = null
                    error = null
                    form = result.id
                }) { Text("Düzenle") }
            },
            dismissButton = {
                TextButton(onClick = {
                    detailId = null
                    error = null
                    deleteId = result.id
                }) { Text("Sil") }
            },
        )
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleteId = null },
            title = { Text("Deneme sonucu silinsin mi?") },
            text = { Text(error ?: "Bu deneme geçmişten ve grafiklerden kaldırılacak.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    change {
                        store.delete(id)
                        deleteId = null
                    }
                }) { Text("Sil") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = {
                    deleteId = null
                    error = null
                }) { Text("Vazgeç") }
            },
        )
    }
}

@Composable
private fun ExamHeading(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ExamScoreChart(results: List<ExamResult>) {
    val fill = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExamHeading("Puan grafiği")
            if (results.isEmpty()) {
                Text("Grafiği oluşturmak için bir denemenin sonuç belgesindeki puanı ekle.")
            } else {
                Text("Puan ölçeği 0–500 · Puan girilen son ${results.size} deneme",
                    style = MaterialTheme.typography.bodySmall)
                Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                    val slot = size.width / results.size
                    val width = minOf(slot * .6f, 44.dp.toPx())
                    for (fraction in listOf(0f, .5f, 1f)) {
                        val y = size.height * fraction
                        drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    results.forEachIndexed { index, result ->
                        val barHeight = (requireNotNull(result.score) / 500 * size.height).toFloat()
                        drawRect(fill, Offset(slot * (index + .5f) - width / 2, size.height - barHeight),
                            Size(width, barHeight))
                    }
                }
                results.forEach { result ->
                    Text("${LocalDate.ofEpochDay(result.day).format(examDateFormat)} · ${result.name} · ${formatNet(requireNotNull(result.score))} puan",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ExamChart(title: String, values: List<Double>, format: (Double) -> String) {
    val line = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val lower = minOf(values.min(), 0.0)
    val upper = maxOf(values.max(), 1.0)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExamHeading(title)
            Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                val inset = 6.dp.toPx()
                fun y(value: Double) = size.height - inset - ((value - lower) / (upper - lower)).toFloat() *
                    (size.height - 2 * inset)
                val zero = y(0.0)
                drawLine(axis, Offset(inset, zero), Offset(size.width - inset, zero), 1.dp.toPx())
                val points = values.mapIndexed { index, value ->
                    val x = if (values.size == 1) size.width / 2 else {
                        inset + index.toFloat() / values.lastIndex * (size.width - 2 * inset)
                    }
                    Offset(x, y(value))
                }
                points.zipWithNext().forEach { (start, end) -> drawLine(line, start, end, 2.dp.toPx()) }
                points.forEach { point -> drawCircle(line, radius = 3.5.dp.toPx(), center = point) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("İlk ${format(values.first())}")
                Text("Son ${format(values.last())}")
            }
            Text(
                "Deneme sırasıyla · ${values.joinToString(" · ", transform = format)}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
