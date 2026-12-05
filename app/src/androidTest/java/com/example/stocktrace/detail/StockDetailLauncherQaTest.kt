package com.example.stocktrace.detail

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.TimeUnit

class StockDetailLauncherQaTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val input get() = ui.onNode(hasSetTextAction())
    private val stocks = mapOf("005930" to "삼성전자", "000660" to "SK하이닉스", "005380" to "현대차")

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(20000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun expect(label: String) = waitFor(hasText(label, substring = true))
    private fun item(label: String) = ui.onAllNodesWithText(label, substring = true).onFirst()
    private fun control(mode: String) {
        val conn = URL("http://127.0.0.1:18769/qa/detail/$mode").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            assertEquals(200, conn.responseCode)
        } finally { conn.disconnect() }
    }
    private fun counts() = URL("http://127.0.0.1:18769/qa/counts").openStream().bufferedReader().use { JSONObject(it.readText()) }

    private fun enabled(mode: String) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("detailQa") == mode)
        check(context.getString(R.string.account_stock_api) == "http://127.0.0.1:18769/api/v1")
    }
    private fun launch(action: () -> Unit) {
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            expect("기업명 또는 종목코드 검색")
            action()
        }
    }
    private fun shot(name: String) {
        ui.waitForIdle()
        val automation = instrumentation.uiAutomation
        ui.waitUntil(5000) { automation.rootInActiveWindow?.packageName == context.packageName }
        automation.waitForIdle(500, 6000)
        File(context.filesDir, "detail-$name.png").outputStream().use {
            automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private fun search() { ui.onNodeWithText("기업명 또는 종목코드 검색").performClick() }
    private fun openResult(code: String, name: String = stocks.getValue(code)) {
        input.performTextReplacement(code)
        input.performImeAction()
        expect("검색 결과 1건")
        expect(name)
        ui.onNodeWithText(name).performClick()
        expect("종목코드")
    }
    private fun back() { ui.onNodeWithContentDescription("뒤로 가기").performClick() }
    private fun detailReady() { expect("임원·주요주주 거래 내역") }
    private fun scroll(label: String) {
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label, substring = true))
    }

    @Test fun defaultAndQuoteFrames() {
        enabled("frames")
        control("normal")
        launch {
            search()
            val frames = listOf(
                Triple("005930", "normal", "87-1080"), Triple("000660", "normal", "103-1590"),
                Triple("005380", "normal", "103-1639"), Triple("005380", "older", "106-1619"),
                Triple("005380", "missing", "106-1673"), Triple("005380", "close", "106-1727")
            )
            for ((code, mode, frame) in frames) {
                control(mode)
                openResult(code)
                detailReady()
                when (mode) {
                    "missing" -> expect("시세를 아직 받지 못했어요")
                    "older" -> {
                        expect("2026.11.19 종가 기준")
                        ui.onAllNodesWithText("지연 시세", substring=true).assertCountEquals(0)
                    }
                    "close" -> expect("2026.11.24 종가 기준")
                    else -> expect("2026.11.25 종가 기준")
                }
                shot(frame)
                scroll("국회의원")
                back()
                input.assertTextContains(code)
            }
        }
        control("normal")
    }

    @Test fun partialDataRetryAndSelectionStayIndependent() {
        enabled("partial")
        control("chart-error")
        launch {
            search()
            openResult("005930")
            expect("종가 차트를 불러오지 못했어요")
            expect("174,700원")
            expect("노태문")
            val before = counts()
            control("normal")
            ui.onNodeWithText("다시 시도").performClick()
            waitFor(hasContentDescription("4개 거래일", substring = true))
            val after = counts()
            val chartRequest = "/api/v1/stocks/005930/chart?days=7"
            assertEquals(before.getInt(chartRequest) + 1, after.getInt(chartRequest))
            assertEquals(before.getInt("/api/v1/stocks/005930"), after.getInt("/api/v1/stocks/005930"))
            for (reporter in listOf("노태문 · 임원", "양준철 · 임원")) {
                scroll(reporter)
                ui.onNodeWithText(reporter).performClick()
                expect("공시 접수일 2026-11-25")
                scroll(reporter)
                ui.onNodeWithText(reporter).assertIsSelected()
            }
            shot("selected-report")
            scroll("의원 목록 보기")
            item("의원 목록 보기").performClick()
            scroll("의원 가나다")
            expect("의원 가나다")
            shot("members")
            back()
            control("issuer-error")
            openResult("000660")
            expect("기업 공시를 불러오지 못했어요")
            waitFor(hasContentDescription("4개 거래일", substring = true))
            control("normal")
            ui.onNodeWithText("다시 시도").performClick()
            expect("이 기업에 등록된 공시가 없어요")
            scroll("신고한 의원이 없어요")
            back()
            control("partial-zero")
            openResult("000660")
            scroll("일부 자료 미확인")
            expect("확인된 본인 보유 신고가 없어요")
            shot("partial-zero")
            back()
            control("party-error")
            openResult("000660")
            scroll("국회의원 보유 자료를 불러오지 못했어요")
            ui.onAllNodesWithText("신고한 의원이 없어요", substring = true).assertCountEquals(0)
            control("normal")
            scroll("다시 시도")
            item("다시 시도").performClick()
            scroll("국회의원 정당별 보유 현황")
            expect("신고한 의원이 없어요")
            scroll("신고한 의원이 없어요")
        }
    }

    @Test fun liveQuotesAndTradingDatesMatchApi() {
        enabled("live")
        fun json(path: String) = URL(context.getString(R.string.account_stock_api)+path)
            .openStream().bufferedReader().use { JSONObject(it.readText()) }
        fun price(value: Long) = java.text.NumberFormat.getIntegerInstance(java.util.Locale.KOREA).format(value)+"원"
        launch {
            search()
            for (code in listOf("005930","005380","000660")) {
                val quote = json("/stocks/$code").getJSONObject("quote")
                val points = json("/stocks/$code/chart?days=7").getJSONArray("points")
                openResult(code)
                expect(price(quote.getLong("priceKrw")))
                expect(quote.getString("tradingDate").replace('-', '.') + " 종가 기준")
                val chart = ui.onNodeWithContentDescription("${points.length()}개 거래일", substring=true)
                waitFor(hasContentDescription("${points.length()}개 거래일", substring=true))
                for (idx in points.length()-1 downTo 0) {
                    val point = points.getJSONObject(idx)
                    val date = point.getString("date")
                    while (chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription].substringBefore(",") > date) {
                        val previous = chart.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "이전 거래일" }
                        ui.runOnIdle { check(previous.action()) }
                    }
                    chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,
                        "$date, " + price(point.getLong("priceKrw"))))
                    if (idx == points.length()-2) shot("live-$code")
                }
                val edition = json("/assembly/years").getJSONArray("items").getJSONObject(0)
                val year = edition.getInt("year")
                val holding = try { json("/assembly/stocks/$code/parties?year=$year") }
                    catch (_: java.io.FileNotFoundException) { null }
                scroll("기준일 " + edition.getString("referenceDate"))
                val count = holding?.optInt("holderCount", -1) ?: -1
                if (holding?.optString("coverage") == "PARTIAL") scroll("일부 자료 미확인")
                when {
                    holding == null -> scroll("이 종목의 보유 신고가 없어요")
                    count > 0 -> {
                        scroll("본인 보유 의원 ${count}명")
                        scroll("의원 목록 보기")
                        item("의원 목록 보기").performClick()
                        scroll("${count}명 명단")
                    }
                    count < 0 || holding.getString("coverage") == "UNAVAILABLE" -> scroll("보유 자료를 확인할 수 없어요")
                    holding.getString("coverage") == "COMPLETE" -> scroll("신고한 의원이 없어요")
                    else -> scroll("확인된 본인 보유 신고가 없어요")
                }
                shot("live-holdings-$code")
                back()
                input.assertTextContains(code)
            }
        }
    }

    @Test fun narrowTypePreservesHeartAndChartSelection() {
        enabled("large")
        control("normal")
        launch {
            search()
            openResult("000660")
            val heart = hasContentDescription("000660 관심 ", substring = true)
            waitFor(heart)
            val h = ui.onNode(heart).assertIsDisplayed().getUnclippedBoundsInRoot()
            check((h.right-h.left).value >= 48 && (h.bottom-h.top).value >= 48 && h.right.value <= 320)
            expect("218,000원")
            scroll("거래일별 종가")
            val chart = ui.onNodeWithContentDescription("4개 거래일",substring=true)
            chart.performTouchInput { click(androidx.compose.ui.geometry.Offset(1f,center.y)) }
            chart.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2026-11-03, 216,500원"))
            shot("large-chart")
            scroll("국회의원")
            scroll("신고한 의원이 없어요")
            shot("large-bottom")
            back()
            input.assertTextContains("000660")
        }
    }

    @Test fun livePreferredShareKeepsPriceAndChartDuringIssuerOutage() {
        enabled("preferred")
        val endpoint = context.getString(R.string.account_stock_api)
        val issuer = URL(endpoint+"/disclosures?stockCode=005935&limit=20").openConnection() as HttpURLConnection
        val status = try { issuer.responseCode } finally { issuer.disconnect() }
        assumeTrue("This live condition requires the issuer endpoint to return 503", status == 503)
        fun get(path: String) = URL(endpoint+path).openStream().bufferedReader().use { JSONObject(it.readText()) }
        val stock = get("/stocks/005935")
        val quote = stock.getJSONObject("quote")
        val price = java.text.NumberFormat.getIntegerInstance(java.util.Locale.KOREA).format(quote.getLong("priceKrw"))
        val points = get("/stocks/005935/chart?days=7").getJSONArray("points").length()
        launch {
            search()
            openResult("005935", stock.getString("stockName"))
            expect(price+"원")
            expect(quote.getString("tradingDate").replace('-', '.') + " 종가 기준")
            waitFor(hasContentDescription("${points}개 거래일", substring=true))
            expect("기업 공시를 불러오지 못했어요")
            ui.onAllNodesWithText("이 기업에 등록된 공시가 없어요.").assertCountEquals(0)
            shot("live-preferred")
            back()
            input.assertTextContains("005935")
        }
    }

    @Test fun largeTypeTradeRowKeepsWholePriceAndRestoresSearch() {
        enabled("largeReport")
        control("normal")
        launch {
            search()
            openResult("005930")
            scroll("거래 더 보기")
            ui.onNodeWithText("거래 더 보기").performClick()
            scroll("보통주 · 장내매수 3,045주")
            val bounds = ui.onAllNodesWithText("주당 230,000원", useUnmergedTree=true).onLast()
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            check(bounds.left.value >= 0 && bounds.right.value <= 320)
            scroll("보통주 · 장내매도 -1,250주")
            ui.onAllNodesWithText("주당 270,000원", useUnmergedTree=true).onLast().assertIsDisplayed()
            shot("large-report")
            back()
            input.assertTextContains("005930")
        }
    }

    @Test fun sixInsiderRankFramesKeepTheirPeriodAndSide() {
        enabled("ranks")
        control("ranks")
        launch {
            val frameIds = listOf("131-6638", "131-6714", "131-6790", "131-6839", "131-6888", "131-6937")
            for ((i, code) in stocks.keys.withIndex()) {
                for ((j, side) in listOf("BUY", "SELL").withIndex()) {
                    val sideLabel = if (side == "BUY") "매수액 순" else "매도액 순"
                    ui.onNodeWithText(sideLabel).performClick()
                    expect(stocks.getValue(code))
                    val name = ui.onAllNodesWithText(stocks.getValue(code)).onFirst()
                    name.performClick()
                    scroll(if (code == "005930") "공시 2건" else "이 기업에 등록된 공시가 없어요")
                    if (code == "005930") {
                        scroll("거래 더 보기")
                        ui.onNodeWithText("거래 더 보기").performClick()
                        scroll("보통주 · 장내매도 -1,250주")
                    }
                    scroll("순위에 반영된 거래")
                    expect(if (side == "BUY") "장내매수" else "장내매도")
                    scroll("거래 금액")
                    shot(frameIds[i*2+j])
                    val requests = counts().keys().asSequence()
                    check(requests.any { it.startsWith("/api/v1/insider-trades?") &&
                        it.contains("stockCode=$code") && it.contains("to=2026-11-25") &&
                        it.contains("days=30") && it.contains("tradeType=$side") && it.contains("RANKED_EXECUTIVES") })
                    back()
                    ui.onNodeWithText(sideLabel).assertIsSelected()
                }
            }
        }
    }

    @Test fun homeFullListUsesIssuerReportsAndRestoresSortOnSystemBack() {
        enabled("full")
        control("normal")
        launch {
            scroll("전체 보기")
            ui.onNodeWithText("전체 보기").performClick()
            expect("전체 추적 종목")
            ui.onNodeWithText("급하락").performClick()
            expect("SK하이닉스")
            val prior = counts()
            ui.onNodeWithText("SK하이닉스").performClick()
            expect("이 기업에 등록된 공시가 없어요")
            val now = counts()
            val reportPath = "/api/v1/disclosures?stockCode=000660&limit=20"
            assertEquals(prior.optInt(reportPath)+1, now.getInt(reportPath))
            check(instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            expect("전체 추적 종목")
            ui.onNodeWithText("급하락").assertIsSelected()
        }
    }

    private fun isolatedFirebase(): Pair<FirebaseAuth, FirebaseFirestore> {
        check(FirebaseApp.getApps(context).none { it.name == FirebaseApp.DEFAULT_APP_NAME })
        val app = FirebaseApp.initializeApp(context, FirebaseOptions.Builder().setProjectId("demo-stocktrace")
            .setApplicationId("1:123456:android:demo").setApiKey("emulator-only-key").build())
        return FirebaseAuth.getInstance(app).apply { useEmulator("127.0.0.1", 19099) } to
            FirebaseFirestore.getInstance(app).apply { useEmulator("127.0.0.1", 18781) }
    }

    @Test fun favoriteTabReturnAndOnlyOneViewPerSuccessfulEntry() {
        enabled("hearts")
        val (auth, db) = isolatedFirebase()
        val uid = Tasks.await(auth.createUserWithEmailAndPassword("${UUID.randomUUID()}@example.test",
            UUID.randomUUID().toString()), 40, TimeUnit.SECONDS).user!!.uid
        val saved = db.collection("users").document(uid).collection("favorites")
        fun stored() = Tasks.await(saved.get(Source.SERVER), 15, TimeUnit.SECONDS).documents.map { it.id }
        fun heart(selected: Boolean) = ui.onNodeWithContentDescription("005930 관심 " + if (selected) "해제" else "등록")
        fun ready(selected: Boolean) {
            ui.waitUntil(15000) { runCatching { heart(selected).assertIsEnabled() }.isSuccess }
            if (selected) heart(true).assertIsOn() else heart(false).assertIsOff()
            ui.waitUntil(5000) {
                val pixels = heart(selected).captureToImage().toPixelMap()
                pixels[pixels.width/2,pixels.height/2].toArgb() == (if (selected) 0xFFE34864 else 0xFFFFFFFF).toInt()
            }
        }
        control("normal")
        val previous = counts().optInt("view:005930")
        try {
            launch {
                search()
                check(counts().optInt("view:005930") == previous)
                control("chart-error")
                openResult("005930")
                detailReady()
                expect("종가 차트를 불러오지 못했어요")
                control("normal")
                ui.onNodeWithText("다시 시도").performClick()
                waitFor(hasContentDescription("4개 거래일", substring=true))
                assertEquals(previous+1, counts().optInt("view:005930"))
                ready(false)
                heart(false).performClick()
                ready(true)
                assertEquals(listOf("005930"), stored())
                shot("heart-selected")
                assertEquals(previous+1, counts().optInt("view:005930"))
                back()
                input.assertTextContains("005930")
                ui.onNode(hasText("관심 종목") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                expect("삼성전자 005930")
                item("삼성전자 005930").performClick()
                scroll("직전 보고 대비 보유량 변화")
                scroll("거래 더 보기")
                ui.onNodeWithText("거래 더 보기").performClick()
                scroll("보통주 · 장내매수 3,045주")
                scroll("보통주 · 장내매도 -1,250주")
                scroll("순위에 반영된 거래")
                ui.onNodeWithText("장내매수").assertIsSelected()
                ui.onNodeWithText("장내매도").performClick()
                ui.onNodeWithText("장내매도").assertIsSelected()
                scroll("양준철 · 장내매도")
                expect("접수일 2026-10-27 ~ 2026-11-25")
                back()
                expect("삼성전자 005930")
                assertEquals(listOf("005930"), stored())
                assertEquals(previous+2, counts().optInt("view:005930"))
                item("삼성전자 005930").performClick()
                ready(true)
                heart(true).performClick()
                ready(false)
                assertEquals(emptyList<String>(), stored())
                assertEquals(previous+3, counts().optInt("view:005930"))
                shot("heart-cleared")
                back()
                expect("아직 관심 종목이 없어요")
            }
        } finally { auth.signOut() }
    }

    @Test fun signedOutDetailHeartReturnsFromGoogleWithoutViewOrSave() {
        enabled("chooser")
        val (auth, _) = isolatedFirebase()
        auth.signOut()
        control("normal")
        val previous = counts().optInt("view:000660")
        launch {
            search()
            openResult("000660")
            val heart = ui.onNodeWithContentDescription("000660 관심 등록")
            heart.assertIsEnabled().assertIsOff().performClick()
            expect("계정을 선택하세요")
            ui.onNodeWithText("Google 계정으로 계속하기").performClick()
            val automation = instrumentation.uiAutomation
            val height = context.resources.displayMetrics.heightPixels
            val titleBounds = Rect()
            ui.waitUntil(45000) {
                val root = automation.rootInActiveWindow
                val title = root?.findAccessibilityNodeInfosByText("Choose an account")?.firstOrNull()
                title?.getBoundsInScreen(titleBounds)
                root?.packageName == "com.google.android.gms" && title != null &&
                    title.isVisibleToUser && titleBounds.centerY() in 1 until height * 9 / 10
            }
            automation.waitForIdle(800, 8000)
            File(context.filesDir, "detail-google.png").outputStream().use {
                automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            // Dismiss the Google sheet by tapping its backdrop, as a user can on the device.
            automation.executeShellCommand("input tap ${titleBounds.centerX()} ${titleBounds.top / 3}").close()
            var nextBack = SystemClock.elapsedRealtime() + 6000
            ui.waitUntil(45000) {
                val front = automation.rootInActiveWindow?.packageName?.toString()
                if (SystemClock.elapsedRealtime() >= nextBack &&
                    front in setOf("com.android.credentialmanager", "com.google.android.gms")) {
                    automation.executeShellCommand("input keyevent KEYCODE_BACK").close()
                    nextBack = SystemClock.elapsedRealtime() + 5000
                }
                front == context.packageName
            }
            detailReady()
            heart.assertIsEnabled().assertIsOff()
            check(auth.currentUser == null)
            assertEquals(previous, counts().optInt("view:000660"))
            shot("google-cancel")
            back()
            input.assertTextContains("000660")
        }
    }
}
