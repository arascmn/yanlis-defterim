package tr.yanlisdefterim

import android.app.Application
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.IntentCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal sealed interface SharedImageState {
    data object Idle : SharedImageState
    data class Incoming(val uri: Uri) : SharedImageState
    data object DraftConflict : SharedImageState
    data object Importing : SharedImageState
    data object DraftReady : SharedImageState
    data object Failed : SharedImageState
}

private const val MAX_SHARED_IMAGE_BYTES = 32L * 1024 * 1024
private const val MAX_SHARED_IMAGE_PIXELS = 64_000_000L

private fun Intent.sharedImageUri(): Uri? {
    if (type?.startsWith("image/") != true || data != null) return null
    val clip = clipData
    if (clip != null && clip.itemCount != 1) return null
    val stream = IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
    if (stream == null && hasExtra(Intent.EXTRA_STREAM)) return null
    val clipped = clip?.getItemAt(0)?.uri
    if (stream != null && clipped != null && stream != clipped) return null
    return (stream ?: clipped)?.takeIf {
        it.scheme == ContentResolver.SCHEME_CONTENT && !it.authority.isNullOrBlank()
    }
}

internal class SharedImageModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NotebookApplication
    private val mutableState = MutableStateFlow<SharedImageState>(SharedImageState.Idle)
    val state = mutableState.asStateFlow()
    private var importJob: Job? = null

    fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || mutableState.value != SharedImageState.Idle) return
        val uri = try {
            intent.sharedImageUri()
        } catch (_: RuntimeException) {
            Log.w("SharedImage", "Unreadable share payload")
            null
        }
        mutableState.value = if (uri == null) SharedImageState.Failed else SharedImageState.Incoming(uri)
    }

    fun openIncoming(editorOpen: Boolean) {
        val incoming = mutableState.value as? SharedImageState.Incoming ?: return
        val photos = app.notebook.photos
        if (editorOpen || photos.recoverDraft() != null) {
            mutableState.value = SharedImageState.DraftConflict
            return
        }
        mutableState.value = SharedImageState.Importing
        importJob = viewModelScope.launch {
            var staged: File? = null
            var stored = false
            mutableState.value = try {
                val name = withContext(Dispatchers.IO) {
                    val file = photos.createCapture().also { staged = it }
                    val job = currentCoroutineContext()
                    val source = app.contentResolver.openInputStream(incoming.uri)
                        ?: throw IOException("Image stream unavailable")
                    source.use { input ->
                        file.outputStream().use { output ->
                            input.copyWithLimit(output, MAX_SHARED_IMAGE_BYTES) { job.ensureActive() }
                        }
                    }
                    job.ensureActive()
                    val bitmap = decodePhoto(
                        file, maxEdge = 1600, software = true, maxSourcePixels = MAX_SHARED_IMAGE_PIXELS,
                    ) ?: throw IOException("Invalid image")
                    bitmap.recycle()
                    file.name
                }
                photos.rememberDraft(
                    Draft(
                        subject = "", topic = "", prompt = "", correctAnswer = "",
                        originalAnswer = "", source = "", reason = "", keepPhoto = false, stagedPhoto = name,
                    ),
                )
                stored = true
                SharedImageState.DraftReady
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                Log.w("SharedImage", "Shared image could not be imported")
                SharedImageState.Failed
            } finally {
                if (!stored) withContext(Dispatchers.IO + NonCancellable) { staged?.delete() }
            }
        }
    }

    fun cancelImport() {
        if (mutableState.value != SharedImageState.Importing) return
        importJob?.cancel()
        importJob = null
        dismiss()
    }

    fun dismiss() {
        mutableState.value = SharedImageState.Idle
    }
}
