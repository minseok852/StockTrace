package com.example.stocktrace.tracking

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.R
import com.example.stocktrace.home.state.HomeFailure
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.ui.design.*
import kotlinx.coroutines.delay

@Composable
internal fun TrackingScreen(state: TrackingState, selectDays: (Int) -> Unit, selectFilter: (TrackingFilter) -> Unit,
                            more: () -> Unit, retry: (TrackingArea) -> Unit, openReports: () -> Unit,
                            open: (String, Int?) -> Unit, openAssembly: () -> Unit) {
    val page = state.list.data
    val title = if (state.filter.isReport) state.filter.label + " 공시" else "거래 내역"
    val period = page?.period ?: state.summary.data?.period
    val hasSummary = state.summary.data != null
    val topPadding = trackingTopPadding()
    val firstLoad = page == null && state.summary.data == null && state.summary.failure == null && state.list.failure == null
    key(state.days, state.filter, state.listRevision) {
        val listState = rememberLazyListState()
        val delayed = delayedFirstPage(state.list)
        RecoverablePage(state.list, listState, more, { retry(TrackingArea.LIST) },
            failureHeading = {
                TrackingHeading()
                TrackingTargets(false, openAssembly)
                Text("${state.days}일 · ${state.filter.label}", style = StockTraceType.stockName)
                if (period != null) Caption(trackingPeriod(period.from, period.to))
            }) { loadPage ->
            LazyColumn(Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = StockTraceLayout.pageInset, end = StockTraceLayout.pageInset,
                    top = topPadding, bottom = 20.dp)) {
                item(key = "header") {
                    TrackingHeading(Modifier.padding(bottom = 12.dp))
                }
                item(key = "target") {
                    TrackingTargets(false, openAssembly, Modifier.padding(bottom = 12.dp))
                }
                item(key = "basis") {
                    FlowRow(Modifier.fillMaxWidth().padding(bottom = if (hasSummary) 15.dp else 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (firstLoad || state.initialLookupFailed) "조회 기간" else "공시 접수일", style = StockTraceType.stockName.copy(fontSize = 15.sp))
                        if (state.initialLookupFailed) Caption("공시 접수일 기준 · ${state.filter.label}")
                        else if (firstLoad) Caption("공시 접수일 기준")
                        else if (period != null) Caption("마지막 완결 ${state.days}일 · " + period.to.replace('-', '.') + " 기준")
                    }
                }
                item(key = "period") {
                    Row(Modifier.fillMaxWidth().padding(bottom = if (hasSummary) 12.dp else 2.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7, 30, 90).forEach { days ->
                            TrackingOption("${days}일", state.days == days, Modifier.weight(1f), expand = true) { selectDays(days) }
                        }
                    }
                }
                if (state.initialLookupFailed) {
                    item("first-error") {
                        Column(Modifier.fillMaxWidth().padding(top = 18.dp)
                            .background(StockTraceColors.card, StockTraceShapes.card)
                            .padding(horizontal = 20.dp, vertical = 24.dp)) {
                            Text("공시를 불러오지 못했어요", style = StockTraceType.stateTitle)
                            Spacer(Modifier.height(8.dp))
                            Text("잠시 후 다시 시도해 주세요.", style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = { retry(TrackingArea.INITIAL) }, modifier = Modifier.heightIn(min = StockTraceLayout.touchTarget),
                                contentPadding = PaddingValues(horizontal = 16.dp)) { Text("다시 불러오기") }
                        }
                    }
                    return@LazyColumn
                }
                if (firstLoad) {
                    item("first-load") {
                        Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card)
                                .padding(horizontal = 18.dp, vertical = 5.dp)) { TrackingLoading(false, delayed, prominent = true) }
                            repeat(2) { LoadingCard() }
                        }
                    }
                    return@LazyColumn
                }
                item(key = "summary") {
                    HoldingSummary(state.summary, state.filter, selectFilter, openReports) { retry(TrackingArea.SUMMARY) }
                }
                item(key = "types") {
                    Column(Modifier.padding(top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("거래 유형", style = StockTraceType.actionLabel)
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (filter in listOf(TrackingFilter.ALL, TrackingFilter.BUY, TrackingFilter.SELL)) {
                                val selected = state.filter == filter || (state.filter.isReport && filter == TrackingFilter.ALL)
                                TrackingOption(filter.label, selected) { selectFilter(filter) }
                            }
                        }
                    }
                }
                item(key = "list-title") {
                    FlowRow(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(title, Modifier.align(Alignment.CenterVertically).semantics { heading() }, style = StockTraceType.sectionTitle)
                        if (period != null) Caption(trackingPeriod(period.from, period.to), Modifier.align(Alignment.CenterVertically))
                    }
                }
                trackingRows(state.list, state.filter.isReport, loadPage, { retry(TrackingArea.LIST) }, delayed, open = open)
            }
        }
    }
}

