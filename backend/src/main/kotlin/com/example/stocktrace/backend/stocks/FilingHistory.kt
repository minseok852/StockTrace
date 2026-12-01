package com.example.stocktrace.backend.stocks

import com.google.common.cache.CacheBuilder
import java.time.LocalDate
import java.time.format.DateTimeFormatter.BASIC_ISO_DATE
import java.time.Duration

internal class FilingHistory(private val load: (Listing, LocalDate, LocalDate) -> List<PricePoint>) {
    private data class Window(val isin: String, val code: String, val from: LocalDate, val to: LocalDate)
    private val cache = CacheBuilder.newBuilder().maximumSize(1024)
        .expireAfterWrite(Duration.ofHours(12)).build<Window, List<PricePoint>>()

    fun read(stock: Listing, from: LocalDate, to: LocalDate): List<PricePoint> = try {
        cache.get(Window(stock.isin, stock.stockCode, from, to)) { load(stock, from, to) }
    } catch (failure: Exception) {
        throw StockDataUnavailable(failure)
    }
}

internal fun configuredFilingHistory(): FilingHistory? {
    val key = System.getenv("DATA_GO_KR_SERVICE_KEY")?.takeIf { it.isNotBlank() } ?: return null
    val fetch = publicStockFetch(key)
    return FilingHistory { stock, from, to ->
        val params = mapOf("isinCd" to stock.isin, "beginBasDt" to from.minusDays(1).format(BASIC_ISO_DATE),
            "endBasDt" to to.plusDays(1).format(BASIC_ISO_DATE))
        val points = sortedMapOf<String, Long>()
        for (row in pages(pricesApi, params, fetch)) {
            if (row.field("isinCd") != stock.isin || row.field("srtnCd") != stock.stockCode) continue
            val date = LocalDate.parse(row.field("basDt"), BASIC_ISO_DATE)
            if (date !in from..to) continue
            val price = row.field("clpr")?.toLong() ?: continue
            val previous = points.put(date.toString(), price)
            check(previous == null || previous == price)
        }
        points.map { (date, price) -> PricePoint(date, price) }
    }
}
