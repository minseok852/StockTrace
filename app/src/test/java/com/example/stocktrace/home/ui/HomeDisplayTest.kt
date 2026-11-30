package com.example.stocktrace.home.ui

import com.example.stocktrace.home.state.MarketIndicator
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDisplayTest {
    @Test fun exactTradeAmountKeepsSmallAndIrregularWonAmounts() {
        assertEquals("7.2억 원", "720000000".toBigDecimal().wonLabel())
        assertEquals("9,600만 원", "96000000".toBigDecimal().wonLabel())
        assertEquals("7,706,001원", "7706001".toBigDecimal().wonLabel())
    }

    @Test fun exchangeRateUsesWonAndIndexUsesPercent() {
        val indicator = MarketIndicator("USD_KRW", "KRW_PER_USD", "bank", "AVAILABLE", null,
            "3.20".toBigDecimal(), "0.23".toBigDecimal(), null, null, null)
        assertEquals("+3.20원", indicator.changeLabel())
        assertEquals("+0.23%", indicator.copy(symbol = "KOSPI", unit = "POINT").changeLabel())
        assertEquals("등락 미제공", indicator.copy(changeValue = null).changeLabel())
    }
}
