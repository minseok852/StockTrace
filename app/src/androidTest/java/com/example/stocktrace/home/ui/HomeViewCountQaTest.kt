package com.example.stocktrace.home.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.ViewModelProvider
import com.example.stocktrace.HomeViewModel
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class HomeViewCountQaTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun demoAuth(context: android.content.Context): FirebaseAuth {
        require(context.getString(R.string.account_stock_api) == "http://127.0.0.1:18765/api/v1")
        val options = FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build()
        require(FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME })
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("127.0.0.1", 19099)
        FirebaseFirestore.getInstance(app).useEmulator("127.0.0.1", 18781)
        return auth
    }

    private fun signup(auth: FirebaseAuth) {
        Tasks.await(auth.createUserWithEmailAndPassword(UUID.randomUUID().toString() + "@example.test",
            UUID.randomUUID().toString()), 45, TimeUnit.SECONDS)
    }

    // Seed the isolated backend with at least 41 stocks with one synthetic viewer each.
    @Test fun detailBackRestoresExpandedViewerSnapshotAndScroll() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("pagedViewQa") == "true")
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val auth = demoAuth(context)
        signup(auth)
        fun click(text: String) {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
            ui.onNodeWithText(text).performClick()
        }
        val launch = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(launch).use { scenario ->
            lateinit var model: HomeViewModel
            scenario.onActivity { model = ViewModelProvider(it)[HomeViewModel::class.java] }
            val state = model.actions.state
            click("많이 본 종목")
            click("전체 보기")
            ui.waitUntil(15000) { state.value.fullList.data?.items?.size == 20 }
            click("더 보기")
            ui.waitUntil(15000) { state.value.fullList.data?.items?.size == 40 }
            val snapshot = requireNotNull(state.value.fullList.data)
            assertNotNull(snapshot.nextCursor)
            val target = snapshot.items[24]
            val node = ui.onNodeWithText(target.stockCode)
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(target.stockCode))
            val before = node.getUnclippedBoundsInRoot()
            node.performClick()
            ui.waitUntil(15000) { state.value.stocks.data?.items?.firstOrNull()?.stockCode == target.stockCode }
            ui.onNodeWithText("종목코드  " + target.stockCode).assertIsDisplayed()
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            node.assertIsDisplayed()
            assertEquals(before, node.getUnclippedBoundsInRoot())
            assertEquals(snapshot, state.value.fullList.data)
            click("더 보기")
            ui.waitUntil(15000) { (state.value.fullList.data?.items?.size ?: 0) > 40 }
            assertEquals(snapshot.items, state.value.fullList.data?.items?.take(40))
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            click("전체 보기")
            ui.waitUntil(15000) { state.value.fullList.data?.items?.firstOrNull()?.stockCode == target.stockCode }
            assertEquals(2L, state.value.fullList.data?.items?.first()?.viewerCount)
        }
        auth.signOut()
    }

    @Test fun twoDemoAccountsOpenDetailsFromLauncher() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("homeViewQa") == "true")
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val base = context.getString(R.string.account_stock_api)
        val auth = demoAuth(context)
        fun rows(sort: String) = JSONObject(URL("$base/stocks/rankings?sort=$sort&limit=20").openConnection().apply { connectTimeout = 6000; readTimeout = 12000 }.getInputStream().bufferedReader().use { it.readText() }).getJSONArray("items")
        val volume = rows("VOLUME")
        val a = volume.getJSONObject(0).getJSONObject("stock").getString("stockCode")
        val b = volume.getJSONObject(1).getJSONObject("stock").getString("stockCode")
        fun counts(): Map<String, Int> {
            val list = rows("MOST_VIEWED")
            return (0 until list.length()).associate {
                val row = list.getJSONObject(it)
                row.getJSONObject("stock").getString("stockCode") to row.getInt("viewerCount")
            }
        }
        fun node(text: String) = ui.onNodeWithText(text)
        fun tab(text: String) = ui.onNode(hasText(text) and isSelectable())
        fun scrollTo(text: String) {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
        }
        fun click(text: String) {
            scrollTo(text)
            node(text).performClick()
        }
        fun shot(name: String) {
            ui.waitForIdle()
            File(context.filesDir, "qa-$name.png").outputStream().use {
                instrument.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        fun detail(code: String, expected: Map<String, Int>, name: String) {
            click(code)
            if (name == "A-first" && InstrumentationRegistry.getArguments().getString("detailRetry") == "true") {
                ui.waitUntil(15000) { ui.onAllNodesWithText("다시 시도").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(emptyMap<String, Int>(), counts())
                shot("detail-failed")
                node("다시 시도").performClick()
            }
            ui.waitUntil(15000) { ui.onAllNodesWithText("종목코드  $code").fetchSemanticsNodes().isNotEmpty() }
            ui.waitUntil(15000) { counts() == expected }
            shot(name)
            ui.onNodeWithContentDescription("뒤로 가기").performClick()
        }
        val empty = emptyMap<String, Int>()
        assertEquals("Use a fresh QA SQLite file", empty, counts())
        signup(auth)
        val launch = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(launch).use {
            node("기업명 또는 종목코드 검색").performClick()
            shot("search")
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            tab("마이").performClick()
            shot("my")
            tab("홈").performClick()
            tab("관심 종목").performClick()
            shot("favorites")
            tab("홈").performClick()
            click("전체 보기")
            click("많이 본 종목")
            assertEquals(empty, counts())
            click("거래량순")
            scrollTo(a)
            val heart = ui.onNodeWithContentDescription("$a 관심 등록")
            ui.waitUntil(15000) { runCatching { heart.assertIsEnabled() }.isSuccess }
            heart.performClick()
            ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("$a 관심 해제").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("$a 관심 해제").performClick()
            assertEquals(empty, counts())
            detail(a, mapOf(a to 1), "A-first")
            detail(a, mapOf(a to 1), "A-repeat")
            detail(b, mapOf(a to 1, b to 1), "A-other")
            auth.signOut()
            signup(auth)
            detail(a, mapOf(a to 2, b to 1), "B-first")
            auth.signOut()
            detail(a, mapOf(a to 2, b to 1), "signed-out")
            click("많이 본 종목")
            ui.waitUntil(15000) { ui.onAllNodesWithText("최근 7일 조회 2명").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(a, rows("MOST_VIEWED").getJSONObject(0).getJSONObject("stock").getString("stockCode"))
            shot("full-viewers")
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            click("많이 본 종목")
            scrollTo(a)
            ui.onNodeWithText("최근 7일 조회 2명").assertIsDisplayed()
            shot("home-viewers")
            assertEquals(mapOf(a to 2, b to 1), counts())
        }
    }
}
