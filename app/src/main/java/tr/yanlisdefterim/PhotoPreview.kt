package tr.yanlisdefterim

import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun decodePhoto(
    file: File,
    maxEdge: Int,
    software: Boolean = false,
    maxSourcePixels: Long = Long.MAX_VALUE,
): Bitmap? {
    if (maxEdge < 1 || !file.isFile) return null
    return try {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                if (software) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                if (width.toLong() * height > maxSourcePixels) throw IOException("Image pixel limit exceeded")
                val scale = minOf(1.0, maxEdge.toDouble() / maxOf(width, height))
                decoder.setTargetSize(
                    (width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1),
                )
            }
        } else {
            decodeLegacyPhoto(file, maxEdge, maxSourcePixels)
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun decodeLegacyPhoto(file: File, maxEdge: Int, maxSourcePixels: Long): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    if (bounds.outWidth.toLong() * bounds.outHeight > maxSourcePixels) return null

    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample >= maxEdge * 2L) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
    val orientation = try {
        ExifInterface(file.path).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val transform = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            transform.setRotate(90f)
            transform.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            transform.setRotate(-90f)
            transform.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(-90f)
    }
    return if (transform.isIdentity) bitmap else {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    }
}

internal data class Preview(val loaded: Boolean = false, val bitmap: Bitmap? = null)

@Composable
internal fun loadPreview(file: File, maxEdge: Int): Preview =
    key(file, maxEdge) {
        produceState(Preview()) {
            value = Preview(loaded = true, bitmap = withContext(Dispatchers.IO) {
                decodePhoto(file, maxEdge)
            })
        }.value
    }

@Composable
fun QuestionPhoto(file: File, modifier: Modifier = Modifier, thumbnail: Boolean = false) {
    var expanded by rememberSaveable(file) { mutableStateOf(false) }
    val preview = loadPreview(file, if (thumbnail) 180 else 1200)
    val bitmap = preview.bitmap
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        if (bitmap != null) {
            if (thumbnail) {
                Image(bitmap.asImageBitmap(), "Soru fotoğrafı", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val height = (maxWidth * (bitmap.height.toFloat() / bitmap.width)).coerceIn(120.dp, 380.dp)
                    Image(
                        bitmap.asImageBitmap(), "Soru fotoğrafı",
                        Modifier.fillMaxWidth().height(height).clickable(onClickLabel = "Fotoğrafı büyüt") {
                            expanded = true
                        },
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        } else if (preview.loaded && !thumbnail) {
            Text("Fotoğraf açılamadı.", Modifier.padding(18.dp))
        } else {
            Box(if (thumbnail) Modifier.fillMaxSize() else Modifier.height(96.dp))
        }
    }
    if (expanded) ExpandedPhoto(file) { expanded = false }
}

@Composable
private fun ExpandedPhoto(file: File, onClose: () -> Unit) {
    val context = LocalContext.current
    val maxEdge = remember(context) {
        val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
        if (Build.VERSION.SDK_INT >= 28 && !lowRam) 4096 else 2048
    }
    val preview = loadPreview(file, maxEdge)
    var scale by rememberSaveable(file) { mutableFloatStateOf(1f) }
    var panFraction by rememberSaveable(file, stateSaver = photoPanSaver) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                preview.bitmap?.let { bitmap ->
                    fun zoom(multiplier: Float, anchor: Offset = Offset.Zero, pan: Offset = Offset.Zero) {
                        val next = (scale * multiplier).coerceIn(1f, 5f)
                        val imageSize = IntSize(bitmap.width, bitmap.height)
                        val offset = PhotoPanGeometry(imageSize, viewport, scale).offset(panFraction)
                        val moved = anchor + (offset - anchor) * (next / scale) + pan
                        panFraction = PhotoPanGeometry(imageSize, viewport, next).fraction(moved)
                        scale = next
                    }
                    Box(
                        Modifier.fillMaxSize().onSizeChanged { viewport = it }.pointerInput(file, bitmap) {
                            detectTransformGestures { centroid, pan, factor, _ ->
                                val center = Offset(size.width / 2f, size.height / 2f)
                                zoom(factor, centroid - center, pan)
                            }
                        },
                    ) {
                        Image(
                            bitmap.asImageBitmap(), "Büyütülmüş soru fotoğrafı",
                            Modifier.fillMaxSize().graphicsLayer {
                                val imageSize = IntSize(bitmap.width, bitmap.height)
                                val offset = PhotoPanGeometry(imageSize, viewport, scale).offset(panFraction)
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                            contentScale = ContentScale.Fit,
                        )
                    }
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { zoom(1 / 1.6f) }, enabled = scale > 1f,
                                modifier = Modifier.semantics { contentDescription = "Uzaklaştır" }) { Text("−") }
                            TextButton(onClick = {
                                scale = 1f
                                panFraction = Offset.Zero
                            }, enabled = scale > 1f) { Text("Sıfırla") }
                            TextButton(onClick = { zoom(1.6f) }, enabled = scale < 5f,
                                modifier = Modifier.semantics { contentDescription = "Yakınlaştır" }) { Text("+") }
                        }
                    }
                }
                if (preview.loaded && preview.bitmap == null) {
                    Text("Fotoğraf açılamadı.", Modifier.align(Alignment.Center))
                }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Kapat")
                }
            }
        }
    }
}

private val photoPanSaver = Saver<Offset, FloatArray>(
    save = { floatArrayOf(it.x, it.y) },
    restore = { Offset(it[0], it[1]) },
)

internal class PhotoPanGeometry(image: IntSize, viewport: IntSize, scale: Float) {
    private val fit = minOf(viewport.width.toFloat() / image.width, viewport.height.toFloat() / image.height)
    private val width = image.width * fit * scale
    private val height = image.height * fit * scale
    private val maxX = ((width - viewport.width) / 2).coerceAtLeast(0f)
    private val maxY = ((height - viewport.height) / 2).coerceAtLeast(0f)

    fun offset(fraction: Offset) = clamp(Offset(fraction.x * width, fraction.y * height))

    fun fraction(offset: Offset): Offset {
        if (width == 0f || height == 0f) return Offset.Zero
        val visible = clamp(offset)
        return Offset(visible.x / width, visible.y / height)
    }

    private fun clamp(offset: Offset) = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
