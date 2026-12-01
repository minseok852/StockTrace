package com.example.stocktrace.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.stocktrace.detail.*
import com.example.stocktrace.ui.design.*
import java.math.BigDecimal
import kotlin.math.abs

internal fun Number.withSign(): String = when {
    toDouble() > 0 -> "+" + grouped()
    toDouble() < 0 -> "−" + grouped().removePrefix("-")
    else -> grouped()
}

@Composable
internal fun HoldingChanges(reports: List<IssuerDisclosure>, selected: String?, select: (String) -> Unit) {
    val scale = reports.mapNotNull { it.report.holdingDeltaShares }.maxOfOrNull { abs(it.toDouble()) } ?: 0.0
    Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card).padding(12.dp)) {
        Note("직전 보고 대비 수량 변화")
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Note("0주") }
        val measure = rememberTextMeasurer()
        reports.forEach { (report) ->
            val shares = report.holdingDeltaShares
            val color = when {
                shares == null || shares == 0L -> StockTraceColors.secondaryText
                shares > 0 -> StockTraceColors.rising
                else -> StockTraceColors.falling
            }
            val active = selected == report.receiptNo
            val value = shares?.let { it.withSign() + "주" } ?: "수량 미확인"
            BoxWithConstraints(Modifier.fillMaxWidth()
                .background(if (active) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.badge)
                .selectable(active) { select(report.receiptNo) }.heightIn(min = StockTraceLayout.touchTarget)
                .padding(horizontal = 3.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
                val labelWidth = maxWidth * .30f
                val compact = with(LocalDensity.current) {
                    measure.measure(AnnotatedString(value), StockTraceType.actionLabel).size.width.toDp() > labelWidth
                }
                val bar: @Composable (Modifier) -> Unit = { modifier ->
                    Canvas(modifier.height(if (compact) 10.dp else 24.dp)) {
                        val center = size.width / 2
                        drawLine(StockTraceColors.secondaryText, Offset(center, 0f), Offset(center, size.height))
                        if (shares != null && shares != 0L && scale > 0) {
                            val end = center + (center - 3.dp.toPx()).coerceAtLeast(0f) * (shares / scale).toFloat()
                            drawLine(color, Offset(center, size.height / 2), Offset(end, size.height / 2),
                                5.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
                val name = report.reporterName ?: "보고자 미확인"
                if (compact) {
                    Column {
                        Text(name, style = StockTraceType.supporting)
                        Text(value, style = StockTraceType.actionLabel, color = color)
                        bar(Modifier.fillMaxWidth())
                    }
                } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.width(labelWidth), style = StockTraceType.supporting)
                    bar(Modifier.weight(1f))
                    Text(value, Modifier.width(labelWidth), style = StockTraceType.actionLabel, color = color, textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
internal fun DisclosureCard(item: IssuerDisclosure, selected: Boolean, select: () -> Unit) {
    val report = item.report
    Column(Modifier.fillMaxWidth().detailSelection(selected, select).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (item.tradePreview.isEmpty()) Text(report.reporterName ?: "보고자 미확인", style = StockTraceType.stockName)
        item.tradePreview.forEach { row ->
            if (selected) Note("원문 ${row.rowNo}행")
            TradeLine(report.reporterName, row.reason, row.changedOn, row.deltaShares, row.unitPriceKrw)
        }
        Note(listOfNotNull("${report.filedOn} 접수", report.position, if (report.isCorrection) "정정 공시" else null)
            .joinToString(" · "))
        if (selected) Note("접수번호 ${report.receiptNo}")
        when (val count = item.tradeRowCount) {
            null -> Note("원문 거래 행 수 미확인")
            0 -> Note("기재된 거래 행이 없어요.")
            else -> if (count > item.tradePreview.size) Note("원문 거래 ${count}행 중 ${item.tradePreview.size}행 표시")
        }
    }
}

@Composable
internal fun RankedTradeCard(item: RankedTrade, selected: Boolean, select: () -> Unit) {
    Column(Modifier.fillMaxWidth().detailSelection(selected, select).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        TradeLine(item.reporterName, item.reason, item.changedOn, item.deltaShares, item.unitPriceKrw)
        Note(listOfNotNull("${item.filedOn} 접수", item.position, "원문 ${item.rowNo}행").joinToString(" · "))
        if (selected) Note("접수번호 ${item.receiptNo}")
        item.amountKrw?.let { Note("거래 금액 ${it.grouped()}원") }
    }
}

private fun Modifier.detailSelection(selected: Boolean, select: () -> Unit) = this
    .background(if (selected) StockTraceColors.selectedBackground else StockTraceColors.page, StockTraceShapes.card)
    .border(1.dp, if (selected) StockTraceColors.selectedText else StockTraceColors.divider, StockTraceShapes.card)
    .selectable(selected, onClick = select)

@Composable
private fun TradeLine(reporter: String?, reason: String?, changedOn: String?, shares: Long?, price: BigDecimal?) {
    val label = (reporter ?: "보고자 미확인") + " · " + (reason ?: "거래 사유 미확인")
    val amount = price?.let { "주당 ${it.grouped()}원" } ?: "주당 단가 미확인"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measure = rememberTextMeasurer()
        val required = measure.measure(AnnotatedString(label), StockTraceType.optionLabel).size.width +
            measure.measure(AnnotatedString(amount), StockTraceType.stockName).size.width
        if (with(LocalDensity.current) { required.toDp() + 8.dp <= maxWidth }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = StockTraceType.optionLabel)
                Text(amount, style = StockTraceType.stockName)
            }
        } else Column {
            Text(label, style = StockTraceType.optionLabel)
            Text(amount, style = StockTraceType.stockName)
        }
    }
    Note(listOf(shares?.let { it.withSign() + "주" } ?: "거래 수량 미확인",
        changedOn?.let { "변동일 $it" } ?: "변동일 미확인").joinToString(" · "))
}
