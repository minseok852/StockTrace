package com.example.stocktrace

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.stocktrace.account.AccountScreen
import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.account.FavoritesDestination
import com.example.stocktrace.account.LocalOpenServiceGuide
import com.example.stocktrace.account.ServiceGuide
import com.example.stocktrace.account.ServiceGuideScreen
import com.example.stocktrace.assembly.AssemblyActions
import com.example.stocktrace.assembly.AssemblyScreen
import com.example.stocktrace.assembly.createAssemblyActions
import com.example.stocktrace.detail.StockDetailActions
import com.example.stocktrace.detail.createStockDetailActions
import com.example.stocktrace.home.data.createHomeActions
import com.example.stocktrace.home.state.HomeActions
import com.example.stocktrace.home.state.TradeSide
import com.example.stocktrace.home.ui.*
import com.example.stocktrace.search.StockSearchActions
import com.example.stocktrace.search.StockSearchScreen
import com.example.stocktrace.search.createStockSearchActions
import com.example.stocktrace.tracking.*
import com.example.stocktrace.ui.design.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.LTGRAY)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val model = ViewModelProvider(this)[HomeViewModel::class.java]
        setContent { StockTraceTheme { StockTraceApp(this, model.actions, model.search, model.detail, model.tracking, model.assembly) } }
    }
}

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    val actions = createHomeActions(app, viewModelScope).also { it.refresh() }
    private val stocks = AccountStocks(app.getString(R.string.account_stock_api))
    internal val search = createStockSearchActions(stocks, viewModelScope)
    internal val detail = createStockDetailActions(stocks, viewModelScope)
    internal val tracking = createTrackingActions(stocks, viewModelScope)
    internal val assembly = createAssemblyActions(stocks, viewModelScope)
}

private enum class Route(val label: String, val icon: Int) {
    HOME("홈", R.drawable.stock_home), TRACKING("주식 추적", R.drawable.stock_tracking),
    FAVORITES("관심 종목", R.drawable.stock_favorites), MY("마이", R.drawable.stock_my),
    SEARCH("종목 검색", R.drawable.stock_search), ASSEMBLY("국회의원", R.drawable.stock_tracking)
}

