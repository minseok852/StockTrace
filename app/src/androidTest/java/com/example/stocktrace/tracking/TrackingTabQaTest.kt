package com.example.stocktrace.tracking

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.stocktrace.MainActivity
import org.junit.Rule
import org.junit.Test

class TrackingTabQaTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun trackingTabOpensFromLauncher() {
        ui.onNode(hasText("주식 추적") and isSelectable()).assertIsEnabled().performClick().assertIsSelected()
        ui.onNodeWithText("30일").assertIsDisplayed()
    }
}

