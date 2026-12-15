package tr.yanlisdefterim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val chartDateFormat = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("tr-TR"))

internal data class ExamChartPoint(val result: ExamResult, val value: Double, val label: String) {
    val date get() = LocalDate.ofEpochDay(result.day)
    val description get() = "${result.name} · ${date.format(examDateFormat)} · $label"
}

internal fun examNetTicks(values: List<Double>): List<Double> {
    val min = minOf(0.0, values.minOrNull() ?: 0.0)
    val max = maxOf(1.0, values.maxOrNull() ?: 1.0)
    val roughStep = (max - min) / 4
    val magnitude = 10.0.pow(floor(log10(roughStep)))
    val step = listOf(1.0, 2.0, 5.0, 10.0).first { it * magnitude >= roughStep } * magnitude
    return (floor(min / step).toInt()..ceil(max / step).toInt()).map { it * step }
}

@Composable
internal fun ExamChart(title: String, points: List<ExamChartPoint>, bars: Boolean = false) {
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = points.firstOrNull { it.result.id == selection } ?: points.lastOrNull()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (selected == null) {
                Text(tytScoreMinimum)
            } else {
                Text(selected.description, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall)
                ExamPlot(points, selected, bars) { selection = it.result.id }
            }
        }
    }
}

@Composable
private fun ExamPlot(
    points: List<ExamChartPoint>,
    selected: ExamChartPoint,
    bars: Boolean,
    onSelect: (ExamChartPoint) -> Unit,
) {
    val ticks = if (bars) (0..500 step 100).map(Int::toDouble) else examNetTicks(points.map { it.value })
    fun fraction(value: Double) = ((ticks.last() - value) / (ticks.last() - ticks.first())).toFloat()

    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelSmall
    val labelHeight = with(density) { labelStyle.lineHeight.toDp() } + 4.dp
    val gridHeight = maxOf(140.dp, labelHeight * ticks.size)
    val top = labelHeight * 1.5f
    val plotHeight = top + gridHeight + labelHeight / 2
    val dateHeight = maxOf(48.dp, labelHeight)
    val primary = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val zeroAxis = MaterialTheme.colorScheme.outline
    Row {
        Box(Modifier.height(plotHeight).padding(end = 6.dp).clearAndSetSemantics {}) {
            ticks.forEach { value ->
                Box(Modifier.offset(y = top + gridHeight * fraction(value) - labelHeight / 2)
                    .height(labelHeight).align(Alignment.TopEnd), contentAlignment = Alignment.CenterEnd) {
                    Text(formatNet(value), style = labelStyle, maxLines = 1, softWrap = false)
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val scroll = rememberScrollState()
            val slot = maxOf(maxWidth / points.size, 68.dp * maxOf(1f, density.fontScale))
            val plotWidth = slot * points.size
            LaunchedEffect(scroll) { scroll.scrollTo(Int.MAX_VALUE) }
            Box(Modifier.horizontalScroll(scroll).width(plotWidth).height(plotHeight + dateHeight)) {
                Canvas(Modifier.fillMaxWidth().height(plotHeight)) {
                    fun y(value: Double) = top.toPx() + gridHeight.toPx() * fraction(value)
                    val step = slot.toPx()
                    ticks.forEach { value ->
                        drawLine(if (value == 0.0) zeroAxis else axis,
                            Offset(0f, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
                    }
                    val centers = points.mapIndexed { index, point -> Offset(step * (index + .5f), y(point.value)) }
                    if (bars) {
                        val width = minOf(step * .55f, 44.dp.toPx())
                        centers.forEachIndexed { index, center ->
                            val color = if (points[index] == selected) primary else primary.copy(alpha = .65f)
                            drawRect(color, Offset(center.x - width / 2, center.y),
                                Size(width, y(0.0) - center.y))
                        }
                    } else {
                        centers.zipWithNext().forEach { (start, end) -> drawLine(primary, start, end, 2.dp.toPx()) }
                        centers.forEachIndexed { index, center ->
                            drawCircle(primary, (if (points[index] == selected) 6.dp else 4.dp).toPx(), center)
                        }
                    }
                }
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    points.forEach { point ->
                        Box(Modifier.width(slot).height(plotHeight + dateHeight)
                            .selectable(selected = point == selected, onClick = { onSelect(point) })
                            .semantics { contentDescription = point.description }) {
                            if (bars) {
                                Box(Modifier.align(Alignment.TopCenter)
                                    .offset(y = top + gridHeight * fraction(point.value) - labelHeight),
                                    contentAlignment = Alignment.Center) {
                                    Text(formatNet(point.value), Modifier.clearAndSetSemantics {}, style = labelStyle)
                                }
                            }
                            Box(Modifier.align(Alignment.BottomCenter).height(dateHeight),
                                contentAlignment = Alignment.Center) {
                                Text(point.date.format(chartDateFormat), Modifier.clearAndSetSemantics {},
                                    style = labelStyle, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
