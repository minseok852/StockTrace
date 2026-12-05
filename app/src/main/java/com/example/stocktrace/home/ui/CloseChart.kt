package com.example.stocktrace.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.stocktrace.detail.StockChart
import com.example.stocktrace.ui.design.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private val seoul = TimeZone.getTimeZone("Asia/Seoul")
private fun dateFormat(pattern: String) = SimpleDateFormat(pattern, Locale.KOREA).apply { timeZone = seoul }
internal fun koreanToday(): String = dateFormat("yyyy-MM-dd").format(Date())
internal fun String.monthDay() = substringAfter('-').replace('-', '.')
internal fun dateLabel(date: String, today: String): String {
    if (date == today) return date.monthDay() + " 오늘"
    return dateFormat("MM.dd E").format(dateFormat("yyyy-MM-dd").parse(date)!!)
}

internal fun chartDates(chart: StockChart, filedOn: String?, today: String): List<String> {
    if (filedOn == null && chart.weekdays.isNotEmpty()) return chart.weekdays
    val extra = filedOn ?: chart.pendingDate(filedOn, today)
    return (chart.points.map { it.date } + listOfNotNull(extra)).distinct().sorted()
}

internal fun StockChart.pendingDate(filedOn: String?, today: String): String? =
    today.takeIf { filedOn == null && weekdays.isEmpty() && it == to && points.none { p -> p.date == today } }

internal fun periodLabel(days: Int) = if (days == 365) "1년" else "${days}일"

@Composable
internal fun PeriodTabs(chartDays: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(7, 30, 365).forEach { days ->
            val active = days == chartDays
            Box(Modifier.weight(1f).heightIn(min = StockTraceLayout.touchTarget)
                .selectable(active, role = Role.Tab) { if (!active) select(days) }.padding(vertical = 3.dp)
                .background(if (active) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.card)
                .padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(periodLabel(days), style = StockTraceType.actionLabel,
                    color = if (active) StockTraceColors.selectedText else StockTraceColors.secondaryText)
            }
        }
    }
}

