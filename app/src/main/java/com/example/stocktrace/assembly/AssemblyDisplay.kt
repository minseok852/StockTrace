package com.example.stocktrace.assembly

import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.tracking.holdingChangeLabel

internal fun assemblyModeBadge(mode: String?): String? = if (mode == "OFFICIAL") "공식 자료" else null

internal val AssemblyYear.partyMembersLabel: String
    get() = if (dataMode == "OFFICIAL") "당시 소속이 확인된 정기공개 신고자" else "소속 의원"

internal fun AssemblyYear.rosterCaption(): String = "${year}년 공개 기준 · " +
    if (dataMode == "EXAMPLE") "가상 의원 명단" else partyMembersLabel

internal fun AssemblyMember.reportLinkLabel(mode: String?): String = when {
    reportStatus == "LINKED" -> "신고 보기"
    mode == "OFFICIAL" -> "신고 확인"
    else -> "신고 미연결"
}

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

internal fun DeclaredHolding.amountLabel(): String {
    val quantity = shares?.grouped() ?: sharesExact ?: return "수량 미확인"
    return "${quantity}주"
}

internal fun DeclaredHolding.comparisonNote(mode: String): String? {
    val previous = previousShares ?: return null
    if (mode != "OFFICIAL" && shares != null) return null
    val prior = "직전 ${previous.grouped()}주"
    return if (shares != null && deltaShares != null && comparisonStatus != "UNKNOWN")
        "$prior · ${holdingChangeLabel(deltaShares)}" else prior
}
