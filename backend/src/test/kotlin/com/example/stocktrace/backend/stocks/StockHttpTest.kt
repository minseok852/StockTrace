package com.example.stocktrace.backend.stocks

import com.example.stocktrace.backend.disclosures.DartArchiveRepository
import com.example.stocktrace.backend.disclosures.DisclosureList
import com.example.stocktrace.backend.serve
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StockHttpTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun earlierFilingUsesHistoricalPricesAndSharesCompletedReads() {
        val today = LocalDate.parse("2026-12-01")
        val filedOn = LocalDate.parse("2026-09-21")
        val path = dir.root.toPath().resolve("catalog.json")
        val row = DailyClose("005380", "2026-11-27", 99, null, null, 0, "2026-11-28T00:00:00Z")
        val listing = Listing("005380", "현대차", "현대차", "KR7005380001")
        Files.writeString(path, stockJson.toJson(StockSnapshot("s", "2026-11-27", listOf(listing), listOf(row))))
        var calls = 0
        val store = StockStore(path, FilingHistory { stock, from, to ->
            calls++
            assertEquals(listing, stock)
            assertEquals(filedOn.minusDays(14), from)
            assertEquals(filedOn.plusDays(14), to)
            if (calls == 1) error("일시 장애")
            listOf(PricePoint("2026-09-18", 100), PricePoint("2026-09-21", 105))
        })
        assertThrows(StockDataUnavailable::class.java) { store.chart("005380", today, filedOn) }
        repeat(2) { assertEquals(listOf(100L, 105L), store.chart("005380", today, filedOn)!!.points.map { it.priceKrw }) }
        assertEquals(listOf(99L), store.chart("005380", today, null)!!.points.map { it.priceKrw })
        assertEquals(2, calls)
    }

    @Test fun annualWindowCombinesEarlierClosesWithSnapshotAndCachesProviderRead() {
        val today = LocalDate.parse("2026-12-01")
        val path = dir.root.toPath().resolve("annual.json")
        val listing = Listing("005380", "현대차", "현대차", "KR7005380001")
        val latest = DailyClose("005380", "2026-11-30", 282000, null, null, null, "2026-12-01T00:00:00Z")
        Files.writeString(path, stockJson.toJson(StockSnapshot("v", latest.date, listOf(listing), listOf(latest))))
        var calls = 0
        val earlier = PricePoint("2025-12-02", 100000)
        val store = StockStore(path, FilingHistory { stock, from, to ->
            calls++
            assertEquals(listing, stock)
            assertEquals(LocalDate.parse(earlier.date), from)
            assertEquals(LocalDate.parse("2026-11-29"), to)
            listOf(earlier)
        })
        repeat(2) {
            assertEquals(listOf(earlier, PricePoint(latest.date, latest.priceKrw)), store.chart("005380", today, null, 365)!!.points)
        }
        assertEquals(1, calls)
    }

    @Test fun normalEntryPointServesSnapshotAndKeepsAnOpenPageAcrossRefresh() {
        val path = dir.root.toPath().resolve("catalog.json")
        val store = StockStore(path)
        val repo = DartArchiveRepository(dir.root.toPath())
        val index = DisclosureList()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { e -> e.use { serve(it, repo, index, store) } }
        val client = HttpClient.newHttpClient()
        val today = LocalDate.now(stockZone)
        var snapshot = StockSnapshot(UUID.randomUUID().toString(), today.toString(), listOf(
            Listing("000660", "SK하이닉스", "SK하이닉스", "A"),
            Listing("005930", "삼성전자", "삼성전자", "B")),
            listOf(DailyClose("005930", today.minusDays(1).toString(), 72000, null, null, 0, "2026-11-28T00:00:00Z")))
        fun get(suffix: String, status: Int, error: String? = null): JsonObject {
            val url = URI("http://127.0.0.1:${server.address.port}/api/v1/stocks$suffix")
            val res = client.send(HttpRequest.newBuilder(url).build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(res.body(), status, res.statusCode())
            val body = JsonParser.parseString(res.body()).asJsonObject
            if (error != null) {
                assertEquals(error, body["code"].asString)
                assertTrue(body["message"].asString.isNotBlank())
                UUID.fromString(body["requestId"].asString)
            }
            return body
        }
        server.start()
        try {
            get("", 503, "SERVICE_UNAVAILABLE")
            Files.writeString(path, stockJson.toJson(snapshot))
            val page = get("?q=%20&limit=1", 200)
            assertEquals(2, page["total"].asInt)
            val next = "?limit=1&cursor=" + page["nextCursor"].asString
            assertEquals("005930", get(next, 200)["items"].asJsonArray.single().asJsonObject["stockCode"].asString)
            get("$next&q=sk", 400, "INVALID_ARGUMENT")
            val batch = get("?codes=005930,999999,000660,005930", 200)
            assertEquals(2, batch["total"].asInt)
            assertTrue(batch["nextCursor"].isJsonNull)
            assertEquals("005930", batch["items"].asJsonArray[0].asJsonObject["stockCode"].asString)
            val quote = get("/000660", 200)["quote"].asJsonObject
            assertEquals("UNAVAILABLE", quote["kind"].asString)
            assertTrue(quote["priceKrw"].isJsonNull)
            assertEquals(72000L, get("/005930/chart", 200)["points"].asJsonArray.single().asJsonObject["priceKrw"].asLong)
            for (days in listOf(7, 30, 365)) {
                val chart = get("/005930/chart?days=$days", 200)
                val week = if (days == 7) closedMarketWeek(today) else emptyList()
                assertEquals(week, chart["weekdays"].asJsonArray.map { it.asString })
                val from = week.firstOrNull() ?: today.minusDays(days - 1L).toString()
                val to = week.lastOrNull() ?: today.toString()
                assertEquals(from, chart["period"].asJsonObject["from"].asString)
                assertEquals(to, chart["period"].asJsonObject["to"].asString)
                val yesterday = today.minusDays(1).toString()
                assertEquals(listOf(yesterday).filter { it in from..to }, chart["points"].asJsonArray.map { it.asJsonObject["date"].asString })
            }
            get("/005930/chart?days=8", 400, "INVALID_ARGUMENT")
            get("/005930/chart?days=7&filedOn=$today", 400, "INVALID_ARGUMENT")
            val filing = today.minusDays(2)
            val window = get("/005930/chart?filedOn=$filing", 200)
            assertEquals(filing.minusDays(14).toString(), window["period"].asJsonObject["from"].asString)
            assertEquals(today.toString(), window["period"].asJsonObject["to"].asString)
            assertEquals(72000L, window["points"].asJsonArray.single().asJsonObject["priceKrw"].asLong)
            assertEquals(0, get("/005930/chart?filedOn=2020-01-01", 200)["points"].asJsonArray.size())
            get("/005930/chart?filedOn=2026-02-30", 400, "INVALID_ARGUMENT")
            get("/005930/chart?filedOn=${today.plusDays(1)}", 400, "INVALID_ARGUMENT")
            get("/005930?filedOn=$filing", 400, "INVALID_ARGUMENT")
            assertEquals(0, get("/000660/chart", 200)["points"].asJsonArray.size())
            assertEquals(0, get("?q=missing", 200)["total"].asInt)
            get("/999999", 404, "NOT_FOUND")
            get("?codes=000660,", 400, "INVALID_ARGUMENT")
            get("?limit=0", 400, "INVALID_ARGUMENT")
            get("?q=sk&q=SK", 400, "INVALID_ARGUMENT")
            snapshot = snapshot.copy(version = UUID.randomUUID().toString(), listings = snapshot.listings.take(1), closes = emptyList())
            Files.writeString(path, stockJson.toJson(snapshot))
            assertEquals(1, get("", 200)["total"].asInt)
            assertEquals(2, get(next, 200)["total"].asInt)
            Files.writeString(path, stockJson.toJson(snapshot.copy(listings = emptyList())))
            get(next, 410, "CURSOR_EXPIRED")
            Files.writeString(path, "{")
            get("", 503, "SERVICE_UNAVAILABLE")
        } finally {
            server.stop(0)
        }
    }
}
