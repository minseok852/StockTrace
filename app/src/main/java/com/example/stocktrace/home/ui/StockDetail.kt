package com.example.stocktrace.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.example.stocktrace.R
import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.assembly.assemblyModeBadge
import com.example.stocktrace.detail.*
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.home.state.TradeSide
import com.example.stocktrace.ui.design.*

@Composable
internal fun StockDetail(code: String, state: StockDetailState, onOpened: (String) -> Unit, back: () -> Unit,
                         retry: (DetailArea) -> Unit, more: (DetailArea) -> Unit, openMembers: () -> Unit,
                         showChart: (String?) -> Unit = {}, showChartDays: (Int) -> Unit = {},
                         loadReceipt: (String) -> Unit = {}, retryReceipt: (String) -> Unit = {},
                         selectSide: (TradeSide) -> Unit = {},
                         heart: @Composable (String) -> Unit) {
    val content = state.takeIf { it.code == code } ?: StockDetailState(code)
    var recorded by rememberSaveable(code) { mutableStateOf(false) }
    val stock = content.quote.data
    LaunchedEffect(code, stock) {
        if (!recorded && stock?.code == code) {
            recorded = true
            onOpened(code)
        }
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val today = koreanToday()
    val filedOn = content.chartFiledOn
    val chart = content.chart.data
    var selectedDate by rememberSaveable(code, content.chartDays, filedOn) { mutableStateOf<String?>(null) }
    val date = selectedDate ?: filedOn ?: chart?.points?.lastOrNull()?.date?.takeIf { stock?.price != null }
    val point = chart?.points?.find { it.date == date }
    var expanded by rememberSaveable(code) { mutableStateOf(false) }
    var selected by rememberSaveable(code) { mutableStateOf<String?>(null) }
    fun selectReport(id: String, filedOn: String) {
        selected = id
        showChart(filedOn)
        scope.launch { list.scrollToItem(0) }
    }
    var visible by rememberSaveable(code) { mutableIntStateOf(3) }
    var visibleRanked by rememberSaveable(code, content.side, content.to) { mutableIntStateOf(3) }
    var showMembers by rememberSaveable(code) { mutableStateOf(false) }
    LaunchedEffect(showMembers, content.assembly.data) {
        if (showMembers && (content.assembly.data?.holderCount ?: 0) > 0) openMembers()
    }
    Column(Modifier.fillMaxSize().padding(horizontal = StockTraceLayout.pageInset)) {
        Row(Modifier.open(back).semantics { contentDescription = "뒤로 가기" }.heightIn(min = StockTraceLayout.touchTarget),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Art(R.drawable.stock_back, 16)
            Text("기업 상세", style = StockTraceType.stockName)
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            item("quote") {
                if (stock != null) QuoteSummary(stock, date, point, date != null && date == chart?.pendingDate(filedOn, today), heart)
                SectionStatus(content.quote, "기업 상세", { retry(DetailArea.QUOTE) })
            }
            item("chart") {
                if (filedOn != null) {
                    Text("공시 접수일 $filedOn", style = StockTraceType.stockName)
                    TextButton(onClick = { selected = null; showChart(null) }) { Text("${periodLabel(content.chartDays)}로 돌아가기") }
                }
                HeaderPair(if (filedOn == null) "거래일별 종가" else "접수일 전후 종가",
                    chart?.let { it.from.monthDay() + "–" + it.to.monthDay() + " · 단위 원" }.orEmpty())
                if (filedOn == null) PeriodTabs(content.chartDays, showChartDays)
                chart?.let { CloseChart(it, filedOn, today, date) { chosen -> selectedDate = chosen } }
                SectionStatus(content.chart, "종가 차트", { retry(DetailArea.CHART) })
            }
            item("reports-title") { DetailHeading("임원·주요주주 거래 내역") }
            val disclosures = content.disclosures
            val reportPage = disclosures.data
            item("reports-status") {
                reportPage?.let {
                    if (it.items.isEmpty()) Note("이 기업에 등록된 공시가 없어요.")
                    else HeaderPair("직전 보고 대비 보유량 변화", it.total?.let { total -> "공시 ${total.grouped()}건" }.orEmpty())
                }
                SectionStatus(disclosures, "기업 공시", { retry(DetailArea.DISCLOSURES) })
            }
            val reports = reportPage?.items.orEmpty()
            val shown = reports.take(visible)
            val maximum = shown.maxOfOrNull { kotlin.math.abs(it.report.holdingDeltaShares?.toDouble() ?: 0.0) } ?: 0.0
            items(shown, key = { "report-" + it.report.receiptNo }) { report ->
                val receipt = report.report.receiptNo
                LaunchedEffect(receipt) { loadReceipt(receipt) }
                ReportSummary(report, maximum, content.receipts[receipt], receipt == selected,
                    { selectReport(receipt, report.report.filedOn) }, { retryReceipt(receipt) })
            }
            if (shown.isNotEmpty()) item("toggle-rows") {
                Box(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card)
                    .open { expanded = !expanded }.semantics { stateDescription = if (expanded) "펼쳐짐" else "접힘" }
                    .heightIn(min = StockTraceLayout.touchTarget), contentAlignment = Alignment.Center) {
                    Text(if (expanded) "거래 접기" else "거래 더 보기", style = StockTraceType.actionLabel)
                }
            }
            if (expanded) shown.forEach { disclosure ->
                val receipt = disclosure.report.receiptNo
                val transactions = content.receipts[receipt]
                item("rows-$receipt") {
                    LaunchedEffect(receipt) { loadReceipt(receipt) }
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Text(disclosure.report.filedOn.replace('-', '.') + " 접수 · " +
                            (disclosure.report.reporterName ?: "보고자 미확인"), style = StockTraceType.optionLabel)
                        ReceiptStatus(transactions) { retryReceipt(receipt) }
                    }
                }
                items(transactions?.data?.rows.orEmpty(), key = { "row-$receipt-${it.rowNo}" }) { trade ->
                    ReceiptRow(trade)
                }
            }
            item("more-reports") { PageButton(reportPage, visible, disclosures, "공시 더 보기") {
                if (visible >= reports.size) more(DetailArea.DISCLOSURES)
                visible += 20
            } }
            val side = content.side
            val section = content.trades
            val page = section.data
            val rows = page?.items.orEmpty()
            item("trades-status") {
                DetailHeading("순위에 반영된 거래")
                Note("마지막 검증 완료 30일")
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TradeSide.entries.forEach { option ->
                        StockTraceFilterChip(if (option == TradeSide.BUY) "장내매수" else "장내매도",
                            selected = side == option, onClick = { if (side != option) selectSide(option) })
                    }
                }
                val period = listOfNotNull(page?.from, page?.to ?: content.to).joinToString(" ~ ")
                if (period.isNotEmpty()) Note(if (page?.from != null) "접수일 $period" else "접수 종료일 $period")
                if (page != null && rows.isEmpty()) Note("이 기간 순위에 반영된 거래가 없어요.")
                SectionStatus(section, "순위 반영 거래", { retry(DetailArea.TRADES) })
            }
            items(rows.take(visibleRanked), key = { "${it.receiptNo}-${it.rowNo}" }) { row ->
                val id = "${row.receiptNo}-${row.rowNo}"
                RankedTradeCard(row, id == selected) { selectReport(id, row.filedOn) }
            }
            item("more-trades") { PageButton(page, visibleRanked, section, "순위 거래 더 보기") {
                if (visibleRanked >= rows.size) more(DetailArea.TRADES)
                visibleRanked += 20
            } }
            item("assembly") {
                val section = content.assembly
                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = StockTraceColors.divider)
                val holding = section.data
                val hasMembers = (holding?.holderCount ?: 0) > 0
                val panel = if (hasMembers) Modifier.background(StockTraceColors.card, StockTraceShapes.card).padding(12.dp) else Modifier
                Column(Modifier.fillMaxWidth().then(panel)) {
                    Text("국회의원 정당별 보유 현황", Modifier.semantics { heading() }, style = StockTraceType.stockName)
                    holding?.let { AssemblySummary(it) }
                    if (hasMembers) TextButton(onClick = { showMembers = !showMembers }, modifier = Modifier.align(Alignment.End)) {
                        Text(if (showMembers) "의원 목록 접기" else "의원 목록 보기")
                    }
                }
                SectionStatus(section, "국회의원 보유 자료", { retry(DetailArea.ASSEMBLY) })
            }
            if (showMembers && (content.assembly.data?.holderCount ?: 0) > 0) {
                val section = content.members
                val page = section.data
                item("members-status") {
                    page?.total?.let { Text("본인 보유 의원 ${it.grouped()}명 명단", style = StockTraceType.stockName) }
                    SectionStatus(section, "의원 목록", { retry(DetailArea.MEMBERS) })
                }
                items(page?.items.orEmpty(), key = { "member-" + it.memberId }) { member ->
                    Text(member.name + " · " + (member.partyName ?: "소속 미확인"), style = StockTraceType.stateBody)
                }
                item("more-members") { PageButton(page, page?.items?.size ?: 0, section, "의원 더 보기") { more(DetailArea.MEMBERS) } }
            }
        }
    }
}

