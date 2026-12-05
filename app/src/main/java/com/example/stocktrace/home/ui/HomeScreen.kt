package com.example.stocktrace.home.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.stocktrace.R
import com.example.stocktrace.home.state.*
import com.example.stocktrace.ui.design.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.math.BigDecimal

internal fun Modifier.open(action: (() -> Unit)?): Modifier =
    if (action == null) this else clickable(role = Role.Button, onClick = action)

@Composable
internal fun HomeScreen(state: HomeState, actions: HomeActions, destinations: HomeDestinations,
                        heart: @Composable (String) -> Unit) {
    val homeScroll = rememberLazyListState()
    val full = state.fullSort
    val sort = full ?: state.sort
    val stocks = if (full == null) state.stocks else state.fullList
    val listScroll = key(full) { rememberLazyListState() }
    BackHandler(full != null, actions::closeFullList)
    LazyColumn(
        state = if (full == null) homeScroll else listScroll,
        contentPadding = PaddingValues(horizontal = StockTraceLayout.pageInset, vertical = 12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (full == null) {
            item {
                Image(painterResource(R.drawable.stocktrace_home_logo), contentDescription = "StockTrace")
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.pill)
                    .open(destinations.search).heightIn(min = StockTraceLayout.searchHeight).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Art(R.drawable.stock_search, 20)
                    Text("기업명 또는 종목코드 검색", style = StockTraceType.body)
                }
            }
        }
        val sections = if (full == null) listOf(state.market, state.insiders, stocks, state.disclosures) else listOf(stocks)
        if (sections.any { it.failure?.code == "NETWORK_ERROR" }) item {
            Band {
                Column(Modifier.weight(1f)) {
                    Text("오프라인", style = StockTraceType.stateTitle)
                    val saved = sections.filter { it.failure?.code == "NETWORK_ERROR" }.mapNotNull { it.savedAtMillis }.maxOrNull()
                    Text(saved?.let { "최근 저장 " + savedTime(it) } ?: "연결을 확인해 주세요.", style = StockTraceType.supporting)
                }
                Button(onClick = actions::refresh) { Text("다시 연결") }
            }
        }
        if (full == null) {
            item {
                Title("시장 지표", "전일 대비")
                Status(state.market) { actions.retry(HomeArea.MARKET) }
                state.market.data?.let { MarketCards(it) }
                Title("임원들이 사고판 종목")
                Note("마지막 검증 완료 30일 · 장내거래 기준")
                state.insiders.data?.let { p -> p.periodTo?.let { Note(listOfNotNull(p.periodFrom,it).joinToString(" ~ ")) } }
                Row(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TradeSide.entries.forEach { side ->
                        val selected = state.side == side
                        Box(Modifier.weight(1f).heightIn(min = StockTraceLayout.touchTarget)
                            .background(if (selected) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.card)
                            .selectable(selected, role = Role.Tab) { actions.selectSide(side) }, contentAlignment = Alignment.Center) {
                            Text(if (side == TradeSide.BUY) "매수액 순" else "매도액 순", style = StockTraceType.actionLabel,
                                color = if (selected) StockTraceColors.selectedText else StockTraceColors.secondaryText)
                        }
                    }
                }
                Status(state.insiders) { actions.retry(HomeArea.INSIDERS) }
                state.insiders.data?.let { page ->
                    if (page.items.isEmpty()) Empty("해당 기간의 장내거래가 없어요.")
                    page.items.forEach { row ->
                        val action = destinations.insider?.let { open -> page.periodTo?.let { end -> { open(row.stockCode, state.side, end) } } }
                            ?: destinations.stock?.let { open -> { open(row.stockCode) } }
                        RankingRow(row, null, state.side, action, heart)
                    }
                }
            }
        }
        item {
            if (full == null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("종목 둘러보기", Modifier.weight(1f), style = StockTraceType.sectionTitle)
                TextButton(onClick = { actions.openFullList(sort) }) { Text("전체 보기"); Art(R.drawable.stock_next, 14) }
            } else Title("전체 추적 종목", sort.basis)
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeSort.entries.forEach { tab ->
                    StockTraceFilterChip(tab.label, tab == sort, { if (tab != sort) {
                        if (full == null) actions.selectSort(tab) else actions.openFullList(tab)
                    } })
                }
            }
            Status(stocks) { actions.retry(if (full == null) HomeArea.STOCKS else HomeArea.FULL_LIST) }
            stocks.data?.let { page ->
                Note("순위 기준 " + page.asOf)
                if (page.items.isEmpty()) Empty(when (sort) {
                    HomeSort.GAINERS -> "전일보다 오른 추적 종목이 없어요."
                    HomeSort.LOSERS -> "전일보다 내린 추적 종목이 없어요."
                    else -> "해당하는 종목이 없어요."
                })
            }
        }
        items(stocks.data?.items.orEmpty(), key = { it.stockCode }) { row ->
            RankingRow(row, sort, null, destinations.stock?.let { { it(row.stockCode) } }, heart)
        }
        if (full != null && stocks.data?.nextCursor != null) item {
            TextButton(onClick = actions::loadMore, enabled = !state.appending && !stocks.loading) {
                Text(when {
                    state.appending -> "불러오는 중"
                    state.appendFailure?.httpStatus == 410 -> "순위 갱신 · 처음부터 조회"
                    state.appendFailure != null -> "추가 조회 실패 · 다시 시도"
                    else -> "더 보기"
                })
            }
        }
        item { HorizontalDivider(color = StockTraceColors.divider) }
        if (full == null) item {
            Title("최근 공시")
            Status(state.disclosures) { actions.retry(HomeArea.DISCLOSURES) }
            state.disclosures.data?.let { rows ->
                if (rows.isEmpty()) Empty("최근 공시가 없어요.")
                rows.forEach { row ->
                    Column(Modifier.fillMaxWidth().open(destinations.disclosure?.let { { it(row.receiptNo) } }).padding(vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.clearAndSetSemantics {}) {
                                StockLogo(row.stockCode.orEmpty(), row.companyName)
                            }
                            Text((if (row.isCorrection) "정정 · " else "") + row.companyName, style = StockTraceType.stockName)
                        }
                        Note(listOfNotNull(row.filedOn, row.reporterName, row.position).joinToString(" · "))
                        row.holdingDeltaShares?.let { Note("보유량 변동 " + (if (it > 0) "+" else "") + it.grouped() + "주") }
                    }
                }
            }
        }
    }
}

