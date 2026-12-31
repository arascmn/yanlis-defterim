package tr.yanlisdefterim

import android.content.Context
import android.view.ViewOutlineProvider
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.io.IOException

@Composable
fun CameraScreen(
    photos: QuestionPhotos,
    feedback: String?,
    onClose: () -> Unit,
    subject: String = "",
    onCaptured: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val acceptCapture by rememberUpdatedState(onCaptured)
    val camera = remember(context, lifecycle) { NotebookCamera(context) }
    var error by remember { mutableStateOf<String?>(null) }
    var ready by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val close = { if (!saving) onClose() }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DisposableEffect(camera, lifecycle) {
            val future = camera.controller.initializationFuture
            var active = true
            fun failed() { error = "Kamera açılamadı. Metinle devam edebilirsin." }
            val observer = androidx.lifecycle.Observer<PreviewView.StreamState> { state ->
                ready = state == PreviewView.StreamState.STREAMING
            }
            camera.preview.previewStreamState.observe(lifecycle, observer)
            future.addListener({
                if (active) {
                    try {
                        future.get()
                        camera.controller.bindToLifecycle(lifecycle)
                        camera.preview.controller = camera.controller
                    } catch (_: Exception) {
                        failed()
                    }
                }
            }, camera.executor)
            onDispose {
                active = false
                camera.preview.previewStreamState.removeObserver(observer)
                camera.preview.controller = null
                camera.controller.unbind()
                camera.pending?.delete()
                camera.pending = null
            }
        }

        Surface(color = Color(0xFF101625), contentColor = Color.White) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = close,
                        enabled = !saving,
                        modifier = Modifier.size(48.dp),
                    ) { Icon(Icons.Default.Close, contentDescription = "Kamerayı kapat") }
                    if (subject.isNotBlank()) {
                        Text(
                            Subject.labelFor(subject),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.aspectRatio(4f / 3f).clipToBounds()) {
                        AndroidView(factory = { camera.preview }, modifier = Modifier.matchParentSize())
                        if (ready) Box(Modifier.matchParentSize().border(2.dp, Color.White.copy(alpha = 0.8f)))
                    }
                }
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (feedback != null) {
                            Text(
                                feedback,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        Text(
                            error ?: if (ready) "Soruyu çerçeveye al" else "Kamera hazırlanıyor",
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            enabled = ready && !saving,
                            onClick = {
                                error = null
                                val file = try {
                                    photos.createCapture()
                                } catch (_: IOException) {
                                    error = "Fotoğraf için yer açılamadı."
                                    null
                                }
                                if (file != null) {
                                    saving = true
                                    camera.capture(file, onSaved = {
                                        saving = false
                                        acceptCapture(it.name)
                                    }, onError = {
                                        saving = false
                                        error = "Çekim başarısız oldu. Yeniden dene."
                                    })
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            CameraGlyph()
                            Text(if (saving) "Çekiliyor" else "Fotoğraf çek")
                        }
                    }
                }
            }
        }
    }
}

private class NotebookCamera(context: Context) {
    val executor = ContextCompat.getMainExecutor(context)
    val controller = LifecycleCameraController(context).apply {
        cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
    }
    val preview = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FILL_CENTER
        // The preview's transformed TextureView can extend past its Compose layout.
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
    }
    var pending: File? = null

    fun capture(file: File, onSaved: (File) -> Unit, onError: () -> Unit) {
        pending = file

        fun fail() {
            file.delete()
            if (pending == file) {
                pending = null
                onError()
            }
        }

        try {
            controller.takePicture(
                ImageCapture.OutputFileOptions.Builder(file).build(),
                executor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (pending == file && file.length() > 0) {
                            pending = null
                            onSaved(file)
                        } else {
                            fail()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) = fail()
                },
            )
        } catch (_: IllegalStateException) {
            fail()
        }
    }
}