// Keep the prototype's vertical landmarks when a device has a taller status bar.
@Composable
internal fun trackingTopPadding(): androidx.compose.ui.unit.Dp {
    val statusBarHeight = with(LocalDensity.current) { WindowInsets.safeDrawing.getTop(this).toDp() }
    return (52.dp - statusBarHeight).coerceIn(0.dp, 16.dp)
}

@Composable
internal fun TrackingHeading(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("StockTrace", style = StockTraceType.actionLabel, color = StockTraceColors.selectedText)
        Text("주식 추적", Modifier.semantics { heading() },
            style = StockTraceType.brand.copy(fontSize = 30.sp, lineHeight = 43.sp))
    }
}

@Composable
internal fun TrackingTargets(assembly: Boolean, switchTarget: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TrackingOption("기업 임원·주요주주", !assembly, Modifier.weight(1f), expand = true,
            action = if (assembly) switchTarget else null)
        TrackingOption("국회의원", assembly, Modifier.weight(1f), expand = true,
            action = if (assembly) null else switchTarget)
    }
}

@Composable
internal fun AllReportsScreen(days: Int, summary: TrackingSummary, reports: HomeSection<TrackingPage>,
                              back: () -> Unit, more: () -> Unit, retry: () -> Unit, open: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            IconButton(onClick = back) { Icon(painterResource(R.drawable.stock_back), "뒤로가기", Modifier.size(20.dp)) }
            Text("전체 공시", Modifier.semantics { heading() }, style = StockTraceType.stockName)
        }
        HorizontalDivider(color = StockTraceColors.divider)
        val scroll = rememberLazyListState()
        val delayed = delayedFirstPage(reports)
        RecoverablePage(reports, scroll, more, retry, failureHeading = {
            Text("공시 보고서 ${summary.total.grouped()}건", style = StockTraceType.stateTitle)
            Caption(trackingPeriod(summary.period.from, summary.period.to))
        }) { loadPage ->
            LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(start = StockTraceLayout.pageInset,
                end = StockTraceLayout.pageInset, top = trackingTopPadding() + 4.dp, bottom = 20.dp)) {
                item(key = "report-period") {
                    Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("마지막 완결 ${days}일", style = StockTraceType.actionLabel, color = StockTraceColors.selectedText)
                        Text("공시 보고서 ${summary.total.grouped()}건", style = StockTraceType.brand)
                        Caption("접수일  " + trackingPeriod(summary.period.from, summary.period.to))
                    }
                }
                trackingRows(reports, true, loadPage, retry, delayed, showHoldingChange = true) { receipt, _ -> open(receipt) }
            }
        }
    }
}

@Composable
private fun RecoverablePage(section: HomeSection<TrackingPage>, scroll: LazyListState, more: () -> Unit,
                            retry: () -> Unit, failureHeading: @Composable () -> Unit,
                            content: @Composable (() -> Unit) -> Unit) {
    var anchor by rememberSaveable { mutableIntStateOf(0) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var recovering by rememberSaveable { mutableStateOf(false) }
    val failure = section.failure?.takeIf { section.data?.items?.isNotEmpty() == true }
    if (failure != null || recovering && section.loading) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(StockTraceLayout.pageInset),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { failureHeading() } }
            item {
                Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (failure == null) TrackingLoading(nextPage = true) else {
                        Text("다음 공시를 불러오지 못했어요", style = StockTraceType.stateTitle)
                        Caption(if (failure.httpStatus == 410) "목록의 기준이 바뀌었어요. 첫 페이지부터 다시 확인해 주세요."
                            else "잠시 후 다시 시도해 주세요.")
                        Button(onClick = {
                            if (failure.httpStatus == 410) {
                                anchor = 0
                                offset = 0
                            }
                            recovering = true
                            retry()
                        }, modifier = Modifier.heightIn(min = StockTraceLayout.touchTarget)) { Text("다시 불러오기") }
                    }
                }
            }
        }
    } else {
        content {
            anchor = scroll.firstVisibleItemIndex
            offset = scroll.firstVisibleItemScrollOffset
            more()
        }
        if (recovering && section.failure == null) LaunchedEffect(scroll) {
            scroll.scrollToItem(anchor, offset)
            recovering = false
        }
    }
}

