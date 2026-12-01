package com.example.stocktrace.account

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GoogleSignInButtonTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun lightButtonIncludesGradientLogoAndKoreanLabelInsideOne48dpTarget() {
        val enabled = mutableStateOf(true)
        var calls = 0
        val label = "Google 계정으로 계속하기"
        ui.runOnUiThread {
            ui.activity.setContent { StockTraceTheme {
                Box(Modifier.background(Color.LightGray)) {
                    GoogleSignInButton(label, enabled.value) { calls++ }
                }
            } }
        }
        val button = ui.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        button.assertHeightIsAtLeast(48.dp)
        val bounds = button.getUnclippedBoundsInRoot()
        val words = ui.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(42f, (words.left - bounds.left).value, 1f)
        assertEquals(12f, (bounds.right - words.right).value, 1f)
        val image = button.captureToImage().toPixelMap()
        fun px(dp: Int) = with(ui.density) { dp.dp.roundToPx() }
        val colors = mutableSetOf<Int>()
        val middle = image.height / 2
        for (y in middle - px(10) until middle + px(10)) {
            for (x in px(12) until px(32)) {
                val color = image[x, y]
                if (maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue) > 0.2f)
                    colors += color.toArgb()
            }
        }
        assertTrue("Expected a multicolor gradient G inside the button", colors.size > 30)
        assertEquals(Color.White.toArgb(), image[px(36), middle].toArgb())
        val outline = Color(0xFF747775).toArgb()
        assertTrue((0 until middle).any { image[image.width / 2, it].toArgb() == outline })
        button.performTouchInput { click(Offset(center.x, 1f)) }
        ui.runOnIdle { assertEquals(1, calls); enabled.value = false }
        button.assertIsNotEnabled().performTouchInput { click() }
        ui.runOnIdle { assertEquals(1, calls) }
    }
}
