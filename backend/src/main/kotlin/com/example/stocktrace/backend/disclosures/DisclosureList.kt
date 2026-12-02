package com.example.stocktrace.backend.disclosures

import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

internal val stockCodePattern = Regex("[0-9A-Z]{6}")

data class TradePreview(val rowNo: Int, val reason: String, val changedOn: String?, val deltaShares: Long?, val unitPriceKrw: BigDecimal?)
data class DisclosureItem(
    val receiptNo: String, val filedOn: String, val stockCode: String, val companyName: String,
    val reporterName: String?, val position: String?, val isCorrection: Boolean, val holdingDeltaShares: Long?,
    val tradePreview: List<TradePreview>, val tradeRowCount: Int?,
) {
    val direction = when {
        holdingDeltaShares == null -> "UNKNOWN"
        holdingDeltaShares > 0 -> "INCREASE"
        holdingDeltaShares < 0 -> "DECREASE"
        else -> "UNCHANGED"
    }
}
data class DisclosureSnapshot(val from: String, val to: String, val items: List<DisclosureItem>,
    val issuers: Map<String,String>? = emptyMap(),
    val latestCorrections: Map<String,String>? = null,
    val historicalItems: Map<String,DisclosureItem>? = null)
data class Counts(val total: Int, val increase: Int, val decrease: Int, val unchanged: Int, val unknown: Int)
data class Period(val from: String, val to: String)
data class DisclosurePage(val period: Period?, val counts: Counts, val items: List<DisclosureItem>, val nextCursor: String?)
class CoverageUnavailable(val incompleteFilingDate: LocalDate? = null) : RuntimeException()
class CursorExpired : RuntimeException()

private data class Filter(val days: Int?, val issuer: String?, val direction: String, val limit: Int,
    val to: LocalDate?, val latestComplete: Boolean)
private data class Selection(val period: Period?, val counts: Counts, val rows: List<DisclosureItem>) {
    val cursors = mutableMapOf<Int, UUID>()
}
private data class Continuation(val filter: Filter, val selection: Selection, val offset: Int, val issuerByStock: Map<String, String>)

private fun <K,V> boundedMap(capacity: Int) = object : LinkedHashMap<K,V>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K,V>?) = size > capacity
}

class DisclosureList {
    private var snapshot: DisclosureSnapshot? = null
    private var latestCorrections = emptyMap<String,String>()
    private var issuerByStock: Map<String, String> = emptyMap()
    private val selections = boundedMap<Pair<Filter, LocalDate>, Selection>(64)
    private val continuations = boundedMap<UUID, Continuation>(512)

    @Synchronized fun publish(data: DisclosureSnapshot) {
        snapshot = data.copy(items = data.items.sortedWith(compareByDescending<DisclosureItem> { it.filedOn }.thenByDescending { it.receiptNo }))
        val targets = data.items.filter { it.isCorrection }.mapTo(mutableSetOf()) { it.receiptNo }
        val links = data.latestCorrections.orEmpty()
        latestCorrections = links.filter { (source, target) ->
            source in data.historicalItems.orEmpty() && target in targets && target !in links
        }
        issuerByStock = data.items.associate { it.stockCode to it.stockCode } + data.issuers.orEmpty()
        selections.clear()
    }

    @Synchronized fun latestCorrection(receipt: String) = latestCorrections[receipt]

    @Synchronized fun summaryDetail(receipt: String): DisclosureDetail? {
        val item = snapshot?.items?.find { it.receiptNo == receipt } ?: snapshot?.historicalItems?.get(receipt) ?: return null
        return DisclosureDetail(receipt, item.filedOn, null, item.stockCode, item.companyName,
            item.reporterName, null, item.position, null, item.isCorrection, Holdings(null,null,null,null), null)
    }

    fun page(params: Map<String,String>, today: LocalDate, completeEnd: ((Int, LocalDate) -> LocalDate)? = null): DisclosurePage {
        require(params.keys.all { it in setOf("days", "stockCode", "direction", "limit", "cursor", "period", "to") })
        val days = params["days"]?.let { require(it in setOf("7","30","90")); it.toInt() }
        val latest = params["period"]?.let {
            require(it == "LATEST_COMPLETE" && days != null && "to" !in params)
            true
        } ?: false
        val to = params["to"]?.let {
            require(days != null && it.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
            val date = try { LocalDate.parse(it) } catch (e: java.time.format.DateTimeParseException) {
                throw IllegalArgumentException(e)
            }
            require(date.year > 0 && date <= today)
            date
        }
        val code = params["stockCode"]?.also { require(it.matches(stockCodePattern)) }
        val direction = params["direction"] ?: "ALL"
        require(direction in setOf("ALL","INCREASE","DECREASE"))
        val limit = (params["limit"] ?: "20").toIntOrNull()
        require(limit != null && limit in 1..50)
        val token = params["cursor"]?.let {
            val token = UUID.fromString(it)
            require(token.toString() == it)
            token
        }
        val end = if (latest && token == null) completeEnd?.invoke(requireNotNull(days), today) ?: throw CoverageUnavailable()
            else to ?: today
        return page(Filter(days, code, direction, limit, to, latest), end, token)
    }

    @Synchronized private fun page(request: Filter, endDate: LocalDate, token: UUID?): DisclosurePage {
        val continuation = token?.let { continuations[it] ?: throw CursorExpired() }
        val mapping = continuation?.issuerByStock ?: issuerByStock
        val issuer = request.issuer?.let { mapping[it] ?: throw CoverageUnavailable() }
        val filter = request.copy(issuer = issuer)
        require(continuation == null || continuation.filter == filter)
        val selection = continuation?.selection ?: selections.getOrPut(filter to endDate) { select(filter, endDate) }
        val start = continuation?.offset ?: 0
        val end = minOf(start + filter.limit, selection.rows.size)
        val next = if (end < selection.rows.size) {
            selection.cursors.getOrPut(end) { UUID.randomUUID() }.also {
                continuations[it] = Continuation(filter, selection, end, mapping)
            }.toString()
        } else null
        return DisclosurePage(selection.period, selection.counts, selection.rows.subList(start,end), next)
    }

    private fun select(filter: Filter, today: LocalDate): Selection {
        val data = snapshot ?: throw CoverageUnavailable()
        val period = filter.days?.let { Period(today.minusDays(it - 1L).toString(), today.toString()) }
        if (period != null && (period.from < data.from || period.to > data.to)) throw CoverageUnavailable()
        val rows = data.items.filter {
            val matchesStock = filter.issuer == null || filter.issuer == issuerByStock[it.stockCode]
            matchesStock && (period == null || it.filedOn in period.from..period.to)
        }
        val counts = rows.groupingBy { it.direction }.eachCount()
        return Selection(period, Counts(rows.size, counts["INCREASE"] ?: 0, counts["DECREASE"] ?: 0,
            counts["UNCHANGED"] ?: 0, counts["UNKNOWN"] ?: 0),
            if (filter.direction == "ALL") rows else rows.filter { it.direction == filter.direction })
    }
}
