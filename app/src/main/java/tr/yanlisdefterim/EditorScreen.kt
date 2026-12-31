package tr.yanlisdefterim

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class EditorOptions(
    val startWithCamera: Boolean = false,
    val initialSubject: String = "",
    val captureFeedback: String? = null,
    val nextPendingId: Long? = null,
    val initialSource: String = "",
)

sealed interface EditorContinuation {
    data class Camera(val subject: String, val source: String = "") : EditorContinuation
    data class Pending(val id: Long) : EditorContinuation
}

private data class EditorRecord(val loaded: Boolean, val question: Question?)

@Composable
fun EditorScreen(
    id: Long?,
    entries: List<Question>,
    notebook: Notebook,
    options: EditorOptions,
    onClose: () -> Unit,
    onSaved: (SaveReceipt?, EditorContinuation?) -> Unit,
) {
    val record by produceState(EditorRecord(id == null, null), id) {
        if (id != null) value = EditorRecord(true, notebook.find(id))
    }
    if (!record.loaded) {
        LoadingPage()
        return
    }
    if (id != null && record.question == null) {
        Box(Modifier.padding(20.dp)) {
            EmptyPanel("Soru bulunamadı", "Bu kayıt defterde artık yok.") {
                Button(onClick = onClose) { Text("Geri dön") }
            }
        }
        return
    }
    QuestionEditor(record.question, entries, notebook, options, onClose, onSaved)
}

