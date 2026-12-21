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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun StudySetNameDialog(
    onDismiss: () -> Unit,
    initialName: String = "",
    onSave: suspend (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (initialName.isEmpty()) "Çalışma listesi kaydet" else "Listeyi yeniden adlandır") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_STUDY_SET_NAME) },
                label = { Text("Liste adı") },
                enabled = !busy,
                singleLine = true,
                isError = failed,
                supportingText = if (failed) ({ Text("Liste kaydedilemedi. Yeniden dene.") }) else null,
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && name.trim() != initialName && !busy, onClick = {
                busy = true
                failed = false
                scope.launch {
                    try {
                        onSave(name.trim())
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Vazgeç") } },
    )
}

@Composable
internal fun StudySetsScreen(
    entries: List<Question>?,
    store: StudySetStore,
    onSolve: (List<Long>) -> Unit,
    onPdf: (List<Long>) -> Unit,
) {
    val savedSets by store.sets.collectAsStateWithLifecycle(initialValue = null)
    val sets = savedSets
    if (entries == null || sets == null) {
        LoadingPage()
        return
    }
    val byKey = remember(entries) { entries.associateBy(Question::backupKey) }
    var deleteKey by rememberSaveable { mutableStateOf<String?>(null) }
    var renameKey by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sets.isEmpty()) item {
            EmptyPanel("Çalışma listen yok", "Defterim’de soru seçip bir çalışma listesi kaydet.")
        }
        items(sets, key = StudySet::key) { set ->
            val questions = set.questionKeys.mapNotNull(byKey::get)
            val answered = questions.filter(Question::hasAnswer)
            var menuOpen by remember { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(set.name, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "${set.name} liste seçenekleri")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text("Yeniden adlandır") }, onClick = {
                                    menuOpen = false
                                    renameKey = set.key
                                })
                                DropdownMenuItem(text = { Text("Listeyi sil") }, onClick = {
                                    menuOpen = false
                                    failed = false
                                    deleteKey = set.key
                                })
                            }
                        }
                    }
                    Text(if (questions.isEmpty()) "Bu listede soru yok." else "${questions.size} soru · ${answered.size} cevaplı")
                    if (questions.size < set.questionKeys.size) {
                        Text("${set.questionKeys.size - questions.size} soru artık defterde yok.")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSolve(answered.map(Question::id)) },
                            enabled = answered.isNotEmpty(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Çöz") }
                        OutlinedButton(
                            onClick = { onPdf(questions.map(Question::id)) },
                            enabled = questions.isNotEmpty(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("PDF önizle") }
                    }
                }
            }
        }
    }
    sets.firstOrNull { it.key == renameKey }?.let { set ->
        StudySetNameDialog(onDismiss = { renameKey = null }, initialName = set.name) { name ->
            store.rename(set, name)
            renameKey = null
        }
    }
    sets.firstOrNull { it.key == deleteKey }?.let { set ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleteKey = null },
            title = { Text("“${set.name}” silinsin mi?") },
            text = { Text(if (failed) "Liste silinemedi. Yeniden dene." else "Sorular defterinde kalır.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            store.delete(set)
                            deleteKey = null
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { deleteKey = null }, enabled = !busy) { Text("Vazgeç") } },
        )
    }
}