private fun LazyListScope.trackingRows(section: HomeSection<TrackingPage>, reports: Boolean,
                                       more: () -> Unit, retry: () -> Unit, delayed: Boolean, showHoldingChange: Boolean = false,
                                       open: (String, Int?) -> Unit) {
    val page = section.data
    if (page != null) {
        if (page.items.isEmpty() && section.failure == null && !section.loading) item(key = "empty") {
            Text(if (reports) "이 기간에 해당하는 공시가 없어요." else "이 기간에 해당하는 거래가 없어요.",
                style = StockTraceType.stateBody)
        }
        items(page.items, key = { it.listKey }) { row ->
            TrackingCard(row, showHoldingChange, open)
            Spacer(Modifier.height(16.dp))
        }
    }
    item(key = "list-status") {
        when {
            section.loading || page == null && section.failure == null -> TrackingLoading(page != null, delayed)
            section.failure != null -> {
                val append = page != null && page.items.isNotEmpty()
                TrackingError(section.failure, if (append) "더 보기 다시 시도" else "목록 다시 시도", retry)
            }
            page?.nextCursor != null -> OutlinedButton(onClick = more, modifier = Modifier.fillMaxWidth()) { Text("더 보기") }
            page?.items?.isNotEmpty() == true -> Caption("마지막 페이지예요.")
        }
    }
}

@Composable
private fun LoadingCard() {
    Column(Modifier.fillMaxWidth().testTag("tracking-loading-card")
        .border(1.dp, StockTraceColors.divider, StockTraceShapes.card)
        .padding(start = 16.dp, end = 16.dp, top = 19.dp, bottom = 14.dp)) {
        val block = Modifier.background(Color(0xFFE5E5E5), RoundedCornerShape(4.dp))
        Spacer(Modifier.size(88.dp, 15.dp).then(block))
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.size(136.dp, 10.dp).then(block))
        Spacer(Modifier.height(18.dp))
        Spacer(Modifier.align(Alignment.End).size(111.dp, 16.dp).then(block))
        Spacer(Modifier.height(13.dp))
        HorizontalDivider(color = StockTraceColors.divider)
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.size(88.dp, 8.dp).then(block))
    }
}

@Composable
private fun delayedFirstPage(section: HomeSection<TrackingPage>): Boolean {
    val pending = section.data == null && section.failure == null
    var delayed by remember(pending) { mutableStateOf(false) }
    LaunchedEffect(pending) {
        if (pending) {
            delay(5_000)
            delayed = true
        }
    }
    return delayed
}

@Composable
private fun TrackingLoading(nextPage: Boolean, delayed: Boolean = false, prominent: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.touchTarget),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = StockTraceColors.selectedText)
        val label = when {
            nextPage -> "다음 공시를 불러오는 중이에요."
            delayed -> "공시를 불러오는 데 시간이 걸리고 있어요."
            else -> "공시를 불러오고 있어요."
        }
        if (prominent) Text(label, style = StockTraceType.stateTitle) else Caption(label)
    }
}

@Composable
internal fun TrackingOption(label: String, selected: Boolean, modifier: Modifier = Modifier, expand: Boolean = false,
                           action: (() -> Unit)?) {
    val selection = if (action == null && selected) Modifier.semantics { this.selected = true; role = Role.Tab }
        else Modifier.selectable(selected, enabled = action != null, role = Role.Tab) { action?.invoke() }
    Box(modifier.heightIn(min = StockTraceLayout.touchTarget).then(selection),
        contentAlignment = Alignment.Center) {
        Box(Modifier.then(if (expand) Modifier.fillMaxWidth() else Modifier)
            .background(if (selected) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.card)
            .heightIn(min = 42.dp).padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(label, style = if (selected) StockTraceType.actionLabel else StockTraceType.optionLabel,
                color = if (selected) StockTraceColors.selectedText else StockTraceColors.secondaryText)
        }
    }
}

@Composable
private fun HoldingSummary(section: HomeSection<TrackingSummary>, selected: TrackingFilter,
                           select: (TrackingFilter) -> Unit, openReports: () -> Unit, retry: () -> Unit) {
    val data = section.data
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("보유량 변화", Modifier.weight(1f), style = StockTraceType.stockName)
            if (data != null) TextButton(onClick = openReports,
                modifier = Modifier.heightIn(min = StockTraceLayout.touchTarget), contentPadding = PaddingValues(0.dp)) {
                Text("전체 공시 ${data.total.grouped()}건 보기", style = StockTraceType.optionLabel.copy(fontSize = 13.sp),
                    color = StockTraceColors.selectedText)
            }
        }
        if (data != null) {
            for (direction in listOf(TrackingFilter.INCREASE, TrackingFilter.DECREASE)) {
                val up = direction == TrackingFilter.INCREASE
                val count = if (up) data.increase else data.decrease
                val active = selected == direction
                Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.touchTarget)
                    .background(if (active) StockTraceColors.selectedBackground else Color.Transparent, StockTraceShapes.badge)
                    .selectable(active, role = Role.Tab) { select(if (active) TrackingFilter.ALL else direction) }
                    .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(direction.label, Modifier.widthIn(min = 82.dp), style = StockTraceType.optionLabel,
                        color = if (active) StockTraceColors.selectedText else StockTraceColors.text)
                    Box(Modifier.weight(1f).height(8.dp).background(Color(0xFFE3E5E8), StockTraceShapes.pill)) {
                        Box(Modifier.fillMaxWidth(reportFraction(count, data.total)).fillMaxHeight()
                            .background(if (up) StockTraceColors.rising else StockTraceColors.falling, StockTraceShapes.pill))
                    }
                    Box(Modifier.widthIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) {
                        Text("${count.grouped()}건", style = StockTraceType.stockName.copy(fontSize = 15.sp),
                            color = if (active) StockTraceColors.selectedText else StockTraceColors.text)
                    }
                }
            }
            if (data.unknown > 0) Caption("수량 미확인 ${data.unknown.grouped()}건")
        }
        if (section.failure != null) TrackingError(section.failure, "요약 다시 시도", retry)
        else if (data == null) Caption("공시 건수를 불러오는 중이에요.")
    }
}

