package com.example.stocktrace.backend.assembly

internal val parties = linkedMapOf(
    "democratic" to "더불어민주당", "people-power" to "국민의힘", "rebuilding" to "조국혁신당",
    "reform" to "개혁신당", "progressive" to "진보당", "other" to "그 외·무소속"
)
internal typealias Fields = Map<String, Any?>

// The owner key identifies the same disclosed person across annual reports.
internal data class Position(val code: String?, val name: String, val owner: String, val relationship: String) {
    val identity get() = code?.let { Triple(it, owner, relationship) }
}
internal data class Holding(val position: Position, val quantity: Long?, val quantityExact: String? = null,
                           val familyRole: String? = null, val reportedDeltaSharesExact: String? = null) {
    val reportedQuantity get() = quantityExact?.toBigDecimal() ?: quantity?.toBigDecimal()
}
internal data class Member(val id: String, val name: String, val party: String?, val holdings: List<Holding>?,
                          val url: String? = null, val declarationSourceUrl: String? = null) {
    val status get() = if (holdings == null) "UNLINKED" else "LINKED"
    fun fields(): Fields = mapOf("memberId" to id, "name" to name, "partyId" to party,
        "partyName" to parties[party], "reportStatus" to status)
    fun positions(): List<Holding> {
        val (identified, unresolved) = holdings.orEmpty().partition { it.position.identity != null }
        return identified.groupBy { it.position.identity }.values.map { rows ->
            val whole = if (rows.all { it.quantity != null }) rows.sumOf { it.quantity!! } else null
            val exact = if (rows.any { it.quantityExact != null } && rows.all { it.quantity != null || it.quantityExact != null })
                rows.sumOf { it.quantityExact?.toBigDecimal() ?: it.quantity!!.toBigDecimal() }.toPlainString() else null
            rows.first().copy(quantity = whole, quantityExact = exact,
                reportedDeltaSharesExact = rows.singleOrNull()?.reportedDeltaSharesExact)
        } + unresolved
    }
    fun self(code: String) = holdings.orEmpty().filter { it.position.code == code && it.position.relationship == "SELF" }
        .sumOf { it.quantity ?: 0L }
}

internal data class AnnualReport(val year: Int, val referenceDate: String, val mode: String, val members: List<Member>,
                               val closingSession: ClosingSession? = null) {
    fun metadata(): Fields = mapOf("year" to year, "referenceDate" to referenceDate, "dataMode" to mode)
    fun roster(party: String?) = members.filter { party == null || it.party == party }

    fun coverage(party: String?, code: String? = null): String {
        val roster = roster(party)
        if (roster.isNotEmpty() && roster.none { it.holdings != null }) return "UNAVAILABLE"
        val incomplete = roster.any { member -> member.holdings == null || member.positions().any { (key, amount) ->
            key.relationship == "SELF" && (key.code == null || (amount == null && (code == null || key.code == code)))
        } }
        return if (incomplete || (party != null && members.any { it.party == null })) "PARTIAL" else "COMPLETE"
    }

    fun totals(party: String?, code: String): Fields {
        val amounts = roster(party).map { it.self(code) }.filter { it > 0 }
        val known = amounts.isNotEmpty() || coverage(party, code) == "COMPLETE"
        return mapOf("shares" to amounts.sum().takeIf { known }, "holderCount" to amounts.size.takeIf { known })
    }
}

internal class AssemblyReports(val years: List<AnnualReport>, val stocks: Map<String, String>) {
    val edition = java.util.UUID.randomUUID()
    private val groupsByYear = java.util.concurrent.ConcurrentHashMap<Int, List<Fields>>()
    private val stockLists = java.util.concurrent.ConcurrentHashMap<Pair<Int, String?>, List<Fields>>()
    fun previous(report: AnnualReport) = years.filter { it.year < report.year && it.mode == report.mode }.maxByOrNull { it.year }

    fun groups(report: AnnualReport): List<Fields> =
        groupsByYear.computeIfAbsent(report.year) { calculateGroups(report) }

    private fun calculateGroups(report: AnnualReport) = parties.entries.mapIndexed { index, (id, name) ->
        val coverage = report.coverage(id)
        val stockCount = stocks.keys.count { code -> report.roster(id).any { it.self(code) > 0 } }
        mapOf("partyId" to id, "partyName" to name, "displayOrder" to index + 1,
            "memberCount" to report.roster(id).size, "stockCount" to stockCount.takeIf { it > 0 || coverage == "COMPLETE" },
            "coverage" to coverage)
    }

    fun stockRows(report: AnnualReport, party: String?): List<Fields> =
        stockLists.computeIfAbsent(report.year to party) { calculateStockRows(report, party) }

