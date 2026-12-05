package com.example.stocktrace.assembly

import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.tracking.holdingChangeLabel
import java.math.BigDecimal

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

internal fun AssemblyResult.Members.holderSummary(shares: Long?): String {
    val quantity = shares?.let { it.grouped() + "주" } ?: "수량 미확인"
    val amounts = "${total.grouped()}명 · $quantity"
    return when (coverage) {
        "COMPLETE" -> "본인 명의 $amounts"
        "PARTIAL" -> "일부 자료에서 확인된 본인 보유분\n$amounts"
        else -> "본인 보유분 (자료 범위 미확인)\n$amounts"
    }
}

internal fun AssemblyStock.quantityLabel(showChange: Boolean): String = listOfNotNull(
    holderCount?.let { it.grouped() + "명" } ?: "인원 미확인",
    shares?.let { it.grouped() + "주" } ?: "수량 미확인",
    if (showChange) deltaShares?.let(::holdingChangeLabel) ?: "증감 미확인" else null
).joinToString(" · ")

private val DeclaredHolding.hasZeroQuantity: Boolean
    get() = if (shares != null) shares == 0L else sharesExact?.toBigDecimalOrNull()?.signum() == 0

internal fun DeclaredHolding.amountLabel(): String {
    if (reportPresence == ReportPresence.PREVIOUS_ONLY) return "수량 미확인"
    if (hasZeroQuantity) return if (reportPresence == ReportPresence.CURRENT) notHeldAtReferenceDate else "수량 미확인"
    val quantity = shares?.grouped() ?: sharesExact ?: return "수량 미확인"
    return "${quantity}주"
}

internal fun BigDecimal.shareChangeLabel() = when (signum()) {
    -1 -> abs().portfolioNumber() + "주 감소"
    1 -> portfolioNumber() + "주 증가"
    else -> "0주 변동 없음"
}

private val DeclaredHolding.filingChange: BigDecimal?
    get() = reportedDeltaSharesExact?.takeIf { reportPresence == ReportPresence.CURRENT }?.toBigDecimalOrNull()

internal fun DeclaredHolding.reportedChangeNote() = filingChange?.let { "신고서 기재 · ${it.shareChangeLabel()}" }

internal fun DeclaredHolding.comparisonNote(mode: String): String? {
    val previous = previousSharesExact ?: previousShares?.grouped() ?: return null
    val prior = "직전 ${previous}주"
    if (reportPresence == ReportPresence.PREVIOUS_ONLY || (hasZeroQuantity && reportPresence != ReportPresence.CURRENT))
        return prior
    val reported = sharesExact ?: shares?.grouped() ?: return prior
    val delta = deltaSharesExact?.toBigDecimalOrNull() ?: deltaShares?.toBigDecimal()
    val confirmed = delta?.takeIf {
        comparisonStatus == when (it.signum()) {
            -1 -> "DECREASE"
            1 -> "INCREASE"
            else -> "UNCHANGED"
        }
    }
    val current = if (hasZeroQuantity) "이번 0주" else "이번 ${reported}주"
    val filing = filingChange
    if (filing != null && confirmed != null) {
        val amounts = "$prior · $current"
        return if (filing.compareTo(confirmed) == 0) amounts
            else "직전 신고 대비 · $amounts · ${confirmed.shareChangeLabel()}"
    }
    val decreasing = confirmed?.signum() == -1
    if (mode != "OFFICIAL" && !hasZeroQuantity && !decreasing && shares != null) return null
    return listOfNotNull(prior, current.takeIf { hasZeroQuantity || decreasing }, confirmed?.shareChangeLabel()).joinToString(" · ")
}
