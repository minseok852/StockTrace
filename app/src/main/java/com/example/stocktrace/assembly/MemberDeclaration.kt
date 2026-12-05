package com.example.stocktrace.assembly

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.tracking.trackingTopPadding
import com.example.stocktrace.ui.design.*

@Composable
internal fun MemberDeclarationScreen(year: AssemblyYear, result: AssemblyResult.Holdings?,
                                     header: @Composable () -> Unit, loadState: @Composable () -> Unit) {
    val url = result?.let { it.declarationSourceUrl ?: year.annualDeclarationFallback(it.member.reportStatus) }
    var filter by rememberSaveable(year.year, result?.member?.memberId) { mutableStateOf(OwnerFilter.ALL) }
    var showComparisons by rememberSaveable(year.year, result?.member?.memberId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = StockTraceLayout.pageInset, end = StockTraceLayout.pageInset,
                top = trackingTopPadding(), bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { header() }
            if (result == null) {
                item { loadState() }
            } else {
                memberDeclaration(year, result, filter, { filter = it }, showComparisons, { showComparisons = !showComparisons })
                if (url == null) item { Note("원문 주소 미제공") }
                else if (year.dataMode == "EXAMPLE" && result.member.reportStatus == "LINKED") item {
                    Note("신고 수량은 예시예요. 원문 버튼은 ${year.year}년 전체 국회공보의 첫 쪽을 열어요.")
                }
            }
        }
        if (url != null) {
            val label = if (result.declarationSourceUrl != null || result.member.reportStatus == "LINKED")
                "국회공보 원문 보기" else "${year.year}년 전체 국회공보 보기"
            Box(Modifier.fillMaxWidth().padding(horizontal = StockTraceLayout.pageInset, vertical = 12.dp)) {
                OriginalDocumentButton(url, label, Modifier.testTag("assembly-source-open"), textStyle = StockTraceType.stockName)
            }
        }
    }
}

private val declarationNote = StockTraceType.supporting.copy(fontSize = 13.sp, lineHeight = 19.sp)

internal fun LazyListScope.memberDeclaration(year: AssemblyYear, result: AssemblyResult.Holdings,
    filter: OwnerFilter = OwnerFilter.ALL, select: (OwnerFilter) -> Unit = {},
    showComparisons: Boolean = false, toggleComparisons: () -> Unit = {}) {
    item { Text(result.member.name + " 의원", Modifier.semantics { heading() }, style = StockTraceType.brand.copy(fontSize = 28.sp)) }
    item {
        val scope = if (year.dataMode == "EXAMPLE") "가상 의원 · ${year.year}년 정기 재산공개 예시"
            else listOfNotNull(result.member.partyName, "${year.year}년 정기 재산공개 · 공식 자료").joinToString(" · ")
        Text(scope, style = declarationNote, color = StockTraceColors.secondaryText)
    }
    item {
        val (y, m, d) = year.referenceDate.split('-')
        Text("신고 기준일  ${y}년 ${m.toInt()}월 ${d.toInt()}일", style = declarationNote, color = StockTraceColors.secondaryText)
    }
    result.declarationSourceUrl?.let(::gazettePdfPage)?.let { page ->
        item { Text("${year.year}년 국회공보 · 개인 신고 시작 ${page}쪽", Modifier.testTag("assembly-source-page"),
            style = declarationNote, color = StockTraceColors.secondaryText) }
    }
    item { HorizontalDivider(color = StockTraceColors.card) }
    if (result.member.reportStatus != "LINKED") {
        if (result.declarationSourceUrl != null) {
            item { Text("신고 수량 자료 미제공", Modifier.semantics { heading() }, style = StockTraceType.stateTitle) }
            item { Text("구조화된 종목·신고 수량 자료는 제공되지 않았어요. 보유 내역은 국회공보 원문에서 확인해 주세요.",
                style = StockTraceType.stateBody, color = StockTraceColors.secondaryText) }
            return
        }
        item { Text("연결된 재산 신고가 없어요", Modifier.semantics { heading() }, style = StockTraceType.stateTitle) }
        item { Text("신고 자료가 연결되면 종목과 신고 수량을 보여드려요.\n지금은 이 의원의 보유 여부를 확인할 수 없어요.", style = StockTraceType.stateBody,
            color = StockTraceColors.secondaryText) }
        return
    }
    val (previousOnly, currentOrUnknown) = result.items.partition { it.reportPresence == ReportPresence.PREVIOUS_ONLY }
    result.portfolio?.let { portfolio ->
        portfolioItems(portfolio, filter, select, year.dataMode)
        if (filter == OwnerFilter.ALL) {
            val comparable = currentOrUnknown.filter { it.comparisonNote(year.dataMode) != null }
            if (comparable.isNotEmpty()) {
                item { ComparisonToggle(showComparisons, toggleComparisons) }
                if (showComparisons) items(comparable) { DeclaredHoldingCard(it, year.dataMode) }
            }
            previousHoldings(previousOnly, year.dataMode)
        }
        return
    }
    val (personal, family) = currentOrUnknown.partition { it.relationship == "SELF" }
    if (personal.isNotEmpty() || previousOnly.none { it.relationship == "SELF" }) {
        item { Text("본인 명의", Modifier.semantics { heading() }, style = StockTraceType.sectionTitle) }
        if (personal.isEmpty()) item { Note("본인 명의로 기재된 보유 종목이 없어요.") }
        items(personal) { DeclaredHoldingCard(it, year.dataMode) }
    }
    if (family.isNotEmpty()) {
        item { Text("배우자·가족 명의", Modifier.semantics { heading() }, style = StockTraceType.sectionTitle) }
        items(family) { DeclaredHoldingCard(it, year.dataMode) }
    }
    previousHoldings(previousOnly, year.dataMode)
}

private fun LazyListScope.previousHoldings(previousOnly: List<DeclaredHolding>, mode: String) {
    if (previousOnly.isNotEmpty()) {
        item { Text("직전 공개에만 확인된 종목", Modifier.testTag("assembly-previous-only").semantics { heading() },
            style = StockTraceType.sectionTitle) }
        items(previousOnly) { DeclaredHoldingCard(it, mode) }
    }
}

@Composable
private fun DeclaredHoldingCard(row: DeclaredHolding, mode: String) {
    val owner = when (row.relationship) {
        "SELF" -> "본인"
        "SPOUSE" -> "배우자"
        else -> "가족"
    }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("assembly-holding-${row.relationship}-${row.stockCode ?: row.stockName}")
        .background(StockTraceColors.card, StockTraceShapes.card).heightIn(min = 72.dp)
        .padding(12.dp), contentAlignment = Alignment.CenterStart) {
        val identity: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StockLogo(row.stockCode.orEmpty(), row.stockName)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(row.stockName, style = StockTraceType.stockName)
                    Text("신고 명의 · $owner", style = declarationNote, color = StockTraceColors.secondaryText)
                }
            }
        }
        val quantities: @Composable (Alignment.Horizontal) -> Unit = { align ->
            Column(horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Note("신고 수량")
                Text(row.amountLabel(), style = StockTraceType.stockName.copy(fontSize = 17.sp, lineHeight = 25.sp))
                row.comparisonNote(mode)?.let { Note(it) }
                row.reportedChangeNote()?.let { Note(it) }
            }
        }
        if (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { identity(); quantities(Alignment.Start) }
        } else {
            val quantityWidth = maxWidth * 0.48f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { identity() }
                Box(Modifier.widthIn(max = quantityWidth), contentAlignment = Alignment.CenterEnd) { quantities(Alignment.End) }
            }
        }
    }
}
