package com.example.stocktrace.backend.stocks

import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

private val shortCode = Regex("[0-9A-Z]{6}")
fun requireStockCode(value: String): String = value.also { require(shortCode.matches(it)) }

data class Listing(val stockCode: String, val stockName: String, val companyName: String, val isin: String,
    val registrationNumber: String? = null, val commonShareOn: String? = null,
    val commonSharePeriods: List<CommonSharePeriod>? = null)
data class DailyClose(val stockCode: String, val date: String, val priceKrw: Long, val changeKrw: Long?,
    val changePercent: BigDecimal?, val volumeShares: Long?, val fetchedAt: String)
data class Quote(val kind: String, val priceKrw: Long?, val previousCloseKrw: Long?, val changeKrw: Long?,
    val changePercent: BigDecimal?, val volumeShares: Long?, val tradingDate: String?, val fetchedAt: String?,
    val asOf: String? = null, val source: String = "금융위원회 주식시세정보")
data class StockSummary(val stockCode: String, val stockName: String, val companyName: String, val quote: Quote)
data class StockPage(val total: Int, val items: List<StockSummary>, val nextCursor: String?)
data class ChartPeriod(val from: String, val to: String)
data class PricePoint(val date: String, val priceKrw: Long)
data class StockChart(val stockCode: String, val period: ChartPeriod, val source: String, val status: String,
    val points: List<PricePoint>, val weekdays: List<String> = emptyList())

internal data class StockQuery(val term: String, val limit: Int, val codes: List<String>?, val cursor: String?) {
    companion object {
        fun parse(params: Map<String,String>): StockQuery {
            require(params.keys.all { it in setOf("q", "limit", "codes", "cursor") })
            val codes = params["codes"]?.let { raw ->
                require(params.size == 1)
                raw.split(',').also { require(it.size in 1..50) }.map(::requireStockCode).distinct()
            }
            val limit = (params["limit"] ?: "20").toIntOrNull()
            require(limit != null && limit in 1..50)
            val cursor = params["cursor"]?.also { require(UUID.fromString(it).toString() == it) }
            return StockQuery(params["q"].orEmpty().trim().lowercase(Locale.ROOT), limit, codes, cursor)
        }
    }
}

class StockCursorExpired : RuntimeException()
private data class SearchPosition(val term: String, val limit: Int, val offset: Int)

class StockCatalog(val version: String, listings: List<Listing>, closes: List<DailyClose>) {
    private val stocks = listings.sortedBy { it.stockCode }.associateBy { requireStockCode(it.stockCode) }
    private val history = closes.groupBy { it.stockCode }.mapValues { (_, rows) ->
        rows.associateBy { it.date }.toSortedMap()
    }
    private val dates = closes.mapTo(java.util.TreeSet()) { it.date }
    internal val earliestTradingDate: String? = dates.firstOrNull()
    val latestTradingDate: LocalDate? = dates.lastOrNull()?.let(LocalDate::parse)
    private val cursors = mutableMapOf<String, SearchPosition>()
    private val tokens = mutableMapOf<SearchPosition, String>()

    private fun summary(stock: Listing, row: DailyClose?): StockSummary {
        val previous = row?.let { dates.lower(it.date) }?.let { history[stock.stockCode]?.get(it) }
        val quote = Quote(if (row == null) "UNAVAILABLE" else "CLOSE", row?.priceKrw, previous?.priceKrw,
            row?.changeKrw, row?.changePercent, row?.volumeShares, row?.date, row?.fetchedAt)
        return StockSummary(stock.stockCode, stock.stockName, stock.companyName, quote)
    }

    fun summariesOn(date: LocalDate): List<StockSummary> =
        stocks.values.map { summary(it, history[it.stockCode]?.get(date.toString())) }

    internal fun listing(code: String): Listing? = stocks[code]

    fun detail(code: String): StockSummary? = stocks[requireStockCode(code)]?.let {
        val days = history[code]
        summary(it, days?.get(days.lastKey()))
    }

    fun chart(code: String, today: LocalDate, filedOn: LocalDate? = null, days: Int = 30): StockChart? {
        val stock = detail(code) ?: return null
        val weekdays = if (days == 7 && filedOn == null) closedMarketWeek(today) else emptyList()
        val period = when {
            weekdays.isNotEmpty() -> ChartPeriod(weekdays.first(), weekdays.last())
            filedOn != null -> ChartPeriod(filedOn.minusDays(14).toString(), minOf(filedOn.plusDays(14), today).toString())
            else -> ChartPeriod(today.minusDays(days - 1L).toString(), today.toString())
        }
        val points = history[code].orEmpty().values.filter { it.date in period.from..period.to }
            .map { PricePoint(it.date, it.priceKrw) }
        return StockChart(code, period, stock.quote.source, if (points.isEmpty()) "UNAVAILABLE" else "AVAILABLE", points, weekdays)
    }

    fun page(params: Map<String,String>): StockPage = page(StockQuery.parse(params))

    @Synchronized internal fun owns(cursor: String) = cursors.containsKey(cursor)

    @Synchronized internal fun page(query: StockQuery): StockPage {
        query.codes?.let { codes ->
            val items = codes.mapNotNull(::detail)
            return StockPage(items.size, items, null)
        }
        val offset = query.cursor?.let { token ->
            val pos = cursors[token] ?: throw StockCursorExpired()
            require(pos.term == query.term && pos.limit == query.limit)
            pos.offset
        } ?: 0
        val (exact, remaining) = stocks.values.partition {
            listOf(it.stockCode, it.stockName, it.companyName).any { name -> name.equals(query.term, ignoreCase = true) }
        }
        val matches = exact + remaining.filter {
            it.stockName.contains(query.term, true) || it.companyName.contains(query.term, true)
        }
        val end = minOf(offset + query.limit, matches.size)
        val next = if (end == matches.size) null else {
            val pos = SearchPosition(query.term, query.limit, end)
            tokens.getOrPut(pos) { UUID.randomUUID().toString().also { cursors[it] = pos } }
        }
        return StockPage(matches.size, matches.subList(offset, end).map { detail(it.stockCode)!! }, next)
    }
}
