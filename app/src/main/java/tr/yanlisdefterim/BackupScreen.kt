package tr.yanlisdefterim

import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

data class BackupStatus(
    val busy: Boolean = false,
    val message: String? = null,
    val failed: Boolean = false,
    val preview: ImportResult? = null,
)

class BackupModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NotebookApplication
    private val mutableStatus = MutableStateFlow(BackupStatus())
    val status = mutableStatus.asStateFlow()
    private var prepared: PreparedImport? = null

    fun export(uri: Uri) = run("Yedek hazırlanıyor…", "Yedek kaydedilemedi. Başka bir konum seçip tekrar dene.") {
        val count = app.backup.exportTo {
            app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open destination")
        }
        "$count soru yedeklendi."
    }

    fun preview(uri: Uri) = run("Yedek kontrol ediliyor…", "Yedek okunamadı. Dosyayı kontrol edip tekrar dene.") {
        clearPreview()
        prepared = app.backup.prepareImport {
            app.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open backup")
        }
        null
    }

    fun cancelPreview() {
        clearPreview()
        mutableStatus.value = BackupStatus()
    }

    override fun onCleared() {
        clearPreview()
        super.onCleared()
    }

    private fun clearPreview() {
        prepared?.close()
        prepared = null
    }

    fun confirmImport() = run("Yedek içe aktarılıyor…", "Yedek içe aktarılamadı. Dosyayı kontrol edip tekrar dene.") {
        val source = prepared ?: return@run null
        prepared = null
        val result = try {
            app.backup.applyImport(source)
        } finally {
            source.close()
        }
        buildString {
            append("${result.added} soru eklendi, ${result.kept} mevcut soru korundu.")
            if (result.photosRecovered > 0) append(" ${result.photosRecovered} fotoğraf geri getirildi.")
            if (result.examResultsAdded > 0) append(" ${result.examResultsAdded} deneme eklendi.")
            if (result.examTemplatesAdded > 0) append(" ${result.examTemplatesAdded} şablon eklendi.")
            if (result.studySetsAdded > 0) append(" ${result.studySetsAdded} çalışma listesi eklendi.")
        }
    }

    private fun run(progress: String, fallback: String, operation: suspend () -> String?) {
        if (mutableStatus.value.busy) return
        mutableStatus.value = BackupStatus(busy = true, message = progress)
        viewModelScope.launch {
            try {
                val message = operation()
                mutableStatus.value = BackupStatus(message = message, preview = prepared?.preview)
            } catch (error: CancellationException) {
                mutableStatus.value = BackupStatus()
                throw error
            } catch (error: BackupException) {
                val message = when (error.reason) {
                    BackupException.Reason.INVALID_ARCHIVE -> "Bu dosya geçerli bir Yanlış Defterim yedeği değil veya hasarlı."
                    BackupException.Reason.NEWER_FORMAT -> "Bu yedek daha yeni bir sürümle oluşturulmuş. Uygulamayı güncelle."
                    BackupException.Reason.MISSING_PHOTO -> "Bir soru fotoğrafı eksik. Fotoğrafı yeniden ekleyip yedekle."
                    BackupException.Reason.FILE_TOO_LARGE -> "Dosya çok büyük veya yeterli boş alan yok."
                }
                mutableStatus.value = BackupStatus(message = message, failed = true)
            } catch (_: Exception) {
                mutableStatus.value = BackupStatus(message = fallback, failed = true)
            }
        }
    }
}

@Composable
fun BackupScreen(model: BackupModel) {
    val state by model.status.collectAsStateWithLifecycle()
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        it?.let(model::export)
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::preview)
    }
    BackHandler(enabled = state.busy) {}
    state.preview?.let { preview ->
        AlertDialog(
            onDismissRequest = model::cancelPreview,
            title = { Text("İçe aktarma önizlemesi") },
            text = {
                Text(buildString {
                    append("${preview.added} yeni soru · ${preview.kept} kayıt korunacak · ${preview.photosRecovered} fotoğraf onarılacak")
                    if (preview.examResultsAdded > 0) append("\n${preview.examResultsAdded} deneme eklenecek.")
                    if (preview.examTemplatesAdded > 0) append("\n${preview.examTemplatesAdded} şablon eklenecek.")
                    if (preview.studySetsAdded > 0) append("\n${preview.studySetsAdded} çalışma listesi eklenecek.")
                })
            },
            confirmButton = { TextButton(onClick = { model.confirmImport() }) { Text("İçe aktar") } },
            dismissButton = { TextButton(onClick = model::cancelPreview) { Text("Vazgeç") } },
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Defter yedeği", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Sorularını, fotoğraflarını, çalışma listelerini, denemelerini, tekrar ilerlemeni ve ödüllerini bir ZIP dosyasına kaydet.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(
            onClick = { createFile.launch("yanlis-defterim-${LocalDate.now()}.zip") },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Yedeği dışa aktar") }
        OutlinedButton(
            onClick = { openFile.launch(arrayOf("*/*")) },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Yedeği içe aktar") }
        Text(
            "İçe aktarma eksik soruları geri getirir ve mevcut sorularını korur.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        state.message?.let { message ->
            Surface(
                color = if (state.failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (state.failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            ) { Text(message, Modifier.padding(16.dp)) }
        }
        OpenSourceLicenses()
    }
}
