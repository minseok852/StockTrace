package com.example.stocktrace.search

import android.graphics.Bitmap
import android.graphics.Color
import android.view.WindowInsets
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import com.example.stocktrace.account.AccountScreen
import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.account.FavoriteStore
import com.example.stocktrace.account.FavoritesSession
import com.example.stocktrace.account.FirestoreFavorites
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.example.stocktrace.ui.design.StockTraceColors
import com.example.stocktrace.ui.design.StockTraceTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
    private val favoriteSamples = linkedMapOf("005930" to "삼성전자", "000660" to "SK하이닉스", "005380" to "현대차")

    private fun liveQuote(code: String): JSONObject =
        URL(context.getString(R.string.account_stock_api) + "/stocks/" + code)
            .openStream().bufferedReader().use { JSONObject(it.readText()).getJSONObject("quote") }

    private fun preferredPrice(code: String) =
        String.format(Locale.KOREA, "%,d원", liveQuote(code).getLong("priceKrw"))

    private fun favoriteTab() = ui.onNode(hasText("관심 종목") and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

    private fun checkFavoritesTabIcon(selected: Boolean) {
        val tab = ui.onNode(hasText("관심 종목") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        if (selected) tab.assertIsSelected() else tab.assertIsNotSelected()
        if (selected) ui.waitUntil(5000) {
            val pixels = tab.captureToImage().toPixelMap()
            pixels[pixels.width / 2, pixels.height / 3].toArgb() == 0xffe34864.toInt()
        }
        val icon = tab.captureToImage().toPixelMap()
        val center = icon[icon.width / 2, icon.height / 3].toArgb()
        if (selected) assertEquals("Selected navigation heart must match a saved stock", 0xffe34864.toInt(), center)
        else {
            assertEquals(0xffffffff.toInt(), center)
            check((0 until icon.height / 2).any { y ->
                (0 until icon.width).any { x -> icon[x, y].toArgb() == 0xff4b5563.toInt() }
            })
        }
    }

    private fun favoriteHeart(code: String, selected: Boolean): SemanticsNodeInteraction {
        val heart = ui.onNodeWithContentDescription(code + if (selected) " 관심 해제" else " 관심 등록")
        ui.waitUntil(15000) { runCatching { heart.assertIsEnabled() }.isSuccess }
        if (selected) heart.assertIsOn() else heart.assertIsOff()
        heart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, if (selected) "등록됨" else "미등록"))
        ui.waitUntil(5000) {
            val pixels = heart.captureToImage().toPixelMap()
            if (selected) pixels[pixels.width/2, pixels.height/2].toArgb() == 0xffe34864.toInt()
            else pixels[pixels.width/2, pixels.height/2].toArgb() == 0xffffffff.toInt() &&
                (0 until pixels.height).any { y -> (0 until pixels.width).any { x ->
                    pixels[x,y].toArgb() == 0xff777777.toInt()
                } }
        }
        return heart
    }

    @Test fun favoriteListPersistsAcrossProcessLaunchesAndRemovesTheFinalRow() {
        val mode = InstrumentationRegistry.getArguments().getString("favoritesQa")
        assumeTrue(mode in setOf("register", "restart", "narrow"))
        val (auth, db) = isolatedFirebase()
        val user = if (mode == "register") Tasks.await(auth.createUserWithEmailAndPassword(
            "${UUID.randomUUID()}@example.test", UUID.randomUUID().toString()), 45, TimeUnit.SECONDS).user!!
        else requireNotNull(auth.currentUser)
        val saved = db.collection("users").document(user.uid).collection("favorites")
        fun checkSaved(wanted: Set<String>) {
            val docs = Tasks.await(saved.get(Source.SERVER), 15, TimeUnit.SECONDS).documents
            assertEquals(wanted, docs.map { it.id }.toSet())
            docs.forEach { doc ->
                assertEquals(doc.id, doc.getString("stockCode"))
                check(doc.getTimestamp("createdAt") != null)
            }
        }
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitText("기업명 또는 종목코드 검색")
            favoriteTab()
            if (mode == "register") {
                awaitText("아직 관심 종목이 없어요")
                checkSaved(emptySet())
                ui.onNodeWithText("종목 찾아보기").performClick()
                val added = mutableSetOf<String>()
                favoriteSamples.forEach { (code, name) ->
                    input.performTextReplacement(code)
                    input.performImeAction()
                    awaitText(name)
                    favoriteHeart(code, false).performClick()
                    favoriteHeart(code, true)
                    ui.onNodeWithText("기업 상세").assertDoesNotExist()
                    added.add(code)
                    checkSaved(added)
                }
                shot("favorites-search-selected")
                favoriteTab()
            }
            checkSaved(favoriteSamples.keys)
            favoriteSamples.forEach { (code, name) ->
                val q = liveQuote(code)
                awaitText(name, true)
                awaitText(code, true)
                awaitText(String.format(Locale.KOREA, "%,d원", q.getLong("priceKrw")))
                awaitText(String.format(Locale.KOREA, "%+.2f%%", q.getDouble("changePercent")))
                awaitText(String.format(Locale.KOREA, "거래량 %,d주", q.getLong("volumeShares")))
                val bounds = favoriteHeart(code, true).getUnclippedBoundsInRoot()
                check((bounds.right - bounds.left).value >= 48 && (bounds.bottom - bounds.top).value >= 48)
            }
            awaitText("2026.11.30 종가 기준")
            shot(if (mode == "narrow") "favorites-narrow" else "favorites-filled")
            if (mode == "narrow") {
                val price = ui.onNodeWithText(preferredPrice("000660"), useUnmergedTree = true).getUnclippedBoundsInRoot()
                check(price.left.value >= 0 && price.right.value <= 320 && price.right > price.left)
            }
            if (mode != "restart") return@use
            ui.onNodeWithText("현대차", substring = true).performClick()
            awaitText("기업 상세")
            awaitText(preferredPrice("005380"))
            ui.onNodeWithContentDescription("뒤로 가기").performClick()
            favoriteHeart("005380", true)
            val remaining = favoriteSamples.keys.toMutableSet()
            for (code in listOf("005380", "000660", "005930")) {
                favoriteHeart(code, true).performClick()
                ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("$code 관심 해제").fetchSemanticsNodes().isEmpty() }
                remaining.remove(code)
                ui.waitUntil(10000) { runCatching { checkSaved(remaining) }.isSuccess }
                remaining.forEach { favoriteHeart(it, true) }
                if (code == "005380") {
                    ui.onNodeWithText("종목 찾아보기").performClick()
                    input.performTextReplacement(code)
                    input.performImeAction()
                    awaitText("현대차")
                    favoriteHeart(code, false)
                    shot("favorites-search-cleared")
                    favoriteTab()
                }
            }
            awaitText("아직 관심 종목이 없어요")
            shot("favorites-empty")
            ui.onNodeWithText("종목 찾아보기").performClick()
            ui.onNode(hasSetTextAction()).assertExists()
            favoriteTab()
            // Supported Firestore stock without a corresponding catalog or quote in the HTTP response.
            Tasks.await(saved.document("999999").set(mapOf("stockCode" to "999999", "createdAt" to FieldValue.serverTimestamp())), 15, TimeUnit.SECONDS)
            awaitText("999999", true)
            for (missing in listOf("시세 미제공", "등락 미제공", "거래량 미제공", "거래일 미제공")) awaitText(missing)
            favoriteHeart("999999", true)
            shot("favorites-missing")
            favoriteHeart("999999", true).performClick()
            awaitText("아직 관심 종목이 없어요")
            checkSaved(emptySet())
            auth.signOut()
        }
    }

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

    private fun verifyGoogleButton(label: String, captureName: String) {
        val button = ui.onNode(hasText(label) and hasClickAction())
        button.assertIsDisplayed().assertIsEnabled()
        val bounds = button.getUnclippedBoundsInRoot()
        check((bounds.bottom - bounds.top).value >= 48) { "$label touch target was $bounds" }
        val image = button.captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        check(pixels.any { Color.red(it) > Color.blue(it) + 65 } &&
            pixels.any { Color.blue(it) > Color.red(it) + 65 }) { "$label has no full-color G inside its bounds" }
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val textNode = ui.onNodeWithText(label, useUnmergedTree = true)
        textNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val textBounds = textNode.getUnclippedBoundsInRoot()
        val labelStart = (textBounds.left - bounds.left).value
        val labelEnd = (bounds.right - textBounds.right).value
        check(kotlin.math.abs(labelStart - 42f) <= 1f && kotlin.math.abs(labelEnd - 12f) <= 1f)
        val style = results.single().layoutInput.style
        check(style.fontWeight?.weight == 500 && style.fontSize.value == 14f && style.lineHeight.value == 20f) {
            "Expected Medium 14/20, rendered with ${style.fontWeight} ${style.fontSize}/${style.lineHeight}"
        }
        File(context.filesDir, "search-$captureName-button.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        File(context.filesDir, "search-$captureName-metrics.txt").writeText(
            "button=$bounds px=${image.width}x${image.height} font=${style.fontSize} " +
                "lineHeight=${style.lineHeight} weight=${style.fontWeight?.weight} color=${style.color.toArgb().toUInt().toString(16)} " +
                "labelStart=${labelStart}dp labelEnd=${labelEnd}dp"
        )
    }

    private fun cancelGooglePicker(captureName: String) {
        val automation = instrumentation.uiAutomation
        val titleBounds = android.graphics.Rect()
        val height = context.resources.displayMetrics.heightPixels
        var pickerImage: Bitmap? = null
        ui.waitUntil(45000) {
            val root = automation.rootInActiveWindow
            val title = listOf("Choose an account", "계정 선택").firstNotNullOfOrNull {
                root?.findAccessibilityNodeInfosByText(it)?.firstOrNull()
            }
            title?.getBoundsInScreen(titleBounds)
            val visible = root?.packageName == "com.google.android.gms" && title?.isVisibleToUser == true &&
                titleBounds.centerY() in 1 until height * 9 / 10
            if (visible) {
                val snapshot = automation.takeScreenshot()
                var ink = 0
                var paper = 0
                for (y in titleBounds.top.coerceAtLeast(0) until titleBounds.bottom.coerceAtMost(snapshot.height) step 3) {
                    for (x in titleBounds.left.coerceAtLeast(0) until titleBounds.right.coerceAtMost(snapshot.width) step 3) {
                        val red = android.graphics.Color.red(snapshot.getPixel(x, y))
                        if (red < 65) ink++
                        if (red > 238) paper++
                    }
                }
                if (ink >= 12 && paper >= 80 && android.graphics.Color.red(snapshot.getPixel(3, snapshot.height / 3)) < 210) {
                    pickerImage = snapshot
                } else snapshot.recycle()
            }
            pickerImage != null
        }
        File(context.filesDir, "search-$captureName.png").outputStream().use {
            checkNotNull(pickerImage).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        if (InstrumentationRegistry.getArguments().getString("dismissGoogle") == "back") {
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
        } else {
            automation.executeShellCommand("input tap ${titleBounds.centerX()} ${titleBounds.top / 3}").close()
        }
        var nextBack = android.os.SystemClock.elapsedRealtime() + 5000
        ui.waitUntil(40000) {
            val front = automation.rootInActiveWindow?.packageName?.toString()
            if (android.os.SystemClock.elapsedRealtime() >= nextBack &&
                front in setOf("com.google.android.gms", "com.android.credentialmanager")) {
                automation.executeShellCommand("input keyevent KEYCODE_BACK").close()
                nextBack = android.os.SystemClock.elapsedRealtime() + 5000
            }
            front == context.packageName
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
            awaitText(preferredPrice("000660"))
            val heart = ui.onNodeWithContentDescription("000660 관심 등록")
            val before = firestoreRuleEvaluations()
            val automation = instrumentation.uiAutomation
            val continueLabel = "Google 계정으로 계속하기"
            fun openSheet() {
                heart.assertIsEnabled().assertIsOff().performClick()
                awaitText("계정을 선택하세요")
                ui.onNodeWithText("StockTrace에 사용할 Google 계정").assertIsDisplayed()
                ui.onNodeWithText(continueLabel).assertIsEnabled()
                check(automation.rootInActiveWindow?.packageName == context.packageName)
            }
            fun assertReturned() {
                ui.waitUntil(10000) { ui.onAllNodesWithText(continueLabel).fetchSemanticsNodes().isEmpty() }
                input.assertTextContains("000660")
                awaitText("SK하이닉스")
                heart.assertIsEnabled().assertIsOff()
                ui.onNodeWithText("기업 상세").assertDoesNotExist()
                check(auth.currentUser == null)
                assertEquals(before, firestoreRuleEvaluations())
            }
            openSheet()
            verifyGoogleButton(continueLabel, "brand-sheet")
            shot("login-sheet")
            ui.onNodeWithText("취소").performClick()
            assertReturned()
            openSheet()
            check(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            assertReturned()
            openSheet()
            ui.onNodeWithText(continueLabel).performClick()
            cancelGooglePicker("google-picker")
            ui.waitUntil(10000) { ui.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            assertReturned()
            shot("google-canceled")
        }
    }

    @Test fun myGoogleButtonOpensTheDevicePickerAndCancelKeepsTheGuestAccount() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "brandMy")
        val (auth, _) = isolatedFirebase()
        auth.signOut()
        val before = firestoreRuleEvaluations()
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitText("기업명 또는 종목코드 검색")
            ui.onNode(hasText("마이") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            val label = "Google 계정으로 로그인"
            awaitText(label)
            verifyGoogleButton(label, "brand-my")
            shot("brand-my")
            ui.onNode(hasText(label) and hasClickAction()).performClick()
            cancelGooglePicker("brand-my-picker")
            awaitText(label)
            ui.onNodeWithText("로그아웃").assertDoesNotExist()
            check(auth.currentUser == null)
            assertEquals(before, firestoreRuleEvaluations())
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
                awaitText(preferredPrice("005380"))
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

    @Test fun signedOutHomeHeartReturnsToItsRankingRowAfterSheetCancel() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "homeSheet")
        val (auth, _) = isolatedFirebase()
        auth.signOut()
        val base = context.getString(R.string.account_stock_api)
        val first = URL("$base/stocks/rankings?sort=VOLUME&limit=3").openStream().bufferedReader().use {
            JSONObject(it.readText()).getJSONArray("items").getJSONObject(0).getJSONObject("stock")
        }
        val code = first.getString("stockCode")
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            awaitText("기업명 또는 종목코드 검색")
            val target = hasContentDescription("$code 관심 등록")
            ui.waitUntil(20000) {
                runCatching { ui.onNode(hasScrollToIndexAction()).performScrollToNode(target) }.isSuccess
            }
            val heart = ui.onAllNodes(target).onFirst()
            heart.assertIsOff().performClick()
            awaitText("계정을 선택하세요")
            ui.onNodeWithText("취소").performClick()
            heart.assertIsDisplayed().assertIsOff()
            ui.onNodeWithText("기업 상세").assertDoesNotExist()
        }
    }

    @Test fun sheetContinuationSignsIntoIsolatedFirebaseAndSavesOnlyTheTappedStock() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("searchQa") == "provider")
        val (auth, db) = isolatedFirebase()
        auth.signOut()
        val api = AccountStocks(context.getString(R.string.account_stock_api))
        val stocks = runBlocking { api.favorites(linkedSetOf("005380", "005930")) }
        val results = StockSearchState(items = stocks, total = stocks.size)
        var providerCalls = 0
        try {
            launchSearch("provider") { activity ->
                activity.onActivity { host ->
                    host.setContent {
                        StockTraceTheme {
                            Surface(color = StockTraceColors.page) {
                                AccountScreen(host, chooseGoogleAccount = { _, firebaseAuth ->
                                    providerCalls++
                                    withContext(Dispatchers.IO) {
                                        val login = firebaseAuth.createUserWithEmailAndPassword(
                                            "${UUID.randomUUID()}@example.test", UUID.randomUUID().toString())
                                        Tasks.await(login, 45, TimeUnit.SECONDS).user!!.uid
                                    }
                                }) { heart ->
                                    StockSearchScreen(results, {}, {}, {}, { error("The heart opened a detail page") }, onBack = {}, heart = heart)
                                }
                            }
                        }
                    }
                }
                favoriteHeart("005380", false).performClick()
                awaitText("계정을 선택하세요")
                assertEquals(0, providerCalls)
                ui.onNodeWithText("Google 계정으로 계속하기").performClick()
                favoriteHeart("005380", true)
                favoriteHeart("005930", false)
                ui.onNodeWithText("계정을 선택하세요").assertDoesNotExist()
                assertEquals(1, providerCalls)
                val saved = db.collection("users").document(auth.currentUser!!.uid).collection("favorites")
                val docs = Tasks.await(saved.get(Source.SERVER), 15, TimeUnit.SECONDS).documents
                assertEquals(listOf("005380"), docs.map { it.id })
                assertEquals("005380", docs.single().getString("stockCode"))
                val createdAt = requireNotNull(docs.single().getTimestamp("createdAt"))
                activity.recreate()
                awaitText("기업명 또는 종목코드 검색")
                favoriteTab()
                awaitText("현대차 005380")
                favoriteHeart("005380", true)
                val reread = Tasks.await(saved.get(Source.SERVER), 15, TimeUnit.SECONDS).documents.single()
                assertEquals(createdAt, reread.getTimestamp("createdAt"))
                shot("sheet-success")
            }
        } finally {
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
        val samples = linkedMapOf("000660" to "SK하이닉스", "005380" to "현대차", "035420" to "NAVER")
        val expected = mutableSetOf<String>()
        try {
            launchSearch("hearts") {
                assertEquals(emptySet<String>(), storedCodes())
                favoriteTab()
                awaitText("아직 관심 종목이 없어요")
                checkFavoritesTabIcon(true)
                shot("brand-nav-empty")
                ui.onNode(hasText("홈") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                awaitText("기업명 또는 종목코드 검색")
                checkFavoritesTabIcon(false)
                ui.onNodeWithText("기업명 또는 종목코드 검색").performClick()
                for ((code, name) in samples) {
                    input.performTextReplacement(name)
                    input.performImeAction()
                    awaitText(code)
                    input.performTextReplacement(code)
                    input.performImeAction()
                    awaitText(name)
                    val emptyHeart = favoriteHeart(code, false)
                    shot("empty-$code")
                    emptyHeart.performClick()
                    favoriteHeart(code, true)
                    checkFavoritesTabIcon(false)
                    ui.onNodeWithText("계정을 선택하세요").assertDoesNotExist()
                    ui.onNodeWithText("기업 상세").assertDoesNotExist()
                    shot("heart-$code")
                    expected += code
                    assertEquals(expected, storedCodes())
                }
                favoriteTab()
                for ((code, name) in samples) {
                    awaitText("$name $code")
                    favoriteHeart(code, true)
                }
                shot("favorites-three")
                checkFavoritesTabIcon(true)
                ui.onNode(hasText("마이") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                awaitText("로그아웃")
                checkFavoritesTabIcon(false)
                assertEquals(expected, storedCodes())
                favoriteTab()
                favoriteHeart("005380", true)
                ui.onNodeWithText("종목 찾아보기").performClick()
                input.performTextReplacement("005380")
                input.performImeAction()
                awaitText("현대차")
                favoriteHeart("005380", true).performClick()
                favoriteHeart("005380", false)
                ui.onNodeWithText("계정을 선택하세요").assertDoesNotExist()
                shot("heart-removed")
                expected -= "005380"
                assertEquals(expected, storedCodes())
                favoriteTab()
                awaitText("NAVER 035420")
                ui.onNodeWithText("현대차 005380").assertDoesNotExist()
                favoriteHeart("000660", true)
                favoriteHeart("035420", true)
                shot("favorites-two")
            }
        } finally {
            auth.signOut()
        }
    }
}
