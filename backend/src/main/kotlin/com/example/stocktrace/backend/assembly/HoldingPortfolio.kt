package com.example.stocktrace.backend.assembly

import java.math.BigDecimal
import java.math.MathContext

internal data class ClosingSession(val date: String, val currency: String, val prices: Map<String, Long>)

private data class ValuationRow(val stockKey: String, val holding: Holding, val close: BigDecimal?) {
    val quantity = holding.reportedQuantity
    val amount = close?.let { price -> quantity?.multiply(price) }
    val role = if (holding.position.relationship == "FAMILY") holding.familyRole ?: "FAMILY_UNKNOWN"
               else holding.position.relationship
}

private fun BigDecimal.decimal() = stripTrailingZeros().toPlainString()
private fun List<ValuationRow>.quantity() = takeIf { all { it.quantity != null } }?.sumOf { it.quantity!! }
private fun List<ValuationRow>.value() = mapNotNull { it.amount }.takeIf { it.isNotEmpty() }?.reduce(BigDecimal::add)

private data class StockRows(val key: String, val rows: List<ValuationRow>) {
    val value = rows.value()
    val first = rows.first()
}

private fun ranked(rows: List<ValuationRow>) = rows.groupBy { it.stockKey }
    .map { (key, group) -> StockRows(key, group) }
    .sortedWith(compareByDescending<StockRows> { it.value }.thenBy { it.key })

private fun percent(amount: BigDecimal?, total: BigDecimal?) =
    if (amount == null || total == null || total.signum() == 0) null
    else amount.movePointRight(2).divide(total, MathContext.DECIMAL128).decimal()

internal fun portfolio(holdings: List<Holding>, session: ClosingSession?): Fields {
    val domestic = session?.takeIf { it.currency == "KRW" }
    val rows = holdings.mapIndexed { index, holding ->
        val code = holding.position.code
        // Two unmapped names alone do not establish a common security.
        ValuationRow(code ?: "unmapped:$index", holding, domestic?.prices?.get(code)?.toBigDecimal())
    }
    val allStocks = ranked(rows)
    val slots = allStocks.filter { it.value?.signum() == 1 }
        .take(5).mapIndexed { index, stock -> stock.key to index + 1 }.toMap()

    fun filter(selected: List<ValuationRow>, uncertainOwners: Int = 0): Fields {
        val selectedStocks = if (selected === rows) allStocks else ranked(selected)
        val excluded = selected.count { it.amount == null } + uncertainOwners
        val total = selected.value() ?: BigDecimal.ZERO.takeIf { excluded == 0 }
        val coverage = when {
            excluded == 0 -> "COMPLETE"
            total == null -> "UNAVAILABLE"
            else -> "PARTIAL"
        }
        val amountsBySlot = sortedMapOf<Int, BigDecimal>()
        val (noLongerHeld, remaining) = selectedStocks.partition { stock ->
            stock.rows.all { it.quantity?.signum() == 0 }
        }
        val stocks = (remaining + noLongerHeld).map { stock ->
            val group = stock.rows
            val first = stock.first
            val value = stock.value
            val slot = slots[stock.key] ?: 0
            if (value != null && value.signum() > 0) amountsBySlot.merge(slot, value, BigDecimal::add)
            val owners = group.groupBy { it.role }.map { (role, entries) ->
                mapOf("relationship" to role, "quantity" to entries.quantity()?.decimal(),
                    "reportedDeltaSharesExact" to entries.singleOrNull()?.holding?.reportedDeltaSharesExact)
            }
            mapOf("stockKey" to stock.key, "stockCode" to first.holding.position.code, "stockName" to first.holding.position.name,
                "slot" to slot, "quantity" to group.quantity()?.decimal(), "owners" to owners,
                "closePriceKrw" to first.close?.decimal(), "valueKrw" to value?.decimal(),
                "percent" to percent(value, total), "excludedRowCount" to group.count { it.amount == null })
        }
        val sliceOrder = selectedStocks.mapNotNull { slots[it.key] } + 0
        val slices = sliceOrder.mapNotNull { slot ->
            val value = amountsBySlot[slot] ?: return@mapNotNull null
            val stock = if (slot == 0) null else stocks.single { it["slot"] == slot }
            mapOf("slot" to slot, "stockCode" to stock?.get("stockCode"), "stockName" to (stock?.get("stockName") ?: "기타"),
                "valueKrw" to value.decimal(), "percent" to percent(value, total))
        }
        return mapOf("coverage" to coverage, "totalValueKrw" to total?.decimal(), "excludedRowCount" to excluded,
            "stocks" to stocks, "slices" to slices)
    }
    return mapOf("priceDate" to domestic?.date, "currency" to "KRW", "filters" to mapOf(
        "ALL" to filter(rows), "SELF" to filter(rows.filter { it.role == "SELF" }),
        "FAMILY" to filter(rows.filter { it.role == "SPOUSE" || it.role == "CHILD" },
            rows.count { it.role == "FAMILY_UNKNOWN" })))
}
