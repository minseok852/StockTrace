package com.example.stocktrace.assembly

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.ui.design.*

internal fun LazyListScope.memberDeclaration(year: AssemblyYear, result: AssemblyResult.Holdings) {
    if (result.member.reportStatus != "LINKED") {
        item { Text(result.member.name, style = StockTraceType.listPrice) }
        item {
            val scope = if (year.dataMode == "EXAMPLE") "가상 의원 · ${year.year}년 공개 예시" else "${year.year}년 공개"
            Text(listOfNotNull(result.member.partyName, scope).joinToString(" · "), style = StockTraceType.stateBody,
                color = StockTraceColors.secondaryText)
        }
        item { Text("연결된 재산 신고가 없어요", Modifier.semantics { heading() }, style = StockTraceType.stateTitle) }
        item { Text("보유 수량과 직전 공개 대비 변화는\n신고 자료를 확인한 뒤 표시해요.", style = StockTraceType.stateBody,
            color = StockTraceColors.secondaryText) }
        return
    }
    item { Text("보유 주식 변화", Modifier.semantics { heading() }, style = StockTraceType.brand) }
    item { Note(listOfNotNull(result.member.name + " 의원", result.member.partyName).joinToString(" · ")) }
    item { Note("${year.year}년 공개 · 공개 기준일 " + year.referenceDate.replace('-', '.')) }
    item { HorizontalDivider(color = StockTraceColors.card) }
    if (year.dataMode == "OFFICIAL") item("declaration-source") {
        val url = result.sourceUrl
        if (url == null) Note("원문 주소 미제공") else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("국회공보 공개목록", style = StockTraceType.stockName)
                gazettePdfPage(url)?.let { Note("PDF ${it}쪽부터") }
                OriginalDocumentButton(url, "원문 열기", Modifier.testTag("assembly-source-open"))
            }
        }
    }
    val (previousOnly, currentOrUnknown) = result.items.partition { it.reportPresence == ReportPresence.PREVIOUS_ONLY }
    val (personal, family) = currentOrUnknown.partition { it.relationship == "SELF" }
    if (personal.isNotEmpty() || previousOnly.none { it.relationship == "SELF" }) {
        item { Text("본인 보유 · 직전 공개 대비", Modifier.semantics { heading() }, style = StockTraceType.sectionTitle) }
        if (personal.isEmpty()) item { Note("본인 명의로 기재된 보유 종목이 없어요.") }
        items(personal) { DeclaredHoldingCard(it) }
    }
    if (family.isNotEmpty()) {
        item { Text("배우자·가족 보유 신고", Modifier.semantics { heading() }, style = StockTraceType.sectionTitle) }
        items(family) { DeclaredHoldingCard(it) }
    }
    if (previousOnly.isNotEmpty()) {
        item { Text("직전 공개에만 확인된 종목", Modifier.testTag("assembly-previous-only").semantics { heading() },
            style = StockTraceType.sectionTitle) }
        items(previousOnly) { DeclaredHoldingCard(it) }
    }
    item { Note("직전·이번 수량이 모두 확인된 행에만 증감을 표시해요.") }
}

@Composable
private fun DeclaredHoldingCard(row: DeclaredHolding) {
    val owner = when (row.relationship) {
        "SELF" -> "본인"
        "SPOUSE" -> "배우자"
        else -> "가족"
    }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("assembly-holding-${row.relationship}-${row.stockCode ?: row.stockName}")
        .background(StockTraceColors.card, StockTraceShapes.card).heightIn(min = 72.dp)
        .padding(12.dp), contentAlignment = Alignment.CenterStart) {
        val identity: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                StockLogo(row.stockCode.orEmpty(), row.stockName)
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(row.stockName, style = StockTraceType.stockName)
                    Note("신고 관계 · $owner")
                }
            }
        }
        val quantities: @Composable (Alignment.Horizontal) -> Unit = { align ->
            Column(horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(row.amountLabel(), style = StockTraceType.stockName)
                Note(row.historyLabel())
            }
        }
        if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { identity(); quantities(Alignment.Start) }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { identity() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { quantities(Alignment.End) }
            }
        }
    }
}
