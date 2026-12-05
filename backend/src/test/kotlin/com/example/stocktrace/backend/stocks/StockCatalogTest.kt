package com.example.stocktrace.backend.stocks

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class StockCatalogTest {
    private val today = LocalDate.parse("2026-11-28")
    private val rows = listOf(
        Listing("005930", "삼성전자", "삼성전자", "KR7005930003"),
        Listing("000660", "SK하이닉스", "SK하이닉스", "KR7000660001"),
        Listing("00088K", "삼성전자우", "테스트", "TEST"))
    private val closes = listOf("2026-11-27" to 72L, "2026-10-29" to 69L, "2026-10-30" to 70L)
        .map { (date, price) -> DailyClose("005930", date, price, null, null, null, "2026-11-28T00:00:00Z") }
    private val catalog = StockCatalog("test", rows, closes)

    @Test fun searchesAndBatchesWithoutLosingIdentity() {
        fun codes(vararg params: Pair<String,String>) = catalog.page(mapOf(*params)).items.map { it.stockCode }
        assertEquals(listOf("000660","00088K","005930"), codes("q" to " "))
        assertEquals(listOf("005930","00088K"), codes("q" to "삼성전자"))
        assertEquals(listOf("000660"), codes("q" to " sk "))
        assertTrue(codes("q" to "5930").isEmpty())
        assertEquals(listOf("005930","000660"), codes("codes" to "005930,999999,000660,005930"))
        assertEquals("UNAVAILABLE", catalog.detail("000660")!!.quote.kind)
        assertNull(catalog.detail("000660")!!.quote.changeKrw)
    }

    @Test fun chartUsesKoreanCalendarWindowAndReceivedClosesOnly() {
        val chart = catalog.chart("005930", today)!!
        assertEquals("2026-10-30", chart.period.from)
        assertEquals(listOf(70L,72L), chart.points.map { it.priceKrw })
        assertEquals(72L, catalog.detail("005930")!!.quote.priceKrw)
        assertEquals("UNAVAILABLE", catalog.chart("000660", today)!!.status)
        assertNull(catalog.chart("999999", today))
    }

    @Test fun closedDaysShowTheLastMondayToFridayWindowWithoutInventingCloses() {
        for (day in listOf("2026-08-15", "2026-08-16", "2026-08-17")) {
            val chart = catalog.chart("005930", LocalDate.parse(day), days = 7)!!
            assertEquals(ChartPeriod("2026-08-10", "2026-08-14"), chart.period)
            assertEquals("UNAVAILABLE", chart.status)
            assertTrue(chart.points.isEmpty())
        }
        val fridayHoliday = catalog.chart("005930", LocalDate.parse("2026-12-25"), days = 7)!!
        assertEquals(ChartPeriod("2026-12-21", "2026-12-25"), fridayHoliday.period)
        val tradingDay = catalog.chart("005930", LocalDate.parse("2026-12-01"), days = 7)!!
        assertEquals(ChartPeriod("2026-11-25", "2026-12-01"), tradingDay.period)
    }

    @Test fun batchAndSearchValidateLimitsBeforeRemovingDuplicates() {
        val fifty = List(50) { "005930" }.joinToString(",")
        assertEquals(1, catalog.page(mapOf("codes" to fifty)).total)
        for (params in listOf(mapOf("codes" to "$fifty,005930"), mapOf("codes" to ""),
            mapOf("codes" to "5930"), mapOf("codes" to "005930", "limit" to "20"),
            mapOf("codes" to "005930", "cursor" to "x"), mapOf("limit" to "1.5"))) {
            assertThrows(IllegalArgumentException::class.java) { catalog.page(params) }
        }
    }

    @Test fun rankingInputUsesOnlyTheRequestedTradingDay() {
        val input = catalog.summariesOn(LocalDate.parse("2026-11-27"))
        assertEquals(3, input.size)
        val quote = input.single { it.stockCode == "005930" }.quote
        assertEquals("2026-11-27", quote.tradingDate)
        assertEquals(72L, quote.priceKrw)
        assertNull(quote.changePercent)
        assertTrue(catalog.summariesOn(today).all { it.quote.kind == "UNAVAILABLE" })
    }

    @Test fun cursorCanBeRetriedOnlyWithOriginalConditions() {
        val first = catalog.page(mapOf("limit" to "1"))
        val next = mapOf("limit" to "1", "cursor" to first.nextCursor!!)
        assertEquals(3, first.total)
        assertEquals(catalog.page(next), catalog.page(next))
        assertEquals("00088K", catalog.page(next).items.single().stockCode)
        assertThrows(IllegalArgumentException::class.java) { catalog.page(next + ("q" to "sk")) }
        for (params in listOf(mapOf("codes" to "005930,"), mapOf("codes" to "005930", "q" to ""),
            mapOf("limit" to "51"), mapOf("cursor" to "invalid"))) {
            assertThrows(IllegalArgumentException::class.java) { catalog.page(params) }
        }
    }
}