    private fun calculateStockRows(report: AnnualReport, party: String?): List<Fields> {
        val prior = previous(report)
        return stocks.mapNotNull { (code, name) ->
            val totals = report.totals(party, code)
            val shares = totals["shares"] as Long?
            if (shares == null || shares == 0L) return@mapNotNull null
            val before = prior?.totals(party, code)?.get("shares") as Long?
            val comparable = before != null && prior?.coverage(party, code) == "COMPLETE" && report.coverage(party, code) == "COMPLETE"
            totals + mapOf("stockCode" to code, "stockName" to name, "previousShares" to before,
                "deltaShares" to if (comparable) shares - before!! else null)
        }.sortedWith(compareByDescending<Fields> { it["holderCount"] as Int }.thenBy { it["stockCode"] as String })
    }

    fun stockParties(report: AnnualReport, code: String): Fields {
        val groups = parties.mapNotNull { (id, name) ->
            val totals = report.totals(id, code)
            if ((totals["holderCount"] as Int? ?: 0) == 0) null
            else totals + mapOf("partyId" to id, "partyName" to name)
        }
        val coverage = report.coverage(null, code)
        val missingParty = report.members.any { it.party == null && it.self(code) > 0 }
        return report.totals(null, code) + mapOf("stockCode" to code, "stockName" to stocks[code],
            "coverage" to if (missingParty) "PARTIAL" else coverage, "items" to groups)
    }

    fun detail(report: AnnualReport, member: Member): Fields {
        val prior = previous(report)
        val old = prior?.members?.find { it.id == member.id }?.positions().orEmpty()
        val now = member.positions()
        val remaining = old.toMutableList()
        val currentRows = now.map { row ->
            val match = row.position.identity?.let { id -> remaining.find { it.position.identity == id } }
            if (match != null) remaining.remove(match)
            row to match
        }
        val unpaired = currentRows.filter { it.second == null }.map { it.first.position }
        val comparisons = currentRows + remaining.map { null to it }
        val items = if (member.holdings == null) emptyList() else comparisons.map { (latest, earlier) ->
            val key = (latest ?: earlier!!).position
            val before = earlier?.quantity
            val current = latest?.quantity
            val previousAmount = earlier?.reportedQuantity
            val amount = latest?.reportedQuantity
            val change = if (amount != null && previousAmount != null) amount - previousAmount else null
            val precisionNeeded = earlier?.quantityExact != null || latest?.quantityExact != null
            val status = when (change?.signum()) {
                null -> "UNKNOWN"
                1 -> "INCREASE"
                -1 -> "DECREASE"
                else -> "UNCHANGED"
            }
            val presence = when {
                latest != null -> "CURRENT"
                key.code == null -> "UNKNOWN"
                // Different owner keys alone do not prove two relatives are distinct across editions.
                unpaired.any { it.relationship == key.relationship && (it.code == null || it.code == key.code) } -> "UNKNOWN"
                else -> "PREVIOUS_ONLY"
            }
            mapOf("stockCode" to key.code, "stockName" to key.name, "relationship" to key.relationship,
                "previousShares" to before, "previousSharesExact" to earlier?.quantityExact, "shares" to current,
                "deltaShares" to change?.takeUnless { precisionNeeded }?.longValueExact(),
                "deltaSharesExact" to change?.takeIf { precisionNeeded }?.stripTrailingZeros()?.toPlainString(),
                "comparisonStatus" to status, "reportedDeltaSharesExact" to latest?.reportedDeltaSharesExact,
                "reportPresence" to presence, "sharesExact" to latest?.quantityExact)
        }
        return member.fields() + mapOf("previousYear" to prior?.year, "sourceUrl" to member.url,
            "declarationSourceUrl" to member.declarationSourceUrl, "items" to items,
            "portfolio" to member.holdings?.let { portfolio(it, report.closingSession) })
    }
}

internal val assemblyExamples: AssemblyReports by lazy {
    val samsung = Position("005930", "삼성전자", "self", "SELF")
    val lg = Position("066570", "LG전자", "self", "SELF")
    val spouse = samsung.copy(owner = "spouse-1", relationship = "SPOUSE")
    val first = Member("ex-1", "가예시", "democratic", listOf(Holding(samsung, 1000), Holding(lg, 320)))
    val second = Member("ex-2", "나예시", "people-power", listOf(Holding(samsung, 680)))
    val unlinked = Member("ex-3", "다예시", "other", null)
    AssemblyReports(listOf(
        AnnualReport(2026, "2025-12-31", "EXAMPLE", listOf(
            first.copy(holdings = listOf(Holding(samsung, 1200), Holding(samsung, 40), Holding(spouse, 80), Holding(lg, null))),
            second.copy(party = "reform"), unlinked)),
        AnnualReport(2025, "2024-12-31", "EXAMPLE", listOf(first, second, unlinked))
    ), mapOf("005930" to "삼성전자", "066570" to "LG전자"))
}
