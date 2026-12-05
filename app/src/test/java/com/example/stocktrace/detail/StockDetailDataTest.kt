package com.example.stocktrace.detail

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.state.TradeSide
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class StockDetailDataTest {
    private val code = "005930"
    private val metadata = """"year":2026,"referenceDate":"2025-12-31","dataMode":"EXAMPLE""""
    private val years = """{"items":[{$metadata}]}"""
    private val company = """{"stockCode":"005930","stockName":"삼성전자","quote":{"priceKrw":179100,
       "changeKrw":7800,"changePercent":4.55,"volumeShares":14441255,"kind":"CLOSE","tradingDate":"2026-11-27","source":"금융위"}}"""
    private val report = """{"receiptNo":"20261127000001","filedOn":"2026-11-27","stockCode":"005935","companyName":"삼성전자",
       "reporterName":"공시인","position":null,"isCorrection":false,"direction":"DECREASE","holdingDeltaShares":-250,
       "tradeRowCount":1,"tradePreview":[{"rowNo":2,"changedOn":"2026-11-25","reason":"장내매수","deltaShares":15,"unitPriceKrw":1234.5}]}"""
    private val period = """{"from":"2026-10-30","to":"2026-11-28"}"""
    private fun testServer(reply: (String) -> Pair<Int,String>, check: suspend (StockDetailActions,List<String>) -> Unit) = runBlocking {
        val requests = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        server.createContext("/api/v1") { exchange ->
            val path = exchange.requestURI.toString().removePrefix("/api/v1")
            requests += path
            val (status, body) = reply(path)
            val bytes = body.toByteArray()
            exchange.use {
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
            withTimeout(10000) { check(createStockDetailActions(api, scope),requests) }
        } finally {
            scope.cancel()
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test fun chartTracksSelectedFilingAndReturnsToRecentCloses() {
        val failureCount = AtomicInteger()
        val path = "/stocks/$code/chart?days=7"
        val selected = "/stocks/$code/chart?filedOn=2026-09-21"
        testServer({ url ->
            when {
                url == selected && failureCount.getAndIncrement() == 0 -> 503 to "{}"
                url == path || url == selected -> 200 to """{"stockCode":"005930","period":$period,
                    "source":"금융위","status":"UNAVAILABLE","points":[]}"""
                else -> 404 to "{}"
            }
        }) { actions, requests ->
            actions.open(code)
            actions.state.first { it.chart.data != null }
            actions.showChart("2026-09-21")
            actions.state.first { it.chart.failure?.httpStatus == 503 }
            actions.retry(DetailArea.CHART)
            actions.state.first { it.chart.data != null && it.chartFiledOn == "2026-09-21" }
            actions.showChart("2026-09-21")
            actions.showChart(null)
            actions.state.first { it.chartFiledOn == null && it.chart.data != null }
            assertEquals(2, requests.count { it == selected })
            assertEquals(2, requests.count { it == path })
        }
    }

    @Test fun chartPeriodSwitchCancelsPreviousAndRestoresSelectedRangeAfterFiling() {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        testServer({ path ->
            if (path.endsWith("days=30")) { entered.complete(Unit); release.await(4, TimeUnit.SECONDS) }
            if (path.startsWith("/stocks/$code/chart?")) 200 to """{"stockCode":"005930","period":$period,
                "source":"$path","status":"AVAILABLE","points":[{"date":"2026-11-27","priceKrw":120}]}"""
            else 404 to "{}"
        }) { actions, requests ->
            try {
                actions.open(code)
                actions.state.first { it.chart.data != null }
                actions.showChartDays(30)
                entered.await()
                actions.showChartDays(365)
                actions.showChartDays(365)
                release.countDown()
                val annual = actions.state.first { it.chart.data?.source?.endsWith("days=365") == true }
                assertEquals(365, annual.chartDays)
                assertTrue(annual.chart.data!!.points.none { it.date == annual.chart.data.to })
                actions.showChart("2026-11-27")
                actions.state.first { it.chart.data?.source?.contains("filedOn") == true }
                actions.showChart(null)
                actions.state.first { it.chart.data?.source?.endsWith("days=365") == true }
                assertEquals(2, requests.count { it.endsWith("days=365") })
            } finally { release.countDown() }
        }
    }

    @Test fun receiptRowsDeduplicateRetryAndPreserveMissingVersusEmpty() {
        val ids = listOf("20261127000001", "20261127000002", "20261127000003")
        val list = ids.joinToString(",") { report.replace(ids.first(), it) }
        val attempts = AtomicInteger()
        testServer({ path ->
            when (path) {
                "/disclosures?stockCode=$code&limit=20" -> 200 to """{"counts":{"total":3},"items":[$list]}"""
                "/disclosures/${ids[0]}" -> if (attempts.incrementAndGet() == 1) 503 to "{}" else 200 to
                    """{"receiptNo":"${ids[0]}","transactions":[{"rowNo":1,"changedOn":"2026-11-16","securityType":"우선주",
                    "reason":"장내매도","deltaShares":-2,"unitPriceKrw":1299.50},{"rowNo":2,"unitPriceKrw":null}]}"""
                "/disclosures/${ids[1]}" -> 200 to """{"receiptNo":"${ids[1]}","transactions":[]}"""
                "/disclosures/${ids[2]}" -> 200 to """{"receiptNo":"${ids[2]}","transactions":null}"""
                else -> 404 to "{}"
            }
        }) { actions, requests ->
            actions.open(code)
            actions.state.first { it.disclosures.data != null }
            actions.loadReceipt("19990101000001")
            ids.forEach { actions.loadReceipt(it); actions.loadReceipt(it) }
            actions.state.first { it.receipts[ids[0]]?.failure?.httpStatus == 503 && ids.drop(1).all { id -> it.receipts[id]?.data != null } }
            actions.loadReceipt(ids[0])
            assertEquals(1, attempts.get())
            actions.retryReceipt(ids[0])
            actions.retryReceipt(ids[0])
            val result = actions.state.first { it.receipts[ids[0]]?.data != null }.receipts
            val rows = result.getValue(ids[0]).data!!.rows!!
            assertEquals(ReceiptTrade(1,"2026-11-16","우선주","장내매도",-2L,"1299.50".toBigDecimal()), rows.first())
            assertNull(rows.last().unitPriceKrw)
            assertEquals(emptyList<ReceiptTrade>(), result.getValue(ids[1]).data!!.rows)
            assertNull(result.getValue(ids[2]).data!!.rows)
            actions.loadReceipt(ids[0])
            assertEquals(2, attempts.get())
            assertEquals(4, requests.count { it.startsWith("/disclosures/") })
            actions.open("000660")
            assertTrue(actions.state.value.receipts.isEmpty())
        }
    }

    @Test fun assemblyErrorsCanBeRetriedAndConfirmedZeroRemainsZero() {
        val yearAttempts = AtomicInteger()
        val stockAttempts = AtomicInteger()
        testServer({ path ->
            when (path) {
                "/assembly/years" -> if (yearAttempts.incrementAndGet() == 1) 404 to "{}" else 200 to years
                "/assembly/stocks/$code/parties?year=2026" -> if (stockAttempts.incrementAndGet() == 1) 503 to "{}" else
                    200 to """{$metadata,"stockCode":"$code","coverage":"COMPLETE","holderCount":0,"shares":0,"items":[]}"""
                else -> 404 to "{}"
            }
        }) { actions, _ ->
            actions.open(code)
            actions.state.first { it.assembly.failure?.httpStatus == 404 }
            actions.retry(DetailArea.ASSEMBLY)
            actions.state.first { it.assembly.failure?.httpStatus == 503 }
            actions.retry(DetailArea.ASSEMBLY)
            val verified = actions.state.first { it.assembly.data != null }.assembly.data!!
            assertEquals("COMPLETE", verified.coverage)
            assertEquals(0, verified.holderCount)
        }
    }

    @Test fun independentQuoteIssuerReportsAndPartialAssemblyWithOnDemandMembers() {
        val attempts = AtomicInteger()
        testServer({ path ->
            when (path) {
                "/stocks/$code" -> 200 to company
                "/stocks/$code/chart?days=7" -> 503 to """{"code":"SERVICE_UNAVAILABLE"}"""
                "/disclosures?stockCode=$code&limit=20" -> 200 to """{"counts":{"total":2},"items":[$report],"nextCursor":"p+/="}"""
                "/disclosures?stockCode=$code&limit=20&cursor=p%2B%2F%3D" ->
                    if (attempts.incrementAndGet() == 1) 503 to "{}"
                    else 200 to """{"counts":{"total":2},"items":[${report.replace("20261127000001","20261127000002")}],"nextCursor":null}"""
                "/assembly/years" -> 200 to years
                "/assembly/stocks/$code/parties?year=2026" -> 200 to """{$metadata,"stockCode":"005930","coverage":"PARTIAL",
                    "holderCount":2,"shares":1920,"items":[{"partyId":"party","partyName":"정당","holderCount":2,"shares":1920}]}"""
                "/assembly/members?year=2026&stockCode=$code&limit=20" -> 200 to """{$metadata,"total":2,"nextCursor":"m",
                    "items":[{"memberId":"one","name":"가","partyName":"정당"}]}"""
                "/assembly/members?year=2026&stockCode=$code&limit=20&cursor=m" -> 200 to """{$metadata,"total":2,"nextCursor":null,
                    "items":[{"memberId":"two","name":"나","partyName":"정당"}]}"""
                else -> 404 to "{}"
            }
        }) { actions, requests ->
            actions.open(code)
            actions.open(code)
            val initial = actions.state.first { it.quote.data != null && it.chart.failure != null &&
                it.disclosures.data != null && it.assembly.data != null && it.trades.failure != null }
            assertEquals(6,requests.size)
            assertEquals(4.55.toBigDecimal(), initial.quote.data!!.changePercent)
            assertEquals(503, initial.chart.failure!!.httpStatus)
            assertEquals("PARTIAL", initial.assembly.data!!.coverage)
            assertEquals("EXAMPLE", initial.assembly.data.dataMode)
            val row = initial.disclosures.data!!.items.single()
            assertEquals(-250L,row.report.holdingDeltaShares)
            assertEquals("005935",row.report.stockCode)
            assertEquals(15L,row.tradePreview.single().deltaShares)
            assertEquals(1234.5.toBigDecimal(),row.tradePreview.single().unitPriceKrw)
            actions.loadMore(DetailArea.DISCLOSURES)
            actions.loadMore(DetailArea.DISCLOSURES)
            assertEquals(1,actions.state.first { it.disclosures.failure?.httpStatus == 503 }.disclosures.data!!.items.size)
            actions.retry(DetailArea.DISCLOSURES)
            actions.state.first { it.disclosures.data?.items?.size == 2 }
            assertEquals(2,attempts.get())
            actions.openMembers()
            actions.openMembers()
            actions.state.first { it.members.data?.nextCursor == "m" }
            actions.loadMore(DetailArea.MEMBERS)
            val members = actions.state.first { it.members.data?.items?.size == 2 }.members.data!!
            assertEquals(listOf("one","two"),members.items.map { it.memberId })
        }
    }

    @Test fun stockMissingFromReportDiffersFromAnEntirelyUnlinkedReport() {
        val stockQueries = AtomicInteger()
        testServer({ path ->
            when (path) {
                "/assembly/years" -> 200 to years
                "/assembly/stocks/$code/parties?year=2026" -> if (stockQueries.getAndIncrement() == 0) {
                    404 to """{"code":"NOT_FOUND"}"""
                } else {
                    200 to """{$metadata,"stockCode":"$code","coverage":"UNAVAILABLE","holderCount":null,"shares":null,"items":[]}"""
                }
                else -> 404 to "{}"
            }
        }) { actions, _ ->
            actions.open(code)
            val missing = actions.state.first { it.assembly.data != null }.assembly.data!!
            actions.close()
            actions.open(code)
            val unlinked = actions.state.first { it.assembly.data != null }.assembly.data!!
            assertEquals("UNAVAILABLE", unlinked.coverage)
            assertNull(unlinked.holderCount)
            assertTrue(missing.stockNotListed)
            assertFalse(unlinked.stockNotListed)
        }
    }

    @Test fun rankingUsesPinnedDateAndRejectsCrossStockChartAndWrongSide() {
        val query = "/insider-trades?stockCode=005930&days=30&tradeType=BUY&scope=RANKED_EXECUTIVES&to=2026-11-28&limit=20"
        testServer({ path ->
            when (path) {
                "/stocks/$code" -> 200 to company
                "/stocks/$code/chart?days=7" -> 200 to """{"stockCode":"000660","period":$period,"source":"s","status":"AVAILABLE","points":[]}"""
                "/disclosures?stockCode=$code&limit=20" -> 200 to """{"counts":{"total":1},"items":[$report],"nextCursor":null}"""
                query -> 200 to """{"period":$period,"items":[{"stockCode":"005930","tradeType":"SELL","reason":"장내매도"}],"nextCursor":null}"""
                "/assembly/years" -> 200 to years
                else -> 404 to """{"code":"NOT_FOUND"}"""
            }
        }) { actions, requests ->
            actions.open(code, TradeSide.BUY, "2026-11-28")
            val state = actions.state.first { it.chart.failure != null && it.trades.failure != null && it.assembly.data != null }
            assertEquals("INVALID_RESPONSE",state.chart.failure!!.code)
            assertEquals("INVALID_RESPONSE",state.trades.failure!!.code)
            assertNull(state.assembly.failure)
            assertEquals("UNAVAILABLE",state.assembly.data!!.coverage)
            assertEquals("2025-12-31",state.assembly.data.referenceDate)
            assertEquals("EXAMPLE",state.assembly.data.dataMode)
            assertEquals(2026,state.assembly.data.year)
            assertNull(state.assembly.data?.holderCount)
            assertTrue(query in requests)
            assertEquals("20261127000001", actions.state.first { it.disclosures.data != null }.disclosures.data!!.items.single().report.receiptNo)
        }
    }

    @Test fun switchingStockCancelsLateResultAndKeepsVerifiedEmptySeparate() {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        testServer({ path ->
            when (path) {
                "/stocks/005930" -> { entered.complete(Unit); release.await(4,TimeUnit.SECONDS); 200 to company }
                "/stocks/000660" -> 200 to """{"stockCode":"000660","stockName":"SK하이닉스","quote":{"kind":"UNAVAILABLE","priceKrw":null}}"""
                "/stocks/000660/chart?days=7" -> 200 to """{"stockCode":"000660","period":$period,"status":"UNAVAILABLE","source":"s","points":[]}"""
                "/disclosures?stockCode=000660&limit=20" -> 200 to """{"counts":{"total":0},"items":[],"nextCursor":null}"""
                "/assembly/years" -> 200 to """{"items":[]}"""
                else -> 503 to "{}"
            }
        }) { actions, _ ->
            try {
                actions.open("005930")
                entered.await()
                actions.open("000660")
                release.countDown()
                val data = actions.state.first { it.quote.data != null && it.chart.data != null && it.disclosures.data != null && it.assembly.data != null }
                assertEquals("000660",data.quote.data!!.code)
                assertNull(data.quote.data.price)
                assertEquals(0,data.disclosures.data!!.total)
                assertNull(data.assembly.data!!.holderCount)
                actions.close()
                assertNull(actions.state.value.code)
            } finally { release.countDown() }
        }
    }

    @Test fun switchingOnlyRankingSideReusesQuoteChartAndAssemblyAndReplacesTrades() {
        val end = "2026-11-28"
        testServer({ path ->
            when {
                path == "/stocks/$code" -> 200 to company
                path == "/stocks/$code/chart?days=7" -> 200 to """{"stockCode":"005930","period":$period,"source":"s","status":"UNAVAILABLE","points":[]}"""
                path == "/assembly/years" -> 200 to """{"items":[]}"""
                path.startsWith("/insider-trades?") -> 200 to """{"period":$period,"items":[],"nextCursor":null}"""
                else -> 400 to "{}"
            }
        }) { actions, requests ->
            actions.open(code, TradeSide.BUY, end)
            actions.state.first { it.quote.data != null && it.chart.data != null && it.assembly.data != null && it.trades.data != null }
            actions.open(code, TradeSide.SELL, end)
            actions.state.first { it.side == TradeSide.SELL && it.trades.data != null }
            assertEquals(1,requests.count { it == "/stocks/$code" })
            assertEquals(1,requests.count { it == "/stocks/$code/chart?days=7" })
            assertEquals(1,requests.count { it == "/assembly/years" })
        }
    }

    @Test fun changingSideBeforeWindowResolvesCannotPublishTheLateBuyPeriod() {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        testServer({ url ->
            when {
                url.contains("tradeType=BUY") -> {
                    entered.complete(Unit)
                    release.await(4, TimeUnit.SECONDS)
                    200 to """{"period":$period,"items":[]}"""
                }
                url.contains("tradeType=SELL") -> 200 to """{"period":{"from":"2026-11-03","to":"2026-12-02"},"items":[]}"""
                else -> 404 to "{}"
            }
        }) { actions, requests ->
            try {
                actions.open("329180")
                entered.await()
                actions.open("329180", TradeSide.SELL)
                val sell = actions.state.first { it.trades.data != null }
                assertEquals("2026-12-02", sell.to)
                release.countDown()
                actions.open("329180", TradeSide.SELL)
                assertEquals(TradeSide.SELL, actions.state.value.side)
                assertEquals(2, requests.count { it.contains("period=LATEST_COMPLETE") })
                assertEquals(1, requests.count { it.startsWith("/disclosures?") })
            } finally { release.countDown() }
        }
    }

    @Test fun ordinaryEntryKeepsTheCursorQueryForPagingAndRetryAndPinsTheWindowForSells() {
        val stock = "329180"
        val path = "/insider-trades?stockCode=$stock&days=30&tradeType="
        val buy = path + "BUY&scope=RANKED_EXECUTIVES&"
        val sell = path + "SELL&scope=RANKED_EXECUTIVES&to=2026-11-28&limit=20"
        val latest = buy + "period=LATEST_COMPLETE&limit=20"
        val pageTwo = latest + "&cursor=next"
        val pageAttempts = AtomicInteger()
        val attempts = AtomicInteger()
        val row = """{"stockCode":"$stock","tradeType":"BUY","rowNo":1,"receiptNo":"20261127000002",
            "filedOn":"2026-11-27","reason":"장내매수","deltaShares":10}"""
        testServer({ url ->
            when (url) {
                latest -> if (attempts.incrementAndGet() == 1) 503 to "{}"
                    else 200 to """{"period":$period,"items":[$row],"nextCursor":"next"}"""
                pageTwo -> if (pageAttempts.incrementAndGet() == 1) 503 to "{}"
                    else 200 to """{"period":$period,"items":[],"nextCursor":null}"""
                sell -> 200 to """{"period":$period,"items":[],"nextCursor":null}"""
                buy + "to=2026-11-28&limit=20&cursor=next" -> 400 to "{}"
                else -> 404 to "{}"
            }
        }) { actions, requests ->
            actions.open(stock)
            assertEquals(TradeSide.BUY, actions.state.value.side)
            actions.state.first { it.trades.failure?.httpStatus == 503 }
            assertNull(actions.state.value.trades.data)
            actions.retry(DetailArea.TRADES)
            val verified = actions.state.first { it.trades.data?.nextCursor == "next" }
            assertEquals("2026-11-28", verified.to)
            actions.open(stock)
            actions.loadMore(DetailArea.TRADES)
            val failedPage = actions.state.first { it.trades.failure != null }
            assertEquals(503, failedPage.trades.failure!!.httpStatus)
            assertEquals("next", failedPage.trades.data!!.nextCursor)
            actions.retry(DetailArea.TRADES)
            actions.state.first { it.trades.data?.nextCursor == null && it.trades.data != null }
            assertEquals(2, requests.count { it == pageTwo })
            actions.open(stock, TradeSide.SELL)
            val empty = actions.state.first { it.side == TradeSide.SELL && it.trades.data != null }
            assertTrue(empty.trades.data!!.items.isEmpty())
            assertNull(empty.trades.failure)
            assertEquals(2, attempts.get())
            assertEquals(1, requests.count { it == sell })
            assertEquals(1, requests.count { it == "/disclosures?stockCode=$stock&limit=20" })
        }
    }
}
