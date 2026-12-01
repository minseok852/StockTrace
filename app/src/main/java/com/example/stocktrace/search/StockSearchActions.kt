package com.example.stocktrace.search

import com.example.stocktrace.account.AccountStock
import kotlinx.coroutines.flow.StateFlow

internal data class SearchFailure(val httpStatus: Int? = null, val isNetworkFailure: Boolean = false)

internal data class StockSearchState(
    val query: String = "",
    val items: List<AccountStock> = emptyList(),
    val total: Int? = null,
    val nextCursor: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val failure: SearchFailure? = null
)

/** Call from the UI thread. start() loads the initial catalog once per owner. */
internal interface StockSearchActions {
    val state: StateFlow<StockSearchState>
    fun start()
    fun setQuery(query: String)
    fun loadMore()
    fun retry()
}
