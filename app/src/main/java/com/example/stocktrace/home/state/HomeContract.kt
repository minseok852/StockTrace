package com.example.stocktrace.home.state

import java.math.BigDecimal
import kotlinx.coroutines.flow.StateFlow

enum class HomeSort { GAINERS, LOSERS, VOLUME, MOST_VIEWED }
enum class TradeSide { BUY, SELL }
enum class HomeArea { MARKET, INSIDERS, STOCKS, DISCLOSURES, FULL_LIST }

data class MarketIndicator(val symbol: String, val unit: String, val source: String, val status: String,
    val value: BigDecimal?, val changeValue: BigDecimal?, val changePercent: BigDecimal?,
    val referenceDate: String?, val fetchedAt: String?, val asOf: String?)

data class RankedStock(val rank: Int, val stockCode: String, val stockName: String,
    val priceKrw: Long?, val changePercent: BigDecimal?, val volumeShares: Long?, val tradingDate: String?,
    val quoteKind: String, val fetchedAt: String?, val asOf: String?, val source: String,
    val amountKrw: BigDecimal? = null, val executiveCount: Int? = null, val viewerCount: Long? = null)

data class RankPage(val items: List<RankedStock>, val asOf: String, val nextCursor: String?,
    val periodFrom: String? = null, val periodTo: String? = null)

data class RecentDisclosure(val receiptNo: String, val filedOn: String, val stockCode: String?,
    val companyName: String, val reporterName: String?, val position: String?, val isCorrection: Boolean,
    val holdingDeltaShares: Long?, val direction: String)

data class HomeFailure(val httpStatus: Int? = null, val code: String? = null)
data class HomeSection<T>(val data: T? = null, val savedAtMillis: Long? = null,
    val loading: Boolean = false, val failure: HomeFailure? = null)

data class HomeState(
    val sort: HomeSort = HomeSort.VOLUME, val side: TradeSide = TradeSide.BUY,
    val market: HomeSection<List<MarketIndicator>> = HomeSection(),
    val insiders: HomeSection<RankPage> = HomeSection(), val stocks: HomeSection<RankPage> = HomeSection(),
    val disclosures: HomeSection<List<RecentDisclosure>> = HomeSection(),
    val fullSort: HomeSort? = null, val fullList: HomeSection<RankPage> = HomeSection(),
    val appending: Boolean = false, val appendFailure: HomeFailure? = null
)

/** Call actions on the UI thread. Cancelling the owning scope stops its requests. */
interface HomeActions {
    val state: StateFlow<HomeState>
    fun refresh()
    fun retry(area: HomeArea)
    fun selectSort(sort: HomeSort)
    fun selectSide(side: TradeSide)
    fun openFullList(sort: HomeSort)
    fun closeFullList()
    fun loadMore()
    /** Call once on entry to an actual stock detail destination, including search/favorite routes. */
    fun onStockDetailOpened(stockCode: String) {}
}
