package com.example.stocktrace.tracking

import android.graphics.Bitmap
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

class TrackingLauncherQaTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val mode get() = InstrumentationRegistry.getArguments().getString("trackingQa")
    private val base get() = context.getString(R.string.account_stock_api)
    private val list get() = ui.onNode(hasScrollToIndexAction())
    private val options = linkedMapOf("ALL" to "전체", "BUY" to "장내매수", "SELL" to "장내매도",
        "INCREASE" to "보유량 증가", "DECREASE" to "보유량 감소")

    private fun fetch(url: String, method: String = "GET"): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 10000
            c.readTimeout = 60000
            assertEquals(url, 200, c.responseCode)
            return JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    private fun fixture(which: String) {
        val root = base.removeSuffix("/api/v1")
        assertEquals("tracking-qa", fetch(root + "/_qa").getString("fixture"))
        assertEquals(which, fetch(root + "/_qa/" + which, "POST").getString("mode"))
    }

    private fun grouped(n: Long) = NumberFormat.getIntegerInstance(Locale.KOREA).format(n)
    private fun launch(block: () -> Unit) {
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            ui.onNode(hasText("주식 추적") and isSelectable()).performClick()
            block()
        }
    }

    private fun option(label: String) = hasText(label) and isSelectable()
    private fun at(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        list.performScrollToNode(matcher)
        return ui.onNode(matcher)
    }
    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(30000) {
            runCatching { list.performScrollToNode(matcher); ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
        }
    }
    private fun choose(label: String) { at(option(label)).performClick() }
    private fun selectDays(days: Int) { choose("${days}일"); ui.onNode(option("${days}일")).assertIsSelected() }
    private fun capture(tag: String) {
        ui.waitForIdle()
        if (mode != "disclosure-progress") instrumentation.uiAutomation.waitForIdle(350, 4000)
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(context.filesDir,"tracking-${mode}-$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        } finally { bitmap.recycle() }
    }

    private fun card(row: JSONObject, reports: Boolean): SemanticsMatcher {
        val receipt = row.getString("receiptNo")
        return hasTestTag("tracking-card-" + receipt + if (reports) "" else "/" + row.getInt("rowNo"))
    }

    @Test fun allReportsOpensOnFirstTapAndRestoresBothLists() {
        assumeTrue(mode == "reports")
        val origins = listOf(7 to "전체", 30 to "전체", 90 to "전체", 30 to "장내매수", 7 to "보유량 감소")
        val cta = hasText("건 보기", substring = true) and hasClickAction()
        val back = { instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK) }
        launch {
            for ((days, origin) in origins) {
                selectDays(days)
                choose(origin)
                val summary = fetch("$base/disclosures?days=$days&period=LATEST_COMPLETE&limit=1")
                val period = summary.getJSONObject("period")
                val anchor = period.getString("to")
                val total = grouped(summary.getJSONObject("counts").getLong("total")) + "건"
                val resource = "$base/disclosures?days=$days&to=$anchor&direction=ALL&limit=20"
                val first = fetch(resource)
                val row = first.getJSONArray("items").getJSONObject(0)
                val retained = if (origin == "장내매수" || origin == "보유량 감소") {
                    val reportOrigin = origin == "보유량 감소"
                    val path = if (reportOrigin) "disclosures?direction=DECREASE" else "insider-trades?tradeType=BUY"
                    val url = "$base/$path&days=$days&to=$anchor&limit=20"
                    val originPage = fetch(url)
                    val next = fetch(url + "&cursor=" + originPage.getString("nextCursor"))
                    val expected = card(next.getJSONArray("items").getJSONObject(0), reportOrigin)
                    waitFor(card(originPage.getJSONArray("items").getJSONObject(0), reportOrigin))
                    at(hasText("더 보기") and hasClickAction()).performClick()
                    waitFor(expected)
                    expected
                } else null
                waitFor(cta)
                at(cta).assert(hasText(total, substring = true))
                val buttonBounds = ui.onNode(cta).getUnclippedBoundsInRoot()
                ui.onNode(cta).performClick()
                ui.waitForIdle()
                ui.onNodeWithText("전체 공시").assertIsDisplayed()
                val firstCard = card(row, true)
                waitFor(firstCard)
                at(firstCard).assert(hasText(row.getString("companyName"), substring = true))
                list.performScrollToIndex(0)
                ui.onNodeWithText("공시 보고서 " + total).assertIsDisplayed()
                ui.onNodeWithText("마지막 완결 ${days}일").assertIsDisplayed()
                ui.onNodeWithText(period.getString("from").replace('-', '.') + " – " + anchor.replace('-', '.'), substring = true).assertIsDisplayed()
                capture("$days-$origin-first")
                val second = fetch(resource + "&cursor=" + first.getString("nextCursor"))
                at(hasText("더 보기") and hasClickAction()).performClick()
                val secondRow = second.getJSONArray("items").getJSONObject(0)
                val secondCard = card(secondRow, true)
                waitFor(secondCard)
                val reportBounds = at(secondCard).getUnclippedBoundsInRoot()
                ui.onNode(secondCard).performClick()
                ui.onNodeWithText("공시 상세").assertIsDisplayed()
                waitFor(hasText(secondRow.getString("receiptNo")))
                back()
                ui.onNodeWithText("전체 공시").assertIsDisplayed()
                ui.onNode(secondCard).assertIsDisplayed()
                assertEquals(reportBounds, ui.onNode(secondCard).getUnclippedBoundsInRoot())
                if (days == 30 && origin == "장내매수") capture("page-two-return")
                back()
                ui.onNode(cta).assertIsDisplayed()
                assertEquals(buttonBounds, ui.onNode(cta).getUnclippedBoundsInRoot())
                at(option(origin)).assertIsSelected()
                at(option("${days}일")).assertIsSelected()
                if (retained != null) at(retained).assertIsDisplayed()
                at(cta).performClick()
                ui.onNodeWithText("전체 공시").assertIsDisplayed()
                ui.waitUntil(15000) { ui.onAllNodes(firstCard).fetchSemanticsNodes().isNotEmpty() }
                ui.onNode(firstCard).assertIsDisplayed()
                back()
            }
        }
    }

    @Test fun everyFigmaOriginOpensTheFullReportList() {
        assumeTrue(mode == "report-figma")
        fixture("figma")
        launch {
            for (days in listOf(7,30,90)) {
                selectDays(days)
                val total = if (days == 7) 2 else 3
                for ((key, label) in options) {
                    choose(label)
                    val button = hasText("전체 공시 ${total}건 보기")
                    waitFor(button)
                    at(button).performClick()
                    ui.onNodeWithText("전체 공시").assertIsDisplayed()
                    ui.onNodeWithText("공시 보고서 ${total}건").assertIsDisplayed()
                    val first = hasTestTag("tracking-card-20260731002365")
                    waitFor(first)
                    at(first).assert(hasText("3,045주 증가"))
                    at(hasTestTag("tracking-card-20260729002298")).assert(hasText("1,250주 감소"))
                    if (days != 7) at(hasTestTag("tracking-card-20260712000001")).assert(hasText("500주 증가"))
                    list.performScrollToIndex(0)
                    if (key == "ALL") capture("$days-first")
                    ui.onNodeWithContentDescription("뒤로가기").performClick()
                    at(option(label)).assertIsSelected()
                }
            }
        }
    }

    @Test fun allReportsDistinguishesEmptyFromFailureAndRetriesTheSamePage() {
        assumeTrue(mode == "report-states")
        fixture("zero")
        launch {
            val back = { ui.onNodeWithContentDescription("뒤로가기").performClick() }
            waitFor(hasText("전체 공시 0건 보기"))
            at(hasText("전체 공시 0건 보기")).performClick()
            waitFor(hasText("이 기간에 해당하는 공시가 없어요."))
            back()
            fixture("figma")
            selectDays(7)
            waitFor(hasText("전체 공시 2건 보기"))
            fixture("reports-error")
            at(hasText("전체 공시 2건 보기")).performClick()
            waitFor(hasText("목록 다시 시도"))
            ui.onNodeWithText("이 기간에 해당하는 공시가 없어요.").assertDoesNotExist()
            fixture("figma")
            at(hasText("목록 다시 시도")).performClick()
            val first = hasTestTag("tracking-card-20260731002365")
            waitFor(first)
            back()
            fixture("pages")
            selectDays(30)
            waitFor(hasText("전체 공시 27건 보기"))
            at(hasText("전체 공시 27건 보기")).performClick()
            waitFor(first)
            fixture("append-error")
            at(hasText("더 보기") and hasClickAction()).performClick()
            visible("다시 불러오기")
            ui.onNode(first).assertDoesNotExist()
            fixture("pages")
            ui.onNodeWithText("다시 불러오기").performClick()
            waitFor(hasTestTag("tracking-card-20260712000001"))
            back()
            at(option("30일")).assertIsSelected()
            at(hasText("전체 공시 27건 보기")).performClick()
            waitFor(first)
            fixture("expired")
            at(hasText("더 보기") and hasClickAction()).performClick()
            visible("목록의 기준이 바뀌었어요. 첫 페이지부터 다시 확인해 주세요.")
            fixture("pages")
            ui.onNodeWithText("다시 불러오기").performClick()
            visible("전체 공시")
            ui.waitUntil(12000) { ui.onNode(first).isDisplayed() }
            val history=fetch(base.removeSuffix("/api/v1")+"/_qa").getJSONArray("requests")
            val last=(0 until history.length()).map { history.getJSONObject(it) }
                .filter { it.getString("path").contains("direction=ALL") }.takeLast(2)
            assertEquals(listOf(410,200),last.map { it.getInt("http") })
            assertTrue(last[0].getString("path").contains("cursor="))
            assertFalse(last[1].getString("path").contains("cursor="))
            capture("expired-first")
            back()
            at(option("30일")).assertIsSelected()
        }
    }

    @Test fun periodsAndFiltersMatchTheirPublicResponses() {
        assumeTrue(mode in setOf("figma", "live", "narrow"))
        if (mode != "live") fixture("figma")
        launch {
            ui.onNode(option("30일")).assertIsSelected()
            val periods = if (mode == "narrow") listOf(30) else listOf(7,30,90)
            for (days in periods) {
                selectDays(days)
                val summary = fetch("$base/disclosures?days=$days&period=LATEST_COMPLETE&direction=ALL&limit=1")
                val period = summary.getJSONObject("period")
                val end = period.getString("to")
                val counts = summary.getJSONObject("counts")
                val filters = if (mode=="narrow") listOf("INCREASE","BUY") else options.keys.toList()
                for (key in filters) {
                    val label = options.getValue(key)
                    choose(label)
                    val reports = key == "INCREASE" || key == "DECREASE"
                    val url = if (reports) "disclosures?direction=$key" else "insider-trades?tradeType=$key"
                    val page = fetch("$base/$url&days=$days&to=$end&limit=20")
                    assertEquals(period.getString("from"), page.getJSONObject("period").getString("from"))
                    assertEquals(end, page.getJSONObject("period").getString("to"))
                    val rows = page.getJSONArray("items")
                    val totalLabel = "전체 공시 " + grouped(counts.getLong("total")) + "건 보기"
                    waitFor(hasText(totalLabel))
                    val dottedEnd = end.replace('-', '.')
                    at(hasText("마지막 완결 ${days}일 · $dottedEnd 기준")).assertIsDisplayed()
                    at(hasText(period.getString("from").replace('-', '.') + " – " + dottedEnd)).assertIsDisplayed()
                    for ((field,text) in listOf("increase" to "보유량 증가","decrease" to "보유량 감소")) {
                        at(option(text)).assert(hasText(grouped(counts.getLong(field)) + "건"))
                    }
                    if (rows.length()==0) {
                        waitFor(hasText(if(reports) "이 기간에 해당하는 공시가 없어요." else "이 기간에 해당하는 거래가 없어요."))
                    } else {
                        val row = rows.getJSONObject(0)
                        val target = card(row,reports)
                        waitFor(target)
                        val item = at(target)
                        item.assert(hasText(row.getString("companyName"),substring=true))
                        item.assert(hasText(row.getString("filedOn").replace('-','.'),substring=true))
                        val k = if(reports) "holdingDeltaShares" else "deltaShares"
                        if (!row.isNull(k)) {
                            val qty = row.getLong(k)
                            val shares = when {
                                reports && qty > 0 -> "+" + grouped(qty)
                                !reports && row.optString("tradeType") in setOf("BUY", "SELL") -> grouped(kotlin.math.abs(qty))
                                else -> grouped(qty)
                            }
                            item.assert(hasText(shares + "주"))
                        }
                    }
                    at(option(label)).assertIsSelected()
                    list.performScrollToIndex(0)
                    capture("$days-$key")
                    if (mode == "narrow" && rows.length() > 0) {
                        val bounds = at(card(rows.getJSONObject(0), reports)).getUnclippedBoundsInRoot()
                        assertTrue("320dp 화면 안의 카드: $bounds", bounds.left >= 0.dp && bounds.right <= 320.dp)
                        capture("$days-$key-card")
                    }
                }
            }
        }
    }

    @Test fun changingPeriodsKeepsEachSelectedFilterAcrossAllSixRoutes() {
        assumeTrue(mode == "period-routes")
        fixture("figma")
        launch {
            selectDays(7)
            for (label in options.values) {
                choose(label)
                for (days in listOf(30, 90, 7, 90, 30, 7)) {
                    selectDays(days)
                    waitFor(hasText("마지막 완결 ${days}일 · 2026.07.31 기준"))
                    at(option(label)).assertIsSelected()
                    val title = if (label == "보유량 증가" || label == "보유량 감소") "$label 공시" else "거래 내역"
                    at(hasText(title)).assertIsDisplayed()
                }
            }
        }
    }

    @Test fun selectedTrackingTabLeavesInitialAndAppendErrorsAtTheFirstPage() {
        assumeTrue(mode == "reset-errors")
        val tab = hasText("주식 추적") and isSelectable()
        val first = hasTestTag("tracking-card-20260731002365/1")
        val more = hasText("더 보기") and hasClickAction()
        fun resetFromError(stage: String) {
            visible("다시 불러오기")
            capture("$stage-error")
            fixture("pages")
            ui.onNode(tab).performClick()
            visible("전체 공시 27건 보기")
            ui.onNode(option("30일")).assertIsSelected()
            ui.onNode(option("전체")).assertIsSelected()
            ui.waitUntil(15000) { ui.onAllNodes(first).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 } }
            ui.onNode(first).assertIsDisplayed()
            val history = fetch(base.removeSuffix("/api/v1") + "/_qa").getJSONArray("requests")
            val requests = (0 until history.length()).map { history.getJSONObject(it) }
            val recovery = requests.drop(requests.indexOfLast { it.getInt("http") == 503 } + 1)
            assertTrue(recovery.any { it.getString("path").contains("tradeType=ALL") })
            assertTrue(recovery.all { it.getInt("http") == 200 && it.getString("path").contains("days=30") && !it.getString("path").contains("cursor=") })
            capture("$stage-restored")
        }
        fixture("unavailable")
        launch {
            resetFromError("initial")
            waitFor(more)
            fixture("append-error")
            at(more).performClick()
            resetFromError("append")
        }
    }

    @Test fun emptyMissingFailureAndRetry() {
        assumeTrue(mode=="states")
        fixture("zero")
        launch {
            waitFor(hasText("이 기간에 해당하는 거래가 없어요."))
            at(hasText("전체 공시 0건 보기")).assertIsDisplayed()
            capture("empty")
            fixture("missing")
            selectDays(7)
            waitFor(hasText("수량 미확인",substring=true))
            capture("missing")
            fixture("list-error")
            choose("장내매도")
            waitFor(hasText("목록 다시 시도"))
            at(hasText("전체 공시 2건 보기")).assertIsDisplayed()
            capture("list-error")
            fixture("figma")
            at(hasText("목록 다시 시도")).performClick()
            waitFor(hasTestTag("tracking-card-20260729002298/1"))
            at(option("장내매도")).assertIsSelected()
            capture("retry")
            fixture("summary-error")
            selectDays(90)
            waitFor(hasText("요약 다시 시도"))
            waitFor(hasTestTag("tracking-card-20260729002298/1"))
            fixture("figma")
            at(hasText("요약 다시 시도")).performClick()
            waitFor(hasText("전체 공시 3건 보기"))
            fixture("unavailable")
            selectDays(30)
            visible("다시 불러오기")
            visible("공시를 불러오지 못했어요")
            ui.onAllNodes(hasText("다시 불러오기") and hasClickAction()).assertCountEquals(1)
            ui.onNodeWithText("요약 다시 시도").assertDoesNotExist()
            ui.onNodeWithText("목록 다시 시도").assertDoesNotExist()
            ui.onNodeWithText("전체 공시 0건 보기").assertDoesNotExist()
            capture("no-complete-window")
            fixture("figma")
            ui.onNodeWithText("다시 불러오기").performClick()
            waitFor(hasText("전체 공시 3건 보기"))
            waitFor(hasTestTag("tracking-card-20260729002298/1"))
            at(option("30일")).assertIsSelected()
            at(option("장내매도")).assertIsSelected()
            val log=fetch(base.removeSuffix("/api/v1")+"/_qa").getJSONArray("requests")
            val requests=(0 until log.length()).map { log.getJSONObject(it) }
            val afterFailure=requests.drop(requests.indexOfLast { it.getInt("http")==503 }+1)
            assertEquals(2,afterFailure.size)
            assertTrue(afterFailure.first().getString("path").contains("period=LATEST_COMPLETE"))
            assertTrue(afterFailure.last().getString("path").contains("tradeType=SELL"))
            assertTrue(afterFailure.last().getString("path").contains("to=2026-07-31"))
            assertTrue(afterFailure.all { it.getInt("http")==200 && it.getString("path").contains("days=30") })
        }
    }

    private fun visible(text: String): SemanticsNodeInteraction {
        ui.waitUntil(18000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 } }
        return ui.onNodeWithText(text).assertIsDisplayed()
    }

    @Test fun delayedFirstLookupAndExpiredPageHaveDifferentRecovery() {
        assumeTrue(mode == "disclosure-progress")
        fixture("first-delay")
        launch {
            val loading=hasText("공시를 불러오고 있어요.")
            waitFor(loading)
            capture("initial")
            ui.mainClock.advanceTimeBy(5_100)
            visible("공시를 불러오는 데 시간이 걸리고 있어요.")
            capture("delayed")
            val more=hasText("더 보기") and hasClickAction()
            waitFor(more)
            capture("more")
            fixture("append-delay")
            at(more).performClick()
            waitFor(hasText("다음 공시를 불러오는 중이에요."))
            capture("appending")
            waitFor(hasText("마지막 페이지예요."))
            capture("complete")
            fixture("pages")
            selectDays(7)
            choose("보유량 감소")
            waitFor(more)
            fixture("expired")
            at(more).performClick()
            visible("다시 불러오기")
            visible("목록의 기준이 바뀌었어요. 첫 페이지부터 다시 확인해 주세요.")
            capture("expired")
            fixture("pages")
            ui.onNodeWithText("다시 불러오기").performClick()
            waitFor(hasTestTag("tracking-card-20260729002298"))
            val history = fetch(base.removeSuffix("/api/v1")+"/_qa").getJSONArray("requests")
            val tail=(0 until history.length()).map { history.getJSONObject(it) }
                .filter { it.getString("path").contains("direction=DECREASE") }.takeLast(2)
            assertEquals(listOf(410,200),tail.map { it.getInt("http") })
            assertTrue(tail.first().getString("path").contains("cursor="))
            assertFalse(tail.last().getString("path").contains("cursor="))
            at(option("보유량 감소")).assertIsSelected()
            capture("expired-first")
        }
    }

    @Test fun appendFailurePreservesTheVisibleReceiptAndRetriesOnlyItsCursor() {
        assumeTrue(mode in setOf("disclosure-failure","report-failure"))
        fixture("pages")
        val allReports = mode=="report-failure"
        val direction = if(allReports) "ALL" else "DECREASE"
        val days = if(allReports) 30 else 7
        val resource = "$base/disclosures?days=$days&to=2026-07-31&direction=$direction&limit=20"
        val first = fetch(resource)
        val firstRows = first.getJSONArray("items")
        val lastFirst = card(firstRows.getJSONObject(firstRows.length()-1),true)
        val more = hasText("더 보기") and hasClickAction()
        launch {
            selectDays(days)
            if(allReports) {
                val entry = hasText("전체 공시 27건 보기")
                waitFor(entry)
                at(entry).performClick()
            } else {
                waitFor(option("보유량 감소"))
                choose("보유량 감소")
            }
            waitFor(card(firstRows.getJSONObject(0),true))
            at(more)
            val anchor=ui.onNode(lastFirst).assertIsDisplayed().getUnclippedBoundsInRoot()
            capture("before-more")
            fixture("append-error")
            ui.onNode(more).performClick()
            visible("다시 불러오기")
            ui.onNode(lastFirst).assertDoesNotExist()
            capture("full-error")
            ui.onNodeWithText("다시 불러오기").performClick()
            visible("다시 불러오기")
            ui.onNode(lastFirst).assertDoesNotExist()
            fixture("append-delay")
            ui.onNodeWithText("다시 불러오기").performClick()
            ui.waitUntil(16000) { ui.onAllNodes(lastFirst).fetchSemanticsNodes().isNotEmpty() }
            ui.onNode(lastFirst).assertIsDisplayed()
            assertEquals(anchor,ui.onNode(lastFirst).getUnclippedBoundsInRoot())
            capture("restored")
            val history=fetch(base.removeSuffix("/api/v1") + "/_qa").getJSONArray("requests")
            val resumed=(0 until history.length()).map { history.getJSONObject(it) }.filter {
                val path=it.getString("path")
                path.contains("cursor=20") && path.contains("direction=$direction") && path.contains("days=$days&")
            }.takeLast(3)
            assertEquals(listOf(503,503,200),resumed.map { it.getInt("http") })
            assertEquals(1,resumed.map { it.getString("path") }.distinct().size)
            fixture("pages")
            val second=fetch(resource+"&cursor=20").getJSONArray("items")
            val receipts=mutableSetOf<String>()
            for(batch in listOf(firstRows,second)) for(i in 0 until batch.length()) {
                val row=batch.getJSONObject(i)
                assertTrue(receipts.add(row.getString("receiptNo")))
                at(card(row,true)).assertIsDisplayed()
            }
            at(hasText("마지막 페이지예요.")).assertIsDisplayed()
            if(allReports) {
                ui.onNodeWithContentDescription("뒤로가기").performClick()
                at(option("전체")).assertIsSelected()
            } else {
                at(option("보유량 감소")).assertIsSelected()
            }
            at(option("${days}일")).assertIsSelected()
            File(context.filesDir,"tracking-${mode}-proof.json").writeText(JSONObject()
                .put("anchorReceipt",firstRows.getJSONObject(firstRows.length()-1).getString("receiptNo"))
                .put("anchorBounds",anchor.toString()).put("uniqueReceiptCards",receipts.size)
                .put("retries",org.json.JSONArray(resumed)).toString(2))
        }
    }

    @Test fun pageRetryAndDetailReturnKeepReportFilterAndPosition() {
        assumeTrue(mode=="pages")
        fixture("pages")
        launch {
            waitFor(hasText("전체 공시 27건 보기"))
            val initial = hasTestTag("tracking-card-20260731002365/1")
            waitFor(initial)
            at(initial).assert(hasText("3,045주", substring = true))
            at(hasTestTag("tracking-card-20260731002365/2")).assert(hasText("7주", substring = true))
            choose("보유량 증가")
            val sameReceipt = hasTestTag("tracking-card-20260731002365")
            waitFor(sameReceipt)
            at(sameReceipt).assert(hasText("3,052주", substring = true))
            choose("보유량 감소")
            selectDays(7)
            at(option("보유량 감소")).assertIsSelected()
            val first = hasTestTag("tracking-card-20260729002298")
            waitFor(first)
            fixture("append-error")
            at(hasText("더 보기") and hasClickAction()).performClick()
            visible("다시 불러오기")
            capture("append-error")
            ui.onNode(first).assertDoesNotExist()
            fixture("published")
            ui.onNodeWithText("다시 불러오기").performClick()
            val target = hasTestTag("tracking-card-20260728000000")
            waitFor(target)
            val position = at(target).getUnclippedBoundsInRoot()
            capture("before-detail")
            ui.onNode(target).performClick()
            ui.waitUntil(15000) { ui.onAllNodesWithText("공시 상세").fetchSemanticsNodes().isNotEmpty() }
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ui.onNode(target).assertIsDisplayed()
            assertEquals(position, ui.onNode(target).getUnclippedBoundsInRoot())
            capture("after-detail")
            at(option("보유량 감소")).assertIsSelected()
            at(option("7일")).assertIsSelected()
            choose("보유량 감소")
            waitFor(hasTestTag("tracking-card-20260731002365/2"))
            at(option("전체")).assertIsSelected()
            at(hasText("2026.07.25 – 2026.07.31")).assertIsDisplayed()
            selectDays(90)
            waitFor(hasText("마지막 완결 90일 · 2026.08.01 기준"))
        }
    }

    @Test fun realTradeOpensItsFiledDocumentAndReturnsToTheSameCard() {
        assumeTrue(mode in setOf("source", "source-page"))
        val secondPage = mode == "source-page"
        val kind = if (secondPage) "BUY" else "ALL"
        val summary = fetch("$base/disclosures?days=30&period=LATEST_COMPLETE&limit=1")
        val end = summary.getJSONObject("period").getString("to")
        val resource = "$base/insider-trades?days=30&to=$end&tradeType=$kind&limit=20"
        val first = fetch(resource)
        val page = if (secondPage) fetch(resource + "&cursor=" + first.getString("nextCursor")) else first
        val rows = page.getJSONArray("items")
        val row = (0 until rows.length()).map { rows.getJSONObject(it) }.first { it.getInt("rowNo") > 1 }
        val receipt = row.getString("receiptNo")
        val original = fetch("$base/disclosures/$receipt")
        val url = original.getString("sourceUrl")
        val transactions = original.getJSONArray("transactions")
        assertTrue((0 until transactions.length()).any { transactions.getJSONObject(it).getInt("rowNo")==row.getInt("rowNo") })
        val opened = AtomicReference<String>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == Intent.ACTION_VIEW) opened.set(intent.dataString)
                return null
            }
        }
        launch {
            if (secondPage) {
                choose("장내매수")
                waitFor(card(first.getJSONArray("items").getJSONObject(0), false))
                at(hasText("더 보기") and hasClickAction()).performClick()
            }
            val target = card(row,false)
            waitFor(target)
            val position = at(target).getUnclippedBoundsInRoot()
            ui.onNode(target).performClick()
            ui.waitUntil(20000) { ui.onAllNodesWithText("공시 원문 보기").fetchSemanticsNodes().isNotEmpty() ||
                runCatching { list.performScrollToNode(hasText("공시 원문 보기")) }.isSuccess }
            val selectedNo = row.getInt("rowNo")
            at(hasText("원문 거래 ${selectedNo}행")).assertIsDisplayed()
            at(hasTestTag("receipt-row-$selectedNo")).assertIsSelected()
            list.performScrollToIndex(0)
            capture("detail-before-browser")
            instrumentation.addMonitor(monitor)
            try {
                ui.onNodeWithText("공시 원문 보기").performClick()
                ui.waitUntil(20000) { opened.get()!=null }
                assertEquals(url, opened.get())
                fun foreground(): String {
                    val descriptor = instrumentation.uiAutomation.executeShellCommand("dumpsys activity activities")
                    return android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().useLines { lines ->
                        lines.firstOrNull { it.contains("topResumedActivity=") }.orEmpty()
                    }
                }
                ui.waitUntil(20000) {
                    val f = foreground()
                    f.contains("com.android.chrome/") && !f.contains("IntentDispatcher")
                }
                File(context.filesDir,"tracking-${mode}-proof.json").writeText(JSONObject().put("receiptNo",receipt)
                    .put("rowNo",row.getInt("rowNo")).put("sourceUrl",url).put("externalActivity",foreground()).toString())
                instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            } finally { instrumentation.removeMonitor(monitor) }
            ui.waitUntil(20000) {
                runCatching { ui.onAllNodesWithText("공시 상세").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
            }
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ui.onNode(target).assertIsDisplayed()
            assertEquals(position, ui.onNode(target).getUnclippedBoundsInRoot())
            capture("return")
            at(option(if (secondPage) "장내매수" else "전체")).assertIsSelected()
            at(option("30일")).assertIsSelected()
        }
    }
}
