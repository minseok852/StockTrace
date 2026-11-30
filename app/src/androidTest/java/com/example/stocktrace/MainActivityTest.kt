package com.example.stocktrace

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun homeOpensRankingsAndRestoresHomeOnBack() {
        compose.onNodeWithText("StockTrace").assertIsDisplayed()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("전체 보기"))
        compose.onNodeWithText("전체 보기").performClick()
        compose.onNodeWithText("전체 추적 종목").assertIsDisplayed()
        compose.onNodeWithText("급하락").performClick().assertIsSelected()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("거래량순"))
        compose.onNodeWithText("거래량순").assertIsSelected()
    }

    @Test fun opensAccountFromLauncher() {
        compose.onNodeWithText("마이").performClick()
        if (com.google.firebase.FirebaseApp.getApps(compose.activity).isEmpty())
            compose.onNodeWithText("Google 로그인을 사용하려면 Firebase 앱 설정을 연결해 주세요.").assertIsDisplayed()
        else compose.onNodeWithText("종목 검색").assertIsDisplayed()
    }
}