@Composable
private fun QuestionEditor(
    existing: Question?,
    entries: List<Question>,
    notebook: Notebook,
    options: EditorOptions,
    onClose: () -> Unit,
    onSaved: (SaveReceipt?, EditorContinuation?) -> Unit,
) {
    val recovered = remember { if (existing == null) notebook.photos.recoverDraft() else null }
    val startingSubject = existing?.subject ?: recovered?.subject ?: options.initialSubject.takeIf { value ->
        Subject.entries.any { it.name == value }
    }.orEmpty()
    var subject by rememberSaveable { mutableStateOf(startingSubject) }
    var topic by rememberSaveable { mutableStateOf((existing?.topic ?: recovered?.topic).orEmpty()) }
    var prompt by rememberSaveable { mutableStateOf((existing?.prompt ?: recovered?.prompt).orEmpty()) }
    var correctAnswer by rememberSaveable { mutableStateOf((existing?.correctAnswer ?: recovered?.correctAnswer).orEmpty()) }
    var originalAnswer by rememberSaveable { mutableStateOf((existing?.originalAnswer ?: recovered?.originalAnswer).orEmpty()) }
    val startingSource = existing?.source ?: if (recovered == null) options.initialSource else ""
    var source by rememberSaveable { mutableStateOf(recovered?.source ?: startingSource) }
    var reason by rememberSaveable { mutableStateOf((existing?.reason ?: recovered?.reason).orEmpty()) }
    var hint by rememberSaveable { mutableStateOf((existing?.hint ?: recovered?.hint).orEmpty()) }
    var explanation by rememberSaveable { mutableStateOf((existing?.explanation ?: recovered?.explanation).orEmpty()) }
    var nextStep by rememberSaveable { mutableStateOf((existing?.nextStep ?: recovered?.nextStep).orEmpty()) }
    var mistakeType by rememberSaveable { mutableStateOf((existing?.mistakeType ?: recovered?.mistakeType).orEmpty()) }
    var keepPhoto by rememberSaveable { mutableStateOf(existing?.photoName != null) }
    var stagedPhoto by rememberSaveable { mutableStateOf(recovered?.stagedPhoto) }
    var busy by remember { mutableStateOf(false) }
    var returnedToReview by rememberSaveable { mutableStateOf(false) }
    var editingPhoto by rememberSaveable { mutableStateOf(false) }
    var photoEditFailed by remember { mutableStateOf(false) }
    var showSubjects by remember { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var showTopic by rememberSaveable { mutableStateOf(topic.isNotBlank()) }
    var actionError by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmRemovePhoto by rememberSaveable { mutableStateOf(false) }
    var showNotes by rememberSaveable {
        mutableStateOf(listOf(originalAnswer, source, reason, hint, explanation, nextStep, mistakeType).any(String::isNotBlank))
    }
    val scope = rememberCoroutineScope()
    val photo = stagedPhoto?.let(notebook.photos::staged)
        ?: existing?.photoName?.takeIf { keepPhoto }?.let(notebook.photos::saved)
    val draft = Draft(
        subject, topic, prompt, correctAnswer, originalAnswer, source, reason, keepPhoto, stagedPhoto,
        hint = hint, explanation = explanation, nextStep = nextStep, mistakeType = mistakeType,
    )
    val needsPrompt = prompt.isBlank() && photo?.isFile != true
    val finishingAnswer = existing?.hasAnswer == false
    val dirty = subject != startingSubject || topic != existing?.topic.orEmpty() ||
        prompt != existing?.prompt.orEmpty() || correctAnswer != existing?.correctAnswer.orEmpty() ||
        originalAnswer != existing?.originalAnswer.orEmpty() || source != startingSource ||
        reason != existing?.reason.orEmpty() || keepPhoto != (existing?.photoName != null) ||
        stagedPhoto != null || hint != existing?.hint.orEmpty() || explanation != existing?.explanation.orEmpty() ||
        nextStep != existing?.nextStep.orEmpty() || mistakeType != existing?.mistakeType.orEmpty()
    LaunchedEffect(draft) {
        if (existing == null && !busy) {
            if (dirty || recovered != null) notebook.photos.rememberDraft(draft)
            else notebook.photos.clearDraft()
        }
    }

    fun discardAndClose() {
        if (existing == null) notebook.photos.clearDraft()
        stagedPhoto?.let(notebook.photos::discard)
        onClose()
    }

    BackHandler {
        if (!busy) {
            if (dirty) confirmDiscard = true else discardAndClose()
        }
    }

    val context = LocalContext.current
    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    var cameraDenied by rememberSaveable { mutableStateOf(false) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraDenied = !granted
        if (granted) cameraOpen = true
    }

    fun requestCamera() {
        cameraDenied = false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            cameraOpen = true
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    var cameraLaunchHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(options.startWithCamera) {
        if (options.startWithCamera && !cameraLaunchHandled && recovered == null) {
            cameraLaunchHandled = true
            requestCamera()
        }
    }

    var captureFeedback by rememberSaveable { mutableStateOf(options.captureFeedback) }
    LaunchedEffect(cameraOpen, captureFeedback) {
        if (cameraOpen && captureFeedback != null) {
            delay(3300)
            captureFeedback = null
        }
    }

    if (cameraOpen) {
        CameraScreen(notebook.photos, subject = subject, feedback = captureFeedback, onClose = {
            cameraOpen = false
            captureFeedback = null
        }) { name ->
            if (existing == null) notebook.photos.rememberDraft(draft.copy(stagedPhoto = name))
            stagedPhoto?.let(notebook.photos::discard)
            stagedPhoto = name
            cameraOpen = false
            captureFeedback = null
            if (subject.isBlank()) showSubjects = true
        }
    }

    val suggestions = remember(entries, subject, topic, showTopic) {
        suggestedTopics(entries, subject, topic, limit = if (showTopic) 5 else 1)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box {
                OutlinedButton(
                    onClick = { showSubjects = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(if (subject.isBlank()) "Ders seç" else Subject.labelFor(subject), Modifier.weight(1f))
                    MenuChevron()
                }
                DropdownMenu(expanded = showSubjects, onDismissRequest = { showSubjects = false }) {
                    Subject.entries.forEach { item ->
                        DropdownMenuItem(text = { Text(item.label) }, onClick = {
                            subject = item.name
                            showSubjects = false
                        })
                    }
                }
            }
            if (attempted && !draft.validSubject) FormError("Bir ders seç.")
            if (recovered != null) Text("Taslağın geri getirildi.")
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Soru", style = MaterialTheme.typography.titleLarge)
                    if (photo != null) QuestionPhoto(photo)
                    if (finishingAnswer) {
                        AnswerField(correctAnswer, { correctAnswer = it }, "Doğru cevap", busy)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = ::requestCamera,
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            CameraGlyph()
                            Text(if (photo == null) "Fotoğraf çek" else "Yeniden çek")
                        }
                        if (photo != null) {
                            TextButton(
                                onClick = {
                                    photoEditFailed = false
                                    editingPhoto = true
                                },
                                enabled = !busy && photo.isFile,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Fotoğrafı düzenle") }
                            TextButton(
                                onClick = { confirmRemovePhoto = true },
                                enabled = !busy,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) { Text("Fotoğrafı kaldır") }
                        }
                    }
                    if (cameraDenied) {
                        FormError("Fotoğraf çekmek için kamera izni gerekiyor. İstersen soruyu yazabilirsin.")
                        TextButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            })
                        }) { Text("Kamera izni ayarları") }
                    }
                    FormField(prompt, { prompt = it }, "Soru metni", busy, attempted && needsPrompt, 2)
                    if (attempted && needsPrompt) FormError("Soru metnini yaz veya fotoğraf çek.")
                }
            }

            if (!finishingAnswer) {
                AnswerField(correctAnswer, { correctAnswer = it }, "Doğru cevap (isteğe bağlı)", busy)
            }
            if (showTopic) {
                FormField(topic, { topic = it }, "Konu (isteğe bağlı)", busy)
            }
            if (!showTopic || suggestions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!showTopic) {
                        TextButton(
                            onClick = { showTopic = true },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Konu ekle") }
                    }
                    suggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = {
                                topic = suggestion
                                showTopic = true
                            },
                            label = { Text(suggestion, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            if (showNotes) {
                FormField(originalAnswer, { originalAnswer = it }, "Önceki cevabın (isteğe bağlı)", busy)
                FormField(source, { source = it }, "Kaynak (isteğe bağlı)", busy)
                Text("Hata türü (isteğe bağlı)", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MistakeType.entries.forEach { type ->
                        FilterChip(
                            selected = mistakeType == type.name,
                            onClick = { mistakeType = if (mistakeType == type.name) "" else type.name },
                            label = { Text(type.label) },
                            enabled = !busy,
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                FormField(reason, { reason = it }, "Hata nedeni (isteğe bağlı)", busy, minLines = 2)
                FormField(hint, { hint = it }, "İpucu (isteğe bağlı)", busy)
                FormField(explanation, { explanation = it }, "Çözüm açıklaması (isteğe bağlı)", busy, minLines = 2)
                FormField(nextStep, { nextStep = it }, "Bir dahaki sefere (isteğe bağlı)", busy)
            } else {
                TextButton(
                    onClick = { showNotes = true },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Kaynak ve hata notu ekle") }
            }
            if (existing != null) {
                if (returnedToReview) Text("Kart bugün tekrar sırasına eklendi.")
                if (existing.hasAnswer && existing.dueDay == null && !returnedToReview) {
                    OutlinedButton(
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            busy = true
                            actionError = null
                            scope.launch {
                                try {
                                    val returned = notebook.returnToReview(existing)
                                    actionError = if (returned) null else "Kart değişti. Soruyu yeniden aç."
                                    if (returned) returnedToReview = true
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    actionError = "Kart tekrar sırasına alınamadı."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                    ) { Text("Tekrar sırasına al") }
                }
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Soruyu sil", color = MaterialTheme.colorScheme.error) }
            }
        }
        actionError?.let { message ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                FormError(message)
            }
        }
        fun save(continuation: EditorContinuation? = null) {
            if (busy) return
            attempted = true
            if (!draft.validSubject || needsPrompt) {
                actionError = "Bir ders seç ve fotoğraf çek veya soruyu yaz."
                return
            }
            busy = true
            actionError = null
            scope.launch {
                try {
                    val receipt = notebook.save(existing?.id, draft)
                    onSaved(receipt, continuation)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    actionError = "Soru kaydedilemedi. Bilgilerin burada, yeniden deneyebilirsin."
                } finally {
                    busy = false
                }
            }
        }

        val continuation = when {
            existing == null && stagedPhoto != null && draft.validSubject && !needsPrompt ->
                EditorContinuation.Camera(subject, source.takeIf { options.initialSource.isNotBlank() }.orEmpty())
            finishingAnswer && correctAnswer.isNotBlank() && options.nextPendingId != null ->
                EditorContinuation.Pending(options.nextPendingId)
            else -> null
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Button(
                onClick = { save() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (busy) "Lütfen bekle" else "Kaydet") }
            if (continuation != null) {
                OutlinedButton(
                    onClick = { save(continuation) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(when (continuation) {
                        is EditorContinuation.Camera -> "Kaydet ve aynı derse fotoğraf çek"
                        is EditorContinuation.Pending -> "Kaydet ve sıradaki soruya geç"
                    })
                }
            }
        }
    }

    if (editingPhoto && photo != null) {
        PhotoEditDialog(photo, busy, photoEditFailed, onClose = { editingPhoto = false }) { edit ->
            busy = true
            photoEditFailed = false
            scope.launch {
                try {
                    val edited = notebook.photos.stageEdit(photo, edit)
                    if (existing == null) notebook.photos.rememberDraft(draft.copy(stagedPhoto = edited))
                    stagedPhoto?.let(notebook.photos::discard)
                    stagedPhoto = edited
                    editingPhoto = false
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    photoEditFailed = true
                } finally {
                    busy = false
                }
            }
        }
    }
    if (confirmRemovePhoto && photo != null) {
        AlertDialog(
            onDismissRequest = { confirmRemovePhoto = false },
            title = { Text("Fotoğraf kaldırılsın mı?") },
            text = { Text("Yazdığın bilgiler korunacak.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemovePhoto = false
                    stagedPhoto?.let(notebook.photos::discard)
                    stagedPhoto = null
                    keepPhoto = false
                }) { Text("Kaldır") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemovePhoto = false }) { Text("Vazgeç") }
            },
        )
    }
    if (confirmDiscard) {
        val canKeep = existing == null && draft.hasDraftContent
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(if (canKeep) "Taslağı saklamak ister misin?" else "Taslak silinsin mi?") },
            text = {
                Text(if (canKeep) "Hazır olduğunda taslağına dönüp devam edebilirsin."
                else "Kaydedilmemiş değişiklikler silinecek.")
            },
            confirmButton = {
                if (canKeep) {
                    TextButton(onClick = {
                        notebook.photos.rememberDraft(draft)
                        onClose()
                    }) { Text("Taslağı sakla") }
                } else {
                    TextButton(onClick = ::discardAndClose) { Text("Taslağı sil") }
                }
            },
            dismissButton = {
                FlowRow {
                    TextButton(onClick = { confirmDiscard = false }) { Text("Devam et") }
                    if (canKeep) TextButton(onClick = ::discardAndClose) { Text("Taslağı sil") }
                }
            },
        )
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Soru silinsin mi?") },
            text = { Text("Soru, varsa fotoğrafı ve tekrar ilerlemesi silinecek.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        busy = true
                        scope.launch {
                            try {
                                notebook.delete(existing)
                                discardAndClose()
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                actionError = "Soru silinemedi. Yeniden dene."
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun AnswerField(value: String, onChange: (String) -> Unit, label: String, busy: Boolean) {
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FormField(value, onChange, label, busy, minLines = 2)
        if (value.isBlank() || value in answerChoices) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                answerChoices.forEach { choice ->
                    FilterChip(
                        selected = value == choice,
                        onClick = {
                            focus.clearFocus()
                            onChange(if (value == choice) "" else choice)
                        },
                        label = { Text(choice) },
                        enabled = !busy,
                        modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).semantics {
                            contentDescription = "Doğru cevap, $choice seçeneği"
                        },
                    )
                }
            }
        }
    }
}

private val answerChoices = listOf("A", "B", "C", "D", "E")

@Composable
private fun FormField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    busy: Boolean,
    invalid: Boolean = false,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = !busy,
        isError = invalid,
        supportingText = if (invalid && minLines == 1) { { Text("Bu alanı doldur.") } } else null,
        singleLine = minLines == 1,
        minLines = minLines,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun FormError(message: String) {
    Text(
        message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}
