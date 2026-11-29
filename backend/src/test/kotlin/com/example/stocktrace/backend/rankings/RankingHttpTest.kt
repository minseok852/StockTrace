package com.example.stocktrace.backend.rankings

import com.example.stocktrace.backend.serve
import com.example.stocktrace.backend.disclosures.DartArchiveRepository
import com.example.stocktrace.backend.disclosures.DisclosureList
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import org.junit.Assert.*
import org.junit.Test

class RankingHttpTest {
    @Test fun invalidSortReachesRankingRoute() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.use { serve(it, DartArchiveRepository(Path.of(".")), DisclosureList()) }
        }
        server.start()
        try {
            val uri = URI("http://127.0.0.1:${server.address.port}/api/v1/stocks/rankings?sort=BAD")
            val result = HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri).build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(result.body(), 400, result.statusCode())
            assertTrue(result.body().contains("INVALID_ARGUMENT"))
        } finally {
            server.stop(0)
        }
    }
}
