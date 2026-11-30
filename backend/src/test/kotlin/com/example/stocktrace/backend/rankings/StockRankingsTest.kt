package com.example.stocktrace.backend.rankings

import com.example.stocktrace.backend.stocks.*
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.*
import org.junit.Test

class StockRankingsTest {
    private val day = LocalDate.parse("2026-11-25")
    private fun stock(code: String, rate: String?, volume: Long?, date: LocalDate = day) =
        DailyClose(code, date.toString(), 100L, null, rate?.toBigDecimal(), volume, "2026-11-26T01:00:00Z")
    private val stocks = listOf(stock("000002","5",10), stock("000001","5.00",10),
        stock("000003","-1",0), stock("000004","-9",null), stock("000005","0",20),
        stock("000006",null,null), stock("000007","99",100,day.minusDays(1)))
    private val universe = StockCatalog("v1", stocks.map { Listing(it.stockCode, it.stockCode, it.stockCode, "isin") }, stocks)
    private var counts = mapOf("000002" to 2L, "000001" to 2L, "000006" to 1L)
    private val rankings = StockRankings({ universe }, { counts })
    private fun codes(page: RankingPage) = page.items.map { it.stock.stockCode }

    @Test fun viewerCountsUseTheirOwnSourceAndPreservePagesAcrossWrites() {
        val service = StockRankings({ universe }, { error("unexpected favorite read") }, viewerCounts = { ViewerSnapshot(java.time.Instant.now(), counts) })
        val query = mapOf("sort" to "MOST_VIEWED", "limit" to "1")
        val first = service.page(query)
        assertEquals(listOf("000001"), codes(first))
        assertEquals(2L, first.items.single().viewerCount)
        assertNull(first.items.single().favoriteCount)
        val next = query + ("cursor" to first.nextCursor!!)
        counts = emptyMap()
        assertTrue(service.page(query).items.isEmpty())
        val second = service.page(next)
        assertEquals(first.asOf, second.asOf)
        assertEquals(listOf("000002"), codes(second))
        assertEquals(2L, second.items.single().viewerCount)
        assertEquals(second, service.page(next))
        assertThrows(IllegalArgumentException::class.java) { service.page(next + ("sort" to "MOST_FAVORITED")) }
    }

    @Test fun concurrentFirstPagesShareFavoriteRefresh() {
        val calls = AtomicInteger()
        val clients = 32
        val ready = CountDownLatch(clients)
        val start = CountDownLatch(1)
        val service = StockRankings({ universe }, {
            calls.incrementAndGet()
            Thread.sleep(80)
            counts
        })
        Executors.newVirtualThreadPerTaskExecutor().use { threads ->
            val pages = List(clients) {
                threads.submit<RankingPage> {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    service.page(mapOf("sort" to "MOST_FAVORITED"))
                }
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            pages.forEach { assertEquals(3, it.get(5, TimeUnit.SECONDS).items.size) }
        }
        // A client arriving after a read started can require one newer read.
        assertTrue("source reads for 32 first pages: ${calls.get()}", calls.get() in 1..2)
    }

    @Test fun dailySortsUseOneTradingDayAndOnlyKnownMetrics() {
        fun ids(sort: String) = codes(rankings.page(mapOf("sort" to sort)))
        assertEquals(listOf("000001","000002"), ids("GAINERS"))
        assertEquals(listOf("000004","000003"), ids("LOSERS"))
        assertEquals(listOf("000005","000001","000002","000003"), codes(rankings.page(emptyMap())))
        assertTrue(rankings.page(emptyMap()).items.all { it.favoriteCount == null })
    }

    @Test fun favoritePaginationSurvivesChangedCountsAndRetriesAcrossTies() {
        val query = mapOf("sort" to "MOST_FAVORITED", "limit" to "1")
        val first = rankings.page(query)
        assertEquals(listOf("000001"), codes(first))
        val next = query + ("cursor" to first.nextCursor!!)
        counts = emptyMap()
        assertTrue(rankings.page(query).items.isEmpty())
        val second = rankings.page(next)
        assertEquals(first.asOf, second.asOf)
        assertEquals(2, second.items.single().rank)
        assertEquals(2L, second.items.single().favoriteCount)
        assertEquals(listOf("000002"), codes(second))
        assertEquals(second, rankings.page(next))
        val last = rankings.page(query + ("cursor" to second.nextCursor!!))
        assertEquals(listOf("000006"), codes(last))
        assertNull(last.nextCursor)
        for (changed in listOf("sort" to "VOLUME", "limit" to "2"))
            assertThrows(IllegalArgumentException::class.java) { rankings.page(next + changed) }
    }

    @Test fun aRequestAfterAWriteCannotJoinAnOlderInFlightRead() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = AtomicInteger()
        val stored = AtomicLong(1)
        val service = StockRankings({ universe }, {
            val value = stored.get()
            if (calls.incrementAndGet() == 1) {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
            mapOf("000001" to value)
        })
        val query = mapOf("sort" to "MOST_FAVORITED")
        Executors.newVirtualThreadPerTaskExecutor().use { threads ->
            val first = threads.submit<Long> { service.page(query).items.single().favoriteCount!! }
            assertTrue(started.await(5, TimeUnit.SECONDS))
            stored.set(2)
            val afterWrite = threads.submit<Long> { service.page(query).items.single().favoriteCount!! }
            release.countDown()
            assertEquals(1L, first.get())
            assertEquals(2L, afterWrite.get())
        }
    }

    @Test fun publishedPricesChangeOnlyNewPagesAndRetiredVersionsExpire() {
        var published = universe
        val service = StockRankings({ published }, { error("Unexpected Firestore read") }, retainedViews = 2)
        val query = mapOf("limit" to "1")
        val old = query + ("cursor" to service.page(query).nextCursor!!)
        published = StockCatalog("v2", listOf(Listing("000003","test","test","isin")), listOf(stocks[2]))
        assertEquals(listOf("000003"), codes(service.page(query)))
        assertEquals(listOf("000001"), codes(service.page(old)))
        service.page(mapOf("sort" to "LOSERS"))
        assertThrows(RankingExpired::class.java) { service.page(old) }
    }

    @Test fun validatesLimitsAndCursorBeforeReadingSources() {
        for (limit in listOf("0","51","1.5"))
            assertThrows(IllegalArgumentException::class.java) { rankings.page(mapOf("limit" to limit)) }
        assertEquals(4, rankings.page(mapOf("limit" to "50")).items.size)
        assertThrows(IllegalArgumentException::class.java) { rankings.page(mapOf("cursor" to "bad")) }
        assertThrows(IllegalArgumentException::class.java) {
            rankings.page(mapOf("cursor" to java.util.UUID.randomUUID().toString()))
        }
    }
}
