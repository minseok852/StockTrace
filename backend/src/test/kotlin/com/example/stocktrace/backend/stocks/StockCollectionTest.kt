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

    @Test fun pagesCatalogAndFiltersApproximatePriceMatchesBeforePublishing() {
        val path = folder.root.toPath().resolve("catalog.json")
        val queries = mutableListOf<Map<String,String>>()
        val fetch: StockFetch = { endpoint, params ->
            queries += params
            val rows = when {
                endpoint.contains("Krx") && params["basDt"] == "20261128" -> emptyList()
                endpoint.contains("Krx") -> listOf("""{"basDt":"20261127","mrktCtg":"KOSPI","srtnCd":"A005930","itmsNm":"테스트","corpNm":"테스트법인","isinCd":"KR7005930003"}""")
                params["pageNo"] == "1" -> listOf("""{"srtnCd":"005931","basDt":"20261126","clpr":"1"}""")
                else -> listOf("""{"srtnCd":"005930","basDt":"20261127","clpr":"72000","fltRt":"1.25","vs":"100","trqu":"0"}""")
            }
            val total = if (endpoint.contains("Krx")) rows.size else 2
            JsonParser.parseString("""{"response":{"header":{"resultCode":"00"},"body":{"pageNo":${params["pageNo"]},"totalCount":$total,"items":{"item":[${rows.joinToString()}]}}}}""").asJsonObject
        }
        collectStocks(path, day, fetch)
        val stock = StockStore(path).current()!!.detail("005930")!!
        assertEquals(72000L, stock.quote.priceKrw)
        assertEquals("1.25", stock.quote.changePercent.toString())
        assertEquals(0L, stock.quote.volumeShares)
        assertTrue(queries.any { it["likeSrtnCd"] == "005930" && it["beginBasDt"] == "20261030" && it["pageNo"] == "2" })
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
        assertTrue(lateQueries.any { it["likeSrtnCd"] == "005930" && it["beginBasDt"] == "20261127" })
    }
}
