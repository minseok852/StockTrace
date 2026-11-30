package com.example.stocktrace.home

import com.example.stocktrace.home.data.*
import com.example.stocktrace.home.state.*
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class HomeDataTest {
    @Test fun rejectedViewDoesNotFollowRedirectOrAcceptAResponseBody() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val attempts = AtomicInteger()
        server.createContext("/stocks/005930/views") { exchange ->
            exchange.use {
                val status = listOf(401, 307, 200)[attempts.getAndIncrement()]
                if (status == 307) it.responseHeaders.add("Location", "/forward")
                it.sendResponseHeaders(status, -1)
            }
        }
        val forwarded = AtomicInteger()
        server.createContext("/forward") { exchange ->
            forwarded.incrementAndGet()
            exchange.use { it.sendResponseHeaders(204, -1) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:" + server.address.port + "/stocks/005930/views"
            for (status in listOf(401, 307, 200)) {
                val failure = runCatching { postStockView(url, "fixture-id-token") }.exceptionOrNull()
                assertEquals(status, (failure as? StatusException)?.status)
            }
            assertEquals(0, forwarded.get())
        } finally {
            server.stop(0)
        }
    }

    @Test fun publicViewerCountsRefreshOnlyAfterRecordedDetailEntry() = runBlocking {
        val requests = java.util.concurrent.CopyOnWriteArrayList<String>()
        val count = AtomicInteger(7)
        var token: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val uri = exchange.requestURI.toString()
            val method = exchange.requestMethod
            val auth = exchange.requestHeaders.getFirst("Authorization")
            requests.add("$method $uri")
            exchange.use {
                if (method == "POST" && uri == "/stocks/005930/views" && auth == "Bearer fixture-id-token"
                    && it.requestBody.read() == -1) {
                    count.incrementAndGet()
                    it.sendResponseHeaders(204, -1)
                } else if (method == "GET" && auth == null) {
                    val page = when (uri) {
                        "/stocks/rankings?sort=MOST_VIEWED&limit=3" -> 1..3 to null
                        "/stocks/rankings?sort=MOST_VIEWED&limit=20" -> 1..20 to "second"
                        "/stocks/rankings?sort=MOST_VIEWED&limit=20&cursor=second" -> 21..40 to "third"
                        else -> error(uri)
                    }
                    val rows = page.first.joinToString(",") { rank ->
                        val code = if (rank == 24) "005930" else rank.toString().padStart(6, '0')
                        """{"rank":$rank,"viewerCount":${count.get()},"stock":{"stockCode":"$code","stockName":"$code","quote":{"kind":"CLOSE","source":"fixture"}}}"""
                    }
                    val cursor = page.second?.let { value -> "\"$value\"" } ?: "null"
                    val response = """{"asOf":"v${count.get()}","items":[$rows],"nextCursor":$cursor}""".toByteArray()
                    it.sendResponseHeaders(200, response.size.toLong())
                    it.responseBody.write(response)
                } else it.sendResponseHeaders(401, -1)
            }
        }
        server.start()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val cache = MemoryCache()
        val base = "http://127.0.0.1:" + server.address.port
        val home = HomeController(scope, base, cache, idToken = { token })
        try {
            withTimeout(6000) {
                home.selectSort(HomeSort.MOST_VIEWED)
                home.state.first { it.stocks.data?.items?.firstOrNull()?.viewerCount == 7L }
                home.openFullList(HomeSort.MOST_VIEWED)
                home.state.first { it.fullList.data?.items?.firstOrNull()?.viewerCount == 7L }
                home.loadMore()
                val snapshot = home.state.first { it.fullList.data?.items?.size == 40 }.fullList
                home.onStockDetailOpened("005930")
                yield()
                assertEquals(3, requests.size)
                token = "fixture-id-token"
                home.onStockDetailOpened("005930")
                home.state.first { it.stocks.data?.items?.firstOrNull()?.viewerCount == 8L }
                assertEquals(snapshot, home.state.value.fullList)
                assertEquals("third", snapshot.data?.nextCursor)
                assertEquals("005930", snapshot.data?.items?.get(23)?.stockCode)
                assertEquals(1, requests.count { it.startsWith("POST ") })
                home.closeFullList()
                home.openFullList(HomeSort.MOST_VIEWED)
                home.state.first { it.fullList.data?.asOf == "v8" }
                assertEquals(20, home.state.value.fullList.data?.items?.size)
                for (limit in listOf(3, 20)) {
                    val saved = cache.get("$base/stocks/rankings?sort=MOST_VIEWED&limit=$limit")!!
                    assertEquals(8L, rankPage(JsonParser.parseString(saved.body).asJsonObject, viewed = true).items.first().viewerCount)
                    assertFalse(saved.body.contains("fixture-id-token"))
                }
            }
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }

    @Test fun indicatorUnitsAndUnavailableComparisonsRemainDistinct() {
        val data = JsonParser.parseString("""{"items":[
          {"symbol":"KOSPI","unit":"POINT","source":"금융위원회","status":"DELAYED",
           "value":2600.00,"changeValue":null,"changePercent":0,"referenceDate":"2026-09-29"},
          {"symbol":"USD_KRW","unit":"KRW_PER_USD","source":"한국수출입은행","status":"AVAILABLE",
           "value":1342.7,"changeValue":-1.2,"changePercent":null,"referenceDate":"2026-11-27"}
        ]}""").asJsonObject
        val (index, fx) = marketRows(data)
        assertEquals("DELAYED", index.status)
        assertEquals("2026-09-29", index.referenceDate)
        assertEquals("0", index.changePercent?.toPlainString())
        assertNull(index.changeValue)
        assertEquals("KRW_PER_USD", fx.unit)
        assertEquals("-1.2", fx.changeValue?.toPlainString())
        assertNull(fx.changePercent)
    }

    private class MemoryCache : HomeCache {
        private val values = mutableMapOf<String, SavedResponse>()
        override fun get(key: String) = values[key]
        override fun put(key: String, response: SavedResponse) { values[key] = response }
    }

    @Test fun cursorRetriesAndSwitchDuringAppend() = runBlocking {
        val firstPages = AtomicInteger()
        val continuations = AtomicInteger()
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val workers = Executors.newCachedThreadPool()
        server.executor = workers
        server.createContext("/stocks/rankings") { exchange ->
            val query = exchange.requestURI.rawQuery
            var status = 200
            val body = when (query) {
                "sort=VOLUME&limit=20" -> {
                    firstPages.incrementAndGet()
                    """{"asOf":"version","items":[],"nextCursor":"next/1"}"""
                }
                "sort=VOLUME&limit=20&cursor=next%2F1" -> {
                    status = when (continuations.incrementAndGet()) {
                        1 -> 503
                        2 -> 410
                        else -> {
                            entered.complete(Unit)
                            release.await(5, TimeUnit.SECONDS)
                            200
                        }
                    }
                    """{"asOf":"version","items":[],"nextCursor":null,"code":"CURSOR_EXPIRED"}"""
                }
                "sort=LOSERS&limit=20" -> """{"asOf":"losers","items":[],"nextCursor":null}"""
                else -> error(query)
            }.toByteArray()
            exchange.use {
                runCatching {
                    it.sendResponseHeaders(status, body.size.toLong())
                    it.responseBody.write(body)
                }
            }
        }
        server.start()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val home = HomeController(scope, "http://127.0.0.1:" + server.address.port, MemoryCache())
        try {
            withTimeout(8000) {
                home.openFullList(HomeSort.VOLUME)
                home.state.first { it.fullList.data != null }
                home.loadMore()
                home.state.first { it.appendFailure?.httpStatus == 503 }
                home.loadMore()
                home.state.first { it.appendFailure?.httpStatus == 410 }
                home.loadMore()
                home.state.first { !it.fullList.loading && it.appendFailure == null }
                assertEquals(2, firstPages.get())
                home.loadMore()
                home.loadMore()
                entered.await()
                home.openFullList(HomeSort.LOSERS)
                release.countDown()
                home.state.first { it.fullList.data?.asOf == "losers" }
                home.closeFullList()
                assertEquals(3, continuations.get())
                assertNull(home.state.value.fullList.data)
            }
        } finally {
            release.countDown()
            scope.cancel()
            server.stop(0)
            workers.shutdownNow()
        }
    }
    @Test fun emptySuccessAndOfflineFallbackRemainScopedToTheQuery() = runBlocking {
        val responses = mutableMapOf(
            "/insider-trades/rankings?side=BUY&limit=3&period=LATEST_COMPLETE" to
                """{"asOf":"snapshot","items":[],"nextCursor":null,"period":{"from":"2026-10-31","to":"2026-11-29"}}""",
            "/stocks/rankings?sort=VOLUME&limit=3" to """{"asOf":"snapshot","items":[],"nextCursor":null}""",
            "/disclosures?limit=2" to """{"items":[]}"""
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = responses[exchange.requestURI.toString()]
            val bytes = (body ?: """{"code":"SERVICE_UNAVAILABLE"}""").toByteArray()
            exchange.sendResponseHeaders(if (body == null) 503 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val cache = MemoryCache()
        fun controller() = HomeController(scope, "http://127.0.0.1:" + server.address.port, cache) { 123L }
        try {
            withTimeout(8000) {
                val home = controller()
                home.refresh()
                val ready = home.state.first { it.stocks.data != null && it.market.failure != null && it.disclosures.data != null }
                val insiders = home.state.first { it.insiders.data != null || it.insiders.failure != null }.insiders.data
                assertEquals("2026-10-31", insiders?.periodFrom)
                assertEquals("2026-11-29", insiders?.periodTo)
                assertEquals(emptyList<RankedStock>(), ready.stocks.data!!.items)
                assertEquals(503, ready.market.failure!!.httpStatus)
                assertNull(ready.market.data)
                responses.clear()
                val reopened = controller()
                reopened.refresh()
                val offline = reopened.state.first { it.stocks.failure != null }
                assertEquals(123L, offline.stocks.savedAtMillis)
                assertTrue(offline.stocks.data!!.items.isEmpty())
                reopened.selectSort(HomeSort.GAINERS)
                assertNull(reopened.state.first { it.sort == HomeSort.GAINERS && it.stocks.failure != null }.stocks.data)
                reopened.selectSort(HomeSort.MOST_VIEWED)
                assertEquals(503, reopened.state.first { it.stocks.failure != null }.stocks.failure?.httpStatus)
            }
        } finally {
            scope.cancel()
            server.stop(0)
        }
    }
}
