package com.example.stocktrace.assembly

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.stocktrace.R
import com.example.stocktrace.home.ui.StockLogo
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.tracking.*
import com.example.stocktrace.ui.design.*
import java.io.Serializable

private enum class HoldingView(val title: String) {
    PARTY("정당별 보유 종목"), STOCK("종목별 보유 정당"), HOLDERS("보유 의원"),
    ROSTER("소속 의원"), MEMBER("재산 신고"), SEARCH("의원 이름 검색")
}
private data class HoldingPage(val view: HoldingView, val id: String, val name: String) : Serializable

@Composable
internal fun AssemblyScreen(actions: AssemblyActions, corporate: () -> Unit) {
    val state by actions.state.collectAsStateWithLifecycle()
    LaunchedEffect(actions) { actions.start() }
    var byStock by rememberSaveable { mutableStateOf(false) }
    val year = state.year
    val badge = assemblyModeBadge(year?.dataMode)
    key(year?.year) {
        var path by rememberSaveable { mutableStateOf(arrayListOf<HoldingPage>()) }
        val scrollPages = rememberSaveableStateHolder()
        val page = path.lastOrNull()
        val holderParty = if (page?.view == HoldingView.HOLDERS) path[path.lastIndex - 1] else null
        val query = when (page?.view) {
            HoldingView.PARTY -> AssemblyQuery.Stocks(page.id)
            HoldingView.STOCK -> AssemblyQuery.StockParties(page.id)
            HoldingView.HOLDERS -> AssemblyQuery.Members(partyId = requireNotNull(holderParty).id, stockCode = page.id)
            HoldingView.ROSTER -> AssemblyQuery.Members(partyId = page.id)
            HoldingView.MEMBER -> AssemblyQuery.Holdings(page.id)
            HoldingView.SEARCH -> null
            null -> if (byStock) AssemblyQuery.Stocks() else AssemblyQuery.Parties
        }
        // The example "other" party has two declaration shortcuts in the prototype.
        // Reuse its roster page so the preview and the full list share a single request.
        val previewRoster = if (page?.view == HoldingView.PARTY && page.id == "other" && year?.dataMode == "EXAMPLE")
            AssemblyQuery.Members(partyId = page.id) else null
        LaunchedEffect(year, query) {
            if (year != null && query != null) {
                actions.load(query)
                if (page?.view == HoldingView.PARTY) actions.load(AssemblyQuery.Parties)
                if (previewRoster != null) actions.load(previewRoster)
            }
        }
        val screenKey = page?.let { "${path.size}-${it.view}-${it.id}" } ?: "root-$byStock"
        val back = {
            if (page?.view == HoldingView.SEARCH) actions.clearMemberSearch()
            scrollPages.removeState(screenKey)
            path = ArrayList(path.dropLast(1))
        }
        BackHandler(page != null, back)
        val section = state.sections[query]
        val result = section?.data
        val party = (state.sections[AssemblyQuery.Parties]?.data as? AssemblyResult.Parties)
            ?.items?.find { it.partyId == page?.id }
        val open: (HoldingPage) -> Unit = { target -> if (target != path.lastOrNull()) path = ArrayList(path + target) }
        val openMember: (AssemblyMember) -> Unit = { member ->
            open(HoldingPage(HoldingView.MEMBER, member.memberId, member.name))
        }
        scrollPages.SaveableStateProvider(screenKey) {
            if (page?.view == HoldingView.SEARCH && year != null) {
                AssemblyMemberSearch(year, state, actions, openMember, back)
                return@SaveableStateProvider
            }
            if (query == null) return@SaveableStateProvider
            if (page?.view == HoldingView.MEMBER && year != null) {
                MemberDeclarationScreen(year, result as? AssemblyResult.Holdings,
                    header = { AssemblyBackHeader(page.view.title, back) },
                    loadState = { AssemblyLoadState(state, query, actions) })
                return@SaveableStateProvider
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = StockTraceLayout.pageInset,
                end = StockTraceLayout.pageInset, top = trackingTopPadding(), bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(when {
                    page == null -> 8.dp
                    page.view == HoldingView.ROSTER || page.view == HoldingView.HOLDERS -> 12.dp
                    else -> 16.dp
                })) {
                if (page == null) {
                    item { TrackingHeading() }
                    item { TrackingTargets(true, corporate) }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("공개 연도", style = StockTraceType.actionLabel)
                            if (badge != null) ModeLabel(badge)
                        }
                    }
                    val years = state.years.data
                    if (!years.isNullOrEmpty()) item {
                        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            years.forEach { option -> TrackingOption("${option.year}년", option.year == year?.year) {
                                actions.selectYear(option.year)
                            } }
                        }
                    }
                    if (year != null) {
                        item { Note("재산공개 기준일  " + year.referenceDate.replace('-', '.')) }
                        item {
                            Row(Modifier.fillMaxWidth().clip(StockTraceShapes.pill).background(StockTraceColors.card)
                                .testTag("assembly-search-open").clickable(role = Role.Button) {
                                    open(HoldingPage(HoldingView.SEARCH, "", ""))
                                }
                                .heightIn(min = StockTraceLayout.searchHeight).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(painterResource(R.drawable.stock_search), null, Modifier.size(20.dp), StockTraceColors.secondaryText)
                                Note("의원 이름으로 검색")
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TrackingOption("정당별", !byStock, Modifier.weight(1f), true) { byStock = false }
                                TrackingOption("종목별", byStock, Modifier.weight(1f), true) { byStock = true }
                            }
                        }
                        item { SectionTitle(if (byStock) "종목별 보유 현황" else "정당별 보유 종목") }
                        item { Note(if (byStock) "종목을 선택하면 소속 정당별 합계를 볼 수 있어요." else "공개 당시 소속 기준 · 의원 본인 명의 보유분") }
                    }
                } else if (year != null) {
                    if (holderParty != null) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                AssemblyBackHeader(page.view.title, back)
                                if (badge != null) ModeLabel(badge)
                                Text(page.name, style = StockTraceType.listPrice)
                                Note(holderParty.name + " · " + page.id)
                            }
                        }
                        item { AssemblyRow("${year.year}년 공개", "기준일 " + year.referenceDate.replace('-', '.')) }
                    } else {
                        item { AssemblyBackHeader(page.view.title, back) }
                        if (badge != null) item { ModeLabel(badge) }
                    }
                    if (page.view == HoldingView.ROSTER) {
                        item { Text(page.name, style = StockTraceType.listPrice) }
                        item { Note(year.rosterCaption()) }
                        item {
                            AssemblyRow("보유 종목 보기", tag = "assembly-roster-stocks") {
                                open(HoldingPage(HoldingView.PARTY, page.id, page.name))
                            }
                        }
                        item { SectionTitle("소속 의원") }
                    }
                    if (page.view == HoldingView.PARTY || page.view == HoldingView.STOCK) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (page.view == HoldingView.PARTY) PartyLogo(page.id) else StockLogo(page.id, page.name)
                                Text(page.name, style = StockTraceType.listPrice)
                            }
                        }
                        item { Note("${year.year}년 공개 · 기준일 " + year.referenceDate.replace('-', '.')) }
                    }
                    if (page.view == HoldingView.PARTY) {
                        item {
                            PartyMembersRow(year, party) {
                                open(HoldingPage(HoldingView.ROSTER, page.id, page.name))
                            }
                        }
                        if (result is AssemblyResult.Stocks && result.coverage == "COMPLETE" && result.items.isNotEmpty()
                            && party?.stockCount != null && party.stockCount > 0) item {
                            SectionTitle("의원 본인 보유분 · ${party.stockCount.grouped()}종목")
                        }
                    } else if (page.view == HoldingView.STOCK) item { SectionTitle("정당별 본인 보유분") }
                }
                when (result) {
                    is AssemblyResult.Parties -> {
                        if (result.items.isEmpty()) item { Note("이 연도의 정당 자료가 없어요.") }
                        items(result.items, key = { it.partyId }) { row ->
                            AssemblyRow(row.partyName, row.stockCountLabel(), "assembly-party-${row.partyId}",
                                { PartyLogo(row.partyId) }) { open(HoldingPage(HoldingView.PARTY, row.partyId, row.partyName)) }
                        }
                    }
                    is AssemblyResult.Stocks -> {
                        val partial = result.coverage == "PARTIAL"
                        val officialParty = page?.view == HoldingView.PARTY && year?.dataMode == "OFFICIAL"
                        if (partial && officialParty && result.items.isNotEmpty()) {
                            item { SectionTitle(party?.stockCount?.let { "확인된 보유 종목 ${it.grouped()}개" } ?: "확인된 보유 종목") }
                            item { Note("본인 명의 기준 · 일부 자료만 확인됨") }
                        } else if (partial) {
                            item { SectionTitle("일부 보유 자료만 확인됐어요") }
                            item { Note("본인 명의 주식 중 수량이 확인된 종목만 표시해요.") }
                            if (result.items.isNotEmpty()) item { Text("확인된 보유 종목", style = StockTraceType.stockName) }
                        } else if (result.coverage == "UNAVAILABLE") {
                            item { SectionTitle("보유 자료 미확인") }
                            item { Note("공개 자료에서 본인 명의 보유 종목을 확인할 수 없어요.") }
                        } else if (result.items.isEmpty()) {
                            item { SectionTitle("본인 명의 보유 종목 0건") }
                            item {
                                val scope = when {
                                    page?.view != HoldingView.PARTY -> ""
                                    year?.dataMode == "OFFICIAL" -> "당시 이 정당 소속으로 확인된 정기공개 신고자의 자료를 모두 확인했어요.\n"
                                    else -> "소속 의원의 신고 자료를 모두 확인했어요.\n"
                                }
                                Note(scope + "이 기준일에 보유한 국내 상장 종목이 없어요.")
                            }
                        }
                        items(result.items, key = { it.stockCode }) { row ->
                            AssemblyRow(row.stockName, row.quantityLabel(page != null && !partial), "assembly-stock-${row.stockCode}",
                                { if (!officialParty) StockLogo(row.stockCode, row.stockName) }) {
                                val target = if (page?.view == HoldingView.PARTY) HoldingView.HOLDERS else HoldingView.STOCK
                                open(HoldingPage(target, row.stockCode, row.stockName))
                            }
                        }
                        if (result.items.isNotEmpty() && page != null && !partial) item { Note("본인 보유 합계 · 소속 의원 변동도 합계에 반영돼요.") }
                        if (previewRoster != null) {
                            val members = state.sections[previewRoster]?.data as? AssemblyResult.Members
                            items(members?.items.orEmpty().filter { it.reportStatus == "LINKED" }.take(2),
                                key = { "direct-" + it.memberId }) { member ->
                                AssemblyRow(member.name, member.reportLinkLabel(year?.dataMode), "assembly-direct-${member.memberId}") { openMember(member) }
                            }
                        }
                    }
                    is AssemblyResult.Members -> {
                        if (holderParty != null && page != null) {
                            val partyStocks = state.sections[AssemblyQuery.Stocks(holderParty.id)]?.data as? AssemblyResult.Stocks
                            val selected = partyStocks?.items?.find { it.stockCode == page.id }
                            if (result.total > 0) item {
                                val quantity = selected?.takeIf { it.holderCount == result.total }?.shares
                                SectionTitle("본인 명의 ${result.total.grouped()}명 · " + (quantity?.let { it.grouped() + "주" } ?: "수량 미확인"))
                            } else item {
                                Note(when (result.coverage) {
                                    "COMPLETE" -> "이 기준일에 본인 명의로 보유한 의원이 없어요."
                                    "PARTIAL" -> "일부 자료만 확인됐으며, 확인된 보유 의원이 없어요."
                                    else -> "본인 명의 보유 자료를 확인할 수 없어요."
                                })
                            }
                        } else if (result.total == 0) item { Note("이 연도에 이 정당 소속으로 확인된 의원이 없어요.") }
                        items(result.items, key = { "member-" + it.memberId }) { member ->
                            val value = if (holderParty != null) member.shares?.let { it.grouped() + "주" } ?: "수량 미확인"
                                else member.reportLinkLabel(year?.dataMode)
                            AssemblyRow(member.name, value, "assembly-member-${member.memberId}") { openMember(member) }
                        }
                    }
                    is AssemblyResult.StockParties -> {
                        if (result.coverage == "PARTIAL") item { Note("일부 보유 자료만 확인됐어요") }
                        if (result.coverage == "UNAVAILABLE") item { Note("보유 자료 미확인") }
                        if (result.coverage == "COMPLETE" && result.items.isEmpty()) item { Note("이 종목을 보유한 정당이 없어요.") }
                        items(result.items, key = { it.partyId }) { row ->
                            val amount = listOf(row.holderCount?.let { it.grouped() + "명" } ?: "인원 미확인",
                                row.shares?.let { it.grouped() + "주" } ?: "수량 미확인").joinToString(" · ")
                            AssemblyRow(row.partyName, amount, "assembly-party-${row.partyId}") {
                                open(HoldingPage(HoldingView.PARTY, row.partyId, row.partyName))
                            }
                        }
                        if (result.items.isNotEmpty()) item { Note("보유가 확인된 그룹만 표시해요.") }
                    }
                    else -> Unit
                }
                item {
                    AssemblyLoadState(state, query, actions)
                }
            }
        }
    }
}

