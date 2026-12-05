package com.example.stocktrace.assembly

import com.example.stocktrace.detail.PartyHolding
import com.example.stocktrace.home.state.HomeSection
import kotlinx.coroutines.flow.StateFlow

internal data class AssemblyYear(val year: Int, val referenceDate: String, val dataMode: String)

internal sealed interface AssemblyQuery {
    data object Parties : AssemblyQuery
    data class Stocks(val partyId: String? = null) : AssemblyQuery
    data class StockParties(val stockCode: String) : AssemblyQuery
    data class Members(val partyId: String? = null, val stockCode: String? = null,
                       val reportStatus: String? = null, val q: String = "") : AssemblyQuery
    data class Holdings(val memberId: String) : AssemblyQuery
}

internal data class AssemblyParty(val partyId: String, val partyName: String, val displayOrder: Int,
    val memberCount: Int, val stockCount: Int?, val coverage: String)
internal data class AssemblyStock(val stockCode: String, val stockName: String, val holderCount: Int?,
    val shares: Long?, val previousShares: Long?, val deltaShares: Long?)
internal data class AssemblyMember(val memberId: String, val name: String, val partyId: String?,
    val partyName: String?, val reportStatus: String, val shares: Long? = null)
internal enum class ReportPresence { CURRENT, PREVIOUS_ONLY, UNKNOWN }
internal data class DeclaredHolding(val stockCode: String?, val stockName: String, val relationship: String,
    val previousShares: Long?, val shares: Long?, val deltaShares: Long?, val comparisonStatus: String,
    val reportPresence: ReportPresence = ReportPresence.UNKNOWN, val sharesExact: String? = null,
    val previousSharesExact: String? = null, val deltaSharesExact: String? = null,
    val reportedDeltaSharesExact: String? = null)

internal sealed interface AssemblyResult {
    val nextCursor: String? get() = null
    data class Parties(val items: List<AssemblyParty>) : AssemblyResult
    data class Stocks(val items: List<AssemblyStock>, val coverage: String, override val nextCursor: String?) : AssemblyResult
    data class StockParties(val stockCode: String, val stockName: String, val holderCount: Int?,
        val shares: Long?, val coverage: String, val items: List<PartyHolding>) : AssemblyResult
    data class Members(val items: List<AssemblyMember>, val total: Int, override val nextCursor: String?,
                       val coverage: String? = null) : AssemblyResult
    data class Holdings(val member: AssemblyMember, val previousYear: Int?, val sourceUrl: String?,
                        val items: List<DeclaredHolding>, val declarationSourceUrl: String? = null,
                        val portfolio: MemberPortfolio? = null) : AssemblyResult
}

internal data class AssemblyState(val years: HomeSection<List<AssemblyYear>> = HomeSection(),
    val year: AssemblyYear? = null, val sections: Map<AssemblyQuery, HomeSection<AssemblyResult>> = emptyMap())

/** Call from the UI thread. Query keys describe one year, and selectYear clears them atomically. */
internal interface AssemblyActions {
    val state: StateFlow<AssemblyState>
    fun start()
    fun selectYear(year: Int)
    fun retryYears()
    fun load(query: AssemblyQuery)
    fun clearMemberSearch()
    fun retry(query: AssemblyQuery)
    fun loadMore(query: AssemblyQuery)
}
