package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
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
    var showYks by rememberSaveable { mutableStateOf(false) }
    var showAverages by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var form by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val templates = allBuiltInExamTemplates + data.templates
    val template = templates.firstOrNull { it.id == selected } ?: builtInExamTemplates.first()
    val series = remember(data.results, template) { examSeries(data.results, template) }
    val averages = remember(template, series) { examSectionAverages(template, series) }
    val insight = remember(series) { summarizeExams(series) }
    val scoreHistory = remember(series) {
        series.asReversed().asSequence()
            .mapNotNull { result -> result.displayScore?.let { result to it } }
            .take(8).toList().asReversed()
    }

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

    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = if (showAverages) 1 else 0) {
            Tab(selected = !showAverages, onClick = { showAverages = false }, text = { Text("Sonuçlar") })
            Tab(selected = showAverages, onClick = { showAverages = true }, text = { Text("Ders ortalamaları") })
        }
        key(showAverages) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExamHeading(if (showAverages) "Deneme şablonu" else "Deneme sonuçları")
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
                        if (!showAverages) {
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
                                OutlinedButton(onClick = {
                                    error = null
                                    showYks = true
                                }, enabled = !busy) { Text("YKS puanı hesapla") }
                                TextButton(onClick = {
                                    error = null
                                    form = "template"
                                }, enabled = !busy) { Text("Özel şablon oluştur") }
                            }
                        }
                        if (form == null && !showYks && error != null) {
                            Text(requireNotNull(error), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (showAverages) {
                    if (averages.isEmpty()) {
                        item { EmptyPanel("Ders ortalaması yok", "Seçili şablona bir deneme sonucu ekle.") }
                    } else {
                        item { Text("${series.size} deneme", style = MaterialTheme.typography.bodyMedium) }
                        items(averages, key = ExamSectionAverage::name) { average ->
                            ListItem(
                                headlineContent = { Text(average.name) },
                                supportingContent = { Text("Ortalama ${formatNet(average.net)} net · ${series.size} deneme") },
                                trailingContent = { Text("${formatNet(average.grade)} / 100") },
                            )
                        }
                    }
                } else if (insight == null) {
                    item {
                        EmptyPanel("Henüz deneme yok", "İlk sonucu eklediğinde net, puan ve deneme özeti burada görünür.")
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
                    item("net:${template.id}") {
                        ExamChart("Net grafiği", series.takeLast(8).map {
                            ExamChartPoint(it, it.net, "${formatNet(it.net)} net")
                        })
                    }
                    item("score:${template.id}") {
                        ExamChart("Puan grafiği", scoreHistory.map { (result, score) ->
                            ExamChartPoint(result, score.value, score.text)
                        }, bars = true)
                    }
                    item { ExamHeading("Geçmiş denemeler") }
                    items(series.asReversed(), key = ExamResult::id) { result ->
                        ListItem(
                            headlineContent = { Text(result.name) },
                            supportingContent = {
                                Text(buildString {
                                    append("${LocalDate.ofEpochDay(result.day).format(examDateFormat)} · ${formatNet(result.net)} net · ${result.wrong} yanlış")
                                    result.displayScore?.let { append("\n${it.text}") }
                                })
                            },
                            trailingContent = {
                                TextButton(onClick = { detailId = result.id }) { Text("Aç") }
                            },
                        )
                    }
                }
            }
        }
    }
    if (showYks) {
        val latestTyt = remember(data.results) { examSeries(data.results, builtInExamTemplates.first { it.id == "tyt" }).lastOrNull() }
        val latestYdt = remember(data.results) { examSeries(data.results, builtInExamTemplates.first { it.id == "ydt" }).lastOrNull() }
        val track = template.yksTrack() ?: when (template.id) {
            "ayt-say" -> YksTrack.SAY
            "ayt-ea" -> YksTrack.EA
            "ayt-soz" -> YksTrack.SOZ
            "ydt" -> YksTrack.DIL
            else -> YksTrack.TYT
        }
        YksCalculator(latestTyt, latestYdt, track, today, busy, error, onClose = {
            error = null
            showYks = false
        }) { result ->
            change {
                store.save(result)
                selected = result.template.id
                showYks = false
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
                        result.displayScore?.let { Text(it.text) }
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
