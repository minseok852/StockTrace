package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.stocks.CommonSharePeriod
import com.example.stocktrace.backend.stocks.Listing
import com.example.stocktrace.backend.stocks.withCommonShareEvidence
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class DisclosurePriceTest {
    private val quote = ComparisonQuote("123456", "보통주", 100, "2026-11-26")
    private val period = PriceBasis("123456", "KR7123456001", "보통주", "2026-11-24", "2026-11-26", 100, 1000)
    private fun row(price: String? = "120", reason: String = "장내매수", day: String? = "2026-11-24",
                    type: String = "보통주") =
        Transaction(1, day, type, reason, 1, price?.toBigDecimal(), PriceComparison("NO_QUOTE"))

    @Test fun comparesEachFiledUnitWithoutRoundingTheWonDifference() {
        assertEquals(PriceComparison("AVAILABLE", "-20".toBigDecimal(), "-16.67".toBigDecimal()),
            row().compare(quote, period))
        assertEquals(PriceComparison("AVAILABLE", "19.5".toBigDecimal(), "24.22".toBigDecimal()),
            row("80.5", "장내매도").compare(quote, period))
    }

    @Test fun refusesMissingInputsOrUnconfirmedBasis() {
        assertEquals("NO_QUOTE", row().compare(null, null).status)
        for (price in listOf(null, "0")) assertEquals(PriceComparison("NO_UNIT_PRICE"), row(price).compare(quote, period))
        assertEquals(PriceComparison("INELIGIBLE_REASON"), row(reason = "수증").compare(quote, period))
        for (r in listOf(row(type = "종류주식"), row(day = null), row(day = "2026-11-23"), row(day = "2026-11-27")))
            assertEquals(PriceComparison("BASIS_UNVERIFIED"), r.compare(quote, period))
        assertEquals(PriceComparison("BASIS_UNVERIFIED"), row().compare(quote, null))
    }

    @Test fun missingDayAndDenominationOrShareCountChangeInterruptEvidence() {
        val observations = listOf(
            "2026-11-18 123456 KR7123456001 100 1000",
            "2026-11-19 123456 KR7123456001 100 1000",
            "2026-11-21 123456 KR7123456001 100 1000",
            "2026-11-22 123456 KR7123456001 100 1001",
            "2026-11-23 123456 KR7123456001 50 1001",
        )
        val periods = readPriceBases(observations.asSequence().map { it.replace(' ', '\t') }).values.single()
        assertEquals(listOf("18-19", "21-21", "22-22", "23-23"),
            periods.map { it.from.takeLast(2) + "-" + it.through.takeLast(2) })
    }

    @Test fun verifiesCatalogClassByDatedIssueIdentity() {
        val stock = Listing("123456", "테스트", "테스트", "KR7123456001")
        val row = JsonParser.parseString("""{"basDt":"20261126","isinCd":"KR7123456001","itmsShrtnCd":"123456","scrsItmsKcd":"0101","lstgDt":"20260101"}""").asJsonObject
        val day = java.time.LocalDate.parse("2026-11-26")
        assertEquals(day.toString(), stock.withCommonShareEvidence(day, listOf(row)).commonShareOn)
        for ((key, wrong) in listOf("basDt" to "20261125", "isinCd" to "KR7000000000", "scrsItmsKcd" to "0201",
            "itmsShrtnCd" to "654321", "lstgAbolDt" to "20261126")) {
            val mismatch = row.deepCopy().apply { addProperty(key, wrong) }
            assertNull(stock.withCommonShareEvidence(day, listOf(mismatch)).commonShareOn)
        }
    }

    @Test fun manualObservationsExtendMatchingCollectedUnitsButCannotOverrideThem() {
        val collected = listOf(CommonSharePeriod("2026-11-25", "2026-11-26", 100, 1000))
        val manual = period.copy(from = "2026-11-23", through = "2026-11-25")
        fun from(extra: PriceBasis) = verifiedBasis(period.stockCode, period.isin,
            "2026-11-26", collected, listOf(extra))?.from
        assertEquals("2026-11-23", from(manual))
        assertEquals("2026-11-25", from(manual.copy(issuedShares = 2000)))
        assertEquals("2026-11-25", from(manual.copy(through = "2026-11-23")))
    }
}
