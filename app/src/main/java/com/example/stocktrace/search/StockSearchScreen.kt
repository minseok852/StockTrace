package com.example.stocktrace.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.R
import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.home.state.RecentDisclosure
import com.example.stocktrace.home.ui.Art
import com.example.stocktrace.home.ui.Note
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.ui.design.*

@Composable
internal fun StockSearchScreen(
    state: StockSearchState,
    onQuery: (String) -> Unit,
    loadMore: () -> Unit,
    retry: () -> Unit,
    openStock: (String) -> Unit,
    onBack: () -> Unit,
    recent: List<RecentDisclosure> = emptyList(),
    heart: @Composable (String) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    var restoreRecent by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val query = state.query.trim()
    val showRecent = (focused || restoreRecent) && query.isEmpty() && recent.isNotEmpty()
    val listState = key(query, showRecent) { rememberLazyListState() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(StockTraceLayout.touchTarget)) {
                Icon(painterResource(R.drawable.stock_back), "뒤로가기", Modifier.size(20.dp))
            }
            Text("기업 검색", Modifier.semantics { heading() }, style = StockTraceType.brand)
        }
        Spacer(Modifier.height(23.dp))
        BasicTextField(
            value = state.query, onValueChange = { restoreRecent = false; onQuery(it) }, singleLine = true,
            textStyle = StockTraceType.body.copy(color = StockTraceColors.text),
            cursorBrush = SolidColor(StockTraceColors.text),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { restoreRecent = false; focusManager.clearFocus() }),
            modifier = Modifier.padding(horizontal = StockTraceLayout.pageInset).fillMaxWidth().onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "기업명 또는 종목코드 검색" },
            decorationBox = { field ->
                Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.searchHeight)
                    .background(StockTraceColors.card, StockTraceShapes.pill)
                    .then(if (focused) Modifier.border(1.dp, StockTraceColors.secondaryText, StockTraceShapes.pill) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Art(R.drawable.stock_search, 20)
                    Box(Modifier.weight(1f)) {
                        if (state.query.isEmpty()) Text("기업명 또는 종목코드 검색", style = StockTraceType.body,
                            color = StockTraceColors.secondaryText)
                        field()
                    }
                }
            }
        )
        Spacer(Modifier.height(20.dp))
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = StockTraceLayout.pageInset)) {
            if (showRecent) {
                item { Text("최근 공시한 기업", style = StockTraceType.sectionTitle) }
                items(recent, key = { it.receiptNo }) { disclosure ->
                    RecentCompany(disclosure) { code -> restoreRecent = true; openStock(code) }
                }
            } else if (state.failure != null && state.items.isEmpty()) {
                item { SearchError(state.failure, retry) }
            } else {
                item {
                    Text(when {
                        query.isEmpty() -> "조회 가능한 종목"
                        state.total != null -> "검색 결과 " + state.total.grouped() + "건"
                        else -> "검색 결과"
                    }, style = StockTraceType.sectionTitle)
                }
                if (state.loading || state.total == null) item { Note("조회 중") }
                else if (state.total == 0) item {
                    Text(if (query.isEmpty()) "조회 가능한 종목이 없어요." else "일치하는 종목이 없어요.", style = StockTraceType.stockName)
                    if (query.isNotEmpty()) Text("기업명이나 6자리 종목코드를 확인해 주세요.", style = StockTraceType.stateBody)
                }
                items(state.items, key = { it.code }) { stock -> SearchRow(stock, openStock, heart) }
                if (state.failure != null) item {
                    TextButton(onClick = retry) {
                        Text(if (state.failure.httpStatus == 410) "목록 갱신 · 다시 조회" else "추가 조회 실패 · 다시 시도")
                    }
                } else if (state.nextCursor != null) item {
                    TextButton(onClick = loadMore, enabled = !state.loadingMore) { Text(if (state.loadingMore) "조회 중" else "더 보기") }
                }
            }
        }
    }
}

@Composable
private fun SearchRow(stock: AccountStock, openStock: (String) -> Unit, heart: @Composable (String) -> Unit) {
    val price = stock.price?.let { it.grouped() + "원" } ?: "시세 미제공"
    val measure = rememberTextMeasurer()
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.weight(1f).clickable(role = Role.Button) { openStock(stock.code) }
            .heightIn(min = 68.dp), contentAlignment = Alignment.CenterStart) {
            val identity: @Composable (Modifier) -> Unit = { modifier ->
                Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StockLogo(stock.code, stock.name)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stock.name, style = StockTraceType.stockName.copy(fontSize = 17.sp, lineHeight = 24.sp))
                        Text(stock.code, style = StockTraceType.supporting.copy(fontSize = 13.sp, lineHeight = 19.sp),
                            color = StockTraceColors.secondaryText)
                    }
                }
            }
            val quote: @Composable () -> Unit = {
                Column(horizontalAlignment = Alignment.End) {
                    Text(price, style = StockTraceType.stateTitle)
                    stock.tradingDate?.let {
                        Text(it + " 종가", style = StockTraceType.supporting.copy(fontSize = 11.sp, lineHeight = 16.sp),
                            color = StockTraceColors.secondaryText)
                    }
                }
            }
            val quoteWidth = maxOf(measure.measure(price, StockTraceType.stateTitle).size.width,
                measure.measure(stock.tradingDate?.let { it + " 종가" }.orEmpty(),
                    StockTraceType.supporting.copy(fontSize = 11.sp, lineHeight = 16.sp)).size.width)
            if (quoteWidth > constraints.maxWidth * 0.50f) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    identity(Modifier)
                    Box(Modifier.align(Alignment.End)) { quote() }
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) { identity(Modifier.weight(1f)); quote() }
        }
        heart(stock.code)
    }
}

@Composable
private fun RecentCompany(disclosure: RecentDisclosure, openStock: (String) -> Unit) {
    val code = disclosure.stockCode
    Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card)
        .then(if (code == null) Modifier else Modifier.clickable(role = Role.Button) { openStock(code) })
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (code != null) StockLogo(code, disclosure.companyName)
            Text(disclosure.companyName, style = StockTraceType.stockName)
        }
        val delta = disclosure.holdingDeltaShares?.let { "보유량 " + (if (it > 0) "+" else "") + it.grouped() + "주" }
        val summary = listOfNotNull(disclosure.reporterName, delta).joinToString(" · ")
        if (summary.isNotEmpty()) Text(summary, style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
        Note(disclosure.filedOn + " 접수")
    }
}

@Composable
private fun SearchError(failure: SearchFailure, retry: () -> Unit) {
    val offline = failure.isNetworkFailure
    Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card)
        .padding(horizontal = 20.dp, vertical = 24.dp)) {
        Text(if (offline) "인터넷에 연결되지 않았어요" else "종목을 불러오지 못했어요", style = StockTraceType.stateTitle)
        Spacer(Modifier.height(6.dp))
        Text(if (offline) "Wi-Fi 또는 모바일 데이터 연결을 확인한 뒤\n다시 검색해 주세요." else "잠시 뒤 다시 검색해 주세요.",
            style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
        Spacer(Modifier.height(20.dp))
        Button(onClick = retry, modifier = Modifier.sizeIn(minWidth = 112.dp, minHeight = StockTraceLayout.touchTarget)) {
            Text("다시 검색")
        }
    }
}
