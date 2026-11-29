package com.example.stocktrace.account

import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccountStocksTest {
    private fun checkRequest(status: Int, json: String, check: (AccountStocks) -> Unit): String {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val request = FutureTask {
                server.accept().use { client ->
                    val input = client.getInputStream().bufferedReader()
                    val path = input.readLine()
                    while (!input.readLine().isNullOrEmpty()) { /* consume headers */ }
                    val bytes = json.toByteArray()
                    val headers = "HTTP/1.1 $status Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().apply { write(headers.toByteArray()); write(bytes); flush() }
                    path
                }
            }
            Thread(request).start()
            check(AccountStocks("http://127.0.0.1:${server.localPort}/api/v1"))
            return request.get(5, TimeUnit.SECONDS)
        }
    }

    @Test fun favoritesJoinByCodeAndKeepUnavailableOrMissingStocks() {
        val json = """{"items":[{"stockCode":"000660","stockName":"SK","quote":{"priceKrw":null}},
            {"stockCode":"005930","stockName":"삼성","quote":{"priceKrw":73000}}]}"""
        val path = checkRequest(200, json) { api ->
            val stocks = runBlocking { api.favorites(linkedSetOf("005930", "000660", "090909")) }
            assertEquals(listOf("005930", "000660", "090909"), stocks.map { it.code })
            assertEquals(listOf(73000L, null, null), stocks.map { it.price })
        }
        assertEquals("GET /api/v1/stocks?codes=005930,000660,090909 HTTP/1.1", path)
    }

    @Test fun serviceFailureRemainsAnError() {
        checkRequest(503, """{"code":"SERVICE_UNAVAILABLE"}""") { api ->
            assertTrue(runCatching { runBlocking { api.search("삼성") } }.isFailure)
        }
    }
}
