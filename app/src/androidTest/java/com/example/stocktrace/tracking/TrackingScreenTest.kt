package com.example.stocktrace.tracking

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.detail.ReceiptTrade
import com.example.stocktrace.home.state.HomeFailure
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TrackingScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val period = TrackingPeriod("2026-07-02", "2026-07-31")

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
        val state = mutableStateOf(TrackingState(requestedPeriod = period,
            summary = HomeSection(TrackingSummary(period, 10, 2, 1, 3, 4)),
            list = HomeSection(TrackingPage(period, emptyList(), null))))
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(state.value, { state.value = state.value.copy(days = it) },
                    { state.value = state.value.copy(filter = it) }, {}, {}, { _, _ -> })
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
        select("전체 10건 보기")
        assertEquals(TrackingFilter.ALL, state.value.filter)
        select("장내매도")
        assertEquals(TrackingFilter.SELL, state.value.filter)
        ui.onNodeWithText("전체 10건 보기").assertExists()
    }

    @Test fun coverageFailureOffersRetryAndNeverRendersAConfirmedEmptyList() {
        val sections = mutableListOf<TrackingArea>()
        val failure = HomeFailure(503, "SERVICE_UNAVAILABLE")
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                TrackingScreen(TrackingState(requestedPeriod = period, summary = HomeSection(failure = failure),
                    list = HomeSection(failure = failure)), {}, {}, {}, { sections += it }, { _, _ -> })
            } }
        }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("목록 다시 시도"))
        ui.onNodeWithText("목록 다시 시도").performClick()
        ui.onNodeWithText("이 기간에 해당하는 거래가 없어요.").assertDoesNotExist()
        ui.onNodeWithText("마지막 완결 30일 · 2026.07.31 기준").assertDoesNotExist()
        assertEquals(listOf(TrackingArea.LIST), sections)
    }
}