private fun savedTime(time: Long) = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA).format(Date(time))

@Composable private fun <T> Status(section: HomeSection<T>, retry: () -> Unit) {
    when {
        section.failure != null -> {
            val saved = section.savedAtMillis?.let { " · " + savedTime(it) + " 저장" }.orEmpty()
            TextButton(onClick = retry) { Text("조회 실패" + saved + " · 다시 시도") }
        }
        section.loading -> Note("조회 중")
    }
}

@Composable private fun Title(title: String, detail: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = if (title == "시장 지표") StockTraceType.stockName else StockTraceType.sectionTitle)
        detail?.let { Note(it) }
    }
}

@Composable internal fun Note(value: String) = Text(value, style = StockTraceType.supporting, color = StockTraceColors.secondaryText)
@Composable internal fun Art(id: Int, size: Int) = Image(painterResource(id), null, Modifier.size(size.dp))

@Composable private fun Change(label: String, value: BigDecimal?) = Text(label, style = StockTraceType.changeRate,
    color = when (value?.signum()) { 1 -> StockTraceColors.rising; -1 -> StockTraceColors.falling; else -> StockTraceColors.secondaryText })

@Composable private fun Band(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().padding(vertical = 5.dp).background(StockTraceColors.card, StockTraceShapes.card).padding(14.dp),
    verticalAlignment = Alignment.CenterVertically, content = content)

@Composable private fun Empty(value: String) = Box(Modifier.fillMaxWidth().heightIn(min = 72.dp)
    .background(StockTraceColors.card, StockTraceShapes.card).padding(12.dp), contentAlignment = Alignment.Center) { Text(value) }

private fun MarketIndicator.valueLabel() = value?.let {
    it.grouped() + if (unit == "KRW_PER_USD") "원" else ""
} ?: "미제공"

