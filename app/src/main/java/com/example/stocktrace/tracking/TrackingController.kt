package com.example.stocktrace.tracking

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.requestFailure
import com.example.stocktrace.home.state.HomeSection
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun createTrackingActions(api: AccountStocks, scope: CoroutineScope): TrackingActions =
    TrackingController(TrackingRepository(api), scope)

private class TrackingController(private val api: TrackingRepository, private val scope: CoroutineScope) : TrackingActions {
    private val mutable = MutableStateFlow(TrackingState())
    override val state = mutable.asStateFlow()
    private var current: TrackingState
        get() = mutable.value
        set(value) { mutable.value = value }
    private var summaryJob: Job? = null
    private var listJob: Job? = null
    private var anchor: TrackingPeriod? = null
    private var pageAnchor: TrackingPeriod? = null
    private var listCursor: String? = null
    private var reportsJob: Job? = null
    private var reportsAnchor: TrackingPeriod? = null
    private var reportsFailedCursor: String? = null

    override fun start() {
        if (current.requestedPeriod == null) begin(current.days)
    }

    override fun selectDays(days: Int) {
        require(days in setOf(7,30,90))
        if (days != current.days || current.requestedPeriod == null) begin(days)
    }

    override fun resetToDefault() {
        val defaults = TrackingState()
        if (current.days != defaults.days || current.summary.failure != null) {
            begin(defaults.days, defaults.filter)
        } else if (current.filter != defaults.filter || listCursor != null || current.list.failure != null) {
            showFirstPage(defaults.filter)
        }
    }

    private fun begin(days: Int, filter: TrackingFilter = current.filter) {
        summaryJob?.cancel()
        listJob?.cancel()
        closeAllReports()
        listJob = null
        anchor = null
        pageAnchor = null
        listCursor = null
        current = TrackingState(days, filter, requestedWindow(days), listRevision = current.listRevision + 1)
        summary()
    }

    override fun selectFilter(filter: TrackingFilter) {
        if (filter != current.filter) showFirstPage(filter)
    }

    private fun showFirstPage(filter: TrackingFilter) {
        listJob?.cancel()
        listJob = null
        listCursor = null
        current = current.copy(filter = filter, list = HomeSection(), listRevision = current.listRevision + 1)
        if (anchor != null || current.summary.failure != null) firstPage()
    }

    private fun summary() {
        if (current.summary.loading) return
        val days = current.days
        val requested = anchor
        current = current.copy(summary = current.summary.copy(loading = true, failure = null))
        summaryJob = scope.launch {
            try {
                val value = api.summary(days, requested)
                ensureActive()
                val listedPeriod = current.list.data?.period
                if ((listedPeriod != null && listedPeriod != value.period) || (current.list.loading && pageAnchor == null)) {
                    listJob?.cancel()
                    listJob = null
                    current = current.copy(list = HomeSection())
                }
                anchor = value.period
                current = current.copy(summary = HomeSection(data = value))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                ensureActive()
                current = current.copy(summary = current.summary.copy(loading = false, failure = e.requestFailure()))
            }
            // If the report count failed, the trade endpoint can still establish its verified window.
            if (current.list.data == null && !current.list.loading && current.list.failure == null) firstPage()
        }
    }

    override fun retry(area: TrackingArea) {
        if (current.requestedPeriod == null) return start()
        when (area) {
            TrackingArea.INITIAL -> if (current.initialLookupFailed) begin(current.days)
            TrackingArea.SUMMARY -> if (current.summary.failure != null) summary()
            TrackingArea.LIST -> {
                val error = current.list.failure ?: return
                val cursor = listCursor
                if (error.httpStatus == 410 || cursor == null) firstPage() else fetchPage(cursor)
            }
        }
    }

    override fun loadMore() {
        if (current.list.failure == null) current.list.data?.nextCursor?.let(::fetchPage)
    }

    private fun firstPage() {
        if (current.list.loading) return
        pageAnchor = anchor
        fetchPage(null)
    }

    private fun fetchPage(cursor: String?) {
        if (current.list.loading) return
        listCursor = cursor
        val days = current.days
        val filter = current.filter
        val requested = pageAnchor
        listJob = loadPage(current.list, cursor, { api.page(days, filter, requested, cursor) }) { section, _ ->
            if (!section.loading && section.failure == null) {
                val period = requireNotNull(section.data).period
                require(anchor == null || anchor == period)
                anchor = period
            }
            current = current.copy(list = section)
        }
    }

    override fun openAllReports() {
        if (current.allReports != null) return
        reportsAnchor = current.summary.data?.period ?: return
        current = current.copy(allReports = HomeSection())
        fetchReports(null)
    }

    override fun closeAllReports() {
        reportsJob?.cancel()
        reportsJob = null
        reportsAnchor = null
        reportsFailedCursor = null
        current = current.copy(allReports = null)
    }

    override fun loadMoreReports() {
        val section = current.allReports ?: return
        if (section.failure == null) section.data?.nextCursor?.let(::fetchReports)
    }

    override fun retryReports() {
        val failure = current.allReports?.failure ?: return
        fetchReports(if (failure.httpStatus == 410) null else reportsFailedCursor)
    }

    private fun fetchReports(cursor: String?) {
        val section = current.allReports ?: return
        if (section.loading) return
        val period = requireNotNull(reportsAnchor)
        val days = current.days
        reportsJob = loadPage(section, cursor, { api.allReports(days, period, cursor) }) { result, failed ->
            reportsFailedCursor = failed
            current = current.copy(allReports = result)
        }
    }

    private fun loadPage(section: HomeSection<TrackingPage>, cursor: String?, request: suspend () -> TrackingPage,
                         publish: (HomeSection<TrackingPage>, String?) -> Unit): Job {
        val previous = section.data
        publish(section.copy(loading = true, failure = null), null)
        return scope.launch {
            try {
                val next = request()
                ensureActive()
                val page = if (cursor != null) {
                    require(previous != null && next.period == previous.period && next.nextCursor != cursor)
                    next.copy(items = (previous.items + next.items).distinctBy { it.listKey })
                } else next
                publish(HomeSection(data = page), null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                ensureActive()
                publish(section.copy(loading = false, failure = e.requestFailure()), cursor)
            }
        }
    }

    override suspend fun disclosure(receiptNo: String) = api.disclosure(receiptNo)
}

private fun requestedWindow(days: Int): TrackingPeriod {
    val seoul = TimeZone.getTimeZone("Asia/Seoul")
    val calendar = Calendar.getInstance(seoul)
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = seoul }
    val end = date.format(calendar.time)
    calendar.add(Calendar.DATE, 1 - days)
    return TrackingPeriod(date.format(calendar.time), end)
}