@Composable
internal fun CloseChart(chart: StockChart, filedOn: String?, today: String, selectedDate: String?, select: (String) -> Unit) {
    val dates = remember(chart, filedOn, today) { chartDates(chart, filedOn, today) }
    val points = chart.points
    val onSelect by rememberUpdatedState(select)
    val byDate = remember(points) { points.associateBy { it.date } }
    if (filedOn != null) {
        val before = points.lastOrNull { it.date < filedOn }
        val after = points.firstOrNull { it.date > filedOn }
        Note(before?.let { "접수 전 · ${it.date} · ${it.priceKrw.grouped()}원" } ?: "접수 전 종가 · 자료 없음")
        Note("접수일 종가 · " + (byDate[filedOn]?.let { "${it.priceKrw.grouped()}원" } ?: "자료 없음"))
        Note(after?.let { "접수 후 · ${it.date} · ${it.priceKrw.grouped()}원" } ?: "접수 후 종가 · 자료 없음")
    }
    if (points.isEmpty()) Note("이 기간에 제공된 종가가 없어요.")
    if (dates.isEmpty()) return
    val current = selectedDate?.takeIf { it in dates } ?: filedOn ?: points.lastOrNull()?.date ?: dates.last()
    val index = dates.indexOf(current)
    val pending = chart.pendingDate(filedOn, today)
    val color = StockTraceColors.selectedText
    val position = remember(dates) { dates.withIndex().associate { it.value to it.index } }
    val low = points.minOfOrNull { it.priceKrw } ?: 0
    val high = points.maxOfOrNull { it.priceKrw } ?: 0
    val displayed = minOf(dates.size, 5)
    fun pointAt(x: Float, width: Int): String {
        val margin = width.toFloat() / (2 * displayed)
        val fraction = ((x - margin) / (width - 2 * margin).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return dates[(fraction * dates.lastIndex).roundToInt()]
    }
    Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(132.dp)
            .semantics {
                contentDescription = "거래일별 종가 차트, ${points.size}개 거래일"
                stateDescription = "$current, " + (byDate[current]?.let { "${it.priceKrw.grouped()}원" }
                    ?: if (current == pending) "종가 대기" else "종가 미제공")
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction("이전 거래일") { select(dates[index - 1]); true })
                    if (index < dates.lastIndex) add(CustomAccessibilityAction("다음 거래일") { select(dates[index + 1]); true })
                }
            }.onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                    Key.DirectionLeft -> { select(dates[(index - 1).coerceAtLeast(0)]); true }
                    Key.DirectionRight -> { select(dates[(index + 1).coerceAtMost(dates.lastIndex)]); true }
                    else -> false
                }
            }.focusable().pointerInput(dates) {
                detectTapGestures { onSelect(pointAt(it.x, size.width)) }
            }.pointerInput(dates) {
                detectHorizontalDragGestures { change, _ -> onSelect(pointAt(change.position.x, size.width)) }
            }) {
            val margin = size.width / (2 * displayed)
            fun xAt(date: String) = if (dates.size == 1) size.width / 2 else
                margin + (size.width - 2 * margin) * position.getValue(date) / dates.lastIndex
            val top = 20.dp.toPx()
            val bottom = size.height - 12.dp.toPx()
            fun yAt(price: Long) = if (high == low) (top + bottom) / 2 else
                top + (bottom - top) * .78f * ((high - price).toDouble() / (high - low)).toFloat()
            for (level in 0..2) {
                val y = top + (bottom - top) * .39f * level
                drawLine(StockTraceColors.divider, Offset(0f, y), Offset(size.width, y))
            }
            (filedOn ?: pending)?.let { marker ->
                val x = xAt(marker)
                drawLine(StockTraceColors.secondaryText, Offset(x, top), Offset(x, bottom),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
            }
            if (points.isNotEmpty()) {
                val line = Path().apply {
                    points.forEachIndexed { i, p ->
                        if (i == 0) moveTo(xAt(p.date), yAt(p.priceKrw)) else lineTo(xAt(p.date), yAt(p.priceKrw))
                    }
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(xAt(points.last().date), bottom)
                    lineTo(xAt(points.first().date), bottom)
                    close()
                }
                drawPath(area, color.copy(alpha = .06f))
                drawPath(line, StockTraceColors.text, style = Stroke(2.dp.toPx()))
                if (points.size <= 7) points.forEach { p ->
                    val at = Offset(xAt(p.date), yAt(p.priceKrw))
                    drawCircle(StockTraceColors.page, 4.5.dp.toPx(), at)
                    drawCircle(color, 3.dp.toPx(), at)
                }
                byDate[current]?.let { p ->
                    val at = Offset(xAt(current), yAt(p.priceKrw))
                    drawCircle(color, 6.dp.toPx(), at)
                    drawCircle(StockTraceColors.page, 4.dp.toPx(), at)
                }
            }
        }
        if (pending != null) NoteAtEnd("종가 대기", Modifier.align(Alignment.CenterEnd))
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        repeat(displayed) { i ->
            val date = dates[if (displayed == 1) 0 else (dates.lastIndex.toDouble() * i / (displayed - 1)).roundToInt()]
            val active = current == date
            Box(Modifier.weight(1f).heightIn(min = StockTraceLayout.touchTarget)
                .selectable(active, role = Role.Tab) { select(date) }
                .padding(vertical = 2.dp, horizontal = 1.dp)
                .background(if (active) StockTraceColors.selectedBackground else StockTraceColors.page, StockTraceShapes.badge)
                .padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(dateLabel(date, today), style = StockTraceType.supporting, textAlign = TextAlign.Center,
                    color = if (active) color else StockTraceColors.secondaryText)
            }
        }
    }
}

@Composable
private fun NoteAtEnd(text: String, modifier: Modifier) {
    Text(text, modifier.background(StockTraceColors.page).padding(horizontal = 4.dp),
        style = StockTraceType.supporting, color = StockTraceColors.secondaryText)
}
