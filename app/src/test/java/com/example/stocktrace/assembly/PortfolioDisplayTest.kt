package com.example.stocktrace.assembly

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

class PortfolioDisplayTest {
    @Test fun onlyExplicitZeroInTheSelectedOwnersMeansNotHeldAtTheReferenceDate() {
        val zero = "0.000".toBigDecimal()
        val spouse = PortfolioOwner("SPOUSE", zero)
        val tiny = "0.00000000000001".toBigDecimal()
        val stock = PortfolioStock(null, "종목", 0, zero, null, null, null, listOf(spouse))
        assertEquals("신고 기준일 미보유", stock.reportedQuantityLabel())
        assertEquals("신고 명의 · 배우자", stock.reportedOwnersLabel())
        val mixed = stock.copy(quantity = tiny, owners = listOf(spouse, PortfolioOwner("CHILD", tiny)))
        assertEquals("0.00000000000001주", mixed.reportedQuantityLabel())
        assertEquals("배우자 미보유 · 자녀 0.00000000000001주", mixed.reportedOwnersLabel())
        val partial = stock.copy(quantity = null, owners = listOf(spouse, PortfolioOwner("CHILD", null)))
        assertEquals("수량 미확인", partial.reportedQuantityLabel())
        assertEquals("배우자 미보유 · 자녀 수량 미확인", partial.reportedOwnersLabel())
    }

    @Test fun sourceChangesStayWithTheirDisclosedOwner() {
        val spouse = PortfolioOwner("SPOUSE", 0.toBigDecimal(), "-4.167491")
        val child = PortfolioOwner("CHILD", 6.toBigDecimal(), "2")
        val stock = PortfolioStock(null, "예시", 0, 6.toBigDecimal(), null, null, null, listOf(spouse, child))
        assertEquals(listOf("배우자 신고서 기재 · 4.167491주 감소", "자녀 신고서 기재 · 2주 증가"), stock.reportedChangeNotes())
        assertEquals(listOf("신고서 기재 · 4.167491주 감소"), stock.copy(owners = listOf(spouse)).reportedChangeNotes())
        assertEquals(emptyList<String>(), stock.copy(owners = listOf(spouse.copy(reportedDeltaSharesExact = null))).reportedChangeNotes())
    }

    @Test fun mappedPortfolioPreservesServerOrderSlotsAndExactQuantities() {
        val self = """{"coverage":"PARTIAL","totalValueKrw":"1200.25","excludedRowCount":1,
            "stocks":[{"stockCode":null,"stockName":"주식","slot":3,"quantity":"10.709951","valueKrw":"1200.25",
            "owners":[{"relationship":"SELF","quantity":"10.709951","reportedDeltaSharesExact":"-0.125"}],"excludedRowCount":1}],
            "slices":[{"stockCode":null,"stockName":"주식","slot":3,"valueKrw":"1200.25","percent":"100"}]}"""
        val family = """{"coverage":"COMPLETE","totalValueKrw":"0","excludedRowCount":0,"stocks":[],"slices":[]}"""
        val portfolio = JsonParser.parseString("""{"priceDate":"2025-12-30","currency":"KRW",
            "filters":{"ALL":$self,"SELF":$self,"FAMILY":$family}}""").asJsonObject.memberPortfolio()
        val values = portfolio.filters.getValue(OwnerFilter.SELF)
        assertEquals("2025-12-30", portfolio.priceDate)
        assertEquals("PARTIAL", values.coverage)
        assertEquals(3, values.slices.single().slot)
        assertEquals("1,200.25원", portfolioWon(values.totalValueKrw!!))
        assertEquals("10.709951", values.stocks.single().owners.single().quantity?.toPlainString())
        assertEquals(listOf("신고서 기재 · 0.125주 감소"), values.stocks.single().reportedChangeNotes())
        assertEquals(true, portfolio.filters.getValue(OwnerFilter.FAMILY).stocks.isEmpty())
    }

    @Test fun displayedPercentUsesOneDecimalWithoutLosingTinyPositiveSlices() {
        assertEquals("66.7%", portfolioPercent("66.6666666666666666666667".toBigDecimal()))
        assertEquals("30%", portfolioPercent("30.0000".toBigDecimal()))
        assertEquals("0.1% 미만", portfolioPercent("0.0001".toBigDecimal()))
    }

    @Test fun missingOwnershipEvidenceDoesNotClaimAnEmptyFamilyDeclaration() {
        val unavailable = PortfolioFilter("UNAVAILABLE", null, 1, emptyList(), emptyList())
        assertEquals("해당 명의의 신고 종목을 확인할 수 없어요.", unavailable.emptyStockMessage())
        assertEquals("해당 명의로 신고된 종목이 없어요.",
            unavailable.copy(coverage = "COMPLETE", excludedRowCount = 0).emptyStockMessage())
    }

    @Test fun valuationLabelsRetainTheValueWhenUsingKoreanUnits() {
        val amounts = listOf(
            "10000000" to "1,000만 원", "5000000" to "500만 원", "100000000" to "1억 원",
            "1234567.25" to "1,234,567.25원", "0" to "0원"
        )
        for ((amount, label) in amounts) assertEquals(label, portfolioWon(amount.toBigDecimal()))
    }
}
