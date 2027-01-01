package tr.yanlisdefterim

import android.app.Application
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface WorksheetPreview {
    data object Loading : WorksheetPreview
    data class Failed(val detail: String) : WorksheetPreview
    data class Ready(val file: File, val pages: Int) : WorksheetPreview
}

internal data class WorksheetSaveStatus(val busy: Boolean = false, val message: String? = null)

internal class WorksheetSaveModel(application: Application) : AndroidViewModel(application) {
    private val resolver = application.contentResolver
    private val mutableStatus = MutableStateFlow(WorksheetSaveStatus())
    val status = mutableStatus.asStateFlow()

    fun clearMessage() {
        if (!mutableStatus.value.busy) mutableStatus.value = WorksheetSaveStatus()
    }

    fun save(file: File, uri: Uri) {
        if (mutableStatus.value.busy) return
        val failure = WorksheetSaveStatus(message = "PDF kaydedilemedi. Başka bir konum seçip yeniden dene.")
        // Open the exact preview before its screen can release the temporary file.
        val input = try {
            file.inputStream()
        } catch (_: IOException) {
            mutableStatus.value = failure
            return
        }
        mutableStatus.value = WorksheetSaveStatus(busy = true)
        viewModelScope.launch {
            mutableStatus.value = try {
                input.use { source ->
                    withContext(Dispatchers.IO) {
                        val output = resolver.openOutputStream(uri, "wt")
                            ?: throw IOException("Cannot open worksheet destination")
                        output.use { source.copyTo(it) }
                    }
                }
                WorksheetSaveStatus(message = "PDF kaydedildi.")
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                failure
            }
        }
    }
}

@Composable
internal fun WorksheetScreen(questions: List<Question>, photos: QuestionPhotos) {
    val context = LocalContext.current
    val saveModel: WorksheetSaveModel = viewModel()
    val saveStatus by saveModel.status.collectAsStateWithLifecycle()
    var includeAnswers by rememberSaveable { mutableStateOf(false) }
    var textPreview by rememberSaveable { mutableStateOf(false) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf<String?>(null) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val preview by key(questions, includeAnswers, retry) {
        produceState<WorksheetPreview>(WorksheetPreview.Loading) {
            var temporary: File? = null
            try {
                value = withContext(Dispatchers.IO) {
                    val file = File.createTempFile("worksheet-", ".pdf", context.cacheDir).also { temporary = it }
                    file.outputStream().use { writeWorksheetPdf(questions, photos, includeAnswers, it) }
                    WorksheetPreview.Ready(file, readPdf(file) { it.pageCount })
                }
                awaitCancellation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                value = WorksheetPreview.Failed(
                    if (error is WorksheetPhotoException) {
                        "${error.questionNumber}. sorunun fotoğrafı açılamadı. Fotoğrafı yeniden ekle veya soruyu seçimden çıkar."
                    } else {
                        "Yeniden dene veya soru seçimini değiştir."
                    },
                )
            } finally {
                withContext(Dispatchers.IO + NonCancellable) { temporary?.delete() }
            }
        }
    }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        pickerOpen = false
        destination = uri?.toString()
    }
    val busy = pickerOpen || destination != null || saveStatus.busy
    BackHandler(enabled = destination != null || saveStatus.busy) {}
    LaunchedEffect(preview, destination) {
        val uri = destination?.let(Uri::parse) ?: return@LaunchedEffect
        when (val document = preview) {
            WorksheetPreview.Loading -> return@LaunchedEffect
            is WorksheetPreview.Failed -> message = "PDF kaydedilemedi. Önizlemeyi yeniden oluştur."
            is WorksheetPreview.Ready -> saveModel.save(document.file, uri)
        }
        destination = null
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(
                    value = includeAnswers, enabled = !busy, role = Role.Switch,
                    onValueChange = {
                        includeAnswers = it
                        message = null
                        saveModel.clearMessage()
                    },
                ).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Cevap anahtarı", Modifier.weight(1f))
            Switch(checked = includeAnswers, onCheckedChange = null, enabled = !busy)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (val document = preview) {
                WorksheetPreview.Loading -> LoadingPage()
                is WorksheetPreview.Failed -> Box(Modifier.padding(20.dp)) {
                    EmptyPanel("PDF hazırlanamadı", document.detail) {
                        Button(onClick = { retry++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Yeniden dene")
                        }
                    }
                }
                is WorksheetPreview.Ready -> if (textPreview) {
                    WorksheetTextPreview(questions, includeAnswers)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(document.pages) { index -> WorksheetPage(document.file, index, document.pages) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            if (preview is WorksheetPreview.Ready) {
                TextButton(
                    onClick = { textPreview = !textPreview },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (textPreview) "Sayfa görünümüne dön" else "Metin önizlemesi") }
            }
            (message ?: saveStatus.message)?.let {
                Text(it, Modifier.padding(bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
            Button(
                enabled = preview is WorksheetPreview.Ready && !busy,
                onClick = {
                    message = null
                    saveModel.clearMessage()
                    pickerOpen = true
                    try {
                        saveFile.launch("Yanlis-Defterim-Calisma-Kagidi.pdf")
                    } catch (_: ActivityNotFoundException) {
                        pickerOpen = false
                        message = "Dosya seçici açılamadı."
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (destination != null || saveStatus.busy) "PDF kaydediliyor…" else "PDF’yi kaydet") }
        }
    }
}

@Composable
private fun WorksheetTextPreview(questions: List<Question>, includeAnswers: Boolean) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(questions.size) { index ->
            val question = questions[index]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${index + 1}. Soru", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                if (question.prompt.isNotBlank()) Text(question.prompt)
                if (question.photoName != null) Text("Bu soruda fotoğraf var.")
            }
        }
        if (includeAnswers) {
            item { Text("Cevap anahtarı", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            items(questions.size) { index ->
                Text("${index + 1}. ${questions[index].correctAnswer.ifBlank { "Cevap eklenmemiş." }}")
            }
        }
    }
}

@Composable
private fun WorksheetPage(file: File, index: Int, count: Int) {
    val page by produceState<Result<Bitmap>?>(null, file, index) {
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(readPdf(file) { renderer ->
                    renderer.openPage(index).use { pdfPage ->
                        val width = 1000
                        val height = (width.toFloat() * pdfPage.height / pdfPage.width).toInt()
                        createBitmap(width, height).apply {
                            eraseColor(Color.WHITE)
                            pdfPage.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                })
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Sayfa ${index + 1} / $count", style = MaterialTheme.typography.labelMedium)
        Box(
            Modifier.fillMaxWidth().aspectRatio(595f / 842f)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentAlignment = Alignment.Center,
        ) {
            val rendered = page
            if (rendered == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(0.5f))
            } else {
                rendered.fold(
                    onSuccess = { Image(it.asImageBitmap(), "Çalışma kâğıdı, sayfa ${index + 1}", Modifier.fillMaxSize()) },
                    onFailure = { Text("Sayfa görüntülenemedi.") },
                )
            }
        }
    }
}

private fun <T> readPdf(file: File, block: (PdfRenderer) -> T): T {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = try {
        PdfRenderer(descriptor)
    } catch (error: Exception) {
        descriptor.close()
        throw error
    }
    return renderer.use(block)
}
