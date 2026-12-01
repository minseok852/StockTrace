package com.example.stocktrace.account

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import com.example.stocktrace.ui.design.StockTraceColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class FavoritesScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun favoritesTabFillsItsHeartAndReturnsHomeIconToGray() {
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val favorites = ui.onNode(hasText("관심 종목") and tab)
        val home = ui.onNode(hasText("홈") and tab)
        favorites.performClick().assertIsSelected()
        fun iconPixels(node: SemanticsNodeInteraction, color: Int): Int {
            val pixels = node.captureToImage().toPixelMap()
            return (0 until pixels.height / 2).sumOf { y ->
                (0 until pixels.width).count { x -> pixels[x,y].toArgb() == color }
            }
        }
        val selectedColor = StockTraceColors.selectedText.toArgb()
        fun heartCenter(): Int {
            val pixels = favorites.captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 3].toArgb()
        }
        val pink = 0xFFE34864.toInt()
        // The platform press ripple can briefly tint the selected icon after a tap.
        ui.waitUntil(5_000) { heartCenter() == pink }
        assertEquals(pink, heartCenter())
        assertEquals(0, iconPixels(home, selectedColor))
        assertTrue(iconPixels(home, StockTraceColors.secondaryText.toArgb()) > 0)
        home.performClick().assertIsSelected()
        favorites.assertIsNotSelected()
        assertEquals(StockTraceColors.page.toArgb(), heartCenter())
        assertEquals(0, iconPixels(favorites, pink))
        assertTrue(iconPixels(favorites, StockTraceColors.secondaryText.toArgb()) > 0)
    }

    @Test fun lastRemovalShowsConfirmedEmptyAndOpensSearchWithoutOpeningStock() {
        val stock = AccountStock("005930", "삼성전자", 191700, "2026-11-30",
            changePercent = BigDecimal("7.04"), volumeShares = 24506445)
        val rows = mutableStateOf(listOf(stock))
        val empty = mutableStateOf(false)
        var opened: String? = null
        var searches = 0
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                FavoritesScreen(rows.value, empty.value, null, null, null, { searches++ }, { opened = it }) { code ->
                    AccountHeart(code, true, true) { rows.value = emptyList() }
                }
            } }
        }
        ui.onNodeWithText("2026.11.30 종가 기준").assertIsDisplayed()
        ui.onNodeWithText("191,700원").assertIsDisplayed()
        ui.onNodeWithText("+7.04%").assertIsDisplayed()
        ui.onNodeWithText("거래량 24,506,445주").assertIsDisplayed()
        ui.onNodeWithText("삼성전자 005930").performClick()
        assertEquals("005930", opened)
        opened = null
        ui.onNodeWithContentDescription("005930 관심 해제").assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(null, opened)
        ui.onNodeWithText("아직 관심 종목이 없어요").assertDoesNotExist()
        ui.runOnIdle { empty.value = true }
        ui.onNodeWithText("아직 관심 종목이 없어요").assertIsDisplayed()
        ui.onNodeWithText("종목 찾아보기").performClick()
        assertEquals(1, searches)
    }

    @Test fun differentTradingDatesAndUnknownQuoteStayWithTheirOwnRows() {
        val rows = listOf(AccountStock("005380", "현대차", 282000, "2026-11-30"),
            AccountStock("000660", "SK하이닉스", 1200000, "2026-11-27"), AccountStock("888888", "888888", null))
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                FavoritesScreen(rows, false, "2026-12-01", null, null, {}, {}) {}
            } }
        }
        ui.onNodeWithText("2026.12.01 종가 기준").assertDoesNotExist()
        ui.onNodeWithText("2026.11.30 종가").assertExists()
        ui.onNodeWithText("2026.11.27 종가").assertExists()
        ui.onNodeWithText("시세 미제공").assertExists()
        ui.onNodeWithText("거래일 미제공").assertExists()
    }
}
