package com.example.stocktrace.home.ui

import com.example.stocktrace.home.state.*
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

internal fun Number.grouped(): String = DecimalFormat("#,##0.################", DecimalFormatSymbols(Locale.KOREA)).format(this)
internal fun BigDecimal.wonLabel(): String {
    val hundredMillion = movePointLeft(8).stripTrailingZeros()
    val tenThousand = movePointLeft(4).stripTrailingZeros()
    return when {
        hundredMillion.abs() >= BigDecimal.ONE && hundredMillion.scale() <= 1 -> hundredMillion.grouped() + "억 원"
        tenThousand.abs() >= BigDecimal.ONE && tenThousand.scale() <= 0 -> tenThousand.grouped() + "만 원"
        else -> grouped() + "원"
    }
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
