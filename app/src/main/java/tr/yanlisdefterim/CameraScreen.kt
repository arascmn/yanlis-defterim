package tr.yanlisdefterim

import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import java.io.IOException

@Composable
fun CameraScreen(photos: QuestionPhotos, feedback: String?, onClose: () -> Unit, onCaptured: (String) -> Unit) {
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

        Surface(color = Color(0xFF1B1D2A), contentColor = Color.White) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                AndroidView(factory = { camera.preview }, modifier = Modifier.fillMaxSize())
                if (ready) {
                    Box(
                        Modifier.align(Alignment.Center).padding(horizontal = 24.dp).fillMaxWidth()
                            .heightIn(min = 230.dp).border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(24.dp)),
                    )
                }
                FilledTonalIconButton(
                    onClick = close,
                    enabled = !saving,
                    modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(48.dp),
                ) { Icon(Icons.Default.Close, contentDescription = "Kamerayı kapat") }

                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Column(
                        Modifier.padding(16.dp),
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
                            modifier = Modifier.heightIn(min = 56.dp),
                        ) { Text(if (saving) "Çekiliyor" else "Fotoğraf çek") }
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
    }
    val preview = PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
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
