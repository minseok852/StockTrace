package com.example.stocktrace.search

import android.graphics.Bitmap
import android.accessibilityservice.AccessibilityService
import android.view.WindowInsets
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import com.example.stocktrace.account.FavoriteStore
import com.example.stocktrace.account.FavoritesSession
import com.example.stocktrace.account.FirestoreFavorites
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject

class StockSearchLauncherQaTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val input get() = ui.onNode(hasSetTextAction())

    private fun fixtureAction(action: String) {
        val connection = URL("http://127.0.0.1:18769/qa/$action").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            assertEquals(200, connection.responseCode)
        } finally {
            connection.disconnect()
        }
    }

    private fun awaitText(label: String, substring: Boolean = false) {
        ui.waitUntil(20000) { ui.onAllNodesWithText(label, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shot(name: String) {
        ui.waitForIdle()
        ui.waitUntil(5000) { instrumentation.uiAutomation.rootInActiveWindow?.packageName == context.packageName }
        instrumentation.uiAutomation.waitForIdle(600, 6000)
        val prefix = InstrumentationRegistry.getArguments().getString("screenPrefix").orEmpty()
        File(context.filesDir, "search-${prefix}${name}.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun launchSearch(mode: String, block: (ActivityScenario<MainActivity>) -> Unit) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == mode)
        require(context.getString(R.string.account_stock_api) == "http://127.0.0.1:18769/api/v1")
        if (mode == "fixture") fixtureAction("reset")
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use { activity ->
            awaitText("기업명 또는 종목코드 검색")
            ui.onNodeWithText("기업명 또는 종목코드 검색").performClick()
            block(activity)
        }
    }

    @Test fun prototypeFramesAndDetailReturn() = launchSearch("fixture") { activity ->
        awaitText("174,700원")
        shot("103-1322")
        input.performClick()
        awaitText("최근 공시한 기업")
        activity.onActivity { it.window.insetsController?.hide(WindowInsets.Type.ime()) }
        awaitText("노태문", substring = true)
        shot("87-977")

        fun query(value: String, label: String, screenshot: String) {
            input.performTextReplacement(value)
            input.performImeAction()
            awaitText(label)
            shot(screenshot)
        }
        query("000660", "218,000원", "103-1403")
        ui.onNodeWithText("SK하이닉스").performClick()
        awaitText("기업 상세")
        ui.onNodeWithContentDescription("뒤로 가기").performClick()
        input.assertTextContains("000660")
        awaitText("218,000원")
        query("삼성전자", "174,700원", "87-1021")
        query("현대차", "246,500원", "103-1456")
        query("삼성물산", "일치하는 종목이 없어요.", "103-1509")
        fixtureAction("fail-search")
        query("삼성전자", "다시 검색", "103-1550")
        awaitText("인터넷에 연결되지 않았어요", substring = true)
        fixtureAction("reset")
        ui.onNodeWithText("다시 검색").performClick()
        awaitText("174,700원")
        shot("recovered")
    }

    @Test fun unavailableDisclosuresPreserveCatalog() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "fallback")
        fixtureAction("reset")
        fixtureAction("fail-disclosures")
        try {
            launchSearch("fallback") {
                awaitText("174,700원")
                input.performClick()
                awaitText("조회 가능한 종목")
                ui.onNodeWithText("최근 공시한 기업").assertDoesNotExist()
                ui.onNodeWithText("174,700원").assertIsDisplayed()
            }
        } finally {
            fixtureAction("reset")
        }
    }

    @Test fun scrollingAndQuerySurviveDetail() = launchSearch("scroll") {
        input.performTextReplacement("모의")
        input.performImeAction()
        awaitText("검색 결과 41건")
        val scroller = ui.onNode(hasScrollToIndexAction())
        scroller.performScrollToNode(hasText("더 보기"))
        ui.onNodeWithText("더 보기").performClick()
        scroller.performScrollToNode(hasText("모의종목30"))
        ui.onNodeWithText("모의종목30").assertIsDisplayed()
        scroller.performScrollToNode(hasText("모의종목15"))
        val row = ui.onNodeWithText("모의종목15")
        val before = row.getUnclippedBoundsInRoot().top
        row.performClick()
        awaitText("기업 상세")
        ui.onNodeWithContentDescription("뒤로 가기").performClick()
        input.assertTextContains("모의")
        row.assertIsDisplayed()
        assertEquals(before.value, row.getUnclippedBoundsInRoot().top.value, 1f)
        shot("scroll-return")
    }

    @Test fun largeTypeKeepsPriceAndHeartVisible() = launchSearch("large") {
        awaitText("174,700원")
        shot("large-default")
        input.performTextReplacement("000660")
        input.performImeAction()
        awaitText("218,000원")
        ui.onNodeWithText("SK하이닉스").assertIsDisplayed()
        val price = ui.onNodeWithText("218,000원").assertIsDisplayed().getUnclippedBoundsInRoot()
        val target = ui.onNodeWithContentDescription("000660 관심 등록").assertIsDisplayed().getUnclippedBoundsInRoot()
        check((target.right - target.left).value >= 48 && (target.bottom - target.top).value >= 48)
        check(price.left.value >= 0 && price.right.value <= 320 && target.right.value <= 320)
        shot("large-code")
    }

    @Test fun liveCatalogMatchesApi() = launchSearch("live") {
        fun expected(query: String): JSONObject {
            val endpoint = context.getString(R.string.account_stock_api)
            val encoded = URLEncoder.encode(query, "UTF-8")
            val conn = URL("$endpoint/stocks?q=$encoded&limit=20").openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                assertEquals(200, conn.responseCode)
                return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            } finally {
                conn.disconnect()
            }
        }
        val first = expected("").getJSONArray("items").getJSONObject(0)
        awaitText(first.getString("stockName"))
        shot("live-default")
        for (query in listOf("삼성전자", "000660", "현대차", "삼성물산", "QA없는기업778899")) {
            val result = expected(query)
            input.performTextReplacement(query)
            input.performImeAction()
            awaitText("검색 결과 ${result.getInt("total")}건")
            val row = result.getJSONArray("items").optJSONObject(0)
            if (row == null) {
                awaitText("일치하는 종목이 없어요.")
            } else {
                awaitText(row.getString("stockCode"))
                val quote = row.getJSONObject("quote")
                if (!quote.isNull("priceKrw")) {
                    awaitText(NumberFormat.getIntegerInstance(Locale.KOREA).format(quote.getLong("priceKrw")) + "원")
                }
                if (query == "000660") shot("live-code")
            }
        }
    }

    private fun isolatedFirebase(): Pair<FirebaseAuth, FirebaseFirestore> {
        require(context.getString(R.string.account_stock_api) == "http://127.0.0.1:18769/api/v1")
        require(FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME })
        val options = FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build()
        val app = FirebaseApp.initializeApp(context, options)
        val auth = FirebaseAuth.getInstance(app)
        auth.useEmulator("127.0.0.1", 19099)
        val db = FirebaseFirestore.getInstance(app)
        db.useEmulator("127.0.0.1", 18781)
        return auth to db
    }

    private fun firestoreRuleEvaluations(): Map<Int, Long> {
        val url = URL("http://127.0.0.1:18781/emulator/v1/projects/demo-stocktrace:ruleCoverage")
        val report = url.openStream().bufferedReader().use { JSONObject(it.readText()).getJSONArray("report") }
        return (0 until report.length()).associate { index ->
            val entry = report.getJSONObject(index)
            val values = entry.optJSONArray("values") ?: org.json.JSONArray()
            entry.getJSONObject("sourcePosition").getInt("currentOffset") to
                (0 until values.length()).sumOf { values.getJSONObject(it).getLong("count") }
        }
    }

    @Test fun signedOutHeartOpensGoogleAndCancelReturnsToSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "chooser")
        val (auth, _) = isolatedFirebase()
        auth.signOut()
        check(context.resources.getIdentifier("default_web_client_id", "string", context.packageName) != 0)
        launchSearch("chooser") {
            input.performTextReplacement("000660")
            input.performImeAction()
            awaitText("1,110,000원")
            val heart = ui.onNodeWithContentDescription("000660 관심 등록")
            val before = firestoreRuleEvaluations()
            heart.assertIsOff().performClick()
            val automation = instrumentation.uiAutomation
            val labels = listOf("Google", "Choose an account", "Sign in", "Use another account", "계정")
            ui.waitUntil(45000) {
                val root = automation.rootInActiveWindow
                root?.packageName == "com.google.android.gms" &&
                    labels.any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }
            }
            automation.waitForIdle(600, 8000)
            File(context.filesDir, "search-google-picker.png").outputStream().use {
                automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            check(automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            ui.waitUntil(15000) { automation.rootInActiveWindow?.packageName == context.packageName }
            ui.waitUntil(10000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            input.assertTextContains("000660")
            awaitText("SK하이닉스")
            heart.assertIsEnabled().assertIsOff()
            ui.onNodeWithText("기업 상세").assertDoesNotExist()
            check(auth.currentUser == null)
            assertEquals(before, firestoreRuleEvaluations())
            shot("google-canceled")
        }
    }

    @Test fun loginSuccessCallbackSavesOnlyPendingTargetInRealStore() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "callback")
        val (auth, db) = isolatedFirebase()
        auth.signOut()
        val store = FirestoreFavorites(db)
        val saves = mutableListOf<String>()
        val session = FavoritesSession(object : FavoriteStore by store {
            override fun save(uid: String, code: String, present: Boolean, done: (Boolean) -> Unit) {
                check(present)
                saves.add(code)
                store.save(uid, code, present, done)
            }
        }) {}
        try {
            launchSearch("callback") {
                input.performTextReplacement("005380")
                input.performImeAction()
                awaitText("269,000원")
                ui.onNodeWithContentDescription("005380 관심 등록").assertIsOff()
                ui.runOnIdle { session.beginLogin("005380") }
                val user = Tasks.await(auth.createUserWithEmailAndPassword("${UUID.randomUUID()}@example.test",
                    UUID.randomUUID().toString()), 45, TimeUnit.SECONDS).user!!
                ui.runOnIdle {
                    session.loginSucceeded(user.uid)
                    session.loginSucceeded(user.uid)
                }
                val heart = ui.onNodeWithContentDescription("005380 관심 해제")
                ui.waitUntil(15000) { runCatching { heart.assertIsEnabled().assertIsOn() }.isSuccess }
                val pixels = heart.captureToImage().toPixelMap()
                assertEquals(0xFFE34864.toInt(), pixels[pixels.width / 2, pixels.height / 2].toArgb())
                input.assertTextContains("005380")
                shot("callback-heart")
                ui.onNode(hasText("관심 종목") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                awaitText("현대차 005380")
                ui.onNodeWithContentDescription("005380 관심 해제").assertIsOn()
                val docs = Tasks.await(db.collection("users").document(user.uid).collection("favorites")
                    .get(Source.SERVER), 15, TimeUnit.SECONDS).documents
                assertEquals(listOf("005380"), docs.map { it.id })
                assertEquals(listOf("005380"), saves)
                shot("callback-favorites")
            }
        } finally {
            instrumentation.runOnMainSync { session.accountChanged(null) }
            auth.signOut()
        }
    }

    @Test fun threeLiveStocksSyncHeartsWithIsolatedAccount() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "hearts")
        val (auth, db) = isolatedFirebase()
        val account = Tasks.await(auth.createUserWithEmailAndPassword("${UUID.randomUUID()}@example.test",
            UUID.randomUUID().toString()), 45, TimeUnit.SECONDS).user!!
        val saved = db.collection("users").document(account.uid).collection("favorites")
        fun storedCodes() = Tasks.await(saved.get(Source.SERVER), 15, TimeUnit.SECONDS).documents.map { it.id }.toSet()
        fun heart(code: String, selected: Boolean): SemanticsNodeInteraction {
            val label = "$code 관심 " + if (selected) "해제" else "등록"
            val h = ui.onNodeWithContentDescription(label)
            ui.waitUntil(15000) { runCatching { h.assertIsEnabled() }.isSuccess }
            if (selected) h.assertIsOn() else h.assertIsOff()
            val state = if (selected) "등록됨" else "미등록"
            h.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))
            val expectedColor = (if (selected) 0xFFE34864 else 0xFFFFFFFF).toInt()
            ui.waitUntil(5000) {
                val pixels = h.captureToImage().toPixelMap()
                pixels[pixels.width / 2, pixels.height / 2].toArgb() == expectedColor
            }
            return h
        }
        fun favoritesTab() = ui.onNode(hasText("관심 종목") and
            SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        val samples = linkedMapOf("000660" to "SK하이닉스", "005380" to "현대차", "035420" to "NAVER")
        val expected = mutableSetOf<String>()
        try {
            launchSearch("hearts") {
                assertEquals(emptySet<String>(), storedCodes())
                for ((code, name) in samples) {
                    input.performTextReplacement(name)
                    input.performImeAction()
                    awaitText(code)
                    input.performTextReplacement(code)
                    input.performImeAction()
                    awaitText(name)
                    val emptyHeart = heart(code, false)
                    shot("empty-$code")
                    emptyHeart.performClick()
                    heart(code, true)
                    ui.onNodeWithText("기업 상세").assertDoesNotExist()
                    shot("heart-$code")
                    expected += code
                    assertEquals(expected, storedCodes())
                }
                favoritesTab()
                for ((code, name) in samples) {
                    awaitText("$name $code")
                    heart(code, true)
                }
                shot("favorites-three")
                ui.onNodeWithText("종목 찾아보기").performClick()
                input.performTextReplacement("005380")
                input.performImeAction()
                awaitText("현대차")
                heart("005380", true).performClick()
                heart("005380", false)
                shot("heart-removed")
                expected -= "005380"
                assertEquals(expected, storedCodes())
                favoritesTab()
                awaitText("NAVER 035420")
                ui.onNodeWithText("현대차 005380").assertDoesNotExist()
                heart("000660", true)
                heart("035420", true)
                shot("favorites-two")
            }
        } finally {
            auth.signOut()
        }
    }
}
