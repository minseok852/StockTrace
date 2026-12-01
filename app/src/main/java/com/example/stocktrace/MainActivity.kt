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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.stocktrace.account.AccountScreen
import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.data.createHomeActions
import com.example.stocktrace.home.state.HomeActions
import com.example.stocktrace.home.ui.*
import com.example.stocktrace.search.StockSearchActions
import com.example.stocktrace.search.StockSearchScreen
import com.example.stocktrace.search.createStockSearchActions
import com.example.stocktrace.ui.design.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.LTGRAY)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val model = ViewModelProvider(this)[HomeViewModel::class.java]
        setContent { StockTraceTheme { StockTraceApp(this, model.actions, model.search) } }
    }
}

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    val actions = createHomeActions(app, viewModelScope).also { it.refresh() }
    internal val search = createStockSearchActions(AccountStocks(app.getString(R.string.account_stock_api)), viewModelScope)
}

private enum class Route(val label: String, val icon: Int) {
    HOME("홈", R.drawable.stock_home), TRACKING("주식 추적", R.drawable.stock_tracking),
    FAVORITES("관심 종목", R.drawable.stock_favorites), MY("마이", R.drawable.stock_my),
    SEARCH("종목 검색", R.drawable.stock_search)
}

@Composable
private fun StockTraceApp(activity: MainActivity, actions: HomeActions, search: StockSearchActions) {
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    val state by actions.state.collectAsStateWithLifecycle()
    val pages = rememberSaveableStateHolder()
    var searchOrigin by rememberSaveable { mutableStateOf(Route.HOME) }
    var detailCode by rememberSaveable { mutableStateOf<String?>(null) }
    val detailApi = remember(activity) { AccountStocks(activity.getString(R.string.account_stock_api)) }
    val enterSearch = {
        searchOrigin = route
        pages.removeState(Route.SEARCH.name)
        if (search.state.value.query.isNotEmpty()) search.setQuery("")
        route = Route.SEARCH
    }
    val destinations = HomeDestinations(search = enterSearch, stock = { detailCode = it })
    BackHandler(detailCode != null || route != Route.HOME) {
        if (detailCode != null) detailCode = null else route = if (route == Route.SEARCH) searchOrigin else Route.HOME
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            val code = detailCode
            if (code != null) {
                AccountScreen(activity) { heart ->
                    StockDetail(code, detailApi::detail, actions::onStockDetailOpened, { detailCode = null }, heart)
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
                                { detailCode = it }, recent, heart)
                        }
                        Route.MY, Route.FAVORITES -> AccountScreen(activity, onSearch = enterSearch, onStock = destinations.stock)
                        Route.TRACKING -> Unit
                    }
                }
            }
            Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.bottomBarHeight).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically) {
                listOf(Route.HOME, Route.TRACKING, Route.FAVORITES, Route.MY).forEach { tab ->
                    val selected = (if (route == Route.SEARCH) searchOrigin else route) == tab
                    Column(Modifier.weight(1f).selectable(selected, role = Role.Tab,
                        enabled = tab != Route.TRACKING || destinations.tracking != null) {
                        if (tab == Route.TRACKING) destinations.tracking?.invoke()
                        else {
                            if (tab == Route.HOME && route == Route.HOME && state.fullSort != null) actions.closeFullList()
                            route = tab
                        }
                    }.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.background(if (selected) StockTraceColors.selectedBackground else StockTraceColors.page, StockTraceShapes.pill)
                            .padding(horizontal = 14.dp, vertical = 3.dp)) { Art(tab.icon, 24) }
                        Text(tab.label, style = StockTraceType.supporting,
                            color = if (selected) StockTraceColors.selectedText else StockTraceColors.secondaryText)
                    }
                }
            }
        }
    }
}
