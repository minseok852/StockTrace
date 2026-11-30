package com.example.stocktrace.ui.design

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StockTraceDesignTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun filterPillExposesSelectionAcrossItsFullTouchTarget() {
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    var selected by remember { mutableStateOf(false) }
                    StockTraceFilterChip("거래량순", selected, onClick = { selected = true })
                }
            }
        }
        val chip = compose.onNodeWithText("거래량순")
        fun fillColor(): Int {
            val image = chip.captureToImage().toPixelMap()
            return image[image.width / 8, image.height / 2].toArgb()
        }
        chip.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).assertIsNotSelected()
        assertEquals(0xFFF4F6F8.toInt(), fillColor())
        chip.performClick()
        chip.assertIsSelected()
        // Read the resting fill after the Material press ripple has finished.
        compose.waitUntil(timeoutMillis = 5_000) { fillColor() == 0xFFE6F5F1.toInt() }
    }
}
