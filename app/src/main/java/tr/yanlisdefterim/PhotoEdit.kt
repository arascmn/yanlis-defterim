package tr.yanlisdefterim

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

internal enum class PhotoEditMode { CROP, COVER }

internal data class PhotoEdit(
    val mode: PhotoEditMode,
    val horizontal: ClosedFloatingPointRange<Float>,
    val vertical: ClosedFloatingPointRange<Float>,
) {
    fun bounds(width: Int, height: Int): Rect {
        val left = (horizontal.start * width).roundToInt().coerceIn(0, width - 1)
        val top = (vertical.start * height).roundToInt().coerceIn(0, height - 1)
        val right = (horizontal.endInclusive * width).roundToInt().coerceIn(left + 1, width)
        val bottom = (vertical.endInclusive * height).roundToInt().coerceIn(top + 1, height)
        return Rect(left, top, right, bottom)
    }
}

internal suspend fun QuestionPhotos.stageEdit(file: File, edit: PhotoEdit): String = withContext(Dispatchers.IO) {
    val source = decodePhoto(file, 3600, software = true) ?: throw IOException("Unreadable photo")
    var output: Bitmap? = null
    var staged: File? = null
    try {
        val bounds = edit.bounds(source.width, source.height)
        val processed = when (edit.mode) {
            PhotoEditMode.CROP -> Bitmap.createBitmap(source, bounds.left, bounds.top, bounds.width(), bounds.height())
            PhotoEditMode.COVER -> source.copy(Bitmap.Config.ARGB_8888, true).also {
                Canvas(it).drawRect(bounds, Paint().apply { color = android.graphics.Color.BLACK })
            }
        }
        output = processed
        staged = createCapture()
        staged.outputStream().use { stream ->
            if (!processed.compress(Bitmap.CompressFormat.JPEG, 94, stream)) throw IOException("Could not write photo")
        }
        staged.name
    } catch (error: Exception) {
        staged?.delete()
        throw error
    } finally {
        output?.takeIf { it !== source }?.recycle()
        source.recycle()
    }
}

@Composable
internal fun PhotoEditDialog(file: File, busy: Boolean, failed: Boolean, onClose: () -> Unit, onApply: (PhotoEdit) -> Unit) {
    val preview = loadPreview(file, 900)
    var mode by rememberSaveable { mutableStateOf(PhotoEditMode.CROP) }
    var left by rememberSaveable { mutableFloatStateOf(.05f) }
    var right by rememberSaveable { mutableFloatStateOf(.95f) }
    var top by rememberSaveable { mutableFloatStateOf(.05f) }
    var bottom by rememberSaveable { mutableFloatStateOf(.95f) }

    fun select(modeToUse: PhotoEditMode) {
        mode = modeToUse
        left = if (mode == PhotoEditMode.COVER) .15f else .05f
        right = if (mode == PhotoEditMode.COVER) .85f else .95f
        top = if (mode == PhotoEditMode.COVER) .68f else .05f
        bottom = if (mode == PhotoEditMode.COVER) .9f else .95f
    }

    val edit = PhotoEdit(mode, left..right, top..bottom)
    val valid = right - left >= .02f && bottom - top >= .02f
    Dialog(onDismissRequest = { if (!busy) onClose() }) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Fotoğrafı düzenle", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == PhotoEditMode.CROP,
                        onClick = { select(PhotoEditMode.CROP) },
                        label = { Text("Kırp") },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = mode == PhotoEditMode.COVER,
                        onClick = { select(PhotoEditMode.COVER) },
                        label = { Text("Bölgeyi kapat") },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                val bitmap = preview.bitmap
                if (bitmap != null) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp)) {
                        Image(
                            bitmap.asImageBitmap(),
                            contentDescription = "Düzenleme önizlemesi",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).drawWithContent {
                                drawContent()
                                val scale = minOf(size.width / bitmap.width, size.height / bitmap.height)
                                val width = bitmap.width * scale
                                val height = bitmap.height * scale
                                val x = (size.width - width) / 2f
                                val y = (size.height - height) / 2f
                                val x1 = x + left * width
                                val x2 = x + right * width
                                val y1 = y + top * height
                                val y2 = y + bottom * height
                                if (mode == PhotoEditMode.CROP) {
                                    val shade = Color.Black.copy(alpha = .6f)
                                    drawRect(shade, Offset(x, y), Size(width, y1 - y))
                                    drawRect(shade, Offset(x, y2), Size(width, y + height - y2))
                                    drawRect(shade, Offset(x, y1), Size(x1 - x, y2 - y1))
                                    drawRect(shade, Offset(x2, y1), Size(x + width - x2, y2 - y1))
                                } else {
                                    drawRect(Color.Black, Offset(x1, y1), Size(x2 - x1, y2 - y1))
                                }
                            },
                        )
                    }
                    Text("Yatay sınırlar")
                    RangeSlider(
                        value = edit.horizontal,
                        onValueChange = {
                            left = it.start
                            right = it.endInclusive
                        },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "Yatay sınırlar" },
                    )
                    Text("Dikey sınırlar")
                    RangeSlider(
                        value = edit.vertical,
                        onValueChange = {
                            top = it.start
                            bottom = it.endInclusive
                        },
                        enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "Dikey sınırlar" },
                    )
                    Text("Değişiklik önce taslağa uygulanır.")
                } else {
                    Text(if (preview.loaded) "Fotoğraf açılamadı." else "Fotoğraf hazırlanıyor.")
                }
                if (failed) Text("Fotoğraf düzenlenemedi. Yeniden dene.", color = MaterialTheme.colorScheme.error)
                Button(
                    onClick = { onApply(edit) },
                    enabled = bitmap != null && valid && !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (busy) "Uygulanıyor" else "Uygula") }
                TextButton(onClick = onClose, enabled = !busy) { Text("Vazgeç") }
            }
        }
    }
}
