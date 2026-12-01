package com.example.stocktrace.search

import com.example.stocktrace.account.AccountStocks
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class StockSearchTest {
    private val firstRow = """{"stockCode":"000660","stockName":"SK하이닉스","quote":{"priceKrw":1110000,"tradingDate":"2026-11-27"}}"""
    private val secondRow = """{"stockCode":"000661","stockName":"둘째","quote":{"priceKrw":null,"tradingDate":null}}"""

    private fun page(total: Int, row: String = "", next: String = "null") =
        """{"total":$total,"items":[$row],"nextCursor":$next}"""

    private fun exercise(reply: (String) -> Pair<Int, String>, check: suspend (StockSearchActions) -> Unit) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val workers = Executors.newCachedThreadPool()
        server.executor = workers
        server.createContext("/api/v1/stocks") { exchange ->
            val (status, body) = reply(exchange.requestURI.rawQuery.orEmpty())
            val bytes = body.toByteArray()
            exchange.use {
                if (status == -1) return@use
                runCatching {
                    it.sendResponseHeaders(status, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
        }
        server.start()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val api = AccountStocks("http://127.0.0.1:" + server.address.port + "/api/v1")
            withTimeout(10000) { check(createStockSearchActions(api, scope)) }
        } finally {
            scope.cancel()
            server.stop(0)
            workers.shutdownNow()
        }
    }

    @Test fun catalogTotalPaginationAndRetryKeepSameQueryAndOpaqueCursor() {
        val firstPages = AtomicInteger()
        val continuations = AtomicInteger()
        exercise({ query ->
            when (query) {
                "limit=20" -> { firstPages.incrementAndGet(); 200 to page(2, firstRow, "\"abc+/=\"") }
                "limit=20&cursor=abc%2B%2F%3D" -> when (continuations.incrementAndGet()) {
                    1 -> 503 to """{"code":"SERVICE_UNAVAILABLE"}"""
                    else -> 200 to page(2, secondRow)
                }
                else -> 400 to "{}"
            }
        }) { search ->
            search.start()
            search.start()
            val first = search.state.first { it.total == 2 }
            assertEquals("000660", first.items.single().code)
            assertEquals("2026-11-27", first.items.single().tradingDate)
            search.loadMore()
            search.loadMore()
            val failed = search.state.first { it.failure?.httpStatus == 503 }
            assertEquals(first.items, failed.items)
            assertEquals(first.nextCursor, failed.nextCursor)
            search.retry()
            val last = search.state.first { it.items.size == 2 }
            assertEquals(listOf("000660", "000661"), last.items.map { it.code })
            assertNull(last.items.last().price)
            assertNull(last.nextCursor)
            assertEquals(1, firstPages.get())
            assertEquals(2, continuations.get())
        }
    }

    @Test fun newerInputReplacesPendingQueryAndHandlesEmptyAndExpiredResults() {
        val delayed = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val newPages = AtomicInteger()
        exercise({ query ->
            when (query) {
                "q=%EC%82%BC%EC%84%B1&limit=20" -> {
                    delayed.complete(Unit)
                    release.await(4, TimeUnit.SECONDS)
                    200 to page(1, secondRow)
                }
                "q=000660&limit=20" -> if (newPages.incrementAndGet() == 1) 200 to page(2, firstRow, "\"old\"")
                    else 200 to page(1, firstRow)
                "q=000660&limit=20&cursor=old" -> 410 to """{"code":"CURSOR_EXPIRED"}"""
                "q=missing&limit=20" -> 200 to page(0)
                else -> 400 to "{}"
            }
        }) { search ->
            try {
                search.setQuery("삼성")
                delayed.await()
                search.setQuery(" 000660 ")
                val latest = search.state.first { it.total == 2 }
                release.countDown()
                assertEquals(" 000660 ", latest.query)
                assertEquals(1110000L, latest.items.single().price)
                search.loadMore()
                search.state.first { it.failure?.httpStatus == 410 }
                search.retry()
                assertNull(search.state.first { it.total == 1 }.nextCursor)
                search.setQuery("missing")
                assertNull(search.state.value.total)
                assertTrue(search.state.first { it.total == 0 }.items.isEmpty())
            } finally {
                release.countDown()
            }
        }
    }

    @Test fun catalogFailureRemainsUnknownUntilSuccessfulRetryAndClearingReturnsToCatalog() {
        val catalogAttempts = AtomicInteger()
        exercise({ query ->
            when (query) {
                "limit=20" -> if (catalogAttempts.incrementAndGet() == 1) 503 to """{"code":"SERVICE_UNAVAILABLE"}"""
                    else 200 to page(1, firstRow)
                "q=missing&limit=20" -> 200 to page(0)
                else -> 400 to "{}"
            }
        }) { search ->
            search.start()
            assertNull(search.state.first { it.failure?.httpStatus == 503 }.total)
            search.retry()
            assertEquals("000660", search.state.first { it.total == 1 }.items.single().code)
            search.setQuery("missing")
            assertNull(search.state.first { it.total == 0 }.failure)
            search.setQuery("")
            assertEquals("", search.state.first { it.total == 1 }.query)
            assertEquals(3, catalogAttempts.get())
        }
    }

    @Test fun connectionFailureDiffersFromMalformedSuccess() = exercise({ query ->
        if (query == "limit=20") 200 to "broken" else -1 to ""
    }) { search ->
        search.start()
        val malformed = search.state.first { it.failure != null }
        assertNull(malformed.total)
        assertFalse(malformed.failure!!.isNetworkFailure)
        search.setQuery("disconnected")
        val disconnected = search.state.first { it.failure != null }
        assertTrue(disconnected.failure!!.isNetworkFailure)
        assertNull(disconnected.failure.httpStatus)
    }
}
