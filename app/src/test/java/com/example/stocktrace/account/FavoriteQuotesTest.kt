package com.example.stocktrace.account

import com.example.stocktrace.home.data.StatusException
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FavoriteQuotesTest {
    @Test fun batchesSavedCodesAndKeepsQuoteDatesMissingValuesAndZeroVolume() = runBlocking {
        val codes = linkedSetOf("005930", "005380", "000660")
        (1..48).mapTo(codes) { it.toString().padStart(6, '0') }
        val queries = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/v1/stocks") { request ->
            val query = request.requestURI.rawQuery
            queries += query
            val json = when {
                query == "codes=999999" -> """{"code":"SERVICE_UNAVAILABLE"}"""
                query.startsWith("codes=005930,") -> """{"items":[
                    {"stockCode":"000660","stockName":"SK하이닉스","quote":{"kind":"UNAVAILABLE","priceKrw":null}},
                    {"stockCode":"005380","stockName":"현대차","quote":{"kind":"CLOSE","priceKrw":282000,
                    "changePercent":4.83,"volumeShares":731904,"tradingDate":"2026-11-30"}},
                    {"stockCode":"005930","stockName":"삼성전자","quote":{"kind":"CLOSE","priceKrw":115000,
                    "changePercent":-0.50,"volumeShares":0,"tradingDate":"2026-11-27"}}]}"""
                else -> """{"items":[]}"""
            }
            val bytes = json.toByteArray()
            request.use {
                it.sendResponseHeaders(if (query == "codes=999999") 503 else 200, bytes.size.toLong())
                it.responseBody.write(bytes)
            }
        }
        server.start()
        try {
            val api = AccountStocks("http://127.0.0.1:${server.address.port}/api/v1")
            assertTrue(api.favorites(emptySet()).isEmpty())
            assertTrue(queries.isEmpty())
            val stocks = api.favorites(codes)
            assertEquals(codes.toList(), stocks.map { it.code })
            assertEquals(codes.chunked(50).map { "codes=" + it.joinToString(",") }, queries)
            assertEquals(0L, stocks.first().volumeShares)
            assertEquals("-0.50".toBigDecimal(), stocks.first().changePercent)
            assertEquals("2026-11-27", stocks.first().tradingDate)
            val hyundai = stocks[1]
            assertEquals("현대차", hyundai.name)
            assertEquals(282000L, hyundai.price)
            assertEquals("4.83".toBigDecimal(), hyundai.changePercent)
            assertEquals(731904L, hyundai.volumeShares)
            assertEquals("2026-11-30", hyundai.tradingDate)
            assertEquals("SK하이닉스", stocks[2].name)
            assertNull(stocks[2].volumeShares)
            assertNull(stocks[2].price)
            assertNull(stocks.last().price)
            val error = runCatching { api.favorites(setOf("999999")) }.exceptionOrNull()
            assertEquals(503, (error as StatusException).status)
        } finally {
            server.stop(0)
        }
    }
}
