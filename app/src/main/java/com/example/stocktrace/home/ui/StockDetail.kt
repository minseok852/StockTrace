package com.example.stocktrace.home.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.stocktrace.R
import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.ui.design.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun StockDetail(code: String, load: suspend (String) -> AccountStock, onOpened: (String) -> Unit,
                         back: () -> Unit, heart: @Composable (String) -> Unit) {
    var attempt by remember(code) { mutableIntStateOf(0) }
    var stock by remember(code) { mutableStateOf<AccountStock?>(null) }
    var failed by remember(code) { mutableStateOf(false) }
    var recorded by rememberSaveable(code) { mutableStateOf(false) }
    LaunchedEffect(code, attempt) {
        failed = false
        try {
            stock = load(code)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = StockTraceLayout.pageInset)) {
        Row(Modifier.open(back).semantics { contentDescription = "뒤로 가기" }.heightIn(min = StockTraceLayout.touchTarget),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Art(R.drawable.stock_back, 20)
            Text("기업 상세", style = StockTraceType.stockName)
        }
        Spacer(Modifier.height(20.dp))
        val item = stock
        if (item != null) {
            LaunchedEffect(code) {
                if (!recorded) {
                    recorded = true
                    onOpened(code)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StockLogo(code, item.name)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(item.name, style = StockTraceType.brand)
                    Text("종목코드  " + code, style = StockTraceType.stateBody)
                }
                heart(code)
            }
            Spacer(Modifier.height(8.dp))
            item.tradingDate?.let { Note(it + " 종가 기준") }
            Text(item.price?.let { it.grouped() + "원" } ?: "시세 미제공", style = StockTraceType.detailPrice)
        } else if (failed) {
            Text("기업 상세를 불러오지 못했어요.", style = StockTraceType.stateTitle)
            TextButton(onClick = { attempt++ }) { Text("다시 시도") }
        } else Note("기업 상세 조회 중")
    }
}
