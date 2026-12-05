package com.example.stocktrace.assembly

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.requestFailure
import com.example.stocktrace.home.state.HomeSection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun createAssemblyActions(api: AccountStocks, scope: CoroutineScope): AssemblyActions =
    AssemblyController(AssemblyRepository(api), scope)

private class AssemblyController(private val api: AssemblyRepository, private val scope: CoroutineScope) : AssemblyActions {
    private val mutable = MutableStateFlow(AssemblyState())
    override val state = mutable.asStateFlow()
    private val requests = mutableMapOf<AssemblyQuery, Job>()
    private val failedCursors = mutableMapOf<AssemblyQuery, String>()

    override fun start() {
        if (state.value.years == HomeSection<List<AssemblyYear>>()) readYears()
    }

    override fun retryYears() {
        if (state.value.years.failure != null) readYears()
    }

    private fun readYears() {
        mutable.value = state.value.copy(years = HomeSection(loading = true))
        scope.launch {
            try {
                val years = api.years()
                ensureActive()
                mutable.value = AssemblyState(years = HomeSection(data = years), year = years.firstOrNull())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                mutable.value = AssemblyState(years = HomeSection(failure = e.requestFailure()))
            }
        }
    }

    override fun selectYear(year: Int) {
        val selected = state.value.years.data?.find { it.year == year } ?: return
        if (state.value.year == selected) return
        requests.values.forEach { it.cancel() }
        requests.clear()
        failedCursors.clear()
        mutable.value = state.value.copy(year = selected, sections = emptyMap())
    }

    override fun load(query: AssemblyQuery) {
        if (query is AssemblyQuery.Members) {
            // A new prefix replaces the unfinished search for the same roster.
            val outdated = requests.keys.filterIsInstance<AssemblyQuery.Members>().filter {
                it != query && it.copy(q = query.q) == query && state.value.sections[it]?.loading == true
            }
            outdated.forEach {
                requests.remove(it)?.cancel()
                mutable.value = state.value.copy(sections = state.value.sections - it)
            }
        }
        if (query !in state.value.sections) read(query, null)
    }

    override fun loadMore(query: AssemblyQuery) {
        val section = state.value.sections[query] ?: return
        if (!section.loading && section.failure == null) section.data?.nextCursor?.let { read(query, it) }
    }

    override fun clearMemberSearch() {
        val searches = state.value.sections.keys.filterIsInstance<AssemblyQuery.Members>().filter {
            it.q.isNotBlank() && it.partyId == null && it.stockCode == null && it.reportStatus == null
        }
        searches.forEach { query ->
            requests.remove(query)?.cancel()
            failedCursors.remove(query)
        }
        mutable.value = state.value.copy(sections = state.value.sections - searches.toSet())
    }

    override fun retry(query: AssemblyQuery) {
        val section = state.value.sections[query] ?: return
        val failure = section.failure ?: return
        // An expired cursor invalidates the snapshot; subsequent retries must also restart at page one.
        read(query, if (failure.httpStatus == 410) null else failedCursors[query])
    }

    private fun read(query: AssemblyQuery, cursor: String?) {
        val year = state.value.year ?: return
        val section = state.value.sections[query] ?: HomeSection()
        fun publish(result: HomeSection<AssemblyResult>) {
            mutable.value = state.value.copy(sections = state.value.sections + (query to result))
        }
        failedCursors.remove(query)
        publish(section.copy(loading = true, failure = null))
        requests[query] = scope.launch {
            try {
                val page = api.read(year, query, cursor)
                ensureActive()
                val result = if (cursor == null) page else appendPages(section.data, page)
                if (result is AssemblyResult.Members) {
                    val size = result.items.size
                    require(result.items.distinctBy { it.memberId }.size == size)
                    require(if (result.nextCursor == null) size == result.total else size in 1 until result.total)
                }
                publish(HomeSection(data = result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                if (cursor != null) failedCursors[query] = cursor
                publish(section.copy(loading = false, failure = e.requestFailure()))
            }
        }
    }

    private fun appendPages(previous: AssemblyResult?, next: AssemblyResult): AssemblyResult = when {
        previous is AssemblyResult.Members && next is AssemblyResult.Members -> {
            require(previous.total == next.total && previous.coverage == next.coverage)
            next.copy(items = (previous.items + next.items).distinctBy { it.memberId })
        }
        previous is AssemblyResult.Stocks && next is AssemblyResult.Stocks -> {
            require(previous.coverage == next.coverage)
            next.copy(items = (previous.items + next.items).distinctBy { it.stockCode })
        }
        else -> error("Unexpected assembly page")
    }
}
