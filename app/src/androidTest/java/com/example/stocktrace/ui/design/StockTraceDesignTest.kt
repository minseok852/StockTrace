package com.example.stocktrace.ui.design

import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StockTraceDesignTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun filterPillExposesSelectionAcrossItsFullTouchTarget() {
        lateinit var root: View
        compose.runOnUiThread {
            compose.activity.setContent {
                StockTraceTheme {
                    var selected by remember { mutableStateOf(false) }
                    root = LocalView.current
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        StockTraceFilterChip("거래량순", selected, onClick = { selected = true })
                    }
                }
            }
        }
        val chip = compose.onNodeWithText("거래량순")
        fun fillColor(): Int {
            val bounds = chip.fetchSemanticsNode().boundsInRoot
            val origin = IntArray(2)
            compose.runOnIdle { root.getLocationOnScreen(origin) }
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            try {
                return screenshot.getPixel(
                    origin[0] + (bounds.left + bounds.width / 8).toInt(),
                    origin[1] + bounds.center.y.toInt()
                )
            } finally {
                screenshot.recycle()
            }
        }
        chip.assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).assertIsNotSelected()
        compose.waitUntil(timeoutMillis = 5_000) { fillColor() == 0xFFF4F6F8.toInt() }
        chip.performTouchInput { click(Offset(center.x, 1f)) }
        chip.assertIsSelected()
        // Read the resting fill after the Material press ripple has finished.
        compose.waitUntil(timeoutMillis = 5_000) { fillColor() == 0xFFE6F5F1.toInt() }
    }

    @Test
    @SdkSuppress(maxSdkVersion = 25)
    fun olderAndroidUsesSystemSansWithKoreanGlyphs() {
        assertEquals(FontFamily.SansSerif, StockTraceType.filterLabel.fontFamily)
        val paint = Paint().apply { typeface = Typeface.SANS_SERIF }
        for (letter in "거래량순") assertTrue(paint.hasGlyph(letter.toString()))
    }
}
