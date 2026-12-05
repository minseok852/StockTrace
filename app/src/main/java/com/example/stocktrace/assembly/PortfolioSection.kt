package com.example.stocktrace.assembly

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.ui.design.StockTraceColors
import com.example.stocktrace.ui.design.StockTraceShapes
import com.example.stocktrace.ui.design.StockTraceType
import java.math.MathContext

private val slotColors = listOf(Color(0xff737e88), Color(0xff7953cf), Color(0xffc76a00),
    Color(0xff008f82), Color(0xff3371d2), Color(0xffbd4279))
private val chartBackground = Color(0xfff2f6f4)
private val captionColor = Color(0xff53645d)

internal fun LazyListScope.portfolioItems(portfolio: MemberPortfolio, filter: OwnerFilter,
                                           select: (OwnerFilter) -> Unit, mode: String) {
    val values = portfolio.filters.getValue(filter)
    item { OwnerTabs(filter, select) }
    item { PortfolioChart(portfolio.priceDate, mode, values) }
    val title = if (values.stocks.isEmpty() && values.coverage != "COMPLETE") "보유 종목" else "보유 종목 ${values.stocks.size}개"
    item { Text(title, Modifier.semantics { heading() }, style = StockTraceType.stateTitle) }
    if (values.stocks.isEmpty()) item { Note(values.emptyStockMessage()) }
    items(values.stocks) { stock -> PortfolioStockCard(stock) }
}

@Composable
private fun OwnerTabs(selected: OwnerFilter, select: (OwnerFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(Color(0xfff2f4f5), StockTraceShapes.card),
        verticalAlignment = Alignment.CenterVertically) {
        OwnerFilter.entries.forEach { owner ->
            val active = selected == owner
            Box(Modifier.weight(if (owner == OwnerFilter.FAMILY) 1.58f else 1f)
                .heightIn(min = 48.dp).testTag("assembly-portfolio-${owner.name.lowercase()}")
                .selectable(active, role = Role.Tab, onClick = { select(owner) }).padding(2.dp)
                .background(if (active) Color(0xff176957) else Color.Transparent, RoundedCornerShape(10.dp))
                .heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(owner.label, color = if (active) Color.White else StockTraceColors.secondaryText,
                    textAlign = TextAlign.Center, style = StockTraceType.optionLabel.copy(fontSize = 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium))
            }
        }
    }
}

@Composable
private fun PortfolioChart(date: String?, mode: String, data: PortfolioFilter) {
    Column(Modifier.fillMaxWidth().testTag("assembly-portfolio-chart")
        .background(chartBackground, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text("종목별 평가액 비중", Modifier.semantics { heading() },
            style = StockTraceType.stockName.copy(fontSize = 17.sp, lineHeight = 25.sp), color = Color(0xff16282b))
        val basis = date?.let { it.replace('-', '.') + " 종가 기준" } ?: "종가 기준일 미확인"
        Text(if (mode == "EXAMPLE") "$basis · 가상 가격" else basis,
            style = StockTraceType.supporting, color = captionColor)
        Spacer(Modifier.height(10.dp))
        if (data.coverage == "PARTIAL") {
            Note("일부 평가 · 평가할 수 없는 신고 ${data.excludedRowCount}건을 제외했어요.")
            Spacer(Modifier.height(6.dp))
        }
        val total = data.totalValueKrw
        if (total == null || data.slices.isEmpty()) {
            Text(when {
                total == null -> "평가액을 확인할 수 없어요."
                data.stocks.isEmpty() -> "평가할 종목이 없어요."
                else -> "평가액 합계 " + portfolioWon(total)
            }, style = StockTraceType.stateBody)
        } else {
            val totalLabel = portfolioWon(total)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 310.dp || LocalDensity.current.fontScale > 1.2f
                val externalTotal = LocalDensity.current.fontScale > 1.2f || totalLabel.length > 8
                val ring: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(118.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize()) {
                                val stroke = 13.dp.toPx()
                                val bounds = Size(size.width - stroke, size.height - stroke)
                                var angle = -90f
                                for (slice in data.slices) {
                                    val sweep = slice.valueKrw.divide(total, MathContext.DECIMAL64).toFloat() * 360f
                                    val gap = if (data.slices.size > 1) minOf(1f, sweep / 4f) else 0f
                                    drawArc(slotColors[slice.slot], angle + gap / 2, sweep - gap, false,
                                        Offset(stroke / 2, stroke / 2), bounds, style = Stroke(stroke))
                                    angle += sweep
                                }
                            }
                            if (!externalTotal) ChartTotal(totalLabel)
                        }
                        if (externalTotal) ChartTotal(totalLabel)
                    }
                }
                if (stacked) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) { ring(); Legend(data.slices) }
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ring()
                    val shortLegend = data.slices.size in 2..3
                    val alignment = if (shortLegend) Alignment.Top else Alignment.CenterVertically
                    Box(Modifier.weight(1f).align(alignment)) { Legend(data.slices, shortLegend) }
                }
            }
        }
    }
}

