package com.example.stocktrace.home.ui

import com.example.stocktrace.home.state.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal fun Number.grouped(): String = DecimalFormat("#,##0.################", DecimalFormatSymbols(Locale.KOREA)).format(this)

private val tenThousand = BigDecimal.valueOf(10_000)
private val tradeAmountUnits = listOf("만 원", "억 원", "조 원")

internal fun BigDecimal.wonLabel(): String {
    if (abs() < tenThousand) return grouped() + "원"

    val units = tradeAmountUnits.iterator()
    var scaled = this
    var unit: String
    var rounded: BigDecimal
    do {
        unit = units.next()
        scaled = scaled.movePointLeft(4)
        rounded = scaled.setScale(2, RoundingMode.HALF_UP)
    } while (rounded.abs() >= tenThousand && units.hasNext())

    val prefix = if (rounded.compareTo(scaled) == 0) "" else "약 "
    return prefix + rounded.grouped() + unit
}

internal fun BigDecimal?.signed(unit: String) = when {
    this == null -> "등락 미제공"
    signum() == 0 -> "보합"
    else -> (if (signum() > 0) "+" else "") + toPlainString() + unit
}

internal fun MarketIndicator.changeLabel() =
    if (unit == "KRW_PER_USD") changeValue.signed("원") else changePercent.signed("%")

internal val HomeSort.label get() = when (this) {
    HomeSort.VOLUME -> "거래량순"
    HomeSort.GAINERS -> "급상승"
    HomeSort.LOSERS -> "급하락"
    HomeSort.MOST_VIEWED -> "많이 본 종목"
}

internal val HomeSort.basis get() = when (this) {
    HomeSort.VOLUME -> "거래량 기준"
    HomeSort.GAINERS -> "전일 대비 상승률순"
    HomeSort.LOSERS -> "전일 대비 하락률순"
    HomeSort.MOST_VIEWED -> "최근 7일 조회 기준"
}

internal data class HomeDestinations(
    val search: () -> Unit,
    val stock: ((String) -> Unit)? = null,
    val insider: ((String, TradeSide, String) -> Unit)? = null,
    val disclosure: ((String) -> Unit)? = null,
    val tracking: (() -> Unit)? = null
)
