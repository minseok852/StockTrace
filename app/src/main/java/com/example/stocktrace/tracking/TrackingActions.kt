package com.example.stocktrace.tracking

import com.example.stocktrace.detail.IssuerDisclosure
import com.example.stocktrace.detail.ReceiptTrade
import com.example.stocktrace.home.state.HomeSection
import java.math.BigDecimal
import kotlinx.coroutines.flow.StateFlow

internal enum class TrackingFilter { ALL, BUY, SELL, INCREASE, DECREASE }
internal enum class TrackingArea { SUMMARY, LIST, INITIAL }

internal data class TrackingPeriod(val from: String, val to: String)
internal data class TrackingSummary(val period: TrackingPeriod, val total: Int, val increase: Int,
    val decrease: Int, val unchanged: Int, val unknown: Int)

internal sealed interface TrackingItem {
    data class Report(val disclosure: IssuerDisclosure) : TrackingItem
    data class Trade(val receiptNo: String, val rowNo: Int, val filedOn: String, val stockCode: String?,
        val companyName: String, val reporterName: String?, val position: String?, val tradeType: String,
        val reason: String, val changedOn: String?, val deltaShares: Long?, val unitPriceKrw: BigDecimal?,
        val amountKrw: BigDecimal?) : TrackingItem
}

internal data class TrackingPage(val period: TrackingPeriod, val items: List<TrackingItem>, val nextCursor: String?)
internal data class TrackingHoldings(val previousShares: Long?, val currentShares: Long?, val deltaShares: Long?,
    val changePercent: BigDecimal?)
internal data class TrackingQuote(val stockCode: String, val securityType: String, val priceKrw: Long,
    val tradingDate: String, val kind: String, val asOf: String?)
internal data class TrackingTransaction(val trade: ReceiptTrade, val comparisonStatus: String,
    val differenceKrw: BigDecimal?, val differencePercent: BigDecimal?)
internal data class TrackingDisclosure(val receiptNo: String, val filedOn: String, val reportAsOf: String?,
    val stockCode: String?, val companyName: String, val reporterName: String?, val relationship: String?,
    val position: String?, val ownershipPercent: BigDecimal?, val isCorrection: Boolean, val latestReceiptNo: String?,
    val holdings: TrackingHoldings, val comparisonQuote: TrackingQuote?, val transactions: List<TrackingTransaction>?,
    val sourceUrl: String?)
internal data class TrackingState(val days: Int = 30, val filter: TrackingFilter = TrackingFilter.ALL,
    val requestedPeriod: TrackingPeriod? = null, val summary: HomeSection<TrackingSummary> = HomeSection(),
    val list: HomeSection<TrackingPage> = HomeSection(), val allReports: HomeSection<TrackingPage>? = null,
    val listRevision: Int = 0) {
    val initialLookupFailed: Boolean
        get() = summary.data == null && list.data == null && summary.failure != null && list.failure != null
}

/** Called on the UI thread. The owning scope controls the lifetime of the requests. */
internal interface TrackingActions {
    val state: StateFlow<TrackingState>
    fun start()
    fun resetToDefault()
    fun selectDays(days: Int)
    fun selectFilter(filter: TrackingFilter)
    fun loadMore()
    fun retry(area: TrackingArea)
    fun openAllReports()
    fun loadMoreReports()
    fun retryReports()
    fun closeAllReports()
    suspend fun disclosure(receiptNo: String): TrackingDisclosure
}
