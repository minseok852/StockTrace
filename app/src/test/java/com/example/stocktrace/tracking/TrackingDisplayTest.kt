package com.example.stocktrace.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingDisplayTest {
    @Test fun reportHoldingChangesDistinguishZeroFromMissingQuantity() {
        assertEquals("3,045주 증가", holdingChangeLabel(3045))
        assertEquals("1,250주 감소", holdingChangeLabel(-1250))
        assertEquals("0주 변동 없음", holdingChangeLabel(0))
        assertEquals("수량 미확인", holdingChangeLabel(null))
    }
    @Test fun barsUseEveryReportIncludingUnchangedAndUnknown() {
        assertEquals(0.2f, reportFraction(2, 10), 0.00001f)
        assertEquals(0f, reportFraction(0, 0), 0f)
    }

    @Test fun missingShareQuantityIsDistinctFromZeroAndKeepsReportDirection() {
        assertEquals("수량 미확인", trackingShares(null))
        assertEquals("0주", trackingShares(0))
        assertEquals("-1,205주", trackingShares(-1205))
        assertEquals("+1,205주", trackingShares(1205, signed = true))
    }

    @Test fun periodsKeepBothYearsAcrossNewYear() {
        assertEquals("2026.07.02 – 2026.07.31", trackingPeriod("2026-07-02", "2026-07-31"))
        assertEquals("2025.12.03 – 2026.01.01", trackingPeriod("2025-12-03", "2026-01-01"))
    }
}
