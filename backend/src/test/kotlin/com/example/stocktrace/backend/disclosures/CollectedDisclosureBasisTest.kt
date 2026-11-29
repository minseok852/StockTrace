package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.stocks.StockStore
import com.example.stocktrace.backend.stocks.collectStocks
import com.google.gson.JsonParser
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CollectedDisclosureBasisTest {
    @get:Rule val folder = TemporaryFolder()
    private val path get() = folder.root.toPath().resolve("stocks.json")
    private val store by lazy { StockStore(path) }
    private val issuesByDay = sortedMapOf<String, String>()

    private fun collect(day: String, count: Int = 1000, failIssuance: Boolean = false, isin: String = "KR7123456001") {
        val basDt = day.replace("-", "")
        val previousIsin = issuesByDay.values.lastOrNull()
        issuesByDay[basDt] = isin
        fun price(d: String) = """{"basDt":"$d","srtnCd":"123456","isinCd":"${issuesByDay.getValue(d)}","mrktCtg":"KOSDAQ","clpr":"1031","itmsNm":"예시"}"""
        collectStocks(path, LocalDate.parse(day)) { endpoint, params ->
            val rows = when {
                endpoint.contains("Krx") -> listOf("""{"basDt":"$basDt","srtnCd":"123456","isinCd":"$isin","mrktCtg":"KOSDAQ","itmsNm":"예시","corpNm":"예시"}""")
                endpoint.contains("Issu") -> {
                    if (failIssuance) throw java.io.IOException("offline")
                    val active = """{"basDt":"$basDt","itmsShrtnCd":"123456","isinCd":"$isin","scrsItmsKcd":"0101","stckParPrc":"100","issuStckCnt":"$count","lstgDt":"20250101"}"""
                    if (previousIsin == null || isin == previousIsin) listOf(active)
                    else listOf(active, """{"basDt":"$basDt","itmsShrtnCd":"123456","isinCd":"$previousIsin","lstgDt":"20250101","lstgAbolDt":"$basDt"}""")
                }
                "basDt" in params -> listOf(price(basDt))
                else -> issuesByDay.keys.map(::price)
            }
            JsonParser.parseString("""{"response":{"header":{"resultCode":"00"},"body":{"pageNo":1,"totalCount":${rows.size},"items":{"item":[${rows.joinToString()}]}}}}""").asJsonObject
        }
    }

    private fun status(traded: String): String {
        val row = Transaction(1, traded, "보통주", "장내매수", 1, 1022.toBigDecimal(), PriceComparison("NO_QUOTE"))
        val detail = DisclosureDetail("20261127000001", "2026-11-27", null, "123456", "예시",
            null, null, null, null, false, Holdings(null,null,null,null), listOf(row))
        return detail.withStockPrices(store).transactions!!.single().priceComparison.status
    }

    @Test fun twoPublishedDaysExtendEvidenceAndCorrectionsGapsAndMissingObservationsBreakIt() {
        val first = "2026-11-23"
        collect(first)
        collect("2026-11-24")
        assertEquals("AVAILABLE", status(first))
        collect("2026-11-24", count = 2000)
        assertEquals("BASIS_UNVERIFIED", status(first))
        assertEquals("AVAILABLE", status("2026-11-24"))
        collect("2026-11-26", count = 2000)
        assertEquals("BASIS_UNVERIFIED", status("2026-11-24"))
        assertEquals("AVAILABLE", status("2026-11-26"))
        collect("2026-11-27", failIssuance = true)
        assertEquals("BASIS_UNVERIFIED", status("2026-11-26"))
    }

    @Test fun reusedCodeDoesNotCarryDenominationAcrossIsins() {
        collect("2026-11-23")
        collect("2026-11-24", isin = "KR7123456002")
        assertEquals("BASIS_UNVERIFIED", status("2026-11-23"))
        assertEquals("AVAILABLE", status("2026-11-24"))
    }
}
