package com.example.stocktrace.account

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.WindowInsetsController
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.ui.design.StockTraceTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class GuestFavoriteLoginTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun guestCanCancelOrGoBackBeforeOpeningGoogleAndCancelGoogleWithoutChangingTheirHeart() {
        val options = FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build()
        val app = FirebaseApp.initializeApp(ui.activity, options, UUID.randomUUID().toString())
        val release = CompletableDeferred<Unit>()
        val calls = mutableStateOf(0)
        try {
            ui.runOnUiThread {
                ui.activity.setContent { StockTraceTheme {
                    AccountScreen(ui.activity, firebase = app, chooseGoogleAccount = { _, _ ->
                        calls.value++
                        release.await()
                        throw GetCredentialCancellationException()
                    }) { heart -> Column { heart("000660"); heart("005930") } }
                } }
            }
            val heart = ui.onNodeWithContentDescription("000660 관심 등록")
            val heading = ui.onNodeWithText("계정을 선택하세요")
            val proceed = ui.onNodeWithText("Google 계정으로 계속하기")
            heart.assertIsOff().performClick()
            heading.assertIsDisplayed()
            ui.onNodeWithText("StockTrace에 사용할 Google 계정").assertIsDisplayed()
            ui.onNodeWithText("취소").performClick()
            heading.assertDoesNotExist()
            heart.assertIsEnabled().assertIsOff().performClick()
            heading.assertIsDisplayed()
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val hostWindow = ui.runOnIdle { ui.activity.window.decorView.rootView }
            ui.waitUntil(10_000) {
                ui.runOnUiThread {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WindowInspector.getGlobalWindowViews().any { it.rootView !== hostWindow && it.hasWindowFocus() }
                    } else !hostWindow.hasWindowFocus()
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ui.runOnIdle {
                    val dialog = WindowInspector.getGlobalWindowViews().first { it.hasWindowFocus() }
                    val appearance = checkNotNull(dialog.windowInsetsController).systemBarsAppearance
                    assertTrue(appearance and WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS != 0)
                }
            }
            assertTrue(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            ui.waitUntil(10_000) { ui.onAllNodesWithText("계정을 선택하세요").fetchSemanticsNodes().isEmpty() }
            heading.assertDoesNotExist()
            assertEquals(0, calls.value)
            heart.assertIsEnabled().assertIsOff().performClick()
            proceed.performClick()
            ui.waitUntil { calls.value == 1 }
            heading.assertDoesNotExist()
            heart.assertIsNotEnabled()
            ui.onNodeWithContentDescription("005930 관심 등록").assertIsNotEnabled()
            release.complete(Unit)
            ui.waitUntil { runCatching { heart.assertIsEnabled().assertIsOff() }.isSuccess }
            assertEquals(1, calls.value)
        } finally {
            release.complete(Unit)
            if (ui.activityRule.scenario.state != Lifecycle.State.DESTROYED) {
                ui.activityRule.scenario.onActivity { it.setContent {} }
                ui.waitForIdle()
            }
            app.delete()
        }
    }
}
