package com.example.stocktrace

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun launcherShowsWelcomeMessage() {
        compose.onNodeWithText(compose.activity.getString(R.string.welcome_message)).assertIsDisplayed()
    }

    @Test
    fun opensAccountFromLauncher() {
        compose.onNodeWithText("마이 · 관심 종목").performClick()
        if (com.google.firebase.FirebaseApp.getApps(compose.activity).isEmpty()) {
            compose.onNodeWithText("Google 로그인을 사용하려면 Firebase 앱 설정을 연결해 주세요.").assertIsDisplayed()
        } else {
            compose.onNodeWithText("종목 검색").assertIsDisplayed()
        }
    }
}
