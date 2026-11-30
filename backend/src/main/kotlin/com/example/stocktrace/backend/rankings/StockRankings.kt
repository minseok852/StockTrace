package com.example.stocktrace.backend.rankings

import com.example.stocktrace.backend.stocks.StockCatalog
import com.example.stocktrace.backend.stocks.StockSummary
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal data class RankedStock(val rank: Int, val stock: StockSummary, val favoriteCount: Long?, val viewerCount: Long? = null)
internal data class RankingPage(val asOf: String, val items: List<RankedStock>, val nextCursor: String?)
internal class RankingExpired : RuntimeException()
internal class RankingUnavailable : RuntimeException()

private enum class Sort { VOLUME, GAINERS, LOSERS, MOST_FAVORITED, MOST_VIEWED }
private data class Score(val stock: StockSummary, val value: BigDecimal)
private data class View(
    val universe: StockCatalog, val sort: Sort, val counts: Map<String, Long>,
    val items: List<RankedStock>, val asOf: String = Instant.now().toString()
) {
    val id = UUID.randomUUID()
    val cursors = mutableMapOf<Pair<Int, Int>, String>()
}
private data class Continuation(val view: View, val limit: Int, val offset: Int)

internal class StockRankings(
    private val current: () -> StockCatalog?,
    private val favoriteCounts: () -> Map<String, Long>,
    private val retainedViews: Int = 32,
    private val viewerCounts: (Instant) -> Map<String, Long> = { throw RankingUnavailable() }
) {
    private val views = ArrayDeque<View>()
    private val cursors = mutableMapOf<String, Continuation>()
    private val arrivals = AtomicLong()
    private val refreshLock = ReentrantLock()
    private var readThrough = 0L
    private var lastRefresh: Result<Map<String, Long>> = Result.success(emptyMap())

    private fun freshCounts(): Map<String, Long> {
        val ticket = arrivals.incrementAndGet()
        return refreshLock.withLock {
            if (ticket > readThrough) {
                // Only requests already waiting when this read starts may reuse it.
                val waiting = arrivals.get()
                lastRefresh = try {
                    Result.success(favoriteCounts())
                } catch (failure: RankingUnavailable) {
                    Result.failure(failure)
                }
                readThrough = waiting
            }
            lastRefresh.getOrThrow()
        }
    }

    fun page(params: Map<String, String>): RankingPage {
        require(params.keys.all { it in setOf("sort", "limit", "cursor") })
        val sort = Sort.valueOf(params["sort"] ?: "VOLUME")
        val limit = (params["limit"] ?: "20").toInt()
        require(limit in 1..50)
        params["cursor"]?.let { token ->
            val parts = token.split('.')
            require(parts.size == 3 && parts[0] == "rank1")
            val viewId = UUID.fromString(parts[1])
            require(viewId.toString() == parts[1] && UUID.fromString(parts[2]).toString() == parts[2])
            return synchronized(this) {
                if (views.none { it.id == viewId }) throw RankingExpired()
                val next = requireNotNull(cursors[token])
                require(next.view.sort == sort && next.limit == limit)
                slice(next.view, limit, next.offset)
            }
        }
        val universe = current() ?: throw RankingUnavailable()
        if (sort !in setOf(Sort.MOST_FAVORITED, Sort.MOST_VIEWED) && universe.latestTradingDate == null) throw RankingUnavailable()
        val now = Instant.ofEpochMilli(System.currentTimeMillis())
        val counts = when (sort) {
            Sort.MOST_VIEWED -> try { viewerCounts(now) } catch (_: Exception) { throw RankingUnavailable() }
            Sort.MOST_FAVORITED -> freshCounts()
            else -> emptyMap()
        }
        return synchronized(this) {
            val view = views.lastOrNull { it.universe === universe && it.sort == sort }?.takeIf { it.counts == counts }
                ?: View(universe, sort, counts, rank(universe, sort, counts), now.toString()).also { added ->
                    views.addLast(added)
                    if (views.size > retainedViews) views.removeFirst().cursors.values.forEach(cursors::remove)
                }
            slice(view, limit, 0)
        }
    }

    private fun slice(view: View, limit: Int, offset: Int): RankingPage {
        val end = minOf(offset + limit, view.items.size)
        val next = if (end == view.items.size) null else view.cursors.getOrPut(limit to end) {
            "rank1.${view.id}.${UUID.randomUUID()}".also { cursors[it] = Continuation(view, limit, end) }
        }
        return RankingPage(view.asOf, view.items.subList(offset, end), next)
    }

    private fun rank(universe: StockCatalog, sort: Sort, counts: Map<String, Long>): List<RankedStock> {
        // With a listings-only catalog, favorites still carry an UNAVAILABLE quote.
        val stocks = universe.summariesOn(universe.latestTradingDate ?: LocalDate.MIN)
        val scores = stocks.mapNotNull { stock ->
            val value = when (sort) {
                Sort.MOST_FAVORITED, Sort.MOST_VIEWED -> counts[stock.stockCode]?.takeIf { it > 0 }?.toBigDecimal()
                Sort.VOLUME -> stock.quote.volumeShares?.toBigDecimal()
                Sort.GAINERS -> stock.quote.changePercent?.takeIf { it.signum() > 0 }
                Sort.LOSERS -> stock.quote.changePercent?.takeIf { it.signum() < 0 }
            }
            value?.let { Score(stock, it) }
        }
        val order = if (sort == Sort.LOSERS) compareBy<Score> { it.value } else compareByDescending { it.value }
        return scores.sortedWith(order.thenBy { it.stock.stockCode }).mapIndexed { i, scored ->
            RankedStock(i + 1, scored.stock, if (sort == Sort.MOST_FAVORITED) scored.value.longValueExact() else null,
                if (sort == Sort.MOST_VIEWED) scored.value.longValueExact() else null)
        }
    }
}
