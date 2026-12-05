package com.example.stocktrace.home.ui

import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.detail.*
import com.example.stocktrace.home.state.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StockDetailTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun reportChangeKeepsUnknownDistinctFromUnchangedAndShowsBothDirections() {
        val items = listOf("첫 보고" to null, "같은 수량" to 0L, "증가 보고" to 3045L, "감소 보고" to -1250L)
            .mapIndexed { i, (name, shares) ->
                IssuerDisclosure(RecentDisclosure(i.toString(), "2026-11-25", "005930", "검증 기업",
                    name, null, false, shares, "UNKNOWN"), emptyList(), null)
            }
        val selected = mutableStateOf<String?>(null)
        compose.runOnUiThread {
            compose.activity.setContent {
                Column {
                    items.forEach { item ->
                        val id = item.report.receiptNo
                        ReportSummary(item, 3045.0, null, selected.value == id, { selected.value = id }, {})
                    }
                }
            }
        }
        compose.onNodeWithText("미확인").assertIsDisplayed()
        compose.onNodeWithText("+3,045주").assertIsDisplayed()
        compose.onNodeWithText("−1,250주").assertIsDisplayed()
        compose.onNodeWithText("0주").assertIsDisplayed()
        compose.onNodeWithText("감소 보고").performClick().assertIsSelected()
        compose.runOnIdle { assertEquals("3", selected.value) }
    }

    @Test fun selectingWeekendFilingShowsItsDateAndActualClosesOnEachSide() {
        val report = RecentDisclosure("20261121000001", "2026-11-21", "005930", "검증 기업",
            "보고자", null, false, 3L, "INCREASE")
        val history = StockChart("2026-11-07", "2026-12-01", "금융위", "AVAILABLE", listOf(
            ClosePoint("2026-11-20", 1200), ClosePoint("2026-11-23", 1350)))
        val state = StockDetailState("005930", chart = HomeSection(data = history),
            disclosures = HomeSection(data = DetailPage(listOf(IssuerDisclosure(report, emptyList(), 0)), null)))
        compose.runOnUiThread { compose.activity.setContent {
            val date = androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            StockDetail("005930", state.copy(chartFiledOn = date.value), {}, {}, {}, {}, {},
                showChart = { date.value = it }) {}
        } }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("2026.11.21 접수"))
        compose.onNodeWithText("2026.11.21 접수").performClick()
        compose.onNodeWithText("공시 접수일 2026-11-21").assertIsDisplayed()
        compose.onNodeWithText("접수 전 · 2026-11-20 · 1,200원").assertIsDisplayed()
        compose.onNodeWithText("접수일 종가 · 자료 없음").assertIsDisplayed()
        compose.onNodeWithText("접수 후 · 2026-11-23 · 1,350원").assertIsDisplayed()
        compose.onNodeWithText("7일로 돌아가기").performClick()
        compose.onNodeWithText("7일").assertIsSelected()
    }

    @Test fun chartNavigatesOnlySuppliedTradingDates() {
        val history = StockChart("2026-11-01", "2026-11-30", "검증 시세", "AVAILABLE",
            listOf(ClosePoint("2026-11-20", 1250), ClosePoint("2026-11-23", 1250)))
        compose.runOnUiThread { compose.activity.setContent {
            val selected = androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
            CloseChart(history, null, "2026-12-01", selected.value) { selected.value = it }
        } }
        val chart = compose.onNodeWithContentDescription("거래일별 종가 차트, 2개 거래일")
        val endDate = compose.onNodeWithText("11.23 월").getUnclippedBoundsInRoot()
        assertTrue(endDate.right <= chart.getUnclippedBoundsInRoot().right)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2026-11-23, 1,250원"))
        val previous = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "이전 거래일" }
        compose.runOnIdle { previous.action() }
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2026-11-20, 1,250원"))
    }

    @Test fun wideReportCardAlignsUnitPriceWithItsTrailingInset() {
        val report = RecentDisclosure("receipt", "2026-11-25", "005930", "검증 기업", "보고자", "임원", false, 1200, "INCREASE")
        val row = ReceiptTrade(1, "2026-11-23", "보통주", "장내매수", 1200, 230000.toBigDecimal())
        compose.runOnUiThread {
            compose.activity.setContent {
                Box(Modifier.width(379.dp).testTag("card")) {
                    ReportSummary(IssuerDisclosure(report, emptyList(), 1), 1200.0,
                        HomeSection(data = ReceiptTransactions(report.receiptNo, listOf(row))), false, {}, {})
                }
            }
        }
        val edge = compose.onNodeWithTag("card").getUnclippedBoundsInRoot().right
        val price = compose.onNodeWithText("주당 230,000원", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(12f, (edge - price.right).value, 1f)
    }

    @Test fun missingQuoteLeavesExampleHoldingsAndTheirMembersAccessible() {
        val holding = AssemblyHolding(2026, "2025-12-31", "EXAMPLE", "PARTIAL", 1, 700,
            listOf(PartyHolding("p", "검증 정당", 1, 700)))
        val state = mutableStateOf(StockDetailState("005930",
            quote = HomeSection(data = AccountStock("005930", "검증 기업", null)),
            assembly = HomeSection(data = holding)))
        var memberRequests = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                StockDetail("005930", state.value, {}, {}, {}, {}, {
                    memberRequests++
                    state.value = state.value.copy(members = HomeSection(data =
                        DetailPage(listOf(StockMember("one", "검증 의원", "검증 정당")), null, 1)))
                }) {}
            }
        }
        compose.onNodeWithText("시세 미제공").assertIsDisplayed()
        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText("2026년 공개 · 기준일 2025-12-31"))
        compose.onNodeWithText("예시 데이터", substring = true).assertDoesNotExist()
        compose.onNodeWithText("공식 자료", substring = true).assertDoesNotExist()
        compose.onNodeWithText("확인된 자료 기준 · 일부 자료 미확인").assertExists()
        list.performScrollToNode(hasText("의원 목록 보기"))
        compose.onNodeWithText("의원 목록 보기").performClick()
        list.performScrollToNode(hasText("검증 의원 · 검증 정당"))
        compose.onNodeWithText("검증 의원 · 검증 정당").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, memberRequests) }
    }

    @Test fun onlySuccessfulEntryRecordsViewOnce() {
        var calls = 0
        val state = mutableStateOf(StockDetailState("005930", quote = HomeSection(failure = HomeFailure(503))))
        val revision = mutableStateOf("초기")
        compose.runOnUiThread {
            compose.activity.setContent {
                StockDetail("005930", state.value, onOpened = { calls++ }, back = {}, retry = { area ->
                    assertEquals(DetailArea.QUOTE, area)
                    state.value = state.value.copy(quote = HomeSection(data = AccountStock("005930", "검증 기업", 1200, "2026-11-25")))
                }, more = {}, openMembers = {}) { Text(revision.value) }
            }
        }
        compose.onNodeWithText("다시 시도").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, calls) }
        compose.onNodeWithText("다시 시도").performClick()
        compose.onNodeWithText("1,200원").assertIsDisplayed()
        compose.onNodeWithText("2026.11.25 종가 기준").assertIsDisplayed()
        compose.runOnIdle { revision.value = "갱신" }
        compose.onNodeWithText("갱신").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun selectingDayChangesHeaderAndPendingTodayHasNoPrice() {
        val today = koreanToday()
        val history = StockChart("2020-01-01", today, "검증", "AVAILABLE",
            listOf(ClosePoint("2020-01-02", 950), ClosePoint("2020-01-03", 1200)))
        val stock = AccountStock("005930", "검증 기업", 1200, "2020-01-03", changeKrw = 250, volumeShares = 12)
        val state = StockDetailState(stock.code, quote = HomeSection(data = stock), chart = HomeSection(data = history))
        compose.runOnUiThread { compose.activity.setContent {
            StockDetail(stock.code, state, {}, {}, {}, {}, {}) {}
        } }
        compose.onNodeWithText("1,200원").assertIsDisplayed()
        compose.onNodeWithText("01.02 목").performClick()
        compose.onNodeWithText("950원").assertIsDisplayed()
        compose.onNodeWithText("거래량 12주").assertDoesNotExist()
        compose.onNodeWithText(today.monthDay() + " 오늘").performClick()
        compose.onNodeWithText("950원").assertDoesNotExist()
        compose.onAllNodesWithText("종가 대기").assertCountEquals(2)
    }

    @Test fun ordinaryEntryCanExpandAndCollapseIssuerReceipt() = verifyIssuerReceipt(null)

    @Test fun rankingEntryCanExpandIssuerReceiptAndStillSeeRankedTradeSection() = verifyIssuerReceipt(TradeSide.SELL)

    private fun verifyIssuerReceipt(side: TradeSide?) {
        val report = RecentDisclosure("receipt", "2026-09-21", "000660", "SK하이닉스", "검증자", null, false, 35, "INCREASE")
        val rows = (1..11).map { number -> ReceiptTrade(number, "2026-09-04", "우선주", "장내매수", 1, (1000 + number).toBigDecimal()) }
        val state = StockDetailState("000660", side = side ?: TradeSide.BUY, to = side?.let { "2026-09-21" },
            receipts = mapOf("receipt" to HomeSection(data = ReceiptTransactions("receipt", rows))),
            disclosures = HomeSection(data = DetailPage(listOf(IssuerDisclosure(report, emptyList(), 11)), null, 1)))
        compose.runOnUiThread { compose.activity.setContent { StockDetail("000660", state, {}, {}, {}, {}, {}) {} } }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("거래 더 보기"))
        compose.onNodeWithText("주당 1,001~1,011원").assertExists()
        compose.onNodeWithText("거래 더 보기").performClick()
        list.performScrollToNode(hasText("주당 1,011원"))
        compose.onNodeWithText("주당 1,011원").assertExists()
        list.performScrollToNode(hasText("거래 접기"))
        compose.onNodeWithText("거래 접기").performClick()
        compose.onNodeWithText("주당 1,011원").assertDoesNotExist()
        list.performScrollToNode(hasText("순위에 반영된 거래"))
        val buy = compose.onNodeWithText("장내매수")
        val sell = compose.onNodeWithText("장내매도")
        if (side == TradeSide.SELL) { sell.assertIsSelected(); buy.assertIsNotSelected() }
        else { buy.assertIsSelected(); sell.assertIsNotSelected() }
    }

    @Test fun collapsedReportsKeepFiveDpBetweenCardsAndTheTradeButton() {
        val reports = (1..3).map { index ->
            IssuerDisclosure(RecentDisclosure("r$index", "2026-11-25", "005380", "검증 기업", "보고자 $index",
                null, false, 8L, "INCREASE"), emptyList(), 0)
        }
        val state = StockDetailState("005380", disclosures = HomeSection(data = DetailPage(reports, null, 3)))
        compose.runOnUiThread { compose.activity.setContent { StockDetail("005380", state, {}, {}, {}, {}, {}) {} } }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("거래 더 보기"))
        val controls = reports.map { it.report.reporterName!! } + "거래 더 보기"
        controls.map { compose.onNodeWithText(it).getUnclippedBoundsInRoot() }.zipWithNext { previous, next ->
            assertEquals(5f, (next.top - previous.bottom).value, 0.6f)
        }
        compose.onNodeWithText("거래 더 보기").assertHeightIsAtLeast(48.dp)
    }

    @Test fun uncoveredStockAndVerifiedZeroAreSeparateFromRetryableFailure() {
        val unavailable = AssemblyHolding(2026, "2025-12-31", "EXAMPLE", "UNAVAILABLE", null, null, emptyList())
        val section = mutableStateOf(HomeSection(data = unavailable.copy(stockNotListed = true)))
        var retries = 0
        compose.runOnUiThread { compose.activity.setContent {
            StockDetail("005380", StockDetailState("005380", assembly = section.value), {}, {}, {
                assertEquals(DetailArea.ASSEMBLY, it)
                retries++
            }, {}, {}) {}
        } }
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("공개된 자료에는 이 종목의 보유 신고가 없어요."))
        compose.onNodeWithText("다시 시도").assertDoesNotExist()
        compose.runOnIdle { section.value = HomeSection(data = unavailable) }
        list.performScrollToNode(hasText("해당 연도 보유 자료를 확인할 수 없어요."))
        compose.onNodeWithText("공개된 자료에는 이 종목의 보유 신고가 없어요.").assertDoesNotExist()
        compose.onNodeWithText("다시 시도").assertDoesNotExist()
        compose.runOnIdle { section.value = HomeSection(data = unavailable.copy(coverage = "COMPLETE", holderCount = 0)) }
        list.performScrollToNode(hasText("해당 연도에 본인 보유를 신고한 의원이 없어요."))
        compose.runOnIdle { section.value = HomeSection(failure = HomeFailure(503)) }
        list.performScrollToNode(hasText("다시 시도"))
        compose.onNodeWithText("다시 시도").performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }
}
