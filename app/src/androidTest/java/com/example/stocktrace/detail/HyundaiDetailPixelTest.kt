package com.example.stocktrace.detail

import android.graphics.Bitmap
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.net.URL
import java.util.Locale
import kotlin.math.abs

/** Opt-in normal launcher test against the 2026-12-01 local demonstration snapshot. */
class HyundaiDetailPixelTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val endpoint get() = context.getString(R.string.account_stock_api)
    private val list get() = ui.onNode(hasScrollToIndexAction())
    private fun json(path: String) = URL(endpoint + path).openStream().bufferedReader().use { JSONObject(it.readText()) }
    private fun money(value: Long) = String.format(Locale.KOREA, "%,d원", value)
    private fun see(text: String) {
        ui.waitUntil(20000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(text: String) = ui.onNodeWithText(text).performClick()
    private fun capture(tag: String) {
        ui.waitForIdle()
        val automation = instrumentation.uiAutomation
        ui.waitUntil(5000) { automation.rootInActiveWindow?.packageName == context.packageName }
        automation.waitForIdle(400, 5000)
        File(context.filesDir, "period-$tag.png").outputStream().use {
            check(automation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
    private fun period(days: Int) {
        val chart = json("/stocks/005380/chart?days=$days")
        val n = chart.getJSONArray("points").length()
        ui.waitUntil(20000) {
            ui.onAllNodesWithContentDescription("거래일별 종가 차트, ${n}개 거래일").fetchSemanticsNodes().isNotEmpty()
        }
        val span = chart.getJSONObject("period")
        fun label(key: String) = span.getString(key).substring(5).replace('-', '.')
        see("${label("from")}–${label("to")} · 단위 원")
        ui.onNodeWithText(if (days == 365) "1년" else "${days}일").assertIsSelected()
    }
    private fun scrollToTop() = list.performScrollToIndex(0)

    private fun enterHyundai() {
        see("기업명 또는 종목코드 검색")
        tap("기업명 또는 종목코드 검색")
        val input = ui.onNode(hasSetTextAction())
        input.performTextReplacement("005380")
        input.performImeAction()
        see("검색 결과 1건")
        tap("현대차")
        see("282,000원")
        period(7)
    }

    @Test fun initialButtonKeepsItsTouchTargetAndSmallScreensCanReachIt() {
        val mode = InstrumentationRegistry.getArguments().getString("detailPixel")
        assumeTrue(mode in setOf("geometry", "narrow"))
        check(endpoint == "http://127.0.0.1:18767/api/v1")
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            enterHyundai()
            if (mode == "narrow") list.performScrollToNode(hasText("거래 더 보기"))
            val button = ui.onNode(hasText("거래 더 보기") and hasClickAction())
            val coords = button.fetchSemanticsNode().layoutInfo.coordinates
            val pos = coords.localToWindow(Offset.Zero)
            val h = coords.size.height
            val density = context.resources.displayMetrics.density
            val box = JSONObject().put("topPx", pos.y.toDouble()).put("bottomPx", (pos.y+h).toDouble())
                .put("heightPx", h).put("density", density.toDouble())
            scenario.onActivity { activity ->
                val window = activity.windowManager.currentWindowMetrics
                box.put("displayHeightPx", window.bounds.height())
                box.put("navigationTopPx", window.bounds.bottom - window.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom)
                box.put("widthDp", (window.bounds.width()/density).toDouble())
            }
            File(context.filesDir, "period-$mode-bounds.json").writeText(box.toString())
            capture("$mode-folded")
            assertTrue("버튼 활성 영역 $box", h >= 48*density)
            assertTrue("화면 아래가 잘림 $box", pos.y+h <= box.getInt("navigationTopPx")+1)
            button.performClick()
            list.performScrollToKey("row-20260921000336-11")
            see("주당 185,000원")
            capture("$mode-expanded")
            list.performScrollToNode(hasText("거래 접기"))
            tap("거래 접기")
            see("거래 더 보기")
        }
    }

    @Test fun launcherChecksThreePeriodsReceiptsAndAllThirteenTransactions() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("detailPixel") == "hyundai")
        check(endpoint == "http://127.0.0.1:18767/api/v1")
        val quote = json("/stocks/005380").getJSONObject("quote")
        assertEquals("2026-11-30", quote.getString("tradingDate"))
        val issues = json("/disclosures?stockCode=005380&limit=20").getJSONArray("items")
        val intent = requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        ActivityScenario.launch<MainActivity>(intent).use {
            enterHyundai()
            see("주당 181,000~185,000원")
            capture("7day")
            for ((tab, price) in listOf("11.27 금" to "269,000원", "11.30 월" to "282,000원")) {
                tap(tab)
                scrollToTop()
                see(price)
                see("2026.${tab.take(5)} 종가 기준")
                capture("selected-" + tab.take(5).replace('.', '-'))
            }
            tap("12.01 오늘")
            scrollToTop()
            see("2026.12.01")
            see("종가 대기")
            ui.onAllNodesWithText("282,000원").assertCountEquals(0)
            capture("today")
            for ((tab, days) in listOf("30일" to 30, "1년" to 365, "7일" to 7)) {
                tap(tab)
                scrollToTop()
                period(days)
                if (days != 7) capture("period-$days")
            }
            list.performScrollToNode(hasText("거래 더 보기"))
            tap("거래 더 보기")
            var verified = 0
            for (i in 0 until issues.length()) {
                val issue = issues.getJSONObject(i)
                val no = issue.getString("receiptNo")
                val detail = json("/disclosures/$no")
                val rows = detail.getJSONArray("transactions")
                assertEquals(listOf(1, 1, 11)[i], rows.length())
                list.performScrollToKey("rows-$no")
                see(issue.getString("filedOn").replace('-', '.') + " 접수 · " + issue.getString("reporterName"))
                if (i == 0) capture("expanded-top")
                for (j in 0 until rows.length()) {
                    val row = rows.getJSONObject(j)
                    val qty = row.getLong("deltaShares")
                    val day = row.getString("changedOn").substring(5).replace('-', '.')
                    val left = "$day  ${row.getString("securityType")} · ${row.getString("reason")} ${qty}주"
                    val right = if (row.isNull("unitPriceKrw")) "주당 단가 미공개" else "주당 " + money(row.getLong("unitPriceKrw"))
                    list.performScrollToKey("row-$no-${row.getInt("rowNo")}")
                    val labels = ui.onAllNodesWithText(left).fetchSemanticsNodes()
                    val prices = ui.onAllNodesWithText(right).fetchSemanticsNodes()
                    assertTrue("원문 $no ${row.getInt("rowNo")}행", labels.any { l -> prices.any { p ->
                        p.boundsInRoot.left >= l.boundsInRoot.right &&
                            abs(p.boundsInRoot.center.y - l.boundsInRoot.center.y) < 30f &&
                            p.boundsInRoot.height > 0 && l.boundsInRoot.height > 0
                    } })
                    verified++
                }
                if (i == 2) capture("expanded-end")
            }
            assertEquals(13, verified)
            list.performScrollToNode(hasText("거래 접기"))
            tap("거래 접기")
            see("거래 더 보기")
            list.performScrollToNode(hasText("공개된 자료에는 이 종목의 보유 신고가 없어요."))
            ui.onAllNodesWithText("다시 시도").assertCountEquals(0)
            ui.onAllNodesWithText("해당 연도에 본인 보유를 신고한 의원이 없어요.").assertCountEquals(0)
            capture("assembly-404")
            for (i in 0 until issues.length()) {
                val day = issues.getJSONObject(i).getString("filedOn")
                val label = day.replace('-', '.') + " 접수"
                list.performScrollToNode(hasText(label))
                tap(label)
                val series = json("/stocks/005380/chart?filedOn=$day").getJSONArray("points")
                val pts = (0 until series.length()).map { idx -> series.getJSONObject(idx) }
                val before = pts.last { it.getString("date") < day }
                val onDay = pts.single { it.getString("date") == day }
                val after = pts.first { it.getString("date") > day }
                see("접수 전 · ${before.getString("date")} · ${money(before.getLong("priceKrw"))}")
                see("접수일 종가 · " + money(onDay.getLong("priceKrw")))
                see("접수 후 · ${after.getString("date")} · ${money(after.getLong("priceKrw"))}")
                see(money(onDay.getLong("priceKrw")))
                capture("filing-" + day.substring(5))
                tap("7일로 돌아가기")
                period(7)
            }
        }
    }
}
