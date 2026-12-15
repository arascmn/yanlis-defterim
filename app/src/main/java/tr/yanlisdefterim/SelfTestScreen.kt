package tr.yanlisdefterim

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

private data class TestItem(val id: Long, val answer: String = "", val correct: Boolean? = null)

private data class TestRun(val items: List<TestItem>, val position: Int = 0) {
    fun update(item: TestItem) = copy(items = items.map { if (it.id == item.id) item else it })

    fun encode(): String {
        val data = JSONArray()
        for (item in items) {
            data.put(JSONObject().put("id", item.id).put("answer", item.answer).put("correct", item.correct ?: JSONObject.NULL))
        }
        return JSONObject().put("items", data).put("position", position).toString()
    }

    companion object {
        fun decode(payload: String?): TestRun? {
            if (payload == null) return null
            return runCatching {
                val json = JSONObject(payload)
                val items = json.getJSONArray("items")
                val position = json.getInt("position")
                require(items.length() in 1..10 && position in 0..items.length())
                TestRun(List(items.length()) { index ->
                    val item = items.getJSONObject(index)
                    TestItem(
                        item.getLong("id"),
                        item.getString("answer"),
                        if (item.isNull("correct")) null else item.getBoolean("correct"),
                    )
                }, position)
            }.getOrNull()
        }
    }
}

@Composable
internal fun SelfTestScreen(entries: List<Question>?, photos: QuestionPhotos, onAdd: () -> Unit) {
    if (entries == null) {
        LoadingPage()
        return
    }
    val context = LocalContext.current
    val settings = remember(context) { context.getSharedPreferences("self-test", Context.MODE_PRIVATE) }
    var run by remember(settings) { mutableStateOf(TestRun.decode(settings.getString("run", null))) }
    var subject by rememberSaveable { mutableStateOf("") }
    var discardOpen by rememberSaveable { mutableStateOf(false) }
    val answered = remember(entries) { entries.filter(Question::hasAnswer) }
    val byId = remember(answered) { answered.associateBy(Question::id) }
    fun save(next: TestRun?) {
        run = next
        settings.edit { putString("run", next?.encode()) }
    }

    val active = run
    if (active == null) {
        val pool = remember(answered, subject) { answered.filter { subject.isEmpty() || it.subject == subject } }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Text(
                    "Soruları çöz, cevapları turun sonunda karşılaştır.",
                    Modifier.padding(20.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            SubjectFilter(subject) { subject = it }
            if (pool.isNotEmpty()) {
                Text("${pool.size} cevaplı soru hazır")
                ReviewChoices(pool.size, unitLabel = "soru") { length ->
                    save(TestRun(pool.shuffled().take(length).map { TestItem(it.id) }))
                }
            } else if (answered.isEmpty()) {
                Text("Başlamak için defterinde en az bir cevaplı soru olmalı.")
                Button(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) { Text("Soru ekle") }
            } else {
                Text("Bu derste cevaplı soru yok.")
            }
        }
        return
    }

    if (active.items.any { it.id !in byId }) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Bu turdaki bazı sorular değişti. Yeni bir tur başlatabilirsin.")
            Button(onClick = { save(null) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Yeni tur") }
        }
        return
    }

    if (active.position == active.items.size) {
        TestResults(active, byId, photos, onGrade = { item -> run?.let { save(it.update(item)) } }, onRestart = { save(null) })
        return
    }

    val current = active.items[active.position]
    val question = byId.getValue(current.id)
    key(question.id) {
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Soru ${active.position + 1} / ${active.items.size}", style = MaterialTheme.typography.titleLarge)
            LinearProgressIndicator(
                progress = { (active.position + 1).toFloat() / active.items.size },
                modifier = Modifier.fillMaxWidth(),
            )
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(Subject.labelFor(question.subject), style = MaterialTheme.typography.labelMedium)
                    if (question.topic.isNotBlank() || question.prompt.isBlank()) {
                        Text(question.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    }
                    if (question.prompt.isNotBlank()) Text(question.prompt)
                    question.photoName?.let { QuestionPhoto(photos.saved(it)) }
                }
            }
            OutlinedTextField(
                value = current.answer,
                onValueChange = { answer ->
                    run?.takeIf { it.position == active.position }?.let {
                        save(it.update(current.copy(answer = answer.take(1000))))
                    }
                },
                label = { Text("Cevabın") },
                supportingText = { Text("İstersen boş bırakabilirsin.") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (active.position > 0) {
                    OutlinedButton(
                        onClick = {
                            run?.takeIf { it.position == active.position }?.let { save(it.copy(position = it.position - 1)) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Önceki soru") }
                }
                Button(
                    onClick = {
                        run?.takeIf { it.position == active.position }?.let { save(it.copy(position = it.position + 1)) }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (active.position == active.items.lastIndex) "Cevapları karşılaştır" else "Sonraki soru") }
            }
            TextButton(onClick = { discardOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Turu bırak")
            }
        }
    }
    if (discardOpen) {
        AlertDialog(
            onDismissRequest = { discardOpen = false },
            title = { Text("Tur bırakılsın mı?") },
            text = { Text("Bu turda yazdığın cevaplar silinecek.") },
            confirmButton = {
                TextButton(onClick = { discardOpen = false; save(null) }) { Text("Turu bırak") }
            },
            dismissButton = { TextButton(onClick = { discardOpen = false }) { Text("Devam et") } },
        )
    }
}

@Composable
private fun TestResults(
    run: TestRun,
    byId: Map<Long, Question>,
    photos: QuestionPhotos,
    onGrade: (TestItem) -> Unit,
    onRestart: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Cevaplarını karşılaştır", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            val correct = run.items.count { it.correct == true }
            val incorrect = run.items.count { it.correct == false }
            val blank = run.items.count { it.answer.isBlank() }
            val pending = run.items.size - correct - incorrect - blank
            Text("$correct doğru · $incorrect yanlış · $blank boş · $pending değerlendirilecek")
        }
        items(run.items, key = TestItem::id) { item ->
            val question = byId.getValue(item.id)
            var showQuestion by rememberSaveable { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(question.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    Text("Cevabın: ${item.answer.ifBlank { "Boş" }}")
                    Text("Doğru cevap: ${question.correctAnswer}")
                    if (question.explanation.isNotBlank()) Text("Çözüm notu: ${question.explanation}")
                    if (question.photoName != null || (question.prompt.isNotBlank() && question.prompt != question.title)) {
                        TextButton(
                            onClick = { showQuestion = !showQuestion },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(if (showQuestion) "Soruyu gizle" else "Soruyu göster") }
                        if (showQuestion) {
                            if (question.prompt.isNotBlank()) Text(question.prompt)
                            question.photoName?.let { QuestionPhoto(photos.saved(it)) }
                        }
                    }
                    if (item.answer.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = item.correct == true,
                            onClick = { onGrade(item.copy(correct = true)) },
                            label = { Text("Doğru") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                        FilterChip(
                            selected = item.correct == false,
                            onClick = { onGrade(item.copy(correct = false)) },
                            label = { Text("Yanlış") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onRestart, modifier = Modifier.heightIn(min = 48.dp)) { Text("Yeni tur") }
            Text("Bu tur normal tekrar tarihlerini değiştirmez.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
