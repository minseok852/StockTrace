package com.example.stocktrace.backend.stocks

import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.time.LocalDate

internal class StockDataUnavailable(cause: Throwable? = null) : RuntimeException(cause)

data class StockSnapshot(val version: String, val catalogDate: String, val listings: List<Listing>, val closes: List<DailyClose>,
    val coverage: StockMasterCoverage? = null)
// Gson otherwise substitutes 0 for a missing primitive Long in a stored row.
private val readClose = JsonDeserializer<DailyClose> { value, _, _ ->
    val row = value.asJsonObject
    fun number(name: String) = row[name]?.takeUnless { it.isJsonNull }?.asJsonPrimitive?.let {
        require(it.isNumber)
        it.asBigDecimal
    }
    DailyClose(requireStockCode(row["stockCode"].asString), LocalDate.parse(row["date"].asString).toString(),
        requireNotNull(number("priceKrw")).longValueExact(), number("changeKrw")?.longValueExact(),
        number("changePercent"), number("volumeShares")?.longValueExact(),
        row["fetchedAt"].asString.also { java.time.OffsetDateTime.parse(it) })
}
internal val stockJson = GsonBuilder().serializeNulls().registerTypeAdapter(DailyClose::class.java, readClose).create()
internal fun stockPath(): Path = Path.of(System.getenv("STOCK_SNAPSHOT_PATH") ?: "../build/stocks/catalog.json")
internal fun readStockSnapshot(path: Path): StockSnapshot = Files.newBufferedReader(path).use {
    stockJson.fromJson(it, StockSnapshot::class.java)
}

class StockStore internal constructor(private val path: Path, private val filingHistory: FilingHistory?) {
    constructor(path: Path = stockPath()) : this(path, null)

    internal fun chart(code: String, today: LocalDate, filedOn: LocalDate?, days: Int? = null): StockChart? {
        val catalog = current() ?: throw StockDataUnavailable()
        val chart = catalog.chart(code, today, filedOn, days ?: 30) ?: return null
        if ((filedOn == null && days == null) || filingHistory == null) return chart
        val from = LocalDate.parse(chart.period.from)
        val firstStored = catalog.earliestTradingDate?.let(LocalDate::parse)
        val to = minOf(firstStored?.minusDays(1) ?: today, LocalDate.parse(chart.period.to))
        if (to < from) return chart
        val prior = filingHistory.read(requireNotNull(catalog.listing(code)), from, to)
        val points = prior + chart.points
        return chart.copy(status = if (points.isEmpty()) "UNAVAILABLE" else "AVAILABLE", points = points)
    }

    private data class Stamp(val time: FileTime, val size: Long, val key: Any?)
    private var stamp: Stamp? = null
    private var catalog: StockCatalog? = null
    private var previous: StockCatalog? = null

    @Synchronized fun current(): StockCatalog? = try {
        load()
    } catch (failure: Exception) {
        throw StockDataUnavailable(failure)
    }

    private fun load(): StockCatalog? {
        val attributes = try {
            Files.readAttributes(path, BasicFileAttributes::class.java)
        } catch (_: NoSuchFileException) {
            return null
        }
        val next = Stamp(attributes.lastModifiedTime(), attributes.size(), attributes.fileKey())
        if (next != stamp) {
            val data = readStockSnapshot(path)
            LocalDate.parse(data.catalogDate)
            val updated = StockCatalog(data.version, data.listings, data.closes)
            previous = catalog
            catalog = updated
            stamp = next
        }
        return catalog
    }

    @Synchronized internal fun page(query: StockQuery): StockPage? {
        val active = current() ?: return null
        val token = query.cursor
        val source = if (token != null && previous?.owns(token) == true) previous!! else active
        return source.page(query)
    }
}
