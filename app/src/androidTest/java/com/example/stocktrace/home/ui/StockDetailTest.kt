package com.example.stocktrace.home.ui

import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import com.example.stocktrace.account.AccountStock
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StockDetailTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun onlySuccessfulEntryRecordsViewOnce() {
        var calls = 0
        var loads = 0
        val revision = mutableStateOf("초기")
        compose.runOnUiThread {
            compose.activity.setContent {
                StockDetail("005930", load = {
                    if (++loads == 1) error("temporary")
                    AccountStock("005930", "검증 기업", 1200, "2026-11-25")
                }, onOpened = { calls++ }, back = {}) { Text(revision.value) }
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
