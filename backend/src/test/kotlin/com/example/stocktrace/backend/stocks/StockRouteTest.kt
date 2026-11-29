package com.example.stocktrace.backend.stocks

import com.example.stocktrace.backend.serve
import com.example.stocktrace.backend.disclosures.*
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.*
import java.nio.file.Path
import org.junit.Assert.*
import org.junit.Test

class StockRouteTest {
    @Test fun invalidCodeReachesStockRoute() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { e -> e.use { serve(it, DartArchiveRepository(Path.of(".")), DisclosureList()) } }
        server.start()
        try {
            val request = HttpRequest.newBuilder(URI("http://127.0.0.1:${server.address.port}/api/v1/stocks/5930")).build()
            val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
            assertEquals(400, response.statusCode())
            assertEquals("INVALID_ARGUMENT", JsonParser.parseString(response.body()).asJsonObject["code"].asString)
        } finally {
            server.stop(0)
        }
    }
}
