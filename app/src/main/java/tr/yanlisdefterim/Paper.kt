package tr.yanlisdefterim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

@Composable
internal fun NotebookSketch(modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    Canvas(modifier) {
        scale(size.minDimension / 100f, pivot = Offset.Zero) {
            val gold = Color(0xFFFFC65A)
            val blue = Color(0xFF24366B)
            val paper = Color(0xFFFFFCF4)
            val corner = CornerRadius(7f)
            rotate(11f, Offset(50f, 50f)) {
                drawRoundRect(blue, Offset(23f, 15f), Size(59f, 76f), corner)
                drawRoundRect(gold, Offset(20f, 11f), Size(59f, 76f), corner)
                drawRoundRect(paper, Offset(21f, 10f), Size(55f, 72f), corner)
                repeat(6) { index ->
                    val y = 19f + index * 11f
                    drawCircle(blue, 2.8f, Offset(27f, y))
                    drawLine(blue, Offset(16f, y), Offset(27f, y), 3f, StrokeCap.Round)
                }
                repeat(3) { index ->
                    val y = 55f + index * 7f
                    drawLine(blue.copy(alpha = .32f), Offset(36f, y), Offset(65f, y), 2f, StrokeCap.Round)
                }
                drawCircle(gold, 13f, Offset(50f, 33f))
                drawLine(blue, Offset(43f, 33f), Offset(48f, 38f), 3f, StrokeCap.Round)
                drawLine(blue, Offset(48f, 38f), Offset(57f, 28f), 3f, StrokeCap.Round)
            }
            drawLine(ink, Offset(7f, 9f), Offset(14f, 15f), 2.5f, StrokeCap.Round)
            drawLine(ink, Offset(19f, 3f), Offset(21f, 11f), 2.5f, StrokeCap.Round)
            drawLine(gold, Offset(83f, 65f), Offset(96f, 65f), 3f, StrokeCap.Round)
            drawLine(gold, Offset(89.5f, 58.5f), Offset(89.5f, 71.5f), 3f, StrokeCap.Round)
        }
    }
}

@Composable
internal fun SectionIcon(chart: Boolean) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            if (chart) {
                listOf(10f, 4f, 7f).forEachIndexed { i, y ->
                    val x = 5f + i * 7f
                    drawLine(ink, Offset(x, y), Offset(x, 19f), 3.5f, StrokeCap.Round)
                }
            } else {
                drawRoundRect(ink, Offset(5f, 2.5f), Size(15f, 19f), CornerRadius(3f), Stroke(2f))
                for (y in listOf(7f, 12f, 17f)) {
                    drawLine(ink, Offset(2.5f, y), Offset(7f, y), 2f, StrokeCap.Round)
                }
                drawLine(ink, Offset(11f, 8f), Offset(16f, 8f), 2f, StrokeCap.Round)
            }
        }
    }
}

@Composable
internal fun CameraGlyph() {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(22.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawRoundRect(ink, Offset(2f, 6f), Size(20f, 15f), CornerRadius(3f), Stroke(2f))
            drawLine(ink, Offset(9f, 4f), Offset(15f, 4f), 3f, StrokeCap.Round)
            drawCircle(ink, 4f, Offset(12f, 13.5f), style = Stroke(2f))
        }
    }
    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
}

@Composable
internal fun MenuChevron() {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(18.dp)) {
        drawLine(ink, Offset(size.width * .3f, size.height * .4f), Offset(center.x, size.height * .6f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(ink, Offset(center.x, size.height * .6f), Offset(size.width * .7f, size.height * .4f), 2.dp.toPx(), StrokeCap.Round)
    }
}
