package com.example.stocktrace.backend.stocks

import com.google.gson.JsonParser
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StockCollectionTest {
    @get:Rule val folder = TemporaryFolder()
    private val day = LocalDate.parse("2026-11-28")
    private fun dailyIdentity(date: String) =
        """{"basDt":"$date","mrktCtg":"KOSPI","srtnCd":"005930","isinCd":"KR7005930003","itmsNm":"테스트"}"""

    @Test fun collectsFirstAndLastDayOnlyForTheListedSecurity() {
        val path = folder.root.toPath().resolve("dates.json")
        collectStocks(path, day) { endpoint, params ->
            val rows = if (endpoint.contains("Krx")) {
                listOf("""{"basDt":"20261128","mrktCtg":"KOSPI","srtnCd":"A005930","itmsNm":"테스트","corpNm":"테스트","isinCd":"KR7005930003"}""")
            } else if ("basDt" in params) {
                listOf(dailyIdentity(params.getValue("basDt")))
            } else {
                listOf("20261029", "20261030", "20261128", "20261129").flatMap { date ->
                    listOf("KR7005930003", "OTHER").map { isin -> date to isin }
                }.filter { (date, _) -> date > params.getValue("beginBasDt") && date < params.getValue("endBasDt") }
                    .map { (date, isin) ->
                        val price = if (isin == "OTHER") 999 else 123
                        """{"srtnCd":"005930","isinCd":"$isin","basDt":"$date","clpr":"$price"}"""
                    }
            }
            JsonParser.parseString("""{"response":{"header":{"resultCode":"00"},"body":{"pageNo":1,"totalCount":${rows.size},"items":{"item":[${rows.joinToString()}]}}}}""").asJsonObject
        }
        val chart = StockStore(path).current()!!.chart("005930", day)!!
        assertEquals(listOf(PricePoint("2026-10-30",123), PricePoint("2026-11-28",123)), chart.points)
    }

    @Test fun pagesCatalogAndFiltersApproximatePriceMatchesBeforePublishing() {
        val path = folder.root.toPath().resolve("catalog.json")
        val queries = mutableListOf<Map<String,String>>()
        val fetch: StockFetch = { endpoint, params ->
            queries += params
            val rows = when {
                endpoint.contains("Krx") && params["basDt"] == "20261128" -> emptyList()
                endpoint.contains("Krx") -> listOf("""{"basDt":"20261127","mrktCtg":"KOSPI","srtnCd":"A005930","itmsNm":"테스트","corpNm":"테스트법인","isinCd":"KR7005930003"}""")
                "basDt" in params -> listOf(dailyIdentity(params.getValue("basDt")))
                params["pageNo"] == "1" -> listOf("""{"srtnCd":"005931","basDt":"20261126","clpr":"1"}""")
                else -> listOf("""{"srtnCd":"005930","isinCd":"KR7005930003","basDt":"20261127","clpr":"72000","fltRt":"1.25","vs":"100","trqu":"0"}""")
            }
            val total = if ("basDt" in params) rows.size else 2
            JsonParser.parseString("""{"response":{"header":{"resultCode":"00"},"body":{"pageNo":${params["pageNo"]},"totalCount":$total,"items":{"item":[${rows.joinToString()}]}}}}""").asJsonObject
        }
        assertThrows(IllegalStateException::class.java) {
            collectStocks(path, day, publish = { error("Firestore unavailable") }, fetch = fetch)
        }
        assertFalse(Files.exists(path))
        var published: StockSnapshot? = null
        collectStocks(path, day, publish = { published = it }, fetch = fetch)
        assertEquals(readStockSnapshot(path), published)
        val stock = StockStore(path).current()!!.detail("005930")!!
        assertEquals(72000L, stock.quote.priceKrw)
        assertEquals("1.25", stock.quote.changePercent.toString())
        assertEquals(0L, stock.quote.volumeShares)
        assertTrue(queries.any { "likeSrtnCd" !in it && it["beginBasDt"] == "20261029" && it["endBasDt"] == "20261129" && it["pageNo"] == "2" })
        val before = Files.readString(path)
        assertThrows(IllegalStateException::class.java) { collectStocks(path, day) { _, _ -> error("offline") } }
        assertEquals(before, Files.readString(path))
        val broken = JsonParser.parseString(before).asJsonObject
        broken["closes"].asJsonArray[0].asJsonObject.remove("priceKrw")
        Files.writeString(path, broken.toString())
        assertThrows(StockDataUnavailable::class.java) { StockStore(path).current() }
        Files.writeString(path, before)
        val lateQueries = mutableListOf<Map<String,String>>()
        collectStocks(path, day.plusMonths(2)) { endpoint, params ->
            lateQueries += params
            val reply = fetch(endpoint, params)
            if (endpoint.contains("Krx")) {
                reply["response"].asJsonObject["body"].asJsonObject["items"].asJsonObject["item"].asJsonArray
                    .forEach { it.asJsonObject.addProperty("basDt", params["basDt"]) }
            }
            reply
        }
        assertTrue(lateQueries.any { "likeSrtnCd" !in it && it["beginBasDt"] == "20261126" })
    }
}