@Composable
private fun QuoteSummary(stock: AccountStock, date: String?, point: ClosePoint?, pending: Boolean,
                         heart: @Composable (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StockLogo(stock.code, stock.name)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(stock.name, style = StockTraceType.brand)
            Note("종목코드  " + stock.code)
        }
        heart(stock.code)
    }
    Spacer(Modifier.height(12.dp))
    if (date != null && (date != stock.tradingDate || point == null || stock.price != point.priceKrw)) {
        Note(date.replace('-', '.') + if (point != null) " 종가 기준" else "")
        Text(point?.let { "${it.priceKrw.grouped()}원" } ?: if (pending) "종가 대기" else "종가 미제공",
            style = StockTraceType.detailPrice)
        return
    }
    if (stock.price == null) {
        Note("시세를 아직 받지 못했어요")
        Text("시세 미제공", style = StockTraceType.stateTitle)
        return
    }
    stock.tradingDate?.let { Note(it.replace('-', '.') + " 종가 기준") }
    Text(stock.price.grouped() + "원", style = StockTraceType.detailPrice)
    val change = stock.changeKrw
    val rate = stock.changePercent
    val movement = listOfNotNull(change?.let { it.withSign() + "원" }, rate?.let { "(" + it.withSign() + "%)" }).joinToString(" ")
    val sign = change?.compareTo(0L) ?: rate?.signum() ?: 0
    Text(if (movement.isEmpty()) "전일 대비 미제공" else "전일 대비 " + movement + if (change == 0L) " · 보합" else "",
        style = StockTraceType.changeRate, color = when {
            sign > 0 -> StockTraceColors.rising
            sign < 0 -> StockTraceColors.falling
            else -> StockTraceColors.secondaryText
        })
    Note(stock.volumeShares?.let { "거래량 ${it.grouped()}주" } ?: "거래량 미제공")
}

