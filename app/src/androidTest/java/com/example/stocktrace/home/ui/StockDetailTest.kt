package com.example.stocktrace.home.ui

import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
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
                HoldingChanges(items, selected.value) { selected.value = it }
            }
        }
        compose.onNodeWithText("직전 보고 대비 수량 변화").assertIsDisplayed()
        compose.onNodeWithText("수량 미확인").assertIsDisplayed()
        compose.onNodeWithText("+3,045주").assertIsDisplayed()
        compose.onNodeWithText("−1,250주").assertIsDisplayed()
        compose.onAllNodesWithText("0주").assertCountEquals(2)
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
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("2026-11-21 접수"))
        compose.onNodeWithText("2026-11-21 접수").performClick()
        compose.onNodeWithText("공시 접수일 2026-11-21").assertIsDisplayed()
        compose.onNodeWithText("접수 전 · 2026-11-20 · 1,200원").assertIsDisplayed()
        compose.onNodeWithText("접수일 종가 · 자료 없음").assertIsDisplayed()
        compose.onNodeWithText("접수 후 · 2026-11-23 · 1,350원").assertIsDisplayed()
        compose.onNodeWithText("최근 30일로 돌아가기").performClick()
        compose.onNodeWithText("최근 30일 종가").assertIsDisplayed()
    }

    @Test fun chartNavigatesOnlySuppliedTradingDates() {
        val history = StockChart("2026-11-01", "2026-11-30", "검증 시세", "AVAILABLE",
            listOf(ClosePoint("2026-11-20", 1250), ClosePoint("2026-11-23", 1250)))
        compose.runOnUiThread { compose.activity.setContent { CloseChart(history) } }
        val chart = compose.onNodeWithContentDescription("거래일별 종가 차트, 2개 거래일")
        val endDate = compose.onNodeWithText("2026-11-23").getUnclippedBoundsInRoot()
        assertTrue(endDate.right <= chart.getUnclippedBoundsInRoot().right)
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2026-11-23, 1,250원"))
        val previous = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "이전 거래일" }
        compose.runOnIdle { previous.action() }
        chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2026-11-20, 1,250원"))
    }

    @Test fun wideReportCardAlignsUnitPriceWithItsTrailingInset() {
        val report = RecentDisclosure("receipt", "2026-11-25", "005930", "검증 기업", "보고자", "임원", false, 1200, "INCREASE")
        val row = TradePreview(1, "장내매수", "2026-11-23", 1200, 230000.toBigDecimal())
        compose.runOnUiThread {
            compose.activity.setContent {
                Box(Modifier.width(379.dp).testTag("card")) { DisclosureCard(IssuerDisclosure(report, listOf(row), 1), false) {} }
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
        list.performScrollToNode(hasText("예시 데이터", substring = true))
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
        compose.onNodeWithText("2026-11-25 종가 기준").assertIsDisplayed()
        compose.runOnIdle { revision.value = "갱신" }
        compose.onNodeWithText("갱신").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, calls) }
    }
}
