package com.example.stocktrace.backend.rankings

import com.example.stocktrace.backend.stocks.*
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import java.time.Instant
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StockViewRouteTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun validatesIdentityStockAndBodyBeforeRecording() {
        val path = files.root.toPath().resolve("catalog.json")
        Files.writeString(path, stockJson.toJson(StockSnapshot("v1", "2026-11-30",
            listOf(Listing("005930", "stock", "issuer", "isin")), emptyList())))
        val stocks = StockStore(path)
        val views = ViewerCounts(files.root.toPath().resolve("views.db"))
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use { recordStockView(it, it.requestURI.path.drop(1), stocks, views) { token ->
                when (token) {
                    "valid" -> "private"
                    "unavailable" -> error("auth service unavailable")
                    else -> null
                }
            } }
        }
        val client = HttpClient.newHttpClient()
        fun post(status: Int, code: String = "005930", token: String? = null, body: String = "") {
            val builder = HttpRequest.newBuilder(URI("http://127.0.0.1:${server.address.port}/$code"))
            token?.let { builder.header("Authorization", "Bearer $it") }
            val res = client.send(builder.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(res.body(), status, res.statusCode())
            if (status == 204) assertEquals("", res.body()) else assertTrue(res.body().contains("requestId"))
        }
        server.start()
        try {
            post(401)
            post(401, token = "invalid")
            post(400, "bad", "valid")
            post(400, token = "valid", body = """{"uid":"client"}""")
            post(404, "999999", "valid")
            post(503, token = "unavailable")
            assertTrue(views.counts(Instant.now()).isEmpty())
            post(204, token = "valid")
            post(204, token = "valid")
            assertEquals(mapOf("005930" to 1L), views.counts(Instant.now()))
        } finally {
            server.stop(0)
        }
    }
}
