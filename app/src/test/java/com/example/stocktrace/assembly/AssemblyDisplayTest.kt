package com.example.stocktrace.assembly

import org.junit.Assert.assertEquals
import org.junit.Test

class AssemblyDisplayTest {
    @Test fun partyCountDistinguishesVerifiedZeroPartialCountsAndMissingRecords() {
        fun label(count: Int?, coverage: String) =
            AssemblyParty("p", "정당", 1, 1, count, coverage).stockCountLabel()
        assertEquals("0종목", label(0, "COMPLETE"))
        assertEquals("2종목 · 일부 자료", label(2, "PARTIAL"))
        assertEquals("보유 자료 미확인", label(null, "UNAVAILABLE"))
    }

    @Test fun shareChangesUseOnlyTheReportedDifference() {
        val row = AssemblyStock("005930", "테스트", 2, 1920, null, null)
        assertEquals("2명 · 1,920주", row.quantityLabel(showChange = false))
        assertEquals("2명 · 1,920주 · 증감 미확인", row.quantityLabel(showChange = true))
        assertEquals("2명 · 1,920주 · 0주 변동 없음", row.copy(deltaShares = 0).quantityLabel(true))
    }
}
