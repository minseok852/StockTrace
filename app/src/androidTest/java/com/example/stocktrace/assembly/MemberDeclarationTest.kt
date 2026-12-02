package com.example.stocktrace.assembly

import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Rule
import org.junit.Test

class MemberDeclarationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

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
