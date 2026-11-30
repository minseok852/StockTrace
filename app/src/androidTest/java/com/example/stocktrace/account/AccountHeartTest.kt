package com.example.stocktrace.account

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class AccountHeartTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun confirmedFavoriteFillsHeartWithPrototypePinkAndRemovalClearsIt() {
        val selected = mutableStateOf(false)
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                        AccountHeart("005930", selected.value, true) { selected.value = !selected.value }
                    }
                }
            }
        }
        val empty = compose.onNodeWithContentDescription("005930 관심 등록")
        val filled = compose.onNodeWithContentDescription("005930 관심 해제")
        fun centerColor(description: String): Int {
            val pixels = compose.onNodeWithContentDescription(description).captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2].toArgb()
        }
        assertEquals(Color.White.toArgb(), centerColor("005930 관심 등록"))
        empty.assertIsOff().performClick()
        filled.assertIsOn()
        compose.waitUntil(5_000) { centerColor("005930 관심 해제") == Color(0xFFE34864).toArgb() }
        filled.performClick()
        empty.assertIsOff()
        compose.waitUntil(5_000) { centerColor("005930 관심 등록") == Color.White.toArgb() }
    }
}
