package com.example.stocktrace.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.stocktrace.detail.StockChart
import com.example.stocktrace.ui.design.*
import kotlin.math.roundToInt

@Composable
internal fun CloseChart(chart: StockChart) {
    Text("최근 30일 종가", style = StockTraceType.stockName)
    Note("${chart.from} ~ ${chart.to} · 거래일 기준")
    val points = chart.points
    if (points.isEmpty()) {
        Note("이 기간에 제공된 종가가 없어요.")
        return
    }
    var index by rememberSaveable(chart.from, chart.to, points.size) { mutableIntStateOf(points.lastIndex) }
    val current = points[index]
    val low = points.minOf { it.priceKrw }
    val high = points.maxOf { it.priceKrw }
    val accent = StockTraceColors.text
    Spacer(Modifier.height(6.dp))
    Text("${current.date} · ${current.priceKrw.grouped()}원", style = StockTraceType.actionLabel)
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(86.dp)
                .semantics {
                    contentDescription = "거래일별 종가 차트, ${points.size}개 거래일"
                    stateDescription = "${current.date}, ${current.priceKrw.grouped()}원"
                    customActions = buildList {
                        if (index > 0) add(CustomAccessibilityAction("이전 거래일") { index--; true })
                        if (index < points.lastIndex) add(CustomAccessibilityAction("다음 거래일") { index++; true })
                    }
                }.onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false
                    else when (event.key) {
                        Key.DirectionLeft -> { index = (index - 1).coerceAtLeast(0); true }
                        Key.DirectionRight -> { index = (index + 1).coerceAtMost(points.lastIndex); true }
                        else -> false
                    }
                }.focusable().pointerInput(points) {
                    detectTapGestures { tap ->
                        val inset = 5.dp.toPx()
                        val fraction = ((tap.x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        index = (fraction * points.lastIndex).roundToInt()
                    }
                }) {
                val pad = 5.dp.toPx()
                val width = (size.width - 2 * pad).coerceAtLeast(0f)
                val height = size.height - 2 * pad
                val coordinates = points.mapIndexed { i, point ->
                    val x = if (points.size == 1) size.width / 2 else pad + width * i / points.lastIndex
                    val y = if (high == low) size.height / 2 else
                        pad + height * ((high - point.priceKrw).toDouble() / (high - low)).toFloat()
                    Offset(x, y)
                }
                listOf(pad, size.height / 2, size.height - pad).forEach { y ->
                    drawLine(StockTraceColors.divider, Offset(pad, y), Offset(pad + width, y), 1.dp.toPx())
                }
                val line = Path().apply {
                    moveTo(coordinates.first().x, coordinates.first().y)
                    coordinates.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(coordinates.last().x, size.height)
                    lineTo(coordinates.first().x, size.height)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(accent.copy(alpha = .12f), accent.copy(alpha = .01f))))
                drawPath(line, accent, style = Stroke(width = 2.dp.toPx()))
                coordinates.forEach { drawCircle(accent, 1.8.dp.toPx(), it) }
                drawCircle(StockTraceColors.selectedText, 4.dp.toPx(), coordinates[index])
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measure = rememberTextMeasurer()
                val labels = listOf(points.first().date, points.last().date).distinct()
                val required = labels.sumOf { measure.measure(AnnotatedString(it), StockTraceType.supporting).size.width }
                val short = labels.size > 1 && with(LocalDensity.current) { required.toDp() + 8.dp > maxWidth }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    labels.forEach { Note(if (short) it.substringAfter('-') else it) }
                }
            }
        }
        Column(Modifier.heightIn(min = 86.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Note(high.grouped() + "원")
            if (low != high) Note(low.grouped() + "원")
        }
    }
    Note(chart.source)
}
