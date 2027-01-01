package tr.yanlisdefterim

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val examDateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("tr-TR"))

@Composable
internal fun ExamResultForm(
    template: ExamTemplate,
    existing: ExamResult?,
    today: Long,
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (ExamResult) -> Unit,
) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var scoreText by rememberSaveable {
        mutableStateOf(existing?.score?.toBigDecimal()?.stripTrailingZeros()?.toPlainString().orEmpty().replace('.', ','))
    }
    var showReportedScore by rememberSaveable { mutableStateOf(existing?.score != null) }
    val score = parseExamScore(scoreText)
    val invalidScore = scoreText.isNotBlank() && score == null
    var day by rememberSaveable { mutableLongStateOf(existing?.day ?: today) }
    var correct by rememberSaveable { mutableStateOf<List<String>>(template.sections.indices.map {
        existing?.answers?.get(it)?.correct?.toString().orEmpty()
    }) }
    var wrong by rememberSaveable { mutableStateOf<List<String>>(template.sections.indices.map {
        existing?.answers?.get(it)?.wrong?.toString().orEmpty()
    }) }
    val answers = template.sections.indices.map { index ->
        ExamAnswers(correct[index].toIntOrNull() ?: 0, wrong[index].toIntOrNull() ?: 0)
    }
    val errors = answers.zip(template.sections).map { (counts, section) -> !counts.fits(section) }
    val automaticScore = template.calculateScore(answers)
    val hasCounts = correct.any(String::isNotEmpty) || wrong.any(String::isNotEmpty)
    val date = LocalDate.ofEpochDay(day)
    ExamFormPanel(if (existing == null) "Deneme sonucu ekle" else "Deneme sonucunu düzenle", busy, onClose) {
        Text(template.name, style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            title, { title = it.take(80) }, label = { Text("Deneme adı (isteğe bağlı)") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = {
            DatePickerDialog(context, { _, y, m, d -> day = LocalDate.of(y, m + 1, d).toEpochDay() },
                date.year, date.monthValue - 1, date.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
            }.show()
        }, enabled = !busy) { Text("Tarih · ${date.format(examDateFormat)}") }
        Text("Doğru veya yanlış alanı boşsa 0 sayılır. Boş soru sayısı otomatik hesaplanır.")
        template.sections.forEachIndexed { index, section ->
            val counts = answers[index]
            Text("${section.name} · ${section.questions} soru", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CountField(correct[index], { value ->
                    correct = ArrayList(correct).apply { set(index, value) }
                }, "Doğru", !busy, Modifier.weight(1f), errors[index])
                CountField(wrong[index], { value ->
                    wrong = ArrayList(wrong).apply { set(index, value) }
                }, "Yanlış", !busy, Modifier.weight(1f), errors[index])
            }
            if (errors[index]) {
                Text("Doğru ve yanlış toplamı ${section.questions} soruyu aşamaz.", color = MaterialTheme.colorScheme.error)
            } else {
                Text("Boş ${section.questions - counts.correct - counts.wrong} · Net ${formatNet(counts.net(template.penaltyDivisor))}")
            }
        }
        if (errors.none { it }) {
            if (automaticScore != null) {
                Text(automaticScore.text, style = MaterialTheme.typography.titleMedium)
            } else {
                Text(template.yksTrack()?.unavailableScoreMessage ?: "Puan için soru sayılarını kontrol et.")
            }
        }
        Text(template.scoreExplanation, style = MaterialTheme.typography.bodySmall)
        if (showReportedScore) {
            OutlinedTextField(
                scoreText,
                { scoreText = it.take(12) },
                label = { Text("Belge puanı (isteğe bağlı)") },
                supportingText = {
                    Text(if (invalidScore) "0 ile 500 arasında bir puan gir." else "Doluysa grafikte bu puan kullanılır.")
                },
                singleLine = true,
                enabled = !busy,
                isError = invalidScore,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            TextButton(onClick = { showReportedScore = true }, enabled = !busy) { Text("Belge puanı ekle") }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Button(
            enabled = !busy && !invalidScore && errors.none { it } && (hasCounts || score != null),
            onClick = {
                onSave(ExamResult(existing?.id ?: newBackupKey(), template, title.trim().ifBlank { template.name }, day, answers, score))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Sonucu kaydet") }
    }
}

@Composable
internal fun ExamTemplateForm(
    busy: Boolean,
    error: String?,
    onClose: () -> Unit,
    onSave: (ExamTemplate) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var divisor by rememberSaveable { mutableStateOf("4") }
    var names by rememberSaveable { mutableStateOf<List<String>>(listOf("")) }
    var sizes by rememberSaveable { mutableStateOf<List<String>>(listOf("")) }
    val sections = names.zip(sizes) { name, size -> ExamSection(name.trim(), size.toIntOrNull() ?: 0) }
    val duplicates = sections.filter { it.name.isNotBlank() }.distinctBy { searchKey(it.name) }.size <
        sections.count { it.name.isNotBlank() }
    val penalty = divisor.toIntOrNull()
    val valid = title.isNotBlank() && penalty != null && penalty in 0..20 &&
        !duplicates && sections.all { it.name.isNotBlank() && it.questions in 1..500 }

    ExamFormPanel("Özel deneme şablonu", busy, onClose) {
        OutlinedTextField(
            title, { title = it.take(80) }, label = { Text("Şablon adı") },
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
        )
        CountField(divisor, { divisor = it }, "Kaç yanlış bir doğruyu götürür?", !busy, Modifier.fillMaxWidth())
        Text("Ceza yoksa 0 gir. Ceza kuralı 0–20 arasında olabilir.")
        sections.forEachIndexed { index, _ ->
            Text("Bölüm ${index + 1}", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                names[index], { value -> names = ArrayList(names).apply { set(index, value.take(80)) } },
                label = { Text("Bölüm adı") },
                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            )
            CountField(sizes[index], { value ->
                sizes = ArrayList(sizes).apply { set(index, value) }
            }, "Soru sayısı (1–500)", !busy, Modifier.fillMaxWidth())
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    names = names + ""
                    sizes = sizes + ""
                },
                enabled = !busy && names.size < 16,
            ) { Text("Bölüm ekle") }
            if (names.size > 1) TextButton(
                onClick = {
                    names = names.dropLast(1)
                    sizes = sizes.dropLast(1)
                },
                enabled = !busy,
            ) { Text("Son bölümü kaldır") }
        }
        if (duplicates) Text("Bölüm adları birbirinden farklı olmalı.", color = MaterialTheme.colorScheme.error)
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
        Button(
            onClick = { onSave(ExamTemplate(newBackupKey(), title.trim(), requireNotNull(penalty), sections)) },
            enabled = valid && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Şablonu kaydet") }
    }
}

@Composable
internal fun ExamFormPanel(
    title: String,
    busy: Boolean,
    onClose: () -> Unit,
    closeLabel: String = "Vazgeç",
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = { if (!busy) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.headlineMedium)
                    TextButton(onClick = onClose, enabled = !busy) { Text(closeLabel) }
                    content()
                }
            }
        }
    }
}

@Composable
internal fun CountField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    invalid: Boolean = false,
    accessibilityLabel: String? = null,
) {
    OutlinedTextField(
        value,
        { input -> if (input.length <= 3 && input.all { it in '0'..'9' }) onChange(input) },
        label = { Text(label) },
        singleLine = true,
        isError = invalid,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = if (accessibilityLabel == null) modifier else modifier.semantics {
            contentDescription = accessibilityLabel
        },
    )
}