@Composable
private fun ChartTotal(totalLabel: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text("평가액 합계", style = StockTraceType.supporting.copy(fontSize = 11.sp), color = captionColor)
        Text(totalLabel, style = StockTraceType.stockName, textAlign = TextAlign.Center, color = Color(0xff172d26))
    }
}

@Composable
private fun Legend(slices: List<PortfolioSlice>, shortBesideRing: Boolean = false) {
    val twoRows = shortBesideRing && slices.size == 2
    val gap = when {
        twoRows -> 24.dp
        shortBesideRing -> 12.dp
        else -> 4.dp
    }
    Column(Modifier.fillMaxWidth().padding(top = if (twoRows) 13.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(gap)) {
        for (slice in slices) {
            val amount = portfolioWon(slice.valueKrw)
            val percent = portfolioPercent(slice.percent)
            Row(Modifier.fillMaxWidth().heightIn(min = if (shortBesideRing) 24.dp else 32.dp)
                .testTag("assembly-portfolio-slot-" + if (slice.slot == 0) "other" else slice.slot.toString())
                .semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(8.dp).background(slotColors[slice.slot], CircleShape))
                Text(slice.stockName, Modifier.weight(1f), style = StockTraceType.actionLabel)
                if (amount.length > 8 || LocalDensity.current.fontScale > 1.2f) {
                    Column(Modifier.weight(1.15f), horizontalAlignment = Alignment.End) {
                        LegendNumber(percent)
                        LegendNumber(amount)
                    }
                } else {
                    LegendNumber(percent)
                    Box(Modifier.widthIn(min = 56.dp), contentAlignment = Alignment.CenterEnd) { LegendNumber(amount) }
                }
            }
        }
    }
}

@Composable
private fun LegendNumber(value: String) {
    Text(value, style = StockTraceType.supporting.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
        textAlign = TextAlign.End)
}

@Composable
private fun PortfolioStockCard(stock: PortfolioStock) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("assembly-portfolio-stock-${stock.stockCode ?: stock.stockName}")
        .semantics(mergeDescendants = true) {}.background(Color(0xfff4f5f7), StockTraceShapes.card)
        .heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
        val identity: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StockLogo(stock.stockCode.orEmpty(), stock.stockName, 32.dp)
                Column {
                    Text(stock.stockName, style = StockTraceType.stockName)
                    Text(stock.owners.joinToString(" · ") { owner ->
                        owner.relationship.ownerLabel() + " " + (owner.quantity?.let { it.portfolioNumber() + "주" } ?: "수량 미확인")
                    }, style = StockTraceType.supporting, color = StockTraceColors.secondaryText)
                    if (stock.valueKrw == null) Note("평가액 미확인")
                    else if (stock.excludedRowCount > 0) Note("일부 수량만 평가")
                }
            }
        }
        val quantity: @Composable (Alignment.Horizontal) -> Unit = { alignment ->
            Column(horizontalAlignment = alignment) {
                Text("신고 수량", style = StockTraceType.supporting.copy(fontSize = 11.sp), color = StockTraceColors.secondaryText)
                Text(stock.quantity?.let { it.portfolioNumber() + "주" } ?: "수량 미확인", style = StockTraceType.stockName)
            }
        }
        val quantityWidth = maxWidth * 0.43f
        if (maxWidth < 290.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { identity(); quantity(Alignment.Start) }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { identity() }
            Box(Modifier.widthIn(max = quantityWidth)) { quantity(Alignment.End) }
        }
    }
}

@Composable
internal fun ComparisonToggle(visible: Boolean, toggle: () -> Unit) {
    TextButton(toggle, Modifier.heightIn(min = 48.dp)) {
        Text(if (visible) "직전 신고와 비교 접기" else "직전 신고와 비교 보기", style = StockTraceType.actionLabel,
            color = StockTraceColors.selectedText)
    }
}
