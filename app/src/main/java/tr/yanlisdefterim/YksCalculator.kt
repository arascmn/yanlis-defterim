package tr.yanlisdefterim

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun YksCalculator(
    latestTyt: ExamResult?,
    latestYdt: ExamResult?,
    initialTrack: YksTrack,
    today: Long,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (ExamResult) -> Unit,
) {
    var track by rememberSaveable { mutableStateOf(initialTrack) }
    var correct by rememberSaveable { mutableStateOf<List<String>>(List(YksSubject.entries.size) { "" }) }
    var wrong by rememberSaveable { mutableStateOf<List<String>>(List(YksSubject.entries.size) { "" }) }
    var gradeText by rememberSaveable { mutableStateOf("") }
    var reducedObp by rememberSaveable { mutableStateOf(false) }
    val tests = track.allTests
    val answers = tests.associate { (subject) ->
        subject to ExamAnswers(correct[subject.ordinal].toIntOrNull() ?: 0, wrong[subject.ordinal].toIntOrNull() ?: 0)
    }
    val invalidCounts = answers.any { (subject, counts) -> !counts.fits(subject.section) }
    val grade = parseDiplomaGrade(gradeText)
    val invalidGrade = gradeText.isNotBlank() && grade == null
    val estimate = if (invalidCounts) null else track.estimate(answers, grade, reducedObp)
    val tytEstimate = YksTrack.TYT.estimate(answers)

    fun load(result: ExamResult, tests: List<YksTest>) {
        correct = ArrayList(correct).apply {
            tests.zip(result.answers).forEach { (test, counts) -> set(test.subject.ordinal, counts.correct.toString()) }
        }
        wrong = ArrayList(wrong).apply {
            tests.zip(result.answers).forEach { (test, counts) -> set(test.subject.ordinal, counts.wrong.toString()) }
        }
    }

    ExamFormPanel("YKS puan hesaplama", busy = busy, onClose = onClose, closeLabel = "Kapat") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YksTrack.entries.forEach { candidate ->
                FilterChip(selected = candidate == track, enabled = !busy, onClick = { track = candidate }, label = { Text(candidate.label) })
            }
        }
        Text("ÖSYM test ağırlıklarına göre tahmin. Resmî puan, sınav geneli istatistiklerine bağlıdır.",
            style = MaterialTheme.typography.bodySmall)
        Text("Boş alanlar 0 sayılır. Dört yanlış bir doğruyu götürür.")
        Text("TYT", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        latestTyt?.let { result ->
            TextButton(enabled = !busy, onClick = { load(result, yksTytTests) }) {
                Text("Son TYT’yi kullan · ${LocalDate.ofEpochDay(result.day).format(examDateFormat)}")
            }
        }
        tests.forEachIndexed { index, (subject) ->
            if (index == yksTytTests.size) {
                Text(if (track == YksTrack.DIL) "YDT" else "AYT", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
                if (track == YksTrack.DIL && latestYdt != null) {
                    TextButton(enabled = !busy, onClick = { load(latestYdt, track.tests) }) {
                        Text("Son YDT’yi kullan · ${LocalDate.ofEpochDay(latestYdt.day).format(examDateFormat)}")
                    }
                }
            }
            val section = subject.section
            val counts = answers.getValue(subject)
            val invalid = !counts.fits(section)
            val fieldIndex = subject.ordinal
            Text("${section.name} · ${section.questions} soru", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CountField(correct[fieldIndex], { value ->
                    correct = ArrayList(correct).apply { set(fieldIndex, value) }
                }, "Doğru", !busy, Modifier.weight(1f), invalid, "${section.name} doğru")
                CountField(wrong[fieldIndex], { value ->
                    wrong = ArrayList(wrong).apply { set(fieldIndex, value) }
                }, "Yanlış", !busy, Modifier.weight(1f), invalid, "${section.name} yanlış")
            }
            Text(
                if (invalid) "Doğru ve yanlış toplamı ${section.questions} soruyu aşamaz."
                else "Boş ${section.questions - counts.correct - counts.wrong} · Net ${formatNet(counts.net(4))}",
                color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            gradeText, { gradeText = it.take(10) }, label = { Text("Diploma notu (isteğe bağlı)") },
            supportingText = { Text(if (invalidGrade) "0 ile 100 arasında bir not gir." else "OBP’yi yerleştirme tahminine ekler.") },
            isError = invalidGrade,
            enabled = !busy,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        if (grade != null) {
            FilterChip(selected = reducedObp, enabled = !busy, onClick = { reducedObp = !reducedObp }, label = { Text("OBP katsayısını yarıya indir") })
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${track.label} puan tahmini", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                when {
                    invalidCounts -> Text("Hatalı soru sayılarını düzelt.")
                    tytEstimate == null -> Text(tytScoreMinimum)
                    estimate == null -> Text(track.minimumMessage)
                    else -> {
                        Text(formatNet(estimate.exam), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.displaySmall)
                        estimate.placement?.let { Text("Y-${track.label} yerleştirme tahmini · ${formatNet(it)}") }
                    }
                }
            }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        if (estimate != null) {
            Text("Kaydedilen denemeye soru sayıları ve sınav puanı tahmini eklenir.",
                style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = {
                    val template = allBuiltInExamTemplates.first { it.id == track.resultTemplateId }
                    onSave(ExamResult(newBackupKey(), template, template.name, today, tests.map { answers.getValue(it.subject) }))
                },
                enabled = !busy && !invalidGrade,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Deneme olarak kaydet") }
        }
    }
}
