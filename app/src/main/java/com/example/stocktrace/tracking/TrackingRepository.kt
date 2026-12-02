package com.example.stocktrace.tracking

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.api.*
import com.example.stocktrace.detail.issuerDisclosure
import com.example.stocktrace.detail.receiptTrade
import com.google.gson.JsonObject
import java.net.URI
import java.net.URLEncoder

internal class TrackingRepository(private val api: AccountStocks) {
    private fun window(anchor: TrackingPeriod?) = anchor?.let { "to=${it.to}" } ?: "period=LATEST_COMPLETE"

    suspend fun summary(days: Int, anchor: TrackingPeriod?): TrackingSummary {
        val body = api.request("/disclosures?days=$days&direction=ALL&limit=1&" + window(anchor))
        val counts = body.getAsJsonObject("counts")
        fun count(key: String) = requireNotNull(counts.int(key)).also { require(it >= 0) }
        val result = TrackingSummary(period(body, anchor), count("total"), count("increase"), count("decrease"),
            count("unchanged"), count("unknown"))
        require(result.total.toLong() == result.increase.toLong() + result.decrease + result.unchanged + result.unknown)
        return result
    }

    suspend fun page(days: Int, filter: TrackingFilter, anchor: TrackingPeriod?, cursor: String?): TrackingPage {
        if (filter == TrackingFilter.INCREASE || filter == TrackingFilter.DECREASE) {
            return reportPage(days, filter.name, anchor, cursor)
        }
        return readPage("/insider-trades?days=$days&tradeType=$filter", anchor, cursor) { row ->
            val type = row.required("tradeType")
            require(type in setOf("BUY","SELL","OTHER") && (filter == TrackingFilter.ALL || type == filter.name))
            TrackingItem.Trade(row.required("receiptNo"), requireNotNull(row.int("rowNo")), row.required("filedOn"),
                row.text("stockCode"), row.required("companyName"), row.text("reporterName"), row.text("position"),
                type, row.required("reason"), row.text("changedOn"), row.long("deltaShares"), row.number("unitPriceKrw"),
                row.number("amountKrw"))
        }
    }

    suspend fun allReports(days: Int, anchor: TrackingPeriod, cursor: String?) = reportPage(days, "ALL", anchor, cursor)

    private suspend fun reportPage(days: Int, direction: String, anchor: TrackingPeriod?, cursor: String?) =
        readPage("/disclosures?days=$days&direction=$direction", anchor, cursor) { row ->
            val report = issuerDisclosure(row)
            require(direction == "ALL" || report.report.direction == direction)
            TrackingItem.Report(report)
        }

    private suspend fun readPage(resource: String, anchor: TrackingPeriod?, cursor: String?,
                                 parse: (JsonObject) -> TrackingItem): TrackingPage {
        val body = api.request(resource + "&limit=20&" + window(anchor) +
            (cursor?.let { "&cursor=" + URLEncoder.encode(it,"UTF-8") } ?: ""))
        return TrackingPage(period(body, anchor), body.rows().map(parse), body.text("nextCursor"))
    }

    suspend fun disclosure(receiptNo: String): TrackingDisclosure {
        require(receiptNo.matches(Regex("[0-9]{14}")))
        val body = api.request("/disclosures/$receiptNo")
        require(body.required("receiptNo") == receiptNo)
        val source = body.text("sourceUrl")?.takeIf { url ->
            val uri = runCatching { URI(url) }.getOrNull()
            uri?.scheme == "https" && uri.host in setOf("dart.fss.or.kr", "kind.krx.co.kr") && uri.userInfo == null
        }
        val holdings = body.getAsJsonObject("holdings").let {
            TrackingHoldings(it.long("previousShares"), it.long("currentShares"), it.long("deltaShares"), it.number("changePercent"))
        }
        val quote = body.optional("comparisonQuote")?.asJsonObject?.let {
            TrackingQuote(it.required("stockCode"), it.required("securityType"), requireNotNull(it.long("priceKrw")),
                it.required("tradingDate"), it.required("kind"), it.text("asOf"))
        }
        val transactions = body.optional("transactions")?.asJsonArray?.map { item ->
            val row = item.asJsonObject
            val comparison = row.getAsJsonObject("priceComparison")
            TrackingTransaction(receiptTrade(row), comparison.required("status"), comparison.number("differenceKrw"), comparison.number("differencePercent"))
        }
        return TrackingDisclosure(receiptNo, body.required("filedOn"), body.text("reportAsOf"), body.text("stockCode"),
            body.required("companyName"), body.text("reporterName"), body.text("relationship"), body.text("position"),
            body.number("ownershipPercent"), body.get("isCorrection").asBoolean, body.text("latestReceiptNo"),
            holdings, quote, transactions, source)
    }

    private fun period(body: JsonObject, anchor: TrackingPeriod?): TrackingPeriod = body.getAsJsonObject("period").let {
        val range = TrackingPeriod(it.required("from"), it.required("to"))
        require(range.from <= range.to && (anchor == null || range == anchor))
        range
    }
}
