package com.example.stocktrace.tracking

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import com.example.stocktrace.detail.ReceiptTrade
import com.example.stocktrace.home.state.HomeFailure
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TrackingScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val period = TrackingPeriod("2026-07-02", "2026-07-31")

    @Test fun bothLoadingCardsKeepThePrototypeHeightAndGap() {
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(TrackingState(), {}, {}, {}, {}, {}, { _, _ -> }, {})
            } }
        }
        val cards = ui.onAllNodesWithTag("tracking-loading-card")
        cards.assertCountEquals(2)
        val first = cards[0].getUnclippedBoundsInRoot()
        val second = cards[1].getUnclippedBoundsInRoot()
        assertEquals(142f, (first.bottom - first.top).value, 1f)
        assertEquals(142f, (second.bottom - second.top).value, 1f)
        assertEquals(12f, (second.top - first.bottom).value, 1f)
    }

    @Test fun appendFailureReplacesRowsUntilTheSamePageRetrySucceeds() {
        val trade = TrackingItem.Trade("receipt", 1, period.to, "005930", "테스트", null, null,
            "BUY", "장내매수", period.to, 10L, null, null)
        val page = TrackingPage(period, listOf(trade), "more")
        val state = mutableStateOf(TrackingState(summary = HomeSection(TrackingSummary(period, 1, 1, 0, 0, 0)),
            list = HomeSection(page)))
        val failure = HomeFailure(503)
        var requested = 0
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(state.value, {}, {}, { state.value = state.value.copy(list = HomeSection(page, failure = failure)) },
                    { requested++; state.value = state.value.copy(list = HomeSection(page, loading = true)) }, {}, { _, _ -> }, {})
            } }
        }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("더 보기"))
        ui.onNodeWithText("더 보기").performClick()
        ui.onNodeWithTag("tracking-card-receipt/1").assertDoesNotExist()
        ui.onNodeWithText("다시 불러오기").performClick()
        assertEquals(1, requested)
        ui.onNodeWithTag("tracking-card-receipt/1").assertDoesNotExist()
        ui.runOnIdle { state.value = state.value.copy(list = HomeSection(page.copy(nextCursor = null))) }
        ui.onNodeWithTag("tracking-card-receipt/1").assertIsDisplayed()
    }

    @Test fun firstViewportShowsBothTradeQuantitiesWithFullSizeControls() {
        val first = TrackingItem.Trade("report1", 1, period.to, "005930", "삼성전자", "보고자", "상무",
            "BUY", "장내매수", null, 3045L, null, null)
        val second = first.copy(receiptNo = "report2", tradeType = "SELL", reason = "장내매도", deltaShares = -1250L)
        val state = TrackingState(days = 7, summary = HomeSection(TrackingSummary(period, 2, 1, 1, 0, 0)),
            list = HomeSection(TrackingPage(period, listOf(first, second), null)))
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                    Box(Modifier.requiredSize(427.dp, 824.dp)) {
                        TrackingScreen(state, {}, {}, {}, {}, {}, { _, _ -> }, {})
                    }
                }
            } }
        }
        val brand = ui.onNodeWithText("StockTrace").getUnclippedBoundsInRoot()
        val card = ui.onNodeWithTag("tracking-card-report1/1").getUnclippedBoundsInRoot()
        val quantity = ui.onNodeWithText("1,250주", useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The prototype places the first card 499dp below its brand and shows 807dp of content below it.
        assertTrue("첫 카드 위치: ${card.top - brand.top}", card.top - brand.top <= 507.dp)
        assertTrue("두 번째 거래 수량: ${quantity.bottom - brand.top}", quantity.bottom - brand.top <= 807.dp)
        listOf("7일", "보유량 증가", "보유량 감소", "전체 공시 2건 보기", "전체").forEach {
            ui.onNodeWithText(it).assertHeightIsAtLeast(48.dp)
        }
    }

    @Test fun detailShowsTheRequestedOriginalRowAndCanOpenItsKnownCorrection() {
        val rows = listOf(11, 12).map { number ->
            TrackingTransaction(ReceiptTrade(number, "2026-07-29", "보통주", "장내매수", 50,
                number.toBigDecimal()), "NO_QUOTE", null, null)
        }
        val report = TrackingDisclosure("original", "2026-07-31", null, null, "테스트기업", null,
            null, null, null, false, "corrected", TrackingHoldings(null, 100, null, null),
            null, rows, null)
        var opened: String? = null
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                DisclosureBody(report, initialRow = 12, openCorrection = { opened = it })
            } }
        }
        ui.onNodeWithText("주당 12원에 장내매수").assertIsDisplayed()
        ui.onNodeWithText("원문 거래 12행").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag("receipt-row-11"))
        ui.onNodeWithTag("receipt-row-11").performClick()
        ui.onNodeWithText("주당 11원에 장내매수").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("최신 정정 공시 보기"))
        ui.onNodeWithText("최신 정정 공시 보기").performClick()
        assertEquals("corrected", opened)
    }

    @Test fun reportBarAndTradingTypeHaveSeparateSelectionsAndDenominators() {
        var opened = 0
        val state = mutableStateOf(TrackingState(requestedPeriod = period,
            summary = HomeSection(TrackingSummary(period, 10, 2, 1, 3, 4)),
            list = HomeSection(TrackingPage(period, emptyList(), null))))
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(state.value, { state.value = state.value.copy(days = it) },
                    { state.value = state.value.copy(filter = it) }, {}, {}, { opened++ }, { _, _ -> }, {})
            } }
        }
        fun select(text: String) {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
            ui.onNodeWithText(text).performClick()
        }
        ui.onNodeWithText("30일").assertIsSelected()
        select("보유량 증가")
        ui.onNodeWithText("보유량 증가").assertIsSelected()
        select("7일")
        assertEquals(TrackingFilter.INCREASE, state.value.filter)
        select("전체 공시 10건 보기")
        assertEquals(1, opened)
        assertEquals(TrackingFilter.INCREASE, state.value.filter)
        select("장내매도")
        assertEquals(TrackingFilter.SELL, state.value.filter)
        select("전체")
        select("전체 공시 10건 보기")
        assertEquals(2, opened)
        assertEquals(TrackingFilter.ALL, state.value.filter)
    }

    @Test fun coverageFailureOffersRetryAndNeverRendersAConfirmedEmptyList() {
        val sections = mutableListOf<TrackingArea>()
        val failure = HomeFailure(503, "SERVICE_UNAVAILABLE")
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(TrackingState(requestedPeriod = period, summary = HomeSection(failure = failure),
                    list = HomeSection(failure = failure)), {}, {}, {}, { sections += it }, {}, { _, _ -> }, {})
            } }
        }
        ui.onNodeWithText("공시를 불러오지 못했어요").assertIsDisplayed()
        ui.onNodeWithText("요약 다시 시도").assertDoesNotExist()
        ui.onNodeWithText("목록 다시 시도").assertDoesNotExist()
        ui.onNodeWithText("다시 불러오기").performClick()
        ui.onNodeWithText("이 기간에 해당하는 거래가 없어요.").assertDoesNotExist()
        ui.onNodeWithText("마지막 완결 30일 · 2026.07.31 기준").assertDoesNotExist()
        assertEquals(listOf(TrackingArea.INITIAL), sections)
    }
}
