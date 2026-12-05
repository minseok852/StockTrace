package com.example.stocktrace.home.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.home.state.*
import com.example.stocktrace.ui.design.StockTraceTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun rankingIdentityWrapsWithWidthAndKeepsInsiderCountAtLeadingEdge() {
        val width = mutableStateOf(379.dp)
        val row = RankedStock(1, "000660", "SK하이닉스", 218000, null, 4321, null,
            "CLOSE", null, null, "test", amountKrw = 96000000.toBigDecimal(), executiveCount = 3)
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                    StockTraceTheme {
                        Column(Modifier.requiredWidth(width.value).testTag("rankingRows")) {
                            RankingRow(row, HomeSort.VOLUME, null, null) { Spacer(Modifier.width(48.dp)) }
                            RankingRow(row, null, TradeSide.BUY, null) { Spacer(Modifier.width(48.dp)) }
                        }
                    }
                }
            }
        }
        fun name() = compose.onAllNodesWithText("SK하이닉스")[0].getUnclippedBoundsInRoot()
        fun code() = compose.onNodeWithText("000660").getUnclippedBoundsInRoot()
        fun amountHeight() = compose.onNodeWithText("9,600만 원 매수").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("427dp 화면에서 금액과 매수가 한 줄", amountHeight() < 40.dp)
        assertTrue(code().left >= name().right && code().top < name().bottom)
        assertEquals(compose.onNodeWithTag("rankingRows").getUnclippedBoundsInRoot().left,
            compose.onNodeWithText("매수 임원 3명").getUnclippedBoundsInRoot().left)
        compose.runOnIdle { width.value = 260.dp }
        assertTrue(code().top >= name().bottom)
        assertTrue("좁은 화면에서는 금액 다음 줄에 매수", amountHeight() in 40.dp..70.dp)
    }

    @Test fun marketValuesAndStockPriceFitNormalAndLargeType() {
        val compact = mutableStateOf(false)
        val base = MarketIndicator("KOSPI", "POINT", "test", "AVAILABLE", "2645.8".toBigDecimal(),
            null, "0.62".toBigDecimal(), "2026-11-25", null, null)
        val market = listOf(base, base.copy(symbol = "KOSDAQ", value = "842.35".toBigDecimal(), changePercent = "-0.41".toBigDecimal()),
            base.copy(symbol = "USD_KRW", unit = "KRW_PER_USD", value = "1384.5".toBigDecimal(), changeValue = "3.2".toBigDecimal()))
        val row = RankedStock(1, "005930", "삼성전자", 174700L, null, null, null, "CLOSE", null, null, "test")
        compose.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (compact.value) 1.5f else 1f)) {
                    StockTraceTheme {
                        Column(Modifier.requiredWidth(if (compact.value) 272.dp else 379.dp)) {
                            MarketCards(market)
                            RankingRow(row, HomeSort.VOLUME, null, null) { Spacer(Modifier.width(48.dp)) }
                        }
                    }
                }
            }
        }
        fun singleLines() {
            for (label in listOf("2,645.8", "842.35", "1,384.5원", "+0.62%", "-0.41%", "+3.2원", "174,700원")) {
                val result = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(result) }
                assertEquals(label, 1, result.single().lineCount)
            }
        }
        singleLines()
        assertEquals(compose.onNodeWithText("코스피").getUnclippedBoundsInRoot().top,
            compose.onNodeWithText("원/달러 · 매매기준율").getUnclippedBoundsInRoot().top)
        compose.runOnIdle { compact.value = true }
        singleLines()
        assertTrue(compose.onNodeWithText("174,700원").getUnclippedBoundsInRoot().top >=
            compose.onNodeWithText("삼성전자").getUnclippedBoundsInRoot().bottom)
    }

    @Test fun injectedSevenDayViewersUsePeopleAndKeepMissingQuoteUnknown() {
        val stock = RankedStock(1, "005930", "검증 종목", null, null, 4321, null, "UNAVAILABLE",
            null, null, "test", viewerCount = 17)
        val page = RankPage(listOf(stock), "2026-11-25", null)
        val screen = HomeState(fullSort = HomeSort.MOST_VIEWED, fullList = HomeSection(data = page))
        val actions = unusedActions(screen)
        compose.activity.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme { HomeScreen(screen, actions, HomeDestinations(search = {}), heart = {}) }
            }
        }
        compose.onNodeWithText("최근 7일 조회 17명").assertIsDisplayed()
        compose.onNodeWithText("등락 미제공").assertIsDisplayed()
        compose.onNodeWithText("시세 미제공").assertIsDisplayed()
        compose.onNodeWithText("보합").assertDoesNotExist()
        compose.onNodeWithText("거래량 4,321주").assertDoesNotExist()
    }

    @Test fun recentDisclosuresReserveLogoSpaceAndOpenTheSelectedReceipt() {
        val samsung = RecentDisclosure("first", "2026-12-01", "005930", "삼성전자", null, null, false, null, "UNKNOWN")
        val unlisted = samsung.copy(receiptNo = "second", stockCode = null, companyName = "종목코드가 없는 긴 회사 이름", isCorrection = true)
        val screen = HomeState(disclosures = HomeSection(data = listOf(samsung, unlisted)))
        var opened = ""
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    HomeScreen(screen, unusedActions(screen), HomeDestinations(search = {}, disclosure = { opened = it }), heart = {})
                }
            }
        }
        for ((index, title) in listOf("삼성전자", "정정 · 종목코드가 없는 긴 회사 이름").withIndex()) {
            val name = compose.onNodeWithText(title, useUnmergedTree = true).performScrollTo()
            val date = compose.onAllNodesWithText("2026-12-01", useUnmergedTree = true)[index]
            val inset = name.getUnclippedBoundsInRoot().left - date.getUnclippedBoundsInRoot().left
            assertTrue("로고 32dp와 간격 5dp", inset in 36.dp..38.dp)
            compose.onNodeWithText(title).performClick()
            assertEquals(listOf(samsung, unlisted)[index].receiptNo, opened)
        }
    }

    private fun unusedActions(screen: HomeState) = object : HomeActions {
        override val state = MutableStateFlow(screen)
        override fun refresh() = error("unexpected refresh")
        override fun retry(area: HomeArea) = error("unexpected retry")
        override fun selectSort(sort: HomeSort) = error("unexpected selection")
        override fun selectSide(side: TradeSide) = error("unexpected selection")
        override fun openFullList(sort: HomeSort) = error("unexpected selection")
        override fun closeFullList() = error("unexpected navigation")
        override fun loadMore() = error("unexpected pagination")
    }
}
