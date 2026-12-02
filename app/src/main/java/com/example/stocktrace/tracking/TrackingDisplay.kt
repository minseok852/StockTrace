package com.example.stocktrace.tracking

import com.example.stocktrace.home.ui.grouped

internal fun reportFraction(count: Int, total: Int): Float =
    if (total > 0) (count.toFloat() / total).coerceIn(0f, 1f) else 0f

internal fun trackingShares(quantity: Long?, signed: Boolean = false): String =
    quantity?.let { (if (signed && it > 0) "+" else "") + it.grouped() + "주" } ?: "수량 미확인"

internal fun trackingPeriod(from: String, to: String): String =
    from.replace('-', '.') + " – " + to.replace('-', '.')

internal fun holdingChangeLabel(delta: Long?): String = when {
    delta == null -> "수량 미확인"
    delta > 0 -> delta.grouped() + "주 증가"
    delta < 0 -> delta.toBigDecimal().abs().grouped() + "주 감소"
    else -> "0주 변동 없음"
}

internal val TrackingFilter.label: String get() = when (this) {
    TrackingFilter.ALL -> "전체"
    TrackingFilter.BUY -> "장내매수"
    TrackingFilter.SELL -> "장내매도"
    TrackingFilter.INCREASE -> "보유량 증가"
    TrackingFilter.DECREASE -> "보유량 감소"
}

internal val TrackingFilter.isReport: Boolean
    get() = this == TrackingFilter.INCREASE || this == TrackingFilter.DECREASE

internal val TrackingItem.listKey: String get() = when (this) {
    is TrackingItem.Report -> disclosure.report.receiptNo
    is TrackingItem.Trade -> "$receiptNo/$rowNo"
}
