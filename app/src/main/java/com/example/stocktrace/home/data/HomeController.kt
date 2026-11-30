package com.example.stocktrace.home.data

import com.example.stocktrace.home.state.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class HomeController(
    private val scope: CoroutineScope, baseUrl: String, private val cache: HomeCache,
    private val idToken: suspend () -> String? = { null },
    private val clock: () -> Long = System::currentTimeMillis
) : HomeActions {
    private val base = baseUrl.trimEnd('/')
    private val mutable = MutableStateFlow(HomeState())
    override val state = mutable.asStateFlow()
    private var current: HomeState
        get() = mutable.value
        set(value) { mutable.value = value }
    private val jobs = mutableMapOf<HomeArea, Job>()

    override fun onStockDetailOpened(stockCode: String) {
        if (!stockCode.matches(stockCodePattern)) return
        // Capture the identity at entry, before another screen can switch the signed-in user.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val token = idToken()?.takeIf { it.isNotBlank() } ?: return@launch
                postStockView("$base/stocks/$stockCode/views", token)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An unavailable recorder must not interrupt navigation or replace the last public result.
                return@launch
            }
            // The open list and its cursors share one snapshot. Reopening fetches a fresh one.
            if (current.sort == HomeSort.MOST_VIEWED) retry(HomeArea.STOCKS)
        }
    }

    override fun refresh() {
        if (current.fullSort != null) retry(HomeArea.FULL_LIST)
        else listOf(HomeArea.MARKET, HomeArea.INSIDERS, HomeArea.STOCKS, HomeArea.DISCLOSURES).forEach(::retry)
    }

    override fun selectSort(sort: HomeSort) {
        if (current.sort == sort) return
        current = current.copy(sort = sort, stocks = HomeSection())
        retry(HomeArea.STOCKS)
    }

    override fun selectSide(side: TradeSide) {
        if (current.side == side) return
        current = current.copy(side = side, insiders = HomeSection())
        retry(HomeArea.INSIDERS)
    }

    override fun openFullList(sort: HomeSort) {
        current = current.copy(fullSort = sort, fullList = HomeSection(), appendFailure = null, appending = false)
        retry(HomeArea.FULL_LIST)
    }

    override fun closeFullList() {
        jobs.remove(HomeArea.FULL_LIST)?.cancel()
        current = current.copy(fullSort = null, fullList = HomeSection(), appendFailure = null, appending = false)
    }

    override fun retry(area: HomeArea) {
        jobs.remove(area)?.cancel()
        when (area) {
            HomeArea.MARKET -> load(area, "/market/indicators", ::marketRows) { current = current.copy(market = it) }
            HomeArea.DISCLOSURES -> load(area, "/disclosures?limit=2", ::disclosureRows) { current = current.copy(disclosures = it) }
            HomeArea.INSIDERS -> load(area, "/insider-trades/rankings?side=${current.side}&limit=3&period=LATEST_COMPLETE",
                { rankPage(it, insiders = true) }) { current = current.copy(insiders = it) }
            HomeArea.STOCKS -> ranking(area, current.sort, 3) { current = current.copy(stocks = it) }
            HomeArea.FULL_LIST -> {
                val sort = current.fullSort ?: return
                current = current.copy(appending = false, appendFailure = null)
                ranking(area, sort, 20) { current = current.copy(fullList = it) }
            }
        }
    }

    private fun ranking(area: HomeArea, sort: HomeSort, limit: Int, publish: (HomeSection<RankPage>) -> Unit) {
        load(area, rankingPath(sort, limit), { rankPage(it, viewed = sort == HomeSort.MOST_VIEWED) }, publish)
    }

    private fun rankingPath(sort: HomeSort, limit: Int) = "/stocks/rankings?sort=$sort&limit=$limit"

    private fun <T> load(area: HomeArea, path: String, decode: (JsonObject) -> T, publish: (HomeSection<T>) -> Unit) {
        val url = base + path
        val previous = runCatching {
            cache.get(url)?.let { HomeSection(decode(JsonParser.parseString(it.body).asJsonObject), it.savedAt) }
        }.getOrNull() ?: HomeSection()
        publish(previous.copy(loading = true))
        jobs[area] = scope.launch {
            try {
                val body = readHomeResponse(url)
                val data = decode(JsonParser.parseString(body).asJsonObject)
                val time = clock()
                cache.put(url, SavedResponse(body, time))
                publish(HomeSection(data, time))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                publish(previous.copy(failure = e.failure()))
            }
        }
    }

    override fun loadMore() {
        val sort = current.fullSort ?: return
        val section = current.fullList
        if (section.loading || current.appending) return
        if (current.appendFailure?.httpStatus == 410 || section.failure != null) {
            retry(HomeArea.FULL_LIST)
            return
        }
        val page = section.data ?: return
        val cursor = page.nextCursor ?: return
        current = current.copy(appending = true, appendFailure = null)
        jobs[HomeArea.FULL_LIST] = scope.launch {
            try {
                val url = base + rankingPath(sort, 20) + "&cursor=" + URLEncoder.encode(cursor, "UTF-8")
                val next = rankPage(JsonParser.parseString(readHomeResponse(url)).asJsonObject,
                    viewed = sort == HomeSort.MOST_VIEWED)
                require(next.asOf == page.asOf)
                val combined = next.copy(items = page.items + next.items)
                current = current.copy(fullList = section.copy(data = combined), appending = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                current = current.copy(appending = false, appendFailure = e.failure())
            }
        }
    }

    private fun Exception.failure() = when (this) {
        is StatusException -> HomeFailure(status, code)
        is IOException -> HomeFailure(code = "NETWORK_ERROR")
        else -> HomeFailure(code = "INVALID_RESPONSE")
    }
}

private val stockCodePattern = Regex("[0-9A-Z]{6}")
