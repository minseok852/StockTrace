package com.example.stocktrace

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun homeOpensRankingsAndRestoresHomeOnBack() {
        compose.onAllNodesWithContentDescription("StockTrace", useUnmergedTree = true).assertCountEquals(1)
        val logo = compose.onNodeWithContentDescription("StockTrace").assertIsDisplayed()
            .assertWidthIsEqualTo(195.dp).assertHeightIsEqualTo(41.dp)
            .getUnclippedBoundsInRoot()
        val search = compose.onNode(hasText("기업명 또는 종목코드 검색") and hasClickAction()).getUnclippedBoundsInRoot()
        assertEquals(logo.left, search.left)
        assertEquals(10f, (search.top - logo.bottom).value, 0.5f)
        compose.onNodeWithText("StockTrace", useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("전체 보기"))
        compose.onNodeWithText("전체 보기").performClick()
        compose.onNodeWithText("전체 추적 종목").assertIsDisplayed()
        compose.onNodeWithContentDescription("StockTrace").assertDoesNotExist()
        compose.onNodeWithText("급하락").performClick().assertIsSelected()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("거래량순"))
        compose.onNodeWithText("거래량순").assertIsSelected()
    }

    @Test fun myTabOpensEveryGuideAndReturnsToMyProfile() {
        compose.onNodeWithText("마이").performClick()
        val guides = listOf(
            "서비스 소개" to "StockTrace로 보는 정보",
            "자주 묻는 질문 (FAQ)" to "시세와 공시 단가가 왜 다른가요?",
            "데이터 출처" to "임원·주요주주 보고",
            "이용약관" to "서비스 범위 · 시안",
            "개인정보처리방침" to "계정과 관심 종목 · 시안",
            "오픈소스 라이선스" to "라이브러리"
        )
        guides.forEachIndexed { index, (title, firstHeading) ->
            compose.onNodeWithText(title).performScrollTo().performClick()
            compose.onNodeWithText(firstHeading).assertIsDisplayed()
            compose.onNodeWithText("마이").assertDoesNotExist()
            if (index % 2 == 0) compose.onNodeWithContentDescription("뒤로가기").performClick()
            else compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("마이").assertIsSelected()
        }
    }
}
