package com.example.stocktrace.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import com.example.stocktrace.home.state.HomeSection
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
internal fun HeaderPair(left: String, right: String, leftStyle: TextStyle = StockTraceType.stockName,
                        rightStyle: TextStyle = StockTraceType.supporting) {
    val measure = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val required = measure.measure(AnnotatedString(left), leftStyle).size.width +
            measure.measure(AnnotatedString(right), rightStyle).size.width
        if (with(LocalDensity.current) { required.toDp() + 8.dp <= maxWidth }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(left, style = leftStyle)
                Text(right, style = rightStyle)
            }
        } else Column {
            Text(left, style = leftStyle)
            Text(right, style = rightStyle)
        }
    }
}

internal fun List<ReceiptTrade>.priceSummary(): String {
    if (isEmpty()) return "거래 행 없음"
    val prices = mapNotNull { it.unitPriceKrw }
    if (prices.isEmpty()) return "주당 단가 미공개"
    val min = prices.minOrNull()!!
    val max = prices.maxOrNull()!!
    val range = if (min.compareTo(max) == 0) min.grouped() else min.grouped() + "~" + max.grouped()
    return (if (prices.size < size) "확인분 주당 " else "주당 ") + range + "원"
}

@Composable
internal fun ReportSummary(disclosure: IssuerDisclosure, maximum: Double, receipt: HomeSection<ReceiptTransactions>?,
                          active: Boolean, select: () -> Unit, retry: () -> Unit) {
    val report = disclosure.report
    val shares = report.holdingDeltaShares
    val value = shares?.let { it.withSign() + "주" } ?: "미확인"
    val color = when {
        shares == null || shares == 0L -> StockTraceColors.secondaryText
        shares > 0L -> StockTraceColors.rising
        else -> StockTraceColors.falling
    }
    val rows = receipt?.data?.rows
    Column(Modifier.fillMaxWidth().background(if (active) StockTraceColors.selectedBackground else StockTraceColors.card,
        StockTraceShapes.card).selectable(active, onClick = select).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Note(report.filedOn.replace('-', '.') + " 접수" + if (report.isCorrection) " · 정정" else "")
        val name = listOfNotNull(report.reporterName ?: "보고자 미확인", report.position).joinToString(" · ")
        val measure = rememberTextMeasurer()
        BoxWithConstraints {
            val compact = with(LocalDensity.current) {
                (measure.measure(AnnotatedString(name), StockTraceType.stockName).size.width +
                    measure.measure(AnnotatedString(value), StockTraceType.actionLabel).size.width).toDp() + 72.dp > maxWidth
            }
            val bar: @Composable (Modifier) -> Unit = { modifier ->
                Canvas(modifier.height(8.dp)) {
                    if (shares != null) {
                        val pad = 3.dp.toPx()
                        val y = size.height / 2
                        val width = (size.width - pad * 2).coerceAtLeast(0f)
                        drawLine(StockTraceColors.page, Offset(pad, y), Offset(pad + width, y), pad * 2, StrokeCap.Round)
                        if (maximum > 0 && shares != 0L) {
                            val length = (abs(shares.toDouble()) / maximum).toFloat() * width
                            val start = if (shares > 0) pad else pad + width
                            val end = if (shares > 0) start + length else start - length
                            drawLine(color, Offset(start, y), Offset(end, y), pad * 2, StrokeCap.Round)
                        }
                    }
                }
            }
            if (compact) Column {
                Text(name, style = StockTraceType.stockName)
                Text(value, style = StockTraceType.actionLabel, color = color)
                bar(Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name, Modifier.weight(1f), style = StockTraceType.stockName)
                bar(Modifier.weight(1f))
                Text(value, style = StockTraceType.actionLabel, color = color)
            }
        }
        when {
            rows != null && rows.isNotEmpty() -> {
                val types = rows.map { it.securityType ?: "종류 미확인" }.distinct().joinToString(", ")
                val reasons = rows.map { it.reason ?: "사유 미확인" }.distinct().joinToString(", ")
                val label = "$types · $reasons" + if (rows.size > 1) " ${rows.size}건" else ""
                HeaderPair(label, rows.priceSummary(), StockTraceType.supporting, StockTraceType.optionLabel)
            }
            else -> ReceiptStatus(receipt, retry)
        }
    }
}

@Composable
internal fun ReceiptStatus(receipt: HomeSection<ReceiptTransactions>?, retry: () -> Unit) {
    when {
        receipt?.failure != null -> {
            Note("원문 거래를 불러오지 못했어요.")
            TextButton(onClick = retry) { Text("거래 다시 시도") }
        }
        receipt?.data == null -> Note("원문 거래 조회 중")
        receipt.data.rows == null -> Note("원문 거래 내역 미확인")
        receipt.data.rows.isEmpty() -> Note("기재된 거래 행이 없어요.")
    }
}

@Composable
internal fun ReceiptRow(trade: ReceiptTrade) {
    val name = listOf(trade.changedOn?.monthDay() ?: "변동일 미확인", trade.securityType ?: "종류 미확인")
        .joinToString("  ") + " · " + (trade.reason ?: "사유 미확인") + " " +
        (trade.deltaShares?.let { it.grouped() + "주" } ?: "수량 미확인")
    Box(Modifier.padding(horizontal = 12.dp)) {
        HeaderPair(name, trade.unitPriceKrw?.let { "주당 ${it.grouped()}원" } ?: "주당 단가 미공개",
            StockTraceType.supporting, StockTraceType.optionLabel)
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
    HeaderPair(label, amount, StockTraceType.optionLabel, StockTraceType.stockName)
    Note(listOf(shares?.let { it.withSign() + "주" } ?: "거래 수량 미확인",
        changedOn?.let { "변동일 $it" } ?: "변동일 미확인").joinToString(" · "))
}
