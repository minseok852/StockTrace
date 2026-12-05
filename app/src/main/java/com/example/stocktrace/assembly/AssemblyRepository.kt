package com.example.stocktrace.assembly

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.api.*
import com.example.stocktrace.detail.partyHolding
import com.google.gson.JsonObject
import java.net.URLEncoder

private val decimalShareCount = Regex("[0-9]+\\.[0-9]+")
private val exactPriorCount = Regex("[0-9]+(?:\\.[0-9]+)?")
private val exactChange = Regex("-?[0-9]+(?:\\.[0-9]+)?")

private fun JsonObject.exactCount(key: String, format: Regex) =
    optional(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.takeIf(format::matches)

internal fun JsonObject.reportedDelta() = exactCount("reportedDeltaSharesExact", exactChange)

internal class AssemblyRepository(private val api: AccountStocks) {
    suspend fun years(): List<AssemblyYear> {
        val years = api.request("/assembly/years").rows().map(::annualMetadata)
        require(years.distinctBy { it.year }.size == years.size)
        return years.sortedByDescending { it.year }
    }

    suspend fun read(year: AssemblyYear, query: AssemblyQuery, cursor: String?): AssemblyResult {
        val params = mutableMapOf("year" to year.year.toString())
        val path = when (query) {
            AssemblyQuery.Parties -> "parties"
            is AssemblyQuery.Stocks -> {
                query.partyId?.let { params["partyId"] = it }
                "stocks"
            }
            is AssemblyQuery.StockParties -> "stocks/" + stockCode(query.stockCode) + "/parties"
            is AssemblyQuery.Members -> {
                query.partyId?.let { params["partyId"] = it }
                query.stockCode?.let { params["stockCode"] = stockCode(it) }
                query.reportStatus?.let { params["reportStatus"] = it }
                query.q.trim().takeIf { it.isNotEmpty() }?.let { params["q"] = it }
                "members"
            }
            is AssemblyQuery.Holdings -> {
                require(query.memberId.isNotBlank() && query.memberId !in setOf(".", "..") && '/' !in query.memberId)
                "members/" + encode(query.memberId).replace("+", "%20") + "/holdings"
            }
        }
        if (query is AssemblyQuery.Members || query is AssemblyQuery.Stocks) {
            params["limit"] = "20"
            cursor?.let { params["cursor"] = it }
        }
        val body = api.request("/assembly/" + path + "?" + params.entries.joinToString("&") { (k,v) -> k + "=" + encode(v) })
        require(annualMetadata(body) == year)
        val next = body.text("nextCursor")
        require(next == null || (next.isNotBlank() && next != cursor))
        val rows = body.rows()
        return when (query) {
            AssemblyQuery.Parties -> AssemblyResult.Parties(rows.map {
                AssemblyParty(it.required("partyId"), it.required("partyName"), requireNotNull(it.int("displayOrder")),
                    requireNotNull(it.int("memberCount")), it.int("stockCount"), it.coverage())
            })
            is AssemblyQuery.Stocks -> AssemblyResult.Stocks(rows.map {
                AssemblyStock(it.required("stockCode"), it.required("stockName"), it.int("holderCount"),
                    it.long("shares"), it.long("previousShares"), it.long("deltaShares"))
            }, body.coverage(), next)
            is AssemblyQuery.StockParties -> {
                require(body.required("stockCode") == query.stockCode)
                AssemblyResult.StockParties(query.stockCode, body.required("stockName"), body.int("holderCount"),
                    body.long("shares"), body.coverage(), rows.map(::partyHolding))
            }
            is AssemblyQuery.Members -> {
                val members = rows.map { row ->
                    val identity = member(row)
                    if (query.stockCode == null) identity else identity.copy(shares = row.long("shares")?.also { require(it > 0) })
                }
                require(members.all { query.partyId == null || it.partyId == query.partyId })
                require(members.all { query.reportStatus == null || it.reportStatus == query.reportStatus })
                val coverage = if (query.stockCode != null && body.optional("coverage") != null) body.coverage() else null
                AssemblyResult.Members(members, requireNotNull(body.int("total")), next, coverage)
            }
            is AssemblyQuery.Holdings -> {
                val member = member(body)
                require(member.memberId == query.memberId)
                val source = verifiedDeclarationSource(year.dataMode, member.reportStatus, body.text("sourceUrl"))
                val personal = if (body.has("declarationSourceUrl")) body.text("declarationSourceUrl") else source
                AssemblyResult.Holdings(member, body.int("previousYear"), source, rows.map { row ->
                    val presence = row.text("reportPresence")
                    DeclaredHolding(row.text("stockCode"), row.required("stockName"), row.required("relationship"),
                        row.long("previousShares"), row.long("shares"), row.long("deltaShares"), row.required("comparisonStatus"),
                        ReportPresence.entries.find { it.name == presence } ?: ReportPresence.UNKNOWN,
                        row.exactCount("sharesExact", decimalShareCount), row.exactCount("previousSharesExact", exactPriorCount),
                        row.exactCount("deltaSharesExact", exactChange), row.reportedDelta())
                }, year.verifiedPersonalSource(personal), body.optional("portfolio")?.asJsonObject?.memberPortfolio())
            }
        }
    }

    private fun annualMetadata(row: JsonObject) = AssemblyYear(requireNotNull(row.int("year")),
        row.required("referenceDate"), row.required("dataMode")).also {
        require(it.year in 1000..9999 && it.referenceDate.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) &&
            it.dataMode in setOf("EXAMPLE", "OFFICIAL"))
    }

    private fun member(row: JsonObject) = AssemblyMember(row.required("memberId"), row.required("name"),
        row.text("partyId"), row.text("partyName"), row.required("reportStatus").also { require(it in setOf("LINKED", "UNLINKED")) })

    private fun JsonObject.coverage() = required("coverage").also { require(it in setOf("COMPLETE", "PARTIAL", "UNAVAILABLE")) }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun stockCode(value: String) = value.also { require(it.matches(Regex("[0-9A-Z]{6}"))) }
}
