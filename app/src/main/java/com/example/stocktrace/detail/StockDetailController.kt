package com.example.stocktrace.detail

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.StatusException
import com.example.stocktrace.home.state.HomeFailure
import com.example.stocktrace.home.state.HomeSection
import com.example.stocktrace.home.state.TradeSide
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal fun createStockDetailActions(api: AccountStocks, scope: CoroutineScope): StockDetailActions =
    StockDetailController(StockDetailRepository(api), scope)

private class StockDetailController(private val api: StockDetailRepository, private val scope: CoroutineScope) : StockDetailActions {
    private val mutable = MutableStateFlow(StockDetailState())
    override val state = mutable.asStateFlow()
    private var current: StockDetailState
        get() = mutable.value
        set(value) { mutable.value = value }
    private val jobs = mutableMapOf<DetailArea, Job>()
    private val receiptJobs = mutableMapOf<String, Job>()
    // A null end date requests LATEST_COMPLETE. Its cursors require that same query.
    private var tradePageRequestTo: String? = null

    override fun open(code: String, side: TradeSide, to: String?) {
        require(code.matches(Regex("[0-9A-Z]{6}")))
        require(to == null || to.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
        if (current.code == code) {
            if (current.side == side && (to == null || current.to == to)) return
            jobs.remove(DetailArea.TRADES)?.cancel()
            current = current.copy(side = side, to = to ?: current.to, trades = HomeSection())
        } else {
            close()
            current = StockDetailState(code, side, to)
            retry(DetailArea.QUOTE)
            retry(DetailArea.CHART)
            retry(DetailArea.ASSEMBLY)
            retry(DetailArea.DISCLOSURES)
        }
        retry(DetailArea.TRADES)
    }

    override fun close() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        receiptJobs.values.forEach { it.cancel() }
        receiptJobs.clear()
        current = StockDetailState()
    }

    override fun showChart(filedOn: String?) {
        selectChart(current.chartDays, filedOn)
    }

    override fun showChartDays(days: Int) {
        require(days in setOf(7, 30, 365))
        selectChart(days, null)
    }

    private fun selectChart(days: Int, filedOn: String?) {
        if (current.code == null || (current.chartDays == days && current.chartFiledOn == filedOn)) return
        jobs.remove(DetailArea.CHART)?.cancel()
        current = current.copy(chartFiledOn = filedOn, chartDays = days, chart = HomeSection())
        retry(DetailArea.CHART)
    }

    override fun loadReceipt(receiptNo: String) {
        if (receiptNo in current.receipts) return
        requestReceipt(receiptNo)
    }

    override fun retryReceipt(receiptNo: String) {
        if (current.receipts[receiptNo]?.failure != null) requestReceipt(receiptNo)
    }

    private fun requestReceipt(receiptNo: String) {
        val issuerReport = current.disclosures.data?.items.orEmpty().any { it.report.receiptNo == receiptNo }
        val rankedTrade = current.trades.data?.items.orEmpty().any { it.receiptNo == receiptNo }
        if (!issuerReport && !rankedTrade) return
        receiptJobs[receiptNo] = launchLoad(HomeSection(), { api.receipt(receiptNo) }) { section ->
            current = current.copy(receipts = current.receipts + (receiptNo to section))
        }
    }

    override fun openMembers() {
        if (current.members.data == null && !current.members.loading) retry(DetailArea.MEMBERS)
    }

    override fun loadMore(area: DetailArea) {
        when (area) {
            DetailArea.DISCLOSURES -> continuePage(area, current.disclosures)
            DetailArea.TRADES -> continuePage(area, current.trades)
            DetailArea.MEMBERS -> continuePage(area, current.members)
            else -> Unit
        }
    }

    private fun <T> continuePage(area: DetailArea, section: HomeSection<DetailPage<T>>) {
        if (!section.loading && section.failure == null) section.data?.nextCursor?.let { fetch(area, it) }
    }

    override fun retry(area: DetailArea) {
        val section = when (area) {
            DetailArea.DISCLOSURES -> current.disclosures
            DetailArea.TRADES -> current.trades
            DetailArea.MEMBERS -> current.members
            else -> null
        }
        val cursor = section?.failure?.takeUnless { it.httpStatus == 410 }?.let { section.data?.nextCursor }
        fetch(area, cursor)
    }

    private fun fetch(area: DetailArea, cursor: String?) {
        val code = current.code ?: return
        if (jobs[area]?.isActive == true) return
        when (area) {
            DetailArea.QUOTE -> load(area, current.quote, { api.quote(code) }) { current = current.copy(quote = it) }
            DetailArea.CHART -> {
                val filedOn = current.chartFiledOn
                val days = current.chartDays
                load(area, current.chart, { api.chart(code, filedOn, days) }) { current = current.copy(chart = it) }
            }
            DetailArea.DISCLOSURES ->
                page(area, current.disclosures, cursor, { api.disclosures(code, cursor) }) { current = current.copy(disclosures = it) }
            DetailArea.TRADES -> {
                val side = current.side
                if (cursor == null) tradePageRequestTo = current.to
                val to = tradePageRequestTo
                page(area, current.trades, cursor, { api.trades(code, side, to, cursor) }) {
                    current = current.copy(to = it.data?.to ?: to, trades = it)
                }
            }
            DetailArea.ASSEMBLY -> load(area, current.assembly, { api.assembly(code) }) {
                if (current.assembly.data != it.data) {
                    jobs.remove(DetailArea.MEMBERS)?.cancel()
                    current = current.copy(members = HomeSection())
                }
                current = current.copy(assembly = it)
            }
            DetailArea.MEMBERS -> {
                val holding = current.assembly.data?.takeIf { it.year != null && it.coverage != "UNAVAILABLE" } ?: return
                page(area, current.members, cursor, { api.members(code, holding, cursor) }) { current = current.copy(members = it) }
            }
        }
    }

    private fun <T> page(area: DetailArea, section: HomeSection<DetailPage<T>>, cursor: String?,
                         request: suspend () -> DetailPage<T>, publish: (HomeSection<DetailPage<T>>) -> Unit) {
        val previous = section.data.takeIf { cursor != null }
        load(area, HomeSection(data = previous), {
            val next = request()
            if (previous == null) next else {
                require(next.from == previous.from && next.to == previous.to && next.total == previous.total)
                next.copy(items = previous.items + next.items)
            }
        }, publish)
    }

    private fun <T> load(area: DetailArea, previous: HomeSection<T>, request: suspend () -> T, publish: (HomeSection<T>) -> Unit) {
        jobs[area] = launchLoad(previous, request, publish)
    }

    private fun <T> launchLoad(previous: HomeSection<T>, request: suspend () -> T, publish: (HomeSection<T>) -> Unit): Job {
        publish(previous.copy(loading = true, failure = null))
        return scope.launch {
            try {
                val result = request()
                ensureActive()
                publish(HomeSection(data = result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                val failure = when (e) {
                    is StatusException -> HomeFailure(e.status, e.code)
                    is IOException -> HomeFailure(code = "NETWORK_ERROR")
                    else -> HomeFailure(code = "INVALID_RESPONSE")
                }
                publish(previous.copy(loading = false, failure = failure))
            }
        }
    }
}
