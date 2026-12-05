package com.example.stocktrace.detail

import com.example.stocktrace.account.AccountStock
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.home.state.RecentDisclosure
import com.example.stocktrace.home.state.TradeSide
import java.math.BigDecimal
import kotlinx.coroutines.flow.StateFlow

internal enum class DetailArea { QUOTE, CHART, DISCLOSURES, TRADES, ASSEMBLY, MEMBERS }

internal data class ClosePoint(val date: String, val priceKrw: Long)
internal data class StockChart(val from: String, val to: String, val source: String, val status: String,
    val points: List<ClosePoint>, val weekdays: List<String> = emptyList())
internal data class DetailPage<T>(val items: List<T>, val nextCursor: String?, val total: Int? = null,
    val from: String? = null, val to: String? = null)
internal data class TradePreview(val rowNo: Int, val reason: String?, val changedOn: String?,
    val deltaShares: Long?, val unitPriceKrw: BigDecimal?)
internal data class ReceiptTrade(val rowNo: Int, val changedOn: String?, val securityType: String?,
    val reason: String?, val deltaShares: Long?, val unitPriceKrw: BigDecimal?)
internal data class ReceiptTransactions(val receiptNo: String, val rows: List<ReceiptTrade>?)
internal data class IssuerDisclosure(val report: RecentDisclosure, val tradePreview: List<TradePreview>, val tradeRowCount: Int?)
internal data class RankedTrade(val receiptNo: String, val rowNo: Int, val filedOn: String, val changedOn: String?,
    val reporterName: String?, val position: String?, val reason: String, val deltaShares: Long?,
    val unitPriceKrw: BigDecimal?, val amountKrw: BigDecimal?)
internal data class PartyHolding(val partyId: String, val partyName: String, val holderCount: Int?, val shares: Long?)
internal data class AssemblyHolding(val year: Int?, val referenceDate: String?, val dataMode: String?,
    val coverage: String, val holderCount: Int?, val shares: Long?, val parties: List<PartyHolding>,
    val stockNotListed: Boolean = false)
internal data class StockMember(val memberId: String, val name: String, val partyName: String?)

internal data class StockDetailState(
    val code: String? = null, val side: TradeSide = TradeSide.BUY, val to: String? = null,
    val chartFiledOn: String? = null,
    val quote: HomeSection<AccountStock> = HomeSection(),
    val chart: HomeSection<StockChart> = HomeSection(),
    val disclosures: HomeSection<DetailPage<IssuerDisclosure>> = HomeSection(),
    val trades: HomeSection<DetailPage<RankedTrade>> = HomeSection(),
    val assembly: HomeSection<AssemblyHolding> = HomeSection(),
    val members: HomeSection<DetailPage<StockMember>> = HomeSection(),
    val chartDays: Int = 7,
    val receipts: Map<String, HomeSection<ReceiptTransactions>> = emptyMap()
)

internal interface StockDetailActions {
    val state: StateFlow<StockDetailState>
    fun open(code: String, side: TradeSide = TradeSide.BUY, to: String? = null)
    fun close()
    fun retry(area: DetailArea)
    fun loadMore(area: DetailArea)
    fun showChart(filedOn: String?)
    fun showChartDays(days: Int)
    fun loadReceipt(receiptNo: String)
    fun retryReceipt(receiptNo: String)
    fun openMembers()
}