@Composable
private fun TrackingError(failure: HomeFailure, button: String, retry: () -> Unit) {
    Column {
        Caption(when (failure.httpStatus) {
            503 -> "이 기간의 자료를 확인할 수 없어요."
            410 -> "목록의 기준이 바뀌었어요. 첫 페이지부터 다시 확인해 주세요."
            else -> "자료를 불러오지 못했어요."
        })
        TextButton(onClick = retry) { Text(button) }
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier) = Text(text, modifier,
    style = StockTraceType.supporting.copy(fontSize = 13.sp, lineHeight = 19.sp), color = StockTraceColors.secondaryText)

@Composable
private fun TrackingCard(item: TrackingItem, showHoldingChange: Boolean, open: (String, Int?) -> Unit) {
    val disclosure = (item as? TrackingItem.Report)?.disclosure
    val report = disclosure?.report
    val trade = item as? TrackingItem.Trade
    val name = report?.companyName ?: requireNotNull(trade).companyName
    val receiptNo = report?.receiptNo ?: requireNotNull(trade).receiptNo
    val code = report?.stockCode ?: trade?.stockCode
    val reporter = (report?.reporterName ?: trade?.reporterName) ?: "보고자 미확인"
    val position = report?.position ?: trade?.position
    val holdingDirection = when (report?.direction) {
        "INCREASE" -> "보유량 증가"
        "DECREASE" -> "보유량 감소"
        "UNCHANGED" -> "보유량 변동 없음"
        else -> "보유량 변화 미확인"
    }
    val preview = disclosure?.tradePreview?.singleOrNull()?.takeIf { disclosure.tradeRowCount == 1 }
    val reason = trade?.reason ?: when {
        showHoldingChange -> "직전 보고 대비"
        preview?.reason != null && preview.deltaShares == report?.holdingDeltaShares -> preview.reason
        disclosure?.tradeRowCount != null && disclosure.tradeRowCount > 1 -> "$holdingDirection · 거래 ${disclosure.tradeRowCount}행"
        else -> holdingDirection
    }
    val quantity = when {
        showHoldingChange -> holdingChangeLabel(report?.holdingDeltaShares)
        trade?.tradeType in listOf("BUY", "SELL") && trade?.deltaShares != null -> trade.deltaShares.toBigDecimal().abs().grouped() + "주"
        else -> trackingShares(report?.holdingDeltaShares ?: trade?.deltaShares, signed = report != null)
    }
    val date = report?.filedOn ?: requireNotNull(trade).filedOn
    Column(Modifier.fillMaxWidth().testTag("tracking-card-" + item.listKey)
        .clickable(role = Role.Button) { open(receiptNo, trade?.rowNo) }
        .border(1.dp, StockTraceColors.divider, StockTraceShapes.card)
        .padding(horizontal = 16.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StockLogo(code.orEmpty(), name, 26.dp)
            Text(buildAnnotatedString {
                append(name)
                if (code != null) withStyle(StockTraceType.supporting.toSpanStyle().copy(color = StockTraceColors.secondaryText)) {
                    append("  $code")
                }
            }, style = StockTraceType.stateTitle)
        }
        Text(listOfNotNull(reporter, position).joinToString(" · "), style = StockTraceType.stateBody,
            color = StockTraceColors.secondaryText)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(reason, Modifier.align(Alignment.CenterVertically), style = StockTraceType.optionLabel,
                color = StockTraceColors.secondaryText)
            Text(quantity, style = StockTraceType.sectionTitle)
        }
        HorizontalDivider(color = StockTraceColors.divider)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text((if (report?.isCorrection == true) "정정 · " else "") + "접수일  " + date.replace('-', '.'),
                Modifier.weight(1f), style = StockTraceType.supporting, color = StockTraceColors.secondaryText)
            com.example.stocktrace.home.ui.Art(com.example.stocktrace.R.drawable.stock_next, 14)
        }
    }
}