@Composable
internal fun AssemblyBackHeader(title: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(painterResource(R.drawable.stock_back), "뒤로가기", Modifier.size(20.dp)) }
        Text(title, Modifier.semantics { heading() }, style = StockTraceType.stockName)
    }
}

@Composable
internal fun ModeLabel(label: String) {
    Text(label,
        Modifier.background(StockTraceColors.selectedBackground, StockTraceShapes.badge)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = StockTraceType.supporting, color = StockTraceColors.selectedText)
}

@Composable
private fun SectionTitle(text: String) = Text(text, Modifier.semantics { heading() }, style = StockTraceType.stateTitle)

@Composable
internal fun Note(text: String) = Text(text, style = StockTraceType.supporting, color = StockTraceColors.secondaryText)

@Composable
private fun PartyLogo(id: String) {
    val asset = when (id) {
        "democratic" -> R.drawable.assembly_party_democratic
        "people-power" -> R.drawable.assembly_party_people_power
        "rebuilding" -> R.drawable.assembly_party_rebuilding_korea
        "reform" -> R.drawable.assembly_party_reform
        "progressive" -> R.drawable.assembly_party_progressive
        "other" -> R.drawable.assembly_party_other
        else -> null
    }
    if (asset != null) Image(painterResource(asset), null, Modifier.size(36.dp))
}

