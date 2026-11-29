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
