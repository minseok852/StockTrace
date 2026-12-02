package com.example.stocktrace.tracking

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.stocktrace.MainActivity
import com.example.stocktrace.R
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class AssemblyLauncherQaTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = ins.targetContext
    private val mode get() = InstrumentationRegistry.getArguments().getString("assemblyQa")
    private val base get() = context.getString(R.string.account_stock_api)

    private fun get(url: String, method: String = "GET"): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.readTimeout = 10000
            assertEquals(url, 200, c.responseCode)
            JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        } finally { c.disconnect() }
    }

    private fun setMode(name: String) {
        val endpoint = base.removeSuffix("/api/v1") + "/_qa"
        assertEquals("assembly-qa", get(endpoint).getString("fixture"))
        assertEquals(name, get("$endpoint/$name", "POST").getString("mode"))
    }

    private fun enter() {
        ui.onNode(hasText("주식 추적") and isSelectable()).performClick()
        ui.onNode(hasText("국회의원") and isSelectable()).assertIsEnabled().performClick()
    }

    private fun place(match: SemanticsMatcher): SemanticsNodeInteraction {
        val result=ui.onNode(match)
        ui.waitUntil(16000) {
            runCatching {
                if (ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().size==1) {
                    ui.onNode(hasScrollToIndexAction()).performScrollToNode(match)
                } else if (!result.isDisplayed()) {
                    result.performScrollTo()
                }
                result.isDisplayed()
            }.getOrDefault(false)
        }
        return result
    }

    private fun top() {
        if (ui.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().size==1)
            ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
    }

    private fun capture(name: String) {
        ui.waitForIdle()
        ins.uiAutomation.waitForIdle(300, 4000)
        val image = requireNotNull(ins.uiAutomation.takeScreenshot())
        try {
            File(context.filesDir,"assembly-$mode-$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG,100,it)
            }
        } finally { image.recycle() }
    }

    private fun back() { ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK) }
    private fun option(label: String) = hasText(label) and isSelectable()
    private fun party(id: String) = hasTestTag("assembly-party-$id")
    private fun stock(code: String) = hasTestTag("assembly-stock-$code")
    private fun grouped(value: Long) = NumberFormat.getIntegerInstance(Locale.KOREA).format(value)

    @Test fun memberTrackingOpensFromTheLauncher() {
        assumeTrue(mode == "entry")
        enter()
        place(option("정당별")).assertIsSelected()
    }

    @Test fun bothRecentHomeFilingsReturnToTheirOriginalCards() {
        assumeTrue(mode == "home")
        val filings=get("$base/disclosures?limit=2").getJSONArray("items")
        assertEquals(2,filings.length())
        for(i in 0 until filings.length()) {
            val doc=filings.getJSONObject(i)
            val match=hasText(doc.getString("companyName")) and
                hasText(doc.getString("reporterName"),substring=true) and hasClickAction()
            place(hasText("최근 공시"))
            val row=place(match)
            val location=row.getUnclippedBoundsInRoot()
            row.performClick()
            ui.onNodeWithText("공시 상세").assertIsDisplayed()
            place(hasText(doc.getString("receiptNo")))
            capture("recent-$i")
            back()
            ui.onNode(match).assertIsDisplayed()
            assertEquals(location,ui.onNode(match).getUnclippedBoundsInRoot())
        }
    }

    @Test fun officialSourceLabelAndToolbarBack() {
        assumeTrue(mode == "official")
        setMode("official")
        enter()
        place(option("2025년")).performClick()
        place(hasText("공식 자료"))
        ui.onNodeWithText("예시 데이터").assertDoesNotExist()
        val row = place(party("other"))
        val bounds = row.getUnclippedBoundsInRoot()
        row.performClick()
        place(stock("005930")).assert(hasText("760주", substring = true))
        place(hasText("공식 자료"))
        capture("party")
        place(hasContentDescription("뒤로가기")).performClick()
        ui.onNode(party("other")).assertIsDisplayed()
        assertEquals(bounds, ui.onNode(party("other")).getUnclippedBoundsInRoot())
        place(option("2025년")).assertIsSelected()
        place(option("정당별")).assertIsSelected()
    }

    @Test fun emptyYearsAndRetryableFailures() {
        assumeTrue(mode in setOf("assembly-failure", "empty-years"))
        val retry = (hasText("다시 불러오기") or hasText("다시 시도", substring = true)) and hasClickAction()
        if (mode == "empty-years") {
            setMode("empty-years")
            enter()
            place(hasText("없", substring = true))
            ui.onNode(option("2026년")).assertDoesNotExist()
            ui.onNode(retry).assertDoesNotExist()
            capture("confirmed-empty")
            return
        }
        setMode("years-error")
        enter()
        place(retry)
        ui.onNode(option("2026년")).assertDoesNotExist()
        capture("years-503")
        setMode("party-failed")
        ui.onNode(retry).performClick()
        place(option("2026년")).assertIsSelected()
        place(party("democratic")).performClick()
        place(hasText("더불어민주당"))
        place(retry)
        ui.onNode(stock("005930")).assertDoesNotExist()
        capture("party-503")
        ui.onNode(retry).performClick()
        place(retry)
        setMode("party-partial")
        ui.onNode(retry).performClick()
        place(stock("005930")).assert(hasText("1,240주", substring = true))
        place(hasText("예시 데이터"))
        top()
        capture("partial-recovered")
        back()
        place(option("2026년")).assertIsSelected()
    }

    @Test fun partySnapshotKeepsUnverifiedSeparateFromConfirmedZero() {
        assumeTrue(mode in setOf("party-zero", "party-unavailable", "party-partial"))
        val input = requireNotNull(mode)
        setMode(input)
        enter()
        place(option("2026년")).assertIsSelected()
        val card = place(party("democratic"))
        val expected = when (input) {
            "party-zero" -> "0종목"
            "party-partial" -> "일부"
            else -> "미확인"
        }
        card.assert(hasText(expected, substring = true))
        card.performClick()
        place(hasText("더불어민주당"))
        place(hasText("2025.12.31", substring = true))
        place(hasText("예시 데이터"))
        if (input == "party-partial") {
            place(stock("005930")).assert(hasText("1,240주", substring = true))
        } else {
            ui.onNode(stock("005930")).assertDoesNotExist()
        }
        top()
        capture("detail")
        place(hasContentDescription("뒤로가기")).performClick()
        ui.onNode(party("democratic")).assertIsDisplayed()
    }

    @Test fun bothYearsAndEveryPartyUseTheSelectedSnapshot() {
        assumeTrue(mode in setOf("live","design","narrow"))
        if (mode == "design") setMode("design")
        enter()
        for (year in (if(mode=="narrow") listOf(2026) else listOf(2026,2025))) {
            place(option("${year}년")).performClick()
            place(option("정당별")).performClick()
            val parties = get("$base/assembly/parties?year=$year")
            assertEquals("EXAMPLE",parties.getString("dataMode"))
            place(hasText("예시 데이터"))
            place(hasText(parties.getString("referenceDate").replace('-','.'),substring=true))
            top()
            capture("$year-parties")
            val rows=parties.getJSONArray("items")
            for (index in 0 until rows.length()) {
                val item=rows.getJSONObject(index)
                val id=item.getString("partyId")
                if (mode=="narrow" && id !in setOf("democratic","other")) continue
                val card=place(party(id))
                card.assert(hasText(item.getString("partyName"),substring=true))
                val before=card.getUnclippedBoundsInRoot()
                assertTrue(before.bottom.value - before.top.value >= 48)
                if (mode == "narrow") assertTrue(before.left.value >= 0 && before.right.value <= 320)
                card.performClick()
                place(hasText("정당별 보유 종목"))
                place(hasText("예시 데이터"))
                val holdings=get("$base/assembly/stocks?year=$year&partyId=$id").getJSONArray("items")
                for (n in 0 until holdings.length()) {
                    val row=holdings.getJSONObject(n)
                    val pos=place(stock(row.getString("stockCode")))
                    pos.assert(hasText(row.getString("stockName"),substring=true))
                    pos.assert(hasText(grouped(row.getLong("shares")) + "주",substring=true))
                }
                top()
                capture("$year-party-$id")
                back()
                ui.onNode(party(id)).assertIsDisplayed()
                assertEquals(before,ui.onNode(party(id)).getUnclippedBoundsInRoot())
            }
            place(option("종목별")).performClick()
            val stocks=get("$base/assembly/stocks?year=$year").getJSONArray("items")
            place(stock(stocks.getJSONObject(0).getString("stockCode")))
            top()
            capture("$year-stocks")
            for (i in 0 until stocks.length()) {
                val row=stocks.getJSONObject(i)
                val code=row.getString("stockCode")
                val card=place(stock(code))
                card.assert(hasText(grouped(row.getLong("shares"))+"주",substring=true))
                card.assert(hasText(row.getInt("holderCount").toString()+"명",substring=true))
                val before=card.getUnclippedBoundsInRoot()
                card.performClick()
                place(hasText("종목별 보유 정당"))
                place(hasText("예시 데이터"))
                val groups=get("$base/assembly/stocks/$code/parties?year=$year").getJSONArray("items")
                for (n in 0 until groups.length()) {
                    val g=groups.getJSONObject(n)
                    place(party(g.getString("partyId"))).assert(hasText(grouped(g.getLong("shares"))+"주",substring=true))
                }
                top()
                capture("$year-stock-$code")
                val g=groups.getJSONObject(0)
                place(party(g.getString("partyId"))).performClick()
                place(hasText("정당별 보유 종목"))
                place(stock(code)).performClick()
                place(hasText("종목별 보유 정당"))
                back()
                place(hasText("정당별 보유 종목"))
                back()
                place(hasText("종목별 보유 정당"))
                back()
                ui.onNode(stock(code)).assertIsDisplayed()
                assertEquals(before,ui.onNode(stock(code)).getUnclippedBoundsInRoot())
            }
            place(option("종목별")).assertIsSelected()
            place(option("${year}년")).assertIsSelected()
        }
    }
}
