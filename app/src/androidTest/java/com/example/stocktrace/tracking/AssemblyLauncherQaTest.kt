package com.example.stocktrace.tracking

import android.graphics.Bitmap
import android.app.Instrumentation
import android.content.Intent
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
import java.util.concurrent.atomic.AtomicReference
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

    private fun assertExampleBadgesAbsent() {
        ui.onNodeWithText("예시 데이터", substring = true).assertDoesNotExist()
        ui.onNodeWithText("공식 자료", substring = true).assertDoesNotExist()
    }

    @Test fun memberSourceFollowsTheChosenEditionAndMember() {
        assumeTrue(mode in setOf("synthetic-source", "example-source", "missing-source"))
        val args = InstrumentationRegistry.getArguments()
        val year = args.getString("year", "2026")
        val name = "가예시"
        val official = mode == "synthetic-source"
        val hits = get("$base/assembly/members?year=$year&q=" + java.net.URLEncoder.encode(name,"UTF-8")).getJSONArray("items")
        val who = (0 until hits.length()).map(hits::getJSONObject).single { it.getString("name")==name }
        val pid = who.getString("partyId")
        val id = who.getString("memberId")
        assertEquals("ex-1",id)
        val data = get("$base/assembly/members/$id/holdings?year=$year")
        assertEquals(if (mode=="example-source") "EXAMPLE" else "OFFICIAL", data.getString("dataMode"))
        enter()
        place(option("${year}년")).performClick()
        val period = data.getString("referenceDate").replace('-', '.')
        place(hasText(period, substring=true))
        if (mode == "example-source") {
            assertExampleBadgesAbsent()
        } else {
            place(hasText("공식 자료"))
        }
        val code = "005930"
        if (official) {
            val detail = get("$base/assembly/stocks/$code/parties?year=$year")
            val parties = detail.getJSONArray("items")
            val slice = (0 until parties.length()).map(parties::getJSONObject).single { it.getString("partyId")==pid }
            place(option("종목별")).performClick()
            place(stock(code)).performClick()
            place(party(pid)).assert(hasText(grouped(slice.getLong("shares"))+"주", substring=true))
            back()
            place(option("정당별")).performClick()
        }
        place(party(pid)).performClick()
        val rosterLabel=if (mode=="example-source") "소속 의원" else "당시 소속이 확인된 정기공개 신고자"
        place(hasTestTag("assembly-party-members")).assert(hasText(rosterLabel)).performClick()
        val entry = place(hasTestTag("assembly-member-$id")).assert(hasText(name))
        val pos = entry.getUnclippedBoundsInRoot()
        entry.performClick()
        place(hasText("$name 의원", substring=true))
        place(hasText(period,substring=true))
        val source = hasTestTag("assembly-source-open")
        if (official) {
            val expected = data.getString("sourceUrl")
            val expectedDocument = if (year=="2026") "187346" else "168626"
            assertEquals("https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=$expectedDocument&fileNum=3#page=1",expected)
            val qty=if (year=="2026") listOf("SELF" to 1240,"SPOUSE" to 80) else listOf("SELF" to 1000)
            for ((relationship,quantity) in qty) {
                place(hasTestTag("assembly-holding-$relationship-$code"))
                val row = hasTestTag("assembly-holding-$relationship-$code")
                ui.onNode(hasText(grouped(quantity.toLong())+"주", substring=true) and hasAnyAncestor(row), useUnmergedTree=true).assertIsDisplayed()
            }
            val captured = AtomicReference<String>()
            val monitor = object: Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                    if (intent.action==Intent.ACTION_VIEW) {
                        captured.set(intent.dataString)
                        return Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED,null)
                    }
                    return null
                }
            }
            place(hasText("국회공보 공개목록"))
            val page=expected.substringAfter("#page=", "")
            if(page.isNotEmpty()) place(hasText("PDF ${page}쪽부터"))
            place(source)
            capture("$year-$id-before")
            ins.addMonitor(monitor)
            try {
                ui.onNode(source).performClick()
                ui.waitUntil(10000) { captured.get()!=null }
                assertEquals(expected,captured.get())
            } finally { ins.removeMonitor(monitor) }
            place(hasText("$name 의원",substring=true))
            capture("$year-$id-return")
        } else {
            if (mode=="example-source") {
                place(hasText("보유 주식 변화"))
                assertExampleBadgesAbsent()
            } else {
                place(hasText("원문 주소 미제공"))
                place(hasText("공식 자료"))
            }
            ui.onNode(source).assertDoesNotExist()
            capture("$year-$id")
        }
        back()
        ui.onNode(hasTestTag("assembly-member-$id")).assertIsDisplayed()
        assertEquals(pos,ui.onNode(hasTestTag("assembly-member-$id")).getUnclippedBoundsInRoot())
    }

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
        val retryBounds = place(retry).getUnclippedBoundsInRoot()
        assertTrue(retryBounds.bottom.value - retryBounds.top.value >= 48)
        val normalType = context.resources.configuration.fontScale == 1f
        if (normalType) assertEquals(112f, retryBounds.right.value - retryBounds.left.value, 2f)
        place(hasText("보유 종목을 불러오지 못했어요"))
        ui.onNode(stock("005930")).assertDoesNotExist()
        top()
        capture("party-503")
        place(retry).performClick()
        place(retry)
        setMode("party-partial")
        ui.onNode(retry).performClick()
        place(stock("005930")).assert(hasText("1,240주", substring = true))
        place(hasText("일부 보유 자료만 확인됐어요"))
        place(hasText("2025.12.31", substring = true))
        assertExampleBadgesAbsent()
        val history = get(base.removeSuffix("/api/v1") + "/_qa").getJSONArray("requests")
        val attempts = (0 until history.length()).map(history::getJSONObject)
            .filter { it.getString("path").contains("/assembly/stocks?") }.takeLast(3)
        assertEquals(listOf(503, 503, 200), attempts.map { it.getInt("status") })
        val query = attempts.map { it.getString("path") }.distinct().single()
        assertTrue(query.contains("partyId=democratic") && query.contains("year=2026"))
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
        assertExampleBadgesAbsent()
        if (input == "party-partial") {
            place(stock("005930")).assert(hasText("1,240주", substring = true))
            place(hasText("일부 보유 자료만 확인됐어요"))
        } else {
            ui.onNode(stock("005930")).assertDoesNotExist()
            if (input == "party-zero") {
                place(hasText("본인 명의 보유 종목 0건"))
            } else {
                place(hasText("미확인", substring = true) or hasText("확인하지", substring = true))
                ui.onNodeWithText("본인 명의 보유 종목 0건").assertDoesNotExist()
            }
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
            place(hasText(parties.getString("referenceDate").replace('-','.'),substring=true))
            assertExampleBadgesAbsent()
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
                place(hasText(parties.getString("referenceDate").replace('-','.'),substring=true))
                assertExampleBadgesAbsent()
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
                place(hasText(parties.getString("referenceDate").replace('-','.'),substring=true))
                assertExampleBadgesAbsent()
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
                place(hasText("보유 의원"))
                place(hasText(g.getString("partyName") + " · " + code))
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

    @Test fun annualMemberAndPartyDetailsMatchTheInstalledServer() {
        assumeTrue(mode == "members")
        enter()
        val roster = hasTestTag("assembly-party-members")
        place(party("people-power")).performClick()
        place(hasText("본인 명의 보유 종목 0건"))
        place(roster).assertHasNoClickAction()
        top()
        capture("complete-zero")
        back()
        place(party("other")).performClick()
        place(hasText("보유 자료 미확인"))
        ui.onNodeWithText("본인 명의 보유 종목 0건").assertDoesNotExist()
        place(roster).performClick()
        place(hasText("연결된 신고서가 없어요."))
        top()
        capture("unavailable")
        back()
        for ((year, partyId) in listOf(2026 to "democratic", 2025 to "democratic", 2025 to "people-power")) {
            place(option("${year}년")).performClick()
            val parent = place(party(partyId))
            val parentBounds = parent.getUnclippedBoundsInRoot()
            parent.performClick()
            val query = get("$base/assembly/members?year=$year&partyId=$partyId&reportStatus=LINKED")
            val member = query.getJSONArray("items").getJSONObject(0)
            val id = member.getString("memberId")
            val holdings = get("$base/assembly/members/$id/holdings?year=$year")
            assertEquals("EXAMPLE", holdings.getString("dataMode"))
            if (year == 2026) {
                place(hasText("일부 보유 자료만 확인됐어요"))
                place(stock("005930")).assert(hasText("1,240주", substring = true))
                top()
                capture("partial")
            }
            place(roster).performClick()
            val link = hasTestTag("assembly-member-$id")
            val memberRow = place(link)
            memberRow.assert(hasText(member.getString("name"), substring = true))
            val memberBounds = memberRow.getUnclippedBoundsInRoot()
            memberRow.performClick()
            place(hasText("재산 신고 비교"))
            place(hasText("보유 주식 변화"))
            place(hasText(member.getString("name"), substring = true))
            place(hasText(holdings.getString("referenceDate").replace('-', '.'), substring = true))
            val items = holdings.getJSONArray("items")
            if (year == 2026) {
                val rows = (0 until items.length()).map(items::getJSONObject)
                val lg = rows.single { it.getString("stockCode") == "066570" && it.getString("relationship") == "SELF" }
                assertEquals(320, lg.getInt("previousShares"))
                assertTrue(lg.isNull("shares") && lg.isNull("deltaShares"))
                val personalSamsung = place(hasTestTag("assembly-holding-SELF-005930"))
                personalSamsung.assert(hasAnyDescendant(hasText("240주 증가")))
                personalSamsung.assert(hasAnyDescendant(hasText("1,000주 → 1,240주")))
                val personalLg = place(hasTestTag("assembly-holding-SELF-066570"))
                personalLg.assert(hasAnyDescendant(hasText("수량 미확인")))
                personalLg.assert(hasAnyDescendant(hasText("직전 320주")))
                personalLg.assert(!hasAnyDescendant(hasText("증가", substring = true) or hasText("감소", substring = true)))
                place(hasText("배우자·가족 보유 신고", substring = true))
                val spouse = place(hasTestTag("assembly-holding-SPOUSE-005930"))
                spouse.assert(hasAnyDescendant(hasText("80주")))
                spouse.assert(hasAnyDescendant(hasText("신고 관계 · 배우자")))
                spouse.assert(hasAnyDescendant(hasText("비교 자료 없음")))
                capture("family")
                place(hasText("재산 신고 비교")).assertIsDisplayed()
                capture("holdings")
            } else {
                val shares = items.getJSONObject(0).getLong("shares")
                place(hasText(grouped(shares) + "주", substring = true))
                ui.onNodeWithText("수량 미확인", substring = true).assertDoesNotExist()
                if (partyId == "people-power") {
                    ui.onNodeWithText("LG전자", substring = true).assertDoesNotExist()
                }
            }
            back()
            ui.onNode(link).assertIsDisplayed()
            assertEquals(memberBounds, ui.onNode(link).getUnclippedBoundsInRoot())
            back()
            ui.onNode(party(partyId)).assertIsDisplayed()
            assertEquals(parentBounds, ui.onNode(party(partyId)).getUnclippedBoundsInRoot())
            place(option("${year}년")).assertIsSelected()
        }
    }

    @Test fun openingTheRosterFetchesOnlyTheReportsTheUserSelects() {
        assumeTrue(mode == "two-members")
        setMode("two-members")
        enter()
        place(party("democratic")).performClick()
        place(hasTestTag("assembly-party-members")).performClick()
        val first = hasTestTag("assembly-member-qa-first")
        val second = hasTestTag("assembly-member-qa-second")
        place(first).assert(hasText("첫째예시", substring = true))
        place(second).assert(hasText("둘째예시", substring = true))
        fun reportRequests(): List<String> {
            val history = get(base.removeSuffix("/api/v1") + "/_qa").getJSONArray("requests")
            return (0 until history.length()).map { history.getJSONObject(it).getString("path") }
                .filter { it.contains("/holdings?") }
        }
        assertTrue(reportRequests().isEmpty())
        for ((row, amount) in listOf(second to "230주", first to "110주")) {
            val link = place(row)
            val bounds = link.getUnclippedBoundsInRoot()
            link.performClick()
            place(hasText(amount))
            place(hasText(if (row == second) "둘째예시 의원" else "첫째예시 의원", substring = true))
            back()
            ui.onNode(row).assertIsDisplayed()
            assertEquals(bounds, ui.onNode(row).getUnclippedBoundsInRoot())
        }
        val expected = listOf("qa-second", "qa-first").map { "/api/v1/assembly/members/$it/holdings?year=2026" }
        val actual = reportRequests()
        assertEquals(expected, actual)
        File(context.filesDir, "assembly-$mode-requests.json").writeText(org.json.JSONArray(actual).toString(2))
        capture("restored")
    }
}
