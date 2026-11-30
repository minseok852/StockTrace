package com.example.stocktrace.backend.stocks

import com.google.gson.JsonParser
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StockMasterTest {
    @get:Rule val dir = TemporaryFolder()
    private val day = LocalDate.parse("2026-03-10")
    private val basic = """{"basDt":"20260310","mrktCtg":"KOSPI","srtnCd":"A000010","itmsNm":"본주","corpNm":"발행법인","crno":"1101112345678","isinCd":"KR7000010007"}"""
    private val issue = """{"basDt":"20260310","itmsShrtnCd":"000015","isinCd":"KR7000011005","stckIssuCmpyNm":"발행법인","crno":"1101112345678","scrsItmsKcd":"0201","lstgDt":"20210101","lstgAbolDt":""}"""
    private val preferred = """{"basDt":"20260310","mrktCtg":"KOSPI","srtnCd":"000015","isinCd":"KR7000011005","itmsNm":"본주우","clpr":"1200"}"""
    private val foreign = """{"basDt":"20260310","mrktCtg":"KOSPI","srtnCd":"900140","isinCd":"KYG5307W1015","itmsNm":"엘브이엠씨홀딩스","clpr":"1234"}"""
    private fun fetch(issueRow: String?, foreignRow: String = foreign): StockFetch = { endpoint, _ ->
        val rows = when {
            endpoint.contains("Krx") -> listOf(basic)
            endpoint.contains("IssuInfo") -> listOfNotNull(issueRow)
            else -> listOf(preferred, foreignRow)
        }
        JsonParser.parseString("""{"response":{"header":{"resultCode":"00"},"body":{"pageNo":1,"totalCount":${rows.size},"items":{"item":[${rows.joinToString()}]}}}}""").asJsonObject
    }

    @Test fun collectorPublishesConfirmedShareClassesAndRetainsBasicStockWithoutClose() {
        val path = dir.root.toPath().resolve("published.json")
        collectStocks(path, day, fetch = fetch(issue))
        val catalog = StockStore(path).current()!!
        assertEquals(3, catalog.page(emptyMap()).total)
        assertEquals("발행법인", catalog.detail("000015")!!.companyName)
        assertEquals(1200L, catalog.detail("000015")!!.quote.priceKrw)
        assertEquals("UNAVAILABLE", catalog.detail("000010")!!.quote.kind)
        assertEquals("엘브이엠씨홀딩스", catalog.detail("900140")!!.companyName)
    }

    @Test fun unconfirmedCandidateCannotReplaceThePublishedFile() {
        val path = dir.root.toPath().resolve("published.json")
        collectStocks(path, day, fetch = fetch(issue))
        val old = Files.readAllBytes(path)
        for (bad in listOf(null, issue.replace("20210101","20260401"), issue.replace("20260310","20260309"),
            issue.replace("000015","000115"), issue.replace("1101112345678","0000000000000"),
            issue.replace("1101112345678","1101112222222"),
            issue.replace("0201","9999"), issue.replace("\"lstgAbolDt\":\"\"", "\"lstgAbolDt\":\"20260310\""))) {
            val failure = assertThrows(IllegalStateException::class.java) { collectStocks(path, day, fetch = fetch(bad)) }
            assertTrue(failure.message.orEmpty().contains("000015"))
            assertArrayEquals(old, Files.readAllBytes(path))
        }
        assertThrows(IllegalStateException::class.java) {
            collectStocks(path, day, fetch = fetch(issue, foreign.replace("KYG5307W1015", "KYG5307W1023")))
        }
        assertArrayEquals(old, Files.readAllBytes(path))
    }

    @Test fun rejectsSameDayLossAndMarketConflictWithoutChangingSnapshot() {
        val path = dir.root.toPath().resolve("published.json")
        collectStocks(path, day, fetch = fetch(issue))
        val old = Files.readAllBytes(path)
        for (change in listOf("missing", "market")) {
            val delegate = fetch(issue)
            assertThrows(IllegalStateException::class.java) {
                collectStocks(path, day) { endpoint, params ->
                    delegate(endpoint, params).also { reply ->
                        if ("basDt" in params && endpoint.contains("Price")) {
                            val body = reply["response"].asJsonObject["body"].asJsonObject
                            val rows = body["items"].asJsonObject["item"].asJsonArray
                            if (change == "missing") rows.remove(0)
                            else rows.add(JsonParser.parseString(basic.replace("A000010", "000010").replace("KOSPI", "KOSDAQ")))
                            body.addProperty("totalCount", rows.size())
                        }
                    }
                }
            }
            assertArrayEquals(old, Files.readAllBytes(path))
        }
    }

    @Test fun nextDayRemovalRequiresOfficialEndOfListingForTheSameSecurity() {
        val path = dir.root.toPath().resolve("published.json")
        val previous = StockSnapshot("previous", "2026-03-09",
            listOf(Listing("000015", "본주우", "발행법인", "KR7000011005")),
            listOf(DailyClose("000015", "2026-03-09", 1200, null, null, null, "2026-03-09T08:00:00Z")))
        val ended = issue.replace("\"lstgAbolDt\":\"\"", "\"lstgAbolDt\":\"20260310\"")
        fun update(issueRow: String?) {
            val delegate = fetch(issueRow)
            collectStocks(path, day) { endpoint, params ->
                delegate(endpoint, params).also { reply ->
                    if (endpoint.contains("Price")) {
                        val body = reply["response"].asJsonObject["body"].asJsonObject
                        body["items"].asJsonObject["item"].asJsonArray.remove(0)
                        body.addProperty("totalCount", 1)
                    }
                }
            }
        }
        Files.writeString(path, stockJson.toJson(previous))
        val original = Files.readAllBytes(path)
        for (unconfirmed in listOf(null, issue, ended.replace("20260310", "20260311"),
            ended.replace("\"lstgAbolDt\":\"20260310\"", "\"lstgAbolDt\":\"20260309\""),
            ended.replace("\"lstgAbolDt\":\"20260310\"", "\"lstgAbolDt\":\"20260311\""),
            ended.replace("000015","000115"), ended.replace("KR7000011005","KR7000011006"))) {
            val error = assertThrows(IllegalStateException::class.java) { update(unconfirmed) }
            assertTrue(error.message.orEmpty().contains("000015"))
            assertArrayEquals(original, Files.readAllBytes(path))
            assertEquals(1200L, StockStore(path).current()!!.detail("000015")!!.quote.priceKrw)
        }
        update(ended)
        assertNull(StockStore(path).current()!!.detail("000015"))
    }

    @Test fun incompleteHistoryCannotEraseAPreviouslyPublishedClose() {
        val path = dir.root.toPath().resolve("published.json")
        val delegate = fetch(issue)
        collectStocks(path, day) { endpoint, params ->
            delegate(endpoint, params).also { reply ->
                if ("beginBasDt" in params) {
                    val body = reply["response"].asJsonObject["body"].asJsonObject
                    val rows = body["items"].asJsonObject["item"].asJsonArray
                    rows.add(JsonParser.parseString(preferred.replace("20260310", "20260309")))
                    body.addProperty("totalCount", rows.size())
                }
            }
        }
        val before = Files.readAllBytes(path)
        assertThrows(IllegalStateException::class.java) { collectStocks(path, day, fetch = delegate) }
        assertArrayEquals(before, Files.readAllBytes(path))
    }

    @Test fun exactDayCloseIsKeptWhenAbsentFromRange() {
        val path = dir.root.toPath().resolve("published.json")
        val delegate = fetch(issue)
        collectStocks(path, day) { endpoint, params ->
            delegate(endpoint, params).also { reply ->
                if ("beginBasDt" in params) {
                    val body = reply["response"].asJsonObject["body"].asJsonObject
                    body["items"].asJsonObject["item"].asJsonArray.remove(0)
                    body.addProperty("totalCount", 1)
                }
            }
        }
        assertEquals(1200L, StockStore(path).current()!!.detail("000015")!!.quote.priceKrw)
    }
}
