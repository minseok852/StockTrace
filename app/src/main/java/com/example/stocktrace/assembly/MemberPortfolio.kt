package com.example.stocktrace.assembly

import com.example.stocktrace.api.int
import com.example.stocktrace.api.optional
import com.example.stocktrace.api.required
import com.example.stocktrace.api.text
import com.google.gson.JsonObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal enum class OwnerFilter(val label: String) {
    ALL("전체"), SELF("의원"), FAMILY("배우자 및 자녀")
}

internal data class MemberPortfolio(val priceDate: String?, val filters: Map<OwnerFilter, PortfolioFilter>)
internal data class PortfolioFilter(val coverage: String, val totalValueKrw: BigDecimal?, val excludedRowCount: Int,
                                    val stocks: List<PortfolioStock>, val slices: List<PortfolioSlice>)
internal data class PortfolioStock(val stockCode: String?, val stockName: String, val slot: Int, val quantity: BigDecimal?,
                                   val closePriceKrw: BigDecimal?, val valueKrw: BigDecimal?, val percent: BigDecimal?,
                                   val owners: List<PortfolioOwner>, val excludedRowCount: Int = 0)
internal data class PortfolioOwner(val relationship: String, val quantity: BigDecimal?, val reportedDeltaSharesExact: String? = null)
internal data class PortfolioSlice(val slot: Int, val stockName: String, val valueKrw: BigDecimal, val percent: BigDecimal)

internal fun JsonObject.memberPortfolio(): MemberPortfolio {
    require(required("currency") == "KRW")
    val filters = getAsJsonObject("filters")
    return MemberPortfolio(text("priceDate"), OwnerFilter.entries.associateWith { owner ->
        val filter = filters.getAsJsonObject(owner.name)
        PortfolioFilter(filter.required("coverage"), filter.decimal("totalValueKrw"), requireNotNull(filter.int("excludedRowCount")),
            filter.getAsJsonArray("stocks").map { item ->
                val stock = item.asJsonObject
                PortfolioStock(stock.text("stockCode"), stock.required("stockName"), stock.slot(), stock.decimal("quantity"),
                    stock.decimal("closePriceKrw"), stock.decimal("valueKrw"), stock.decimal("percent"),
                    stock.getAsJsonArray("owners").map { element ->
                        val row = element.asJsonObject
                        PortfolioOwner(row.required("relationship"), row.decimal("quantity"), row.reportedDelta())
                    }, stock.int("excludedRowCount") ?: 0)
            }, filter.getAsJsonArray("slices").map { item ->
                val slice = item.asJsonObject
                PortfolioSlice(slice.slot(), slice.required("stockName"), requireNotNull(slice.decimal("valueKrw")),
                    requireNotNull(slice.decimal("percent")))
            })
    })
}

private fun JsonObject.slot() = requireNotNull(int("slot")).also { require(it in 0..5) }
private fun JsonObject.decimal(key: String) = optional(key)?.asString?.toBigDecimal()

internal fun BigDecimal.portfolioNumber(): String {
    val value = stripTrailingZeros()
    return DecimalFormat("#,##0", DecimalFormatSymbols(Locale.KOREA)).apply {
        maximumFractionDigits = value.scale().coerceAtLeast(0)
    }.format(value)
}

internal fun portfolioWon(amount: BigDecimal): String {
    for ((unit, suffix) in listOf(100000000L to "억 원", 10000L to "만 원")) {
        val divisor = BigDecimal.valueOf(unit)
        if (amount >= divisor && amount.remainder(divisor).signum() == 0) return (amount / divisor).portfolioNumber() + suffix
    }
    return amount.portfolioNumber() + "원"
}

internal fun portfolioPercent(percent: BigDecimal): String {
    val rounded = percent.setScale(1, RoundingMode.HALF_UP)
    return if (rounded.signum() == 0 && percent.signum() > 0) "0.1% 미만" else rounded.portfolioNumber() + "%"
}

internal fun PortfolioFilter.emptyStockMessage() =
    if (coverage == "COMPLETE") "해당 명의로 신고된 종목이 없어요." else "해당 명의의 신고 종목을 확인할 수 없어요."

internal const val notHeldAtReferenceDate = "신고 기준일 미보유"

internal fun PortfolioStock.reportedQuantityLabel(): String = when (quantity?.signum()) {
    null -> "수량 미확인"
    0 -> notHeldAtReferenceDate
    else -> quantity.portfolioNumber() + "주"
}

internal fun PortfolioStock.reportedOwnersLabel(): String {
    if (quantity?.signum() == 0) return "신고 명의 · " + owners.joinToString(" · ") { it.reportedName() }
    return owners.joinToString(" · ") { owner ->
        val quantityLabel = when (owner.quantity?.signum()) {
            null -> "수량 미확인"
            0 -> "미보유"
            else -> owner.quantity.portfolioNumber() + "주"
        }
        owner.reportedName() + " " + quantityLabel
    }
}

private fun PortfolioOwner.reportedName() =
    if (relationship == "FAMILY_UNKNOWN" && quantity?.signum() == 0) "관계 미확인 가족" else relationship.ownerLabel()

internal fun PortfolioStock.reportedChangeNotes(): List<String> = owners.mapNotNull { owner ->
    owner.reportedDeltaSharesExact?.toBigDecimalOrNull()?.let { change ->
        val name = if (owners.size > 1) owner.reportedName() + " " else ""
        "${name}신고서 기재 · ${change.shareChangeLabel()}"
    }
}

internal fun String.ownerLabel() = when (this) {
    "SELF" -> "의원"
    "SPOUSE" -> "배우자"
    "CHILD" -> "자녀"
    "OTHER_FAMILY" -> "기타 가족"
    else -> "가족"
}
