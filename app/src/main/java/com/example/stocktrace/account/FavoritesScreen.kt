package com.example.stocktrace.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.home.ui.signed
import com.example.stocktrace.ui.design.*
import kotlinx.coroutines.CancellationException

internal data class FavoritesDestination(val search: () -> Unit, val openStock: (String) -> Unit, val marketDate: String?)

@Composable
internal fun FavoritesRoute(api: AccountStocks, destination: FavoritesDestination, codes: Set<String>, empty: Boolean,
                           ready: Boolean, accountError: String?, retryAccount: (() -> Unit)?, heart: @Composable (String) -> Unit) {
    var quotes by remember { mutableStateOf(emptyList<AccountStock>()) }
    var attempt by remember { mutableIntStateOf(0) }
    var quoteFailed by remember { mutableStateOf(false) }
    LaunchedEffect(codes, attempt) {
        quoteFailed = false
        if (codes.isEmpty()) {
            quotes = emptyList()
            return@LaunchedEffect
        }
        try {
            quotes = api.favorites(codes)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            val cached = quotes.associateBy { it.code }
            quotes = codes.map { cached[it] ?: AccountStock(it, it, null) }
            quoteFailed = true
        }
    }
    val rows = remember(quotes, codes) { quotes.filter { it.code in codes } }
    val notice = when {
        accountError != null -> accountError
        quoteFailed -> "시세를 갱신하지 못했어요."
        !empty && !ready && codes.isNotEmpty() -> "이 기기에 저장된 관심 목록입니다."
        !empty && rows.isEmpty() -> "관심 목록을 불러오는 중입니다."
        else -> null
    }
    val retry: (() -> Unit)? = when {
        retryAccount != null -> retryAccount
        quoteFailed -> { { attempt++ } }
        else -> null
    }
    FavoritesScreen(rows, empty, destination.marketDate, notice, retry, destination.search, destination.openStock, heart)
}

@Composable
internal fun FavoritesScreen(rows: List<AccountStock>, confirmedEmpty: Boolean, marketDate: String?, notice: String?,
                            retry: (() -> Unit)?, search: () -> Unit, openStock: (String) -> Unit,
                            heart: @Composable (String) -> Unit) {
    val commonDate = remember(rows) { rows.map { it.tradingDate }.distinct().singleOrNull() }
    val date = if (confirmedEmpty) marketDate else commonDate
    val listState = rememberLazyListState()
    // A returning list waits for the account snapshot and quotes before consuming its saved scroll offset.
    val visibleState = if (rows.isEmpty()) rememberLazyListState() else listState
    LazyColumn(state = visibleState, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = StockTraceLayout.pageInset, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item(key = "heading") { Text("관심 종목", style = StockTraceType.brand) }
        if (date != null) item(key = "basis") {
            Text(date.replace('-', '.') + " 종가 기준", style = StockTraceType.supporting.copy(fontSize = 13.sp),
                color = StockTraceColors.secondaryText)
        }
        if (notice != null) item(key = "notice") {
            Column {
                Text(notice, style = StockTraceType.stateBody)
                if (retry != null) TextButton(onClick = retry) { Text("다시 시도") }
            }
        }
        if (confirmedEmpty) item(key = "empty") {
            Column(Modifier.padding(top = 26.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("아직 관심 종목이 없어요", style = StockTraceType.sectionTitle)
                Text("종목 옆 하트를 눌러 관심 목록에 담아 보세요.", style = StockTraceType.stateBody,
                    color = StockTraceColors.secondaryText)
            }
        }
        items(rows, key = { it.code }) { stock -> FavoriteRow(stock, commonDate == null, openStock, heart) }
        item(key = "search") {
            Box(Modifier.heightIn(min = StockTraceLayout.touchTarget).clickable(role = Role.Button, onClick = search),
                contentAlignment = Alignment.Center) {
                Text("종목 찾아보기", style = StockTraceType.filterLabel, color = StockTraceColors.secondaryText,
                    modifier = Modifier.background(StockTraceColors.card, StockTraceShapes.filter)
                        .padding(horizontal = StockTraceLayout.pillHorizontalPadding, vertical = StockTraceLayout.pillVerticalPadding))
            }
        }
    }
}

@Composable
private fun FavoriteRow(stock: AccountStock, showDate: Boolean, openStock: (String) -> Unit,
                        heart: @Composable (String) -> Unit) {
    val price = stock.price?.let { it.grouped() + "원" } ?: "시세 미제공"
    val volume = stock.volumeShares?.let { "거래량 " + it.grouped() + "주" } ?: "거래량 미제공"
    val date = if (showDate) stock.tradingDate?.let { it.replace('-', '.') + " 종가" } ?: "거래일 미제공" else null
    val rate = stock.changePercent.signed("%")
    val supporting = StockTraceType.supporting.copy(fontSize = 13.sp, lineHeight = 19.sp,
        color = StockTraceColors.secondaryText)
    val change = StockTraceType.changeRate.copy(fontSize = 13.sp, lineHeight = 18.sp,
        color = when (stock.changePercent?.signum()) {
            1 -> StockTraceColors.rising
            -1 -> StockTraceColors.falling
            else -> StockTraceColors.secondaryText
        })
    val measure = rememberTextMeasurer()
    val identity: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StockLogo(stock.code, stock.name)
            Text(buildAnnotatedString {
                if (stock.name != stock.code && stock.name.isNotBlank()) append(stock.name + " ")
                withStyle(supporting.toSpanStyle()) { append(stock.code) }
            }, style = StockTraceType.stockName)
        }
    }
    val quote: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(price, style = StockTraceType.listPrice)
            Text(rate, style = change)
            Text(volume, style = supporting)
            if (date != null) Text(date, style = supporting)
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 69.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.weight(1f).heightIn(min = 69.dp)
            .clickable(role = Role.Button) { openStock(stock.code) }, contentAlignment = Alignment.CenterStart) {
            val quoteWidth = maxOf(measure.measure(price, StockTraceType.listPrice).size.width,
                measure.measure(rate, change).size.width, measure.measure(volume, supporting).size.width,
                measure.measure(date.orEmpty(), supporting).size.width)
            val minIdentity = with(LocalDensity.current) { (StockTraceLayout.logoSize + 11.dp).roundToPx() } +
                measure.measure(stock.code, supporting).size.width
            if (minIdentity + quoteWidth > constraints.maxWidth) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    identity(Modifier)
                    Box(Modifier.align(Alignment.End)) { quote() }
                }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) { identity(Modifier.weight(1f)); quote() }
        }
        heart(stock.code)
    }
}
