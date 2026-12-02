package com.example.stocktrace.tracking

import com.example.stocktrace.account.AccountStocks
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

class TrackingDataTest {
    private val receipt = "20261127002011"
    private val period = """{"from":"2026-10-31","to":"2026-11-29"}"""
    private val counts = """{"total":130,"increase":90,"decrease":30,"unchanged":0,"unknown":10}"""
    private val report = """{"receiptNo":"$receipt","filedOn":"2026-11-27","stockCode":"005930","companyName":"기업",
        "reporterName":null,"position":null,"isCorrection":false,"holdingDeltaShares":3,"direction":"INCREASE",
        "tradeRowCount":null,"tradePreview":[]}"""
    private val trade = """{"receiptNo":"$receipt","rowNo":1,"filedOn":"2026-11-27","stockCode":null,"companyName":"기업",
        "reporterName":null,"position":null,"tradeType":"OTHER","reason":"수증","changedOn":null,"deltaShares":3,
        "unitPriceKrw":null,"amountKrw":null}"""
    private fun page(rows: String = "", cursor: String? = null, reports: Boolean = false) =
        """{"period":$period,"items":[$rows],"nextCursor":${cursor?.let { "\"$it\"" } ?: "null"}""" +
            (if (reports) ""","counts":$counts}""" else "}")
    private fun serve(reply: (String) -> Pair<Int, String>, check: suspend (TrackingActions,List<String>) -> Unit) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        val paths = CopyOnWriteArrayList<String>()
        server.createContext("/api/v1") { exchange ->
            val path = exchange.requestURI.toString().removePrefix("/api/v1")
            paths += path
            val (status, body) = reply(path)
            val bytes = body.toByteArray()
            exchange.use { runCatching {
                it.sendResponseHeaders(status, bytes.size.toLong())
                it.responseBody.write(bytes)
            } }
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        server.start()
        try {
            val api = AccountStocks("http://127.0.0.1:${server.address.port}/api/v1")
            withTimeout(8000) { check(createTrackingActions(api,scope), paths) }
        } finally {
            scope.cancel()
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test fun countsDescribeAllReportsWhileTradeListsKeepOriginalRowsAndNulls() = serve({ url ->
        when {
            url == "/disclosures/$receipt" -> 200 to """{"receiptNo":"$receipt","filedOn":"2026-11-27","companyName":"기업",
                "isCorrection":true,"holdings":{"previousShares":0,"currentShares":3,"deltaShares":3},"ownershipPercent":0,
                "transactions":[{"rowNo":2,"reason":"수증","deltaShares":3,"priceComparison":{"status":"INELIGIBLE_REASON"}}],
                "sourceUrl":"https://dart.fss.or.kr/dsaf001/main.do?rcpNo=$receipt"}"""
            url.contains("direction=INCREASE") -> 200 to page(report, reports = true)
            url.startsWith("/disclosures?") -> 200 to page(report, reports = true)
            url.contains("tradeType=BUY") -> 200 to page()
            else -> 200 to page(trade)
        }
    }) { actions, paths ->
        actions.start()
        actions.start()
        val initial = actions.state.first { it.summary.data != null && it.list.data != null }
        assertNotNull(initial.requestedPeriod)
        assertEquals(130, initial.summary.data!!.total)
        assertEquals(10, initial.summary.data.unknown)
        assertEquals(2,paths.size)
        assertTrue(paths.first().contains("period=LATEST_COMPLETE"))
        assertTrue(paths.last().contains("to=2026-11-29"))
        val gift = initial.list.data!!.items.single() as TrackingItem.Trade
        assertEquals("수증",gift.reason)
        assertNull(gift.stockCode)
        assertNull(gift.unitPriceKrw)
        actions.selectFilter(TrackingFilter.BUY)
        assertTrue(actions.state.first { it.list.data != null }.list.data!!.items.isEmpty())
        actions.selectFilter(TrackingFilter.INCREASE)
        val row = actions.state.first { it.list.data != null }.list.data!!.items.single() as TrackingItem.Report
        assertEquals(3L,row.disclosure.report.holdingDeltaShares)
        assertNull(row.disclosure.tradeRowCount)
        assertEquals(1,paths.count { it.contains("direction=ALL") })
        val detail = actions.disclosure(receipt)
        assertTrue(detail.sourceUrl!!.endsWith(receipt))
        assertEquals(0L, detail.holdings.previousShares)
        assertNull(detail.holdings.changePercent)
        assertEquals(2,detail.transactions!!.single().trade.rowNo)
        assertEquals("INELIGIBLE_REASON",detail.transactions.single().comparisonStatus)
    }

    @Test fun reselectingTheTrackingTabOpensThirtyDayAllTradesWithoutIntermediateRequests() = serve({ url ->
        val body = when {
            url.startsWith("/disclosures?") -> page(reports = true)
            url.contains("tradeType=SELL") -> page()
            else -> page(trade)
        }
        200 to if (url.contains("days=90")) body.replace("2026-10-31", "2026-09-01") else body
    }) { actions, paths ->
        actions.start()
        actions.state.first { it.list.data != null }
        actions.selectFilter(TrackingFilter.DECREASE)
        actions.state.first { it.list.data != null }
        actions.selectDays(90)
        actions.state.first { it.list.data != null }
        val beforeReset = paths.size

        actions.resetToDefault()
        assertEquals(30, actions.state.value.days)
        assertEquals(TrackingFilter.ALL, actions.state.value.filter)
        val result = actions.state.first { it.list.data != null }
        assertTrue(result.list.data!!.items.single() is TrackingItem.Trade)
        assertEquals(listOf(
            "/disclosures?days=30&direction=ALL&limit=1&period=LATEST_COMPLETE",
            "/insider-trades?days=30&tradeType=ALL&limit=20&to=2026-11-29"
        ), paths.drop(beforeReset))

        actions.selectFilter(TrackingFilter.SELL)
        actions.state.first { it.list.data != null }
        val beforeSamePeriod = paths.size
        actions.resetToDefault()
        actions.state.first { it.list.data != null }
        actions.resetToDefault()
        assertEquals(listOf("/insider-trades?days=30&tradeType=ALL&limit=20&to=2026-11-29"),
            paths.drop(beforeSamePeriod))
    }

    @Test fun reselectAfterDefaultPageFailureReturnsToTheFirstPageInsteadOfRetryingTheCursor() {
        val available = java.util.concurrent.atomic.AtomicBoolean(false)
        serve({ url ->
            when {
                !available.get() || "cursor=" in url -> 503 to "{}"
                url.startsWith("/disclosures?") -> 200 to page(reports = true)
                else -> 200 to page(trade, "next")
            }
        }) { actions, paths ->
            actions.start()
            actions.state.first { it.initialLookupFailed }
            available.set(true)
            actions.resetToDefault()
            assertFalse(actions.state.value.initialLookupFailed)
            actions.state.first { it.list.data != null }
            actions.loadMore()
            actions.state.first { it.list.failure != null }
            val count = paths.size
            actions.resetToDefault()
            actions.state.first { it.list.data != null && !it.list.loading && it.list.failure == null }
            assertEquals(listOf("/insider-trades?days=30&tradeType=ALL&limit=20&to=2026-11-29"),
                paths.drop(count))
        }
    }

    @Test fun oneRetryAfterBothInitialFailuresResolvesThePeriodBeforeFetchingRows() {
        val attempts = AtomicInteger()
        serve({ path ->
            when {
                attempts.incrementAndGet() <= 2 -> 503 to "{}"
                path.startsWith("/disclosures?") -> 200 to page(reports = true).replace("2026-10-31", "2026-11-23")
                else -> 200 to page(trade.replace("OTHER", "SELL").replace("수증", "장내매도")).replace("2026-10-31", "2026-11-23")
            }
        }) { actions, paths ->
            actions.selectFilter(TrackingFilter.SELL)
            actions.selectDays(7)
            actions.state.first { it.summary.failure != null && it.list.failure != null }
            actions.retry(TrackingArea.INITIAL)
            actions.retry(TrackingArea.INITIAL)
            val recovered = actions.state.first { it.summary.data != null && it.list.data != null }
            assertEquals(TrackingFilter.SELL, recovered.filter)
            assertEquals(7, recovered.days)
            assertEquals(4, paths.size)
            assertEquals(paths.first(), paths[2])
            assertTrue(paths[3].contains("days=7") && paths[3].contains("tradeType=SELL") &&
                paths[3].contains("to=2026-11-29"))
        }
    }

    @Test fun retriesFailedCursorAndRestartsExpiredPageWithoutLosingOtherSection() {
        val attempts = AtomicInteger()
        serve({ path ->
            when {
                path.startsWith("/disclosures") -> 503 to """{"code":"SERVICE_UNAVAILABLE"}"""
                path.contains("cursor=") -> if (attempts.incrementAndGet()==1) 503 to "{}" else 410 to """{"code":"CURSOR_EXPIRED"}"""
                else -> 200 to page(trade,"p+/")
            }
        }) { actions, paths ->
            actions.start()
            actions.state.first { it.list.data != null && it.summary.failure?.httpStatus == 503 }
            actions.loadMore()
            actions.loadMore()
            assertEquals(1,actions.state.first { it.list.failure?.httpStatus == 503 }.list.data!!.items.size)
            actions.retry(TrackingArea.LIST)
            actions.state.first { it.list.failure?.httpStatus == 410 }
            actions.retry(TrackingArea.LIST)
            val reset=actions.state.first { !it.list.loading && it.list.failure == null }
            assertEquals(1,reset.list.data!!.items.size)
            assertEquals(2,paths.count { it.contains("cursor=p%2B%2F") })
            assertEquals(1,paths.count { it.startsWith("/disclosures") })
        }
    }

    @Test fun periodChangeKeepsFilterAndLatePageCannotReplaceCurrentSelection() {
        val entered=CompletableDeferred<Unit>()
        val release=CountDownLatch(1)
        serve({ path ->
            when {
                path.startsWith("/disclosures") -> 200 to page(reports=true)
                path.contains("tradeType=SELL") && path.contains("days=30") -> {
                    entered.complete(Unit)
                    release.await(4,TimeUnit.SECONDS)
                    503 to "{}"
                }
                else -> 200 to page()
            }
        }) { actions, paths ->
            try {
                actions.start()
                actions.state.first { it.list.data != null && it.summary.data != null }
                actions.selectFilter(TrackingFilter.SELL)
                entered.await()
                actions.selectDays(7)
                release.countDown()
                val changed=actions.state.first { it.list.data != null && it.summary.data != null }
                assertEquals(TrackingFilter.SELL,changed.filter)
                assertEquals(7,changed.days)
                assertEquals(2,paths.count { it.contains("period=LATEST_COMPLETE") })
                assertEquals(1,paths.count { it.contains("days=7") && it.contains("tradeType=SELL") })
                assertNull(changed.list.failure)
            } finally { release.countDown() }
        }
    }

    @Test fun missingSummaryCanRetryAtTheListDateAndRowsOfOneReceiptStayDistinct() {
        val countsAttempts = AtomicInteger()
        serve({ path ->
            when {
                path.startsWith("/disclosures?") -> if (countsAttempts.incrementAndGet() == 1) 503 to "{}"
                    else 200 to page(reports = true)
                "cursor=" in path -> 200 to page(trade + "," + trade.replace("\"rowNo\":1", "\"rowNo\":2"))
                else -> 200 to page(trade, "p+/")
            }
        }) { actions, paths ->
            actions.start()
            actions.state.first { it.list.data != null && it.summary.failure != null }
            actions.retry(TrackingArea.SUMMARY)
            actions.state.first { it.summary.data != null }
            actions.loadMore()
            val rows = actions.state.first { it.list.data?.nextCursor == null }.list.data!!.items
            assertEquals(listOf(1,2), rows.map { (it as TrackingItem.Trade).rowNo })
            assertEquals(1, paths.count { it.startsWith("/disclosures?") && it.contains("to=2026-11-29") })
            assertTrue(paths.last().contains("period=LATEST_COMPLETE"))
            assertTrue(paths.last().contains("cursor=p%2B%2F"))
        }
    }

    @Test fun allReportsUsesEveryDirectionAndKeepsTheParentTradePageAndCursor() {
        val ids = (1..4).map { "2026112700201$it" }
        val directions = listOf("INCREASE", "DECREASE", "UNCHANGED", "UNKNOWN")
        val deltas = listOf("3", "-3", "0", "null")
        val reports = ids.mapIndexed { i, id ->
            report.replace(receipt, id).replace("INCREASE",directions[i])
                .replace("\"holdingDeltaShares\":3", "\"holdingDeltaShares\":" + deltas[i])
        }
        val attempts = AtomicInteger()
        val all = "/disclosures?days=30&direction=ALL&limit=20&to=2026-11-29"
        serve({ path ->
            when {
                "limit=1&" in path -> 200 to page(reports = true).replace(counts,
                    """{"total":4,"increase":1,"decrease":1,"unchanged":1,"unknown":1}""")
                path == all -> 200 to page(reports.take(2).joinToString(","), "report+/", true)
                path == "$all&cursor=report%2B%2F" -> if (attempts.getAndIncrement() == 0) 503 to "{}"
                    else 200 to page(reports.drop(1).joinToString(","), reports = true)
                path.startsWith("/insider-trades?") -> {
                    val rowNo = when {
                        "cursor=t1" in path -> 2
                        "cursor=t2" in path -> 3
                        else -> 1
                    }
                    200 to page(trade.replace("\"rowNo\":1", "\"rowNo\":$rowNo"), if (rowNo < 3) "t$rowNo" else null)
                }
                else -> 400 to "{}"
            }
        }) { actions, paths ->
            actions.start()
            actions.state.first { it.list.data != null }
            actions.loadMore()
            val parent = actions.state.first { it.list.data?.items?.size == 2 }
            actions.openAllReports()
            actions.openAllReports()
            actions.state.first { it.allReports?.data?.nextCursor == "report+/" }
            actions.loadMoreReports()
            actions.loadMoreReports()
            val failed = actions.state.first { it.allReports?.failure?.httpStatus == 503 }
            assertEquals(2, failed.allReports!!.data!!.items.size)
            actions.retryReports()
            val full = actions.state.first { it.allReports?.data?.nextCursor == null && it.allReports?.loading == false }
            val result = full.allReports!!.data!!.items.map { (it as TrackingItem.Report).disclosure.report }
            assertEquals(full.summary.data!!.total, result.size)
            assertEquals(ids, result.map { it.receiptNo })
            assertEquals(directions, result.map { it.direction })
            assertEquals(full.summary.data.period, full.allReports.data!!.period)
            assertEquals(1,paths.count { it == all })
            actions.closeAllReports()
            assertEquals(parent, actions.state.value)
            actions.loadMore()
            actions.state.first { it.list.data?.items?.size == 3 }
            assertTrue(paths.last().endsWith("cursor=t2"))
        }
    }

    @Test fun summaryRecoveryCannotDisplayAListFromADifferentCompletePeriod() {
        val pending = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val summaryCalls = AtomicInteger()
        val old = page(trade)
        val nextPeriod = { json: String -> json.replace("2026-10-31", "2026-11-01").replace("2026-11-29","2026-11-30") }
        serve({ path ->
            when {
                path.startsWith("/disclosures?") && summaryCalls.incrementAndGet() == 1 -> 503 to "{}"
                path.contains("to=2026-11-30") -> 200 to nextPeriod(old)
                path.startsWith("/disclosures?") -> {
                    release.await(4,TimeUnit.SECONDS)
                    200 to nextPeriod(page(reports = true))
                }
                else -> { pending.complete(Unit); release.await(4,TimeUnit.SECONDS); 200 to old }
            }
        }) { actions, _ ->
            try {
                actions.start()
                pending.await()
                actions.retry(TrackingArea.SUMMARY)
                release.countDown()
                val state = actions.state.first {
                    it.summary.data?.period?.to == "2026-11-30" && it.list.data?.period == it.summary.data.period
                }
                assertNull(state.list.failure)
            } finally { release.countDown() }
        }
    }
}