@Composable internal fun MarketCards(rows: List<MarketIndicator>) {
    if (rows.isEmpty()) return
    val measure = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = StockTraceLayout.cardGap
        val padding = 8.dp
        val numberWidth = rows.maxOf { index ->
            maxOf(measure.measure(index.valueLabel(), StockTraceType.stockName).size.width,
                measure.measure(index.changeLabel(), StockTraceType.changeRate).size.width)
        }
        val columns = with(LocalDensity.current) {
            val cellWidth = numberWidth + 2 * padding.roundToPx() + 1
            ((constraints.maxWidth + gap.roundToPx()) / (cellWidth + gap.roundToPx())).coerceIn(1, rows.size)
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    group.forEach { index ->
                        Column(Modifier.weight(1f).background(StockTraceColors.card, StockTraceShapes.card).padding(padding)) {
                            val fx = index.unit == "KRW_PER_USD"
                            Note(when (index.symbol) {
                                "USD_KRW" -> "원/달러 · 매매기준율"
                                "KOSPI" -> "코스피"
                                "KOSDAQ" -> "코스닥"
                                else -> index.symbol
                            })
                            Text(index.valueLabel(), style = StockTraceType.stockName)
                            Change(index.changeLabel(), if (fx) index.changeValue else index.changePercent)
                            (index.referenceDate ?: index.asOf)?.let { Note(it) }
                            when (index.status) {
                                "DELAYED" -> Note("지연")
                                "UNAVAILABLE" -> Note("미수신")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun RankingRow(row: RankedStock, sort: HomeSort?, side: TradeSide?, open: (() -> Unit)?, heart: @Composable (String) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        val content = Modifier.weight(1f).open(open)
        if (side != null) InsiderRanking(row, side, content)
        else StockRanking(row, sort, content)
        heart(row.stockCode)
    }
}

@Composable
private fun StockRanking(row: RankedStock, sort: HomeSort?, modifier: Modifier) {
    val price = row.priceKrw?.let { it.grouped() + "원" } ?: "시세 미제공"
    val change = row.changePercent.signed("%")
    val measure = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val wanted = maxOf(measure.measure(price, StockTraceType.listPrice).size.width,
            measure.measure(change, StockTraceType.changeRate).size.width)
        val stacked = wanted + 1 > constraints.maxWidth / 2.4f
        val identity: @Composable (Modifier) -> Unit = { position ->
            Row(position, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(row.rank.toString(), style = StockTraceType.stockName)
                StockLogo(row.stockCode, row.stockName)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), maxItemsInEachRow = if (stacked) 1 else 2) {
                    Text(row.stockName, Modifier.alignByBaseline(), style = StockTraceType.stockName)
                    Text(row.stockCode, Modifier.alignByBaseline(), style = StockTraceType.supporting,
                        color = StockTraceColors.secondaryText)
                }
            }
        }
        val quote: @Composable (Modifier) -> Unit = { position ->
            Column(position, horizontalAlignment = Alignment.End) {
                Text(price, style = StockTraceType.listPrice)
                Change(change, row.changePercent)
                when (sort) {
                    HomeSort.VOLUME -> row.volumeShares?.let { Note("거래량 " + it.grouped() + "주") }
                    HomeSort.MOST_VIEWED -> row.viewerCount?.let { Note("최근 7일 조회 " + it.grouped() + "명") }
                    else -> Unit
                }
                (row.tradingDate ?: row.asOf)?.let { Note(it + if (row.quoteKind == "CLOSE") " 종가" else "") }
            }
        }
        if (stacked) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            identity(Modifier)
            quote(Modifier.align(Alignment.End))
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            identity(Modifier.weight(1.4f).padding(end = 4.dp))
            quote(Modifier.weight(1f))
        }
    }
}

@Composable
private fun InsiderRanking(row: RankedStock, side: TradeSide, modifier: Modifier) {
    val action = if (side == TradeSide.BUY) "매수" else "매도"
    BoxWithConstraints(modifier) {
        val maxAmountWidth = maxWidth * 0.65f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    StockLogo(row.stockCode, row.stockName)
                    Text(row.stockName, style = StockTraceType.stockName)
                }
                row.executiveCount?.let { Note("$action 임원 " + it + "명") }
            }
            val amount = row.amountKrw?.wonLabel()
            if (amount == null) Text("금액 미제공", Modifier.widthIn(max = maxAmountWidth), style = StockTraceType.listPrice)
            else FlowRow(Modifier.widthIn(max = maxAmountWidth).clearAndSetSemantics {
                text = AnnotatedString("$amount $action")
            }, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)) {
                Text(amount, style = StockTraceType.listPrice)
                Text(action, style = StockTraceType.listPrice)
            }
        }
    }
}