@Composable
private fun AssemblySummary(holding: AssemblyHolding) {
    val basis = listOfNotNull(holding.year?.let { "${it}년 공개" }, holding.referenceDate?.let { "기준일 $it" },
        assemblyModeBadge(holding.dataMode))
    if (basis.isNotEmpty()) Text(basis.joinToString(" · "), Modifier.padding(vertical = 4.dp)
        .background(StockTraceColors.selectedBackground, StockTraceShapes.badge).padding(horizontal = 6.dp, vertical = 3.dp),
        style = StockTraceType.supporting, color = StockTraceColors.selectedText)
    if (holding.coverage == "PARTIAL") Note("확인된 자료 기준 · 일부 자료 미확인")
    when {
        holding.stockNotListed -> Note("공개된 자료에는 이 종목의 보유 신고가 없어요.")
        holding.coverage == "UNAVAILABLE" || holding.holderCount == null -> Note("해당 연도 보유 자료를 확인할 수 없어요.")
        holding.holderCount == 0 && holding.coverage == "COMPLETE" -> Note("해당 연도에 본인 보유를 신고한 의원이 없어요.")
        holding.holderCount == 0 -> Note("확인된 본인 보유 신고가 없어요.")
        else -> {
            Text("본인 보유 의원 ${holding.holderCount.grouped()}명", style = StockTraceType.stockName)
            holding.parties.forEach { party ->
                Note(listOfNotNull(party.partyName, party.holderCount?.let { "${it.grouped()}명" },
                    party.shares?.let { "${it.grouped()}주" }).joinToString(" · "))
            }
        }
    }
}

@Composable
private fun DetailHeading(title: String) {
    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = StockTraceColors.divider)
    Text(title, Modifier.semantics { heading() }, style = StockTraceType.sectionTitle)
}

@Composable
private fun SectionStatus(section: HomeSection<*>, label: String, retry: () -> Unit) {
    when {
        section.loading -> Note("$label 조회 중")
        section.failure != null -> {
            Note(when {
                section.failure.httpStatus == 404 -> "$label · 이 종목의 자료는 제공하지 않아요."
                section.failure.code == "NETWORK_ERROR" -> "$label · 인터넷 연결을 확인해 주세요."
                else -> label + (if (label == "의원 목록") "을" else "를") + " 불러오지 못했어요."
            })
            TextButton(onClick = retry) { Text("다시 시도") }
        }
    }
}

@Composable
private fun PageButton(page: DetailPage<*>?, visible: Int, section: HomeSection<*>, label: String, click: () -> Unit) {
    if (page != null && !section.loading && section.failure == null && (page.items.size > visible || page.nextCursor != null)) {
        TextButton(onClick = click) { Text(label) }
    }
}
