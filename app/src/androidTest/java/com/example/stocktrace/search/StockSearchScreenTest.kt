package com.example.stocktrace.search

import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.account.AccountHeart
import com.example.stocktrace.home.state.RecentDisclosure
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StockSearchScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun focusedCatalogShowsSuppliedDisclosureUntilQueryAndDistinguishesOfflineFromNoMatch() {
        val recent = RecentDisclosure("receipt", "2026-11-27", "005930", "삼성전자", "홍길동", null, false, 25, "INCREASE")
        var state by mutableStateOf(StockSearchState(total = 0))
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    StockSearchScreen(state, { state = state.copy(query = it) }, {}, {}, {}, onBack = {}, recent = listOf(recent)) {}
                }
            }
        }
        compose.onNodeWithText("조회 가능한 종목").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performClick()
        compose.onNodeWithText("최근 공시한 기업").assertIsDisplayed()
        compose.onNodeWithText("2026-11-27 접수").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("zzz")
        compose.onNodeWithText("검색 결과 0건").assertIsDisplayed()
        compose.onNodeWithText("일치하는 종목이 없어요.").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(total = null, failure = SearchFailure(isNetworkFailure = true)) }
        compose.onNodeWithText("인터넷에 연결되지 않았어요").assertIsDisplayed()
        compose.onNodeWithText("Wi-Fi 또는 모바일 데이터 연결을 확인한 뒤\n다시 검색해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("다시 검색").assertWidthIsAtLeast(112.dp)
        compose.onNodeWithText("검색 결과 0건").assertDoesNotExist()
    }

    @Test fun catalogQueryAndAppendErrorKeepRealTotalQuoteAndIndependentHeart() {
        val row = AccountStock("000660", "SK하이닉스", 1110000, "2026-11-27")
        var state by mutableStateOf(StockSearchState(items = listOf(row), total = 29, nextCursor = "next"))
        var opened: String? = null
        var favorite by mutableStateOf<String?>(null)
        var retries = 0
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    StockSearchScreen(state, { state = state.copy(query = it) }, {}, { retries++ }, { opened = it }, onBack = {}) { code ->
                        AccountHeart(code, code == favorite, true) { favorite = if (favorite == code) null else code }
                    }
                }
            }
        }
        compose.onNodeWithText("조회 가능한 종목").assertIsDisplayed()
        compose.onNodeWithContentDescription("000660 관심 등록").assertIsOff().performClick()
        compose.onNodeWithContentDescription("000660 관심 해제").assertIsOn().performClick()
        compose.onNodeWithContentDescription("000660 관심 등록").assertIsOff()
        compose.runOnIdle { assertEquals(null, opened) }
        compose.onNode(hasSetTextAction()).performTextInput("000660")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("검색 결과 29건").assertIsDisplayed()
        compose.onNodeWithText("1,110,000원").assertIsDisplayed()
        compose.onNodeWithText("2026-11-27 종가").assertIsDisplayed()
        compose.onNodeWithText(row.name).performClick()
        compose.runOnIdle { assertEquals(row.code, opened); state = state.copy(failure = SearchFailure(503)) }
        compose.onNodeWithText("추가 조회 실패 · 다시 시도").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }
}
