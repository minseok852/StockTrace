package com.example.stocktrace.home.ui

import com.example.stocktrace.home.state.MarketIndicator
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeDisplayTest {
    @Test fun tradeAmountsUseKoreanUnitsAndMarkRoundedValues() {
        assertEquals("0원", "0".toBigDecimal().wonLabel())
        assertEquals("9,999원", "9999".toBigDecimal().wonLabel())
        assertEquals("1만 원", "10000".toBigDecimal().wonLabel())
        assertEquals("1억 원", "100000000".toBigDecimal().wonLabel())
        assertEquals("7.2억 원", "720000000".toBigDecimal().wonLabel())
        assertEquals("9,600만 원", "96000000".toBigDecimal().wonLabel())
        assertEquals("약 770.6만 원", "7706001".toBigDecimal().wonLabel())
        assertEquals("약 18.71억 원", "1870584655".toBigDecimal().wonLabel())
        assertEquals("약 1억 원", "99999999".toBigDecimal().wonLabel())
        assertEquals("1.25조 원", "1250000000000".toBigDecimal().wonLabel())
    }

    @Test fun exchangeRateUsesWonAndIndexUsesPercent() {
        val indicator = MarketIndicator("USD_KRW", "KRW_PER_USD", "bank", "AVAILABLE", null,
            "3.20".toBigDecimal(), "0.23".toBigDecimal(), null, null, null)
        assertEquals("+3.20원", indicator.changeLabel())
        assertEquals("+0.23%", indicator.copy(symbol = "KOSPI", unit = "POINT").changeLabel())
        assertEquals("등락 미제공", indicator.copy(changeValue = null).changeLabel())
    }
}
