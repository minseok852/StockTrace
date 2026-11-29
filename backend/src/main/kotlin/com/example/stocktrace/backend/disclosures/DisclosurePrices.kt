package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.stocks.CommonSharePeriod
import com.example.stocktrace.backend.stocks.StockDataUnavailable
import com.example.stocktrace.backend.stocks.StockStore
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate

data class ComparisonQuote(val stockCode: String, val securityType: String, val priceKrw: Long,
                           val tradingDate: String, val kind: String = "CLOSE", val asOf: String? = null)

internal data class PriceBasis(val stockCode: String, val isin: String, val securityType: String,
                               val from: String, val through: String, val parKrw: Long, val issuedShares: Long)

internal fun priceIneligibility(reason: String, unit: BigDecimal?): String? = when {
    reason != "장내매수" && reason != "장내매도" -> "INELIGIBLE_REASON"
    unit == null || unit.signum() <= 0 -> "NO_UNIT_PRICE"
    else -> null
}

internal fun Transaction.compare(quote: ComparisonQuote?, basis: PriceBasis?, hasClose: Boolean = quote != null): PriceComparison {
    priceIneligibility(reason, unitPriceKrw)?.let { return PriceComparison(it) }
    val unit = requireNotNull(unitPriceKrw)
    if (!hasClose) return PriceComparison("NO_QUOTE")
    if (basis == null || quote == null || changedOn == null || securityType != basis.securityType ||
        changedOn !in basis.from..quote.tradingDate || quote.tradingDate !in basis.from..basis.through)
        return PriceComparison("BASIS_UNVERIFIED")
    val difference = quote.priceKrw.toBigDecimal() - unit
    return PriceComparison("AVAILABLE", difference, difference.movePointRight(2).divide(unit, 2, RoundingMode.HALF_UP))
}

// Each line is one dated issuance observation. A missing day interrupts the verified interval.
internal fun readPriceBases(lines: Sequence<String>): Map<String, List<PriceBasis>> {
    data class Observation(val day: LocalDate, val code: String, val isin: String, val par: Long, val count: Long)
    val observations = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
        val (day, code, isin, par, count) = line.split('\t').also { require(it.size == 5) }
        Observation(LocalDate.parse(day), code, isin, par.toLong(), count.toLong()).also {
            require(code.matches(Regex("[0-9A-Z]{6}")) && isin.matches(Regex("[A-Z0-9]{12}")) && it.par > 0 && it.count > 0)
        }
    }.distinct().groupBy { it.isin }
    return observations.mapValues { (_, rows) ->
        val periods = mutableListOf<PriceBasis>()
        var previous: Observation? = null
        for (row in rows.sortedBy { it.day }) {
            val prior = previous
            require(prior?.day != row.day)
            if (prior != null && prior.copy(day = prior.day.plusDays(1)) == row) {
                periods[periods.lastIndex] = periods.last().copy(through = row.day.toString())
            } else {
                periods += PriceBasis(row.code, row.isin, "보통주", row.day.toString(), row.day.toString(), row.par, row.count)
            }
            previous = row
        }
        periods
    }
}

private val priceBases by lazy {
    try {
        val file = System.getenv("DISCLOSURE_PRICE_BASIS_PATH")
        val reader = if (file == null)
            DisclosureDetail::class.java.getResourceAsStream("/stocks/disclosure-basis.tsv")?.bufferedReader()
        else Files.newBufferedReader(Path.of(file))
        reader?.useLines(::readPriceBases).orEmpty()
    } catch (failure: Exception) {
        System.err.println("Disclosure price evidence unavailable: " + failure.javaClass.simpleName)
        emptyMap()
    }
}

internal fun DisclosureDetail.withStockPrices(store: StockStore): DisclosureDetail {
    val rows = transactions ?: return this
    val catalog = try { store.current() } catch (_: StockDataUnavailable) { null }
    val listing = catalog?.listing(stockCode) ?: return this
    val close = catalog.detail(stockCode)?.quote ?: return this
    val price = close.priceKrw?.takeIf { it > 0 } ?: return this
    val day = close.tradingDate ?: return this
    val observations = priceBases[listing.isin].orEmpty().filter { it.stockCode == stockCode }
    val basis = verifiedBasis(stockCode, listing.isin, day, listing.commonSharePeriods.orEmpty(), observations)
    val type = basis?.securityType ?: observations.firstOrNull { it.from <= day }?.securityType
        ?: listing.commonShareOn?.takeIf { it == day }?.let { "보통주" }
    val quote = type?.takeIf { t -> rows.any { it.securityType == t } }
        ?.let { ComparisonQuote(stockCode, it, price, day) }
    return copy(comparisonQuote = quote, transactions = rows.map { it.copy(priceComparison = it.compare(quote, basis, true)) })
}

// Manual observations may extend a collected interval only with matching units. A conflicting manual
// range is discarded in full; the versioned issue register takes precedence on collected days.
internal fun verifiedBasis(code: String, isin: String, day: String, collected: List<CommonSharePeriod>,
                          manual: List<PriceBasis>): PriceBasis? {
    if (manual.isEmpty()) {
        val period = collected.lastOrNull { day in it.from..it.through && it.parKrw > 0 && it.issuedShares > 0 }
            ?: return null
        return PriceBasis(code, isin, "보통주", period.from, period.through, period.parKrw, period.issuedShares)
    }
    val automatic = collected.filter { it.parKrw > 0 && it.issuedShares > 0 }
    val supplements = manual.map { CommonSharePeriod(it.from, it.through, it.parKrw, it.issuedShares) }
        .filter { extra -> automatic.none { it.from <= extra.through && extra.from <= it.through && !it.sameUnits(extra) } }
    var range: CommonSharePeriod? = null
    for (next in (automatic + supplements).sortedBy { it.from }) {
        if (next.from > day) break
        val prior = range
        range = if (prior != null && prior.sameUnits(next) &&
            next.from <= LocalDate.parse(prior.through).plusDays(1).toString())
            prior.copy(through = maxOf(prior.through, next.through))
        else next
    }
    return range?.takeIf { day in it.from..it.through }
        ?.let { PriceBasis(code, isin, "보통주", it.from, it.through, it.parKrw, it.issuedShares) }
}
