package com.example.stocktrace.search

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.StatusException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun createStockSearchActions(api: AccountStocks, scope: CoroutineScope): StockSearchActions =
    StockSearchController(api, scope)

private class StockSearchController(
    private val api: AccountStocks,
    private val scope: CoroutineScope
) : StockSearchActions {
    private val mutable = MutableStateFlow(StockSearchState())
    override val state = mutable.asStateFlow()
    private var job: Job? = null

    override fun start() {
        if (job == null) load(null)
    }

    override fun setQuery(query: String) {
        val current = mutable.value
        if (current.query.trim() == query.trim() && job != null) {
            mutable.value = current.copy(query = query)
            return
        }
        load(null, query, debounce = query.isNotBlank())
    }

    override fun loadMore() {
        val current = mutable.value
        if (current.loading || current.loadingMore || current.failure != null) return
        current.nextCursor?.let { load(it) }
    }

    override fun retry() {
        val current = mutable.value
        val failure = current.failure ?: return
        load(if (failure.httpStatus == 410) null else current.nextCursor)
    }

    private fun load(cursor: String?, query: String = mutable.value.query, debounce: Boolean = false) {
        job?.cancel()
        val current = mutable.value
        mutable.value = if (cursor == null) StockSearchState(query = query, loading = true)
            else current.copy(loadingMore = true, failure = null)
        job = scope.launch {
            try {
                if (debounce) delay(200)
                val page = api.searchPage(query, cursor)
                ensureActive()
                val rows = if (cursor == null) page.items else current.items + page.items
                mutable.value = StockSearchState(query = mutable.value.query, items = rows,
                    nextCursor = page.nextCursor, total = page.total)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                mutable.value = mutable.value.copy(loading = false, loadingMore = false,
                    failure = SearchFailure((e as? StatusException)?.status, e is IOException && e !is StatusException))
            }
        }
    }
}