@Composable
private fun StockTraceApp(activity: MainActivity, actions: HomeActions, search: StockSearchActions, detail: StockDetailActions,
                          tracking: TrackingActions, assembly: AssemblyActions) {
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var guide by rememberSaveable { mutableStateOf<ServiceGuide?>(null) }
    val state by actions.state.collectAsStateWithLifecycle()
    val tracker by tracking.state.collectAsStateWithLifecycle()
    val pages = rememberSaveableStateHolder()
    var searchOrigin by rememberSaveable { mutableStateOf(Route.HOME) }
    var detailCode by rememberSaveable { mutableStateOf<String?>(null) }
    var detailSide by rememberSaveable { mutableStateOf<TradeSide?>(null) }
    var detailTo by rememberSaveable { mutableStateOf<String?>(null) }
    var receipt by rememberSaveable { mutableStateOf<String?>(null) }
    var receiptRow by rememberSaveable { mutableStateOf<Int?>(null) }
    var correction by rememberSaveable { mutableStateOf<String?>(null) }
    val closeReceipt = {
        if (correction != null) correction = null
        else { receipt = null; receiptRow = null }
    }
    val closeReports = {
        pages.removeState("tracking-all-reports")
        tracking.closeAllReports()
    }
    val closeDetail = {
        detailCode = null
        detailSide = null
        detailTo = null
        detail.close()
    }
    val enterSearch = {
        searchOrigin = route
        pages.removeState(Route.SEARCH.name)
        if (search.state.value.query.isNotEmpty()) search.setQuery("")
        route = Route.SEARCH
    }
    val closeSearch = { route = searchOrigin }
    val destinations = HomeDestinations(search = enterSearch, stock = { detailCode = it },
        insider = { code, side, to -> detailSide = side; detailTo = to; detailCode = code },
        disclosure = { target -> receipt = target; receiptRow = null })
    BackHandler(receipt != null || detailCode != null || route != Route.HOME) {
        when {
            receipt != null -> closeReceipt()
            route == Route.TRACKING && tracker.allReports != null -> closeReports()
            guide != null -> guide = null
            detailCode != null -> closeDetail()
            route == Route.ASSEMBLY -> route = Route.TRACKING
            route == Route.SEARCH -> closeSearch()
            else -> route = Route.HOME
        }
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            receipt?.let {
                val receiptPages = rememberSaveableStateHolder()
                val activeReceipt = correction ?: it
                receiptPages.SaveableStateProvider(activeReceipt) {
                    TrackingDisclosureRoute(activeReceipt, if (correction == null) receiptRow else null,
                        tracking, closeReceipt, openCorrection = { latest -> correction = latest })
                }
                return@Column
            }
            if (route == Route.TRACKING) {
                val reports = tracker.allReports
                val summary = tracker.summary.data
                if (reports != null && summary != null) {
                    pages.SaveableStateProvider("tracking-all-reports") {
                        AllReportsScreen(tracker.days, summary, reports, closeReports,
                            tracking::loadMoreReports, tracking::retryReports) { target ->
                            receipt = target
                            receiptRow = null
                        }
                    }
                    return@Column
                }
            }
            guide?.let {
                ServiceGuideScreen(it) { guide = null }
                return@Column
            }
            val code = detailCode
            if (code != null) {
                LaunchedEffect(code, detailSide, detailTo) { detail.open(code, detailSide ?: TradeSide.BUY, detailTo) }
                val detailState by detail.state.collectAsStateWithLifecycle()
                AccountScreen(activity) { heart ->
                    StockDetail(code, detailState, actions::onStockDetailOpened, closeDetail,
                        detail::retry, detail::loadMore, detail::openMembers, detail::showChart,
                        detail::showChartDays, detail::loadReceipt, detail::retryReceipt,
                        selectSide = { side ->
                            detailTo = detailState.trades.data?.to ?: detailTo
                            detailSide = side
                        }, heart = heart)
                }
                return@Column
            }
            Box(Modifier.weight(1f)) {
                pages.SaveableStateProvider(route.name) {
                    when (route) {
                        Route.HOME -> AccountScreen(activity) { heart -> HomeScreen(state, actions, destinations, heart) }
                        Route.SEARCH -> AccountScreen(activity) { heart ->
                            LaunchedEffect(search) { search.start() }
                            val results by search.state.collectAsStateWithLifecycle()
                            val disclosures = state.disclosures
                            val recent = remember(disclosures) {
                                if (disclosures.failure != null) emptyList()
                                else disclosures.data.orEmpty().distinctBy { it.stockCode ?: it.companyName }
                            }
                            StockSearchScreen(results, search::setQuery, search::loadMore, search::retry,
                                { detailCode = it }, closeSearch, recent, heart)
                        }
                        Route.FAVORITES -> {
                            val tradingDate = state.stocks.data?.items?.map { it.tradingDate }?.distinct()?.singleOrNull()
                            AccountScreen(activity, favorites = FavoritesDestination(enterSearch, { detailCode = it }, tradingDate))
                        }
                        Route.MY -> CompositionLocalProvider(LocalOpenServiceGuide provides { guide = it }) {
                            AccountScreen(activity)
                        }
                        Route.TRACKING -> {
                            LaunchedEffect(tracking) { tracking.start() }
                            TrackingScreen(tracker, tracking::selectDays, tracking::selectFilter, tracking::loadMore,
                                tracking::retry, tracking::openAllReports, { target, row -> receipt = target; receiptRow = row },
                                openAssembly = { route = Route.ASSEMBLY })
                        }
                        Route.ASSEMBLY -> AssemblyScreen(assembly, corporate = { route = Route.TRACKING })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.bottomBarHeight).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically) {
                listOf(Route.HOME, Route.TRACKING, Route.FAVORITES, Route.MY).forEach { tab ->
                    val selected = when (route) {
                        Route.SEARCH -> searchOrigin
                        Route.ASSEMBLY -> Route.TRACKING
                        else -> route
                    } == tab
                    Column(Modifier.weight(1f).selectable(selected, role = Role.Tab) {
                        if (tab == Route.HOME && route == Route.HOME && state.fullSort != null) actions.closeFullList()
                        if (tab == Route.TRACKING && route == Route.TRACKING) tracking.resetToDefault()
                        route = tab
                    }.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val color = if (selected) StockTraceColors.selectedText else StockTraceColors.secondaryText
                        val favoriteSelected = selected && tab == Route.FAVORITES
                        val icon = if (favoriteSelected) R.drawable.stock_heart_selected else tab.icon
                        Box(Modifier.size(52.dp, 28.dp).background(
                            if (selected) StockTraceColors.selectedBackground else StockTraceColors.page, StockTraceShapes.pill),
                            contentAlignment = Alignment.Center) {
                            Icon(painterResource(icon), contentDescription = null,
                                modifier = Modifier.size(if (tab == Route.TRACKING) 22.dp else 20.dp),
                                tint = if (favoriteSelected) Color.Unspecified else color)
                        }
                        Text(tab.label, style = StockTraceType.supporting,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, color = color)
                    }
                }
            }
        }
    }
}
