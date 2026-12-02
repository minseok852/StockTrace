package com.example.stocktrace.tracking

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.R
import com.example.stocktrace.home.data.StatusException
import com.example.stocktrace.home.state.HomeFailure
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.ui.design.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal

@Composable
internal fun TrackingDisclosureRoute(receipt: String, rowNo: Int?, actions: TrackingActions, back: () -> Unit,
                                     openCorrection: (String) -> Unit) {
    var attempt by remember(receipt) { mutableIntStateOf(0) }
    var section by remember(receipt) { mutableStateOf(HomeSection<TrackingDisclosure>(loading = true)) }
    var linkError by remember(receipt) { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(receipt, attempt) {
        section = HomeSection(loading = true)
        section = try {
            HomeSection(data = actions.disclosure(receipt).also { check(it.receiptNo == receipt) })
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            HomeSection(failure = HomeFailure((failure as? StatusException)?.status))
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            IconButton(onClick = back) { Icon(painterResource(R.drawable.stock_back), "뒤로가기", Modifier.size(20.dp)) }
            Text("공시 상세", Modifier.semantics { heading() }, style = StockTraceType.stockName)
        }
        HorizontalDivider(color = StockTraceColors.divider)
        val disclosure = section.data
        if (disclosure != null) {
            DisclosureBody(disclosure, rowNo, Modifier.weight(1f), openCorrection)
            Column(Modifier.fillMaxWidth().padding(horizontal = StockTraceLayout.pageInset, vertical = 12.dp)) {
                val url = disclosure.sourceUrl
                if (url.isNullOrBlank()) {
                    DetailNote("공시 원문 주소 미제공")
                } else {
                    if (linkError) DetailNote("원문을 열 수 있는 앱을 확인해 주세요.")
                    Button(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            linkError = false
                        } catch (_: ActivityNotFoundException) {
                            linkError = true
                        }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                        Text("공시 원문 보기")
                        Text("↗", Modifier.padding(start = 8.dp).clearAndSetSemantics { })
                    }
                }
            }
        } else Column(Modifier.padding(StockTraceLayout.pageInset)) {
            val failure = section.failure
            when {
                failure == null -> Text("공시를 불러오는 중이에요.")
                failure.httpStatus == 404 -> Text("이 접수번호의 공시가 없어요.")
                else -> {
                    Text("공시를 불러오지 못했어요.")
                    TextButton(onClick = { attempt++ }) { Text("다시 시도") }
                }
            }
        }
    }
}

