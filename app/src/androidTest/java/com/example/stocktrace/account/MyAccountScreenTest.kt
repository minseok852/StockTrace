package com.example.stocktrace.account

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Rule
import org.junit.Test

class MyAccountScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun profileUsesAccountStateAndDispatchesBothActions() {
        val state = mutableStateOf(MyAccountState(signedIn = false))
        ui.runOnUiThread {
            ui.activity.setContent {
                StockTraceTheme {
                    MyAccountScreen(state.value,
                        onLogin = { state.value = MyAccountState(true, "테스트 사용자", "profile@example.test") },
                        onLogout = { state.value = MyAccountState(signedIn = false) })
                }
            }
        }
        ui.onNodeWithText("로그인해 주세요").assertIsDisplayed()
        ui.onNodeWithText("Google 계정으로 로그인").performClick()
        ui.onNodeWithText("테스트 사용자").assertIsDisplayed()
        ui.onNodeWithText("profile@example.test").assertIsDisplayed()
        ui.onNodeWithText("로그아웃").performClick()
        ui.onNodeWithText("profile@example.test").assertDoesNotExist()
        ui.onNodeWithText("로그인해 주세요").assertIsDisplayed()
    }
}
