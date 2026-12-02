package com.example.stocktrace.assembly

import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.tracking.holdingChangeLabel

internal fun AssemblyParty.stockCountLabel(): String = when {
    stockCount == null || coverage == "UNAVAILABLE" -> "보유 자료 미확인"
    coverage == "PARTIAL" -> "${stockCount.grouped()}종목 · 일부 자료"
    else -> "${stockCount.grouped()}종목"
}

internal fun AssemblyStock.quantityLabel(showChange: Boolean): String = listOfNotNull(
    holderCount?.let { it.grouped() + "명" } ?: "인원 미확인",
    shares?.let { it.grouped() + "주" } ?: "수량 미확인",
    if (showChange) deltaShares?.let(::holdingChangeLabel) ?: "증감 미확인" else null
).joinToString(" · ")
