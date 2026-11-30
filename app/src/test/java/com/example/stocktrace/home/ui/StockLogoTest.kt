package com.example.stocktrace.home.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StockLogoTest {
    @Test fun sourceUsesExactSecurityCode() {
        assertEquals("https://static.toss.im/png-icons/securities/icn-sec-fill-005935.png", stockLogoUrl("005935"))
    }

    @Test fun acceptsAlphanumericSecurityCodes() {
        assertEquals("https://static.toss.im/png-icons/securities/icn-sec-fill-0000A0.png", stockLogoUrl("0000A0"))
    }

    @Test fun malformedCodesUseNameFallback() {
        listOf("5930", " 005930", "005930/extra", "").forEach { assertNull(stockLogoUrl(it)) }
    }
}
