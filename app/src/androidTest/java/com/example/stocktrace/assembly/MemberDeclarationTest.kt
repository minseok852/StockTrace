package com.example.stocktrace.assembly

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Rule
import org.junit.Test

class MemberDeclarationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun explicitZeroIsScopedToTheReportedOwnerAndRemainsNumericInTheComparison() {
        val member = AssemblyMember("m", "신고자", null, null, "LINKED")
        val zero = 0.toBigDecimal()
        val stock = PortfolioStock("005930", "삼성전자", 0, zero, null, null, null,
            listOf(PortfolioOwner("SPOUSE", zero, "-49.25")))
        val filter = PortfolioFilter("UNAVAILABLE", null, 1, listOf(stock), emptyList())
        val portfolio = MemberPortfolio(null, OwnerFilter.entries.associateWith { filter })
        val row = DeclaredHolding("005930", "삼성전자", "SPOUSE", 50, 0, -50, "DECREASE", ReportPresence.CURRENT,
            reportedDeltaSharesExact = "-49.25")
        val result = AssemblyResult.Holdings(member, 2025, null, listOf(row), portfolio = portfolio)
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme { MemberDeclarationScreen(AssemblyYear(2026, "2025-12-31", "OFFICIAL"),
                    result, header = {}, loadState = {}) }
            }
        }
        val list = ui.onNode(hasScrollAction())
        val card = hasTestTag("assembly-portfolio-stock-005930")
        list.performScrollToNode(card)
        ui.onNode(card).assert(hasText("신고 기준일 미보유") and hasText("신고 명의 · 배우자") and hasText("신고서 기재 · 49.25주 감소"))
        list.performScrollToNode(hasText("직전 신고와 비교 보기"))
        ui.onNodeWithText("직전 신고와 비교 보기").performClick()
        list.performScrollToNode(hasText("직전 신고 대비 · 직전 50주 · 이번 0주 · 50주 감소"))
    }

    @Test fun shortLegendsKeepTheirFigmaTopAndRowSpacing() {
        val slices = listOf("LG전자", "삼성전자", "SK하이닉스").mapIndexed { index, name ->
            PortfolioSlice(index + 1, name, 10000.toBigDecimal(), 33.toBigDecimal())
        }
        val all = PortfolioFilter("COMPLETE", 30000.toBigDecimal(), 0, emptyList(), slices)
        val self = all.copy(totalValueKrw = 20000.toBigDecimal(), slices = slices.take(2))
        val portfolio = MemberPortfolio("2025-12-30", mapOf(OwnerFilter.ALL to all, OwnerFilter.SELF to self,
            OwnerFilter.FAMILY to self))
        val report = AssemblyResult.Holdings(AssemblyMember("m", "가상", null, null, "LINKED"),
            null, null, emptyList(), portfolio = portfolio)
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1f)) {
                        Box(Modifier.requiredWidth(427.dp)) {
                            MemberDeclarationScreen(AssemblyYear(2026, "2025-12-31", "EXAMPLE"), report,
                                header = {}, loadState = {})
                        }
                    }
                }
            }
        }
        fun assertCenters(vararg expected: Int) {
            val top = ui.onNodeWithTag("assembly-portfolio-chart").getUnclippedBoundsInRoot().top
            var previous = 0.0
            expected.forEachIndexed { index, center ->
                val row = ui.onNodeWithTag("assembly-portfolio-slot-${index + 1}").getUnclippedBoundsInRoot()
                val measured = ((row.top.value + row.bottom.value) / 2 - top.value).toDouble()
                org.junit.Assert.assertEquals("범례 ${index + 1} 중심", center.toDouble(), measured, 3.0)
                if (index > 0) org.junit.Assert.assertEquals("범례 행 간격",
                    (center - expected[index - 1]).toDouble(), measured - previous, 1.0)
                previous = measured
            }
        }
        assertCenters(78, 114, 150)
        ui.onNodeWithTag("assembly-portfolio-self").performClick()
        assertCenters(91, 139)
        ui.onNodeWithTag("assembly-portfolio-family").performClick()
        assertCenters(91, 139)
    }

    @Test fun selectingOwnersUpdatesTheStockListAndKeepsTheOriginalDocument() {
        val family = PortfolioFilter("COMPLETE", 0.toBigDecimal(), 0, emptyList(), emptyList())
        val stock = PortfolioStock("005930", "삼성전자", 2, "10.709951".toBigDecimal(), null, null, null,
            listOf(PortfolioOwner("SELF", "10.709951".toBigDecimal())))
        val self = PortfolioFilter("UNAVAILABLE", null, 1, listOf(stock), emptyList())
        val portfolio = MemberPortfolio(null, mapOf(OwnerFilter.ALL to self, OwnerFilter.SELF to self, OwnerFilter.FAMILY to family))
        val report = AssemblyResult.Holdings(AssemblyMember("m", "가상", null, null, "LINKED"),
            null, null, emptyList(), portfolio = portfolio)
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme { MemberDeclarationScreen(AssemblyYear(2026, "2025-12-31", "EXAMPLE"),
                    report, header = {}, loadState = {}) }
            }
        }
        ui.onNodeWithTag("assembly-portfolio-all").assertIsSelected()
        ui.onNodeWithTag("assembly-portfolio-self").performClick().assertIsSelected()
        ui.onNode(hasScrollAction()).performScrollToNode(hasTestTag("assembly-portfolio-stock-005930"))
        ui.onNodeWithTag("assembly-portfolio-stock-005930").assert(hasText("10.709951주"))
        ui.onNode(hasScrollAction()).performScrollToNode(hasTestTag("assembly-portfolio-family"))
        ui.onNodeWithTag("assembly-portfolio-family").performClick().assertIsSelected()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("해당 명의로 신고된 종목이 없어요."))
        ui.onNodeWithTag("assembly-source-open").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun personalPdfWithoutStructuredRowsShowsItsPageAndUnavailableQuantity() {
        val year = AssemblyYear(2026, "2025-12-31", "OFFICIAL")
        val member = AssemblyMember("m", "의원", "p", "정당", "UNLINKED")
        val personal = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3#page=17"
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme {
                    MemberDeclarationScreen(year, AssemblyResult.Holdings(member, null, null, emptyList(), personal),
                        header = {}, loadState = {})
                }
            }
        }
        ui.onNodeWithTag("assembly-source-page").assertTextEquals("2026년 국회공보 · 개인 신고 시작 17쪽")
        ui.onNodeWithText("신고 수량 자료 미제공").assertIsDisplayed()
        ui.onNodeWithText("연결된 재산 신고가 없어요").assertDoesNotExist()
        ui.onNodeWithText("본인 명의로 기재된 보유 종목이 없어요.").assertDoesNotExist()
        ui.onNodeWithTag("assembly-source-open").assert(hasText("국회공보 원문 보기")).assertHasClickAction()
    }

    @Test fun onlyConfirmedPriorRowsMoveToThePreviousSectionAndKeepTheirOwner() {
        val current = DeclaredHolding("current", "현재", "SELF", 320, null, null, "UNKNOWN", ReportPresence.CURRENT)
        val rows = listOf(current, current.copy(stockCode = "legacy", reportPresence = ReportPresence.UNKNOWN),
            current.copy(stockCode = "previous", relationship = "SPOUSE", reportPresence = ReportPresence.PREVIOUS_ONLY))
        val member = AssemblyMember("m", "의원", "p", "정당", "LINKED")
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme {
                    LazyColumn(Modifier.testTag("report")) {
                        memberDeclaration(AssemblyYear(2026, "2025-12-31", "EXAMPLE"),
                            AssemblyResult.Holdings(member, 2025, null, rows))
                    }
                }
            }
        }
        val list = ui.onNodeWithTag("report")
        list.performScrollToNode(hasTestTag("assembly-holding-SELF-current"))
        list.performScrollToNode(hasTestTag("assembly-holding-SELF-legacy"))
        list.performScrollToNode(hasTestTag("assembly-previous-only"))
        list.performScrollToNode(hasTestTag("assembly-holding-SPOUSE-previous"))
        ui.onNodeWithTag("assembly-holding-SPOUSE-previous").assert(hasAnyDescendant(hasText("신고 명의 · 배우자")))
        ui.onNodeWithText("배우자·가족 명의").assertDoesNotExist()
    }

    @Test fun annualPdfStaysVisibleAsTheExampleDeclarationScrolls() {
        val member = AssemblyMember("m", "가상", "p", "정당", "LINKED")
        val rows = (1..24).map {
            DeclaredHolding(it.toString(), "종목$it", "SELF", 10, it.toLong(), null, "UNKNOWN")
        }
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme {
                    MemberDeclarationScreen(AssemblyYear(2026, "2025-12-31", "EXAMPLE"),
                        AssemblyResult.Holdings(member, 2025, null, rows), header = {}, loadState = {})
                }
            }
        }
        ui.onNodeWithText("가상 의원 · 2026년 정기 재산공개 예시").assertIsDisplayed()
        val button = ui.onNodeWithTag("assembly-source-open").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        val position = button.getUnclippedBoundsInRoot()
        ui.onNode(hasScrollAction()).performScrollToNode(hasTestTag("assembly-holding-SELF-24"))
        ui.onNodeWithTag("assembly-holding-SELF-24").assert(hasAnyDescendant(hasText("24주")))
        org.junit.Assert.assertEquals(position, button.assertIsDisplayed().getUnclippedBoundsInRoot())
    }
}