@Composable
internal fun DisclosureBody(report: TrackingDisclosure, initialRow: Int?, modifier: Modifier = Modifier,
                            openCorrection: (String) -> Unit) {
    val rows = report.transactions
    var chosen by rememberSaveable(report.receiptNo, initialRow) { mutableStateOf(initialRow ?: rows?.singleOrNull()?.trade?.rowNo) }
    val selected = rows?.firstOrNull { it.trade.rowNo == chosen }
    val trade = selected?.trade
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LazyColumn(modifier.fillMaxWidth(), state = scroll, contentPadding = PaddingValues(StockTraceLayout.pageInset),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item("headline") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val title = when {
                    trade == null -> report.companyName + " 보유 공시"
                    trade.reason == "장내매수" || trade.reason == "장내매도" ->
                        listOfNotNull(trade.unitPriceKrw?.let { "주당 " + it.grouped() + "원에" }, trade.reason).joinToString(" ")
                    else -> listOfNotNull(trade.deltaShares?.let { it.toBigDecimal().abs().grouped() + "주" },
                        trade.reason ?: "거래").joinToString(" ")
                }
                Text(title, style = StockTraceType.brand.copy(fontSize = 24.sp, lineHeight = 34.sp))
                val company = listOfNotNull(report.companyName, trade?.securityType,
                    trade?.deltaShares?.let { it.toBigDecimal().abs().grouped() + "주" }).joinToString(" ")
                Text(listOfNotNull(report.reporterName, company).joinToString(" · "), style = StockTraceType.stateBody)
                if (chosen != null && (rows?.size != 1 || selected == null)) DetailNote("원문 거래 ${chosen}행")
            }
        }
        item("comparison") {
            Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (trade != null) {
                    val unitLabel = when (trade.reason) {
                        "장내매수" -> "공시 매수 단가"
                        "장내매도" -> "공시 매도 단가"
                        else -> "공시 주당 단가"
                    }
                    DataPair(unitLabel, trade.unitPriceKrw?.let { it.grouped() + "원" } ?: "미확인")
                    val quote = report.comparisonQuote
                    Column {
                        DetailNote(quote?.let { "비교 시세 · " + it.securityType } ?: "비교 시세")
                        if (quote == null) Text("시세 미제공") else
                            DataPair(quote.priceKrw.grouped() + "원", quote.tradingDate.replace('-', '.') + " 종가")
                    }
                    Column {
                        DetailNote("가격 차이")
                        Text(comparisonLabel(selected), style = StockTraceType.actionLabel)
                    }
                    HorizontalDivider(color = StockTraceColors.divider)
                }
                val holding = report.holdings
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column { DetailNote("직전 보고"); Text(trackingShares(holding.previousShares), style = StockTraceType.sectionTitle) }
                    Text("→", Modifier.align(Alignment.CenterVertically).padding(horizontal = 5.dp))
                    Column { DetailNote("이번 보고"); Text(trackingShares(holding.currentShares), style = StockTraceType.sectionTitle) }
                }
                if (holding.previousShares == null || holding.currentShares == null) DetailNote("비교 자료 없음")
                else DataPair("보유 수량 변화", listOfNotNull(trackingShares(holding.deltaShares, true),
                    holding.changePercent?.let { signedValue(it) + "%" }).joinToString(" · "))
            }
        }
        item("report-info") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("보고 정보", style = StockTraceType.sectionTitle)
                HorizontalDivider(color = StockTraceColors.divider)
                DataPair("보고자", report.reporterName ?: "미확인")
                DataPair("회사와의 관계", listOfNotNull(report.relationship, report.position).joinToString(" · ").ifBlank { "미확인" })
                if (trade != null) DataPair("공시상 변동일", trade.changedOn?.replace('-', '.') ?: "미확인")
                DataPair("접수일", report.filedOn.replace('-', '.'))
                DataPair("보고서 작성 기준일", report.reportAsOf?.replace('-', '.') ?: "미확인")
                DataPair("소유비율 (공시 표기)", report.ownershipPercent?.let { it.grouped() + "%" } ?: "미확인")
                DataPair(if (report.isCorrection) "정정 공시 접수번호" else "접수번호", report.receiptNo)
                report.latestReceiptNo?.takeIf { it.isNotBlank() && it != report.receiptNo }?.let { latest ->
                    TextButton(onClick = { openCorrection(latest) }) { Text("최신 정정 공시 보기") }
                }
            }
        }
        if (rows.isNullOrEmpty() || (chosen != null && selected == null)) item("row-status") {
            DetailNote(when {
                rows == null -> "원문의 거래 행을 아직 확보하지 못했어요."
                rows.isEmpty() -> "확인된 거래 행이 없어요."
                else -> "선택한 거래 행을 확인할 수 없어요."
            })
        }
        if (rows != null && (rows.size > 1 || selected == null) && rows.isNotEmpty()) {
            item("transactions") { Text("원문 거래 내역", style = StockTraceType.sectionTitle) }
            items(rows, key = { "row-" + it.trade.rowNo }) { record ->
                val row = record.trade
                val active = row.rowNo == chosen
                Column(Modifier.fillMaxWidth().testTag("receipt-row-" + row.rowNo)
                    .background(if (active) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.card)
                    .selectable(active, role = Role.RadioButton) {
                        chosen = row.rowNo
                        scope.launch { scroll.scrollToItem(0) }
                    }.padding(12.dp)) {
                    DataPair("${row.rowNo}행 · " + (row.reason ?: "사유 미확인"), trackingShares(row.deltaShares))
                    DetailNote(listOfNotNull(row.changedOn?.replace('-', '.'), row.securityType,
                        row.unitPriceKrw?.let { "주당 " + it.grouped() + "원" }).joinToString(" · "))
                }
            }
        }
    }
}

private fun signedValue(value: BigDecimal) = (if (value.signum() > 0) "+" else "") + value.grouped()

internal fun comparisonLabel(row: TrackingTransaction): String = when (row.comparisonStatus) {
    "AVAILABLE" -> listOfNotNull(row.differenceKrw?.let { signedValue(it) + "원" },
        row.differencePercent?.let { signedValue(it) + "%" }).joinToString(" · ").ifBlank { "비교 자료 없음" }
    "NO_QUOTE" -> "비교 시세 미제공"
    "NO_UNIT_PRICE" -> "공시 단가 미확인"
    "INELIGIBLE_REASON" -> "가격 비교 대상 밖의 거래"
    "BASIS_UNVERIFIED" -> "비교 기준 미확인"
    else -> "비교 자료 없음"
}

@Composable
private fun DataPair(label: String, value: String) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 28.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
        Text(value, style = StockTraceType.actionLabel)
    }
}

@Composable
private fun DetailNote(value: String) = Text(value, style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
