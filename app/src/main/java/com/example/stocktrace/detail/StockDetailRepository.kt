package com.example.stocktrace.detail

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.StatusException
import com.example.stocktrace.home.data.disclosureRow
import com.example.stocktrace.home.state.TradeSide
import com.example.stocktrace.api.*
import com.google.gson.JsonObject
import java.net.URLEncoder

internal class StockDetailRepository(private val api: AccountStocks) {
    suspend fun quote(code: String) = api.detail(code)

    suspend fun chart(code: String, filedOn: String?, days: Int): StockChart {
        val query = filedOn?.let { "filedOn=" + URLEncoder.encode(it, "UTF-8") } ?: "days=$days"
        val response = api.request("/stocks/$code/chart?$query")
        require(response.required("stockCode") == code)
        val period = response.getAsJsonObject("period")
        val points = response.getAsJsonArray("points").map {
            val point = it.asJsonObject
            ClosePoint(point.required("date"), requireNotNull(point.long("priceKrw")))
        }
        return StockChart(period.required("from"), period.required("to"), response.required("source"),
            response.required("status"), points, response.getAsJsonArray("weekdays")?.map { it.asString }.orEmpty())
    }

    suspend fun disclosures(code: String, cursor: String?): DetailPage<IssuerDisclosure> {
        val response = api.request("/disclosures?stockCode=$code" + paging(cursor))
        // Server selects the issuer. A preferred share may legitimately return a common-share filing.
        val items = response.rows().map(::issuerDisclosure)
        return DetailPage(items, response.text("nextCursor"), response.getAsJsonObject("counts").get("total").asInt)
    }

    suspend fun trades(code: String, side: TradeSide, to: String?, cursor: String?): DetailPage<RankedTrade> {
        val window = to?.let { "to=$it" } ?: "period=LATEST_COMPLETE"
        val path = "/insider-trades?stockCode=$code&days=30&tradeType=$side&scope=RANKED_EXECUTIVES&$window"
        val response = api.request(path + paging(cursor))
        val period = response.getAsJsonObject("period")
        val from = period.required("from")
        val end = period.required("to")
        require(from <= end && (to == null || end == to))
        val items = response.rows().map { row ->
            require(row.required("stockCode") == code && row.required("tradeType") == side.name)
            RankedTrade(row.required("receiptNo"), row.get("rowNo").asInt, row.required("filedOn"), row.text("changedOn"),
                row.text("reporterName"), row.text("position"), row.required("reason"), row.long("deltaShares"),
                row.number("unitPriceKrw"), row.number("amountKrw"))
        }
        return DetailPage(items, response.text("nextCursor"), from = from, to = end)
    }

    suspend fun receipt(receiptNo: String): ReceiptTransactions {
        require(receiptNo.matches(Regex("[0-9]{14}")))
        val response = api.request("/disclosures/$receiptNo")
        require(response.required("receiptNo") == receiptNo)
        val rows = response.optional("transactions")?.asJsonArray?.map {
            receiptTrade(it.asJsonObject)
        }
        return ReceiptTransactions(receiptNo, rows)
    }

    suspend fun assembly(code: String): AssemblyHolding {
        val latest = api.request("/assembly/years").rows().firstOrNull()
            ?: return AssemblyHolding(null, null, null, "UNAVAILABLE", null, null, emptyList())
        val year = requireNotNull(latest.int("year"))
        val response = try {
            api.request("/assembly/stocks/$code/parties?year=$year")
        } catch (error: StatusException) {
            if (error.status != 404) throw error
            return AssemblyHolding(year, latest.required("referenceDate"), latest.required("dataMode"), "UNAVAILABLE",
                null, null, emptyList(), stockNotListed = true)
        }
        require(response.required("stockCode") == code && response.get("year").asInt == year)
        return AssemblyHolding(year, response.required("referenceDate"), response.required("dataMode"),
            response.required("coverage"), response.int("holderCount"), response.long("shares"),
            response.rows().map(::partyHolding))
    }

    suspend fun members(code: String, assembly: AssemblyHolding, cursor: String?): DetailPage<StockMember> {
        val year = requireNotNull(assembly.year)
        val response = api.request("/assembly/members?year=$year&stockCode=$code" + paging(cursor))
        require(response.get("year").asInt == year && response.required("dataMode") == assembly.dataMode &&
            response.required("referenceDate") == assembly.referenceDate)
        return DetailPage(response.rows().map { StockMember(it.required("memberId"), it.required("name"), it.text("partyName")) },
            response.text("nextCursor"), response.get("total").asInt)
    }

    private fun paging(cursor: String?) = "&limit=20" + (cursor?.let { "&cursor=" + URLEncoder.encode(it, "UTF-8") } ?: "")
}

internal fun partyHolding(row: JsonObject) =
    PartyHolding(row.required("partyId"), row.required("partyName"), row.int("holderCount"), row.long("shares"))

internal fun issuerDisclosure(row: JsonObject): IssuerDisclosure {
    val preview = row.getAsJsonArray("tradePreview").map {
        val trade = it.asJsonObject
        TradePreview(trade.get("rowNo").asInt, trade.text("reason"), trade.text("changedOn"),
            trade.long("deltaShares"), trade.number("unitPriceKrw"))
    }
    return IssuerDisclosure(disclosureRow(row), preview, row.int("tradeRowCount"))
}

internal fun receiptTrade(row: JsonObject) = ReceiptTrade(requireNotNull(row.int("rowNo")), row.text("changedOn"),
    row.text("securityType"), row.text("reason"), row.long("deltaShares"), row.number("unitPriceKrw"))