@Composable
internal fun PartyMembersRow(year: AssemblyYear, party: AssemblyParty?, toggle: () -> Unit) {
    val count = party?.memberCount?.let { (if (year.dataMode == "EXAMPLE") "예시 " else "") + it.grouped() + "명" } ?: "인원 미확인"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AssemblyRow(year.partyMembersLabel, count, "assembly-party-members",
            open = if (party?.memberCount == 0) null else toggle)
        if (year.dataMode == "OFFICIAL" && party?.memberCount == 0 && party.coverage != "COMPLETE") {
            Note("추가로 당시 소속이 확인되면 인원은 달라질 수 있어요.")
        }
    }
}

@Composable
private fun AssemblyRow(name: String, value: String? = null, tag: String? = null, logo: (@Composable () -> Unit)? = null,
                        open: (() -> Unit)? = null) {
    val interactive = if (open == null) Modifier.semantics(mergeDescendants = true) {}
        else Modifier.clickable(role = Role.Button, onClick = open)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(StockTraceShapes.card).background(StockTraceColors.card)
        .then(if (tag == null) Modifier else Modifier.testTag(tag)).then(interactive)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
        val available = maxWidth
        val identity: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                logo?.invoke()
                Text(name, style = StockTraceType.stockName)
            }
        }
        val metrics: @Composable () -> Unit = {
            if (value != null) Text(value, style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (available < 310.dp || LocalDensity.current.fontScale > 1.2f) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { identity(); metrics() }
            } else {
                Box(Modifier.weight(1f)) { identity() }
                Box(Modifier.widthIn(max = available * 0.61f)) { metrics() }
            }
            if (open != null) Icon(painterResource(R.drawable.stock_next), null, Modifier.size(12.dp), StockTraceColors.secondaryText)
        }
    }
}
