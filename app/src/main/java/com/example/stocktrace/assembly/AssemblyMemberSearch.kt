package com.example.stocktrace.assembly

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.stocktrace.R
import com.example.stocktrace.home.ui.grouped
import com.example.stocktrace.tracking.trackingTopPadding
import com.example.stocktrace.ui.design.*
import kotlinx.coroutines.delay

@Composable
internal fun AssemblyMemberSearch(
    year: AssemblyYear, state: AssemblyState, actions: AssemblyActions,
    openMember: (AssemblyMember) -> Unit, back: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    var initialFocus by rememberSaveable { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val text = input.trim()
    val query = text.takeIf { it.isNotEmpty() }?.let { AssemblyQuery.Members(q = it) }
    val updateInput: (String) -> Unit = { next ->
        if (next.trim() != text) actions.clearMemberSearch()
        input = next
    }
    val returnToStart = {
        updateInput("")
        focusManager.clearFocus()
    }
    BackHandler(input.isNotEmpty(), returnToStart)
    LaunchedEffect(Unit) {
        if (initialFocus) {
            focus.requestFocus()
            initialFocus = false
        }
    }
    LaunchedEffect(year, query) {
        if (query != null) {
            delay(200)
            actions.load(query)
        }
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = StockTraceLayout.pageInset)
        .padding(top = trackingTopPadding())) {
        AssemblyBackHeader("의원 이름 검색", if (input.isEmpty()) back else returnToStart)
        Spacer(Modifier.height(8.dp))
        val mode = assemblyModeBadge(year.dataMode)
        ModeLabel(listOfNotNull("${year.year}년 공개", mode).joinToString(" · "))
        Spacer(Modifier.height(12.dp))
        MemberSearchInput(input, updateInput, focus, clear = {
            updateInput("")
            focus.requestFocus()
            keyboard?.show()
        }, submit = { focusManager.clearFocus() })
        Spacer(Modifier.height(12.dp))
        val scroll = key(text) { rememberLazyListState() }
        val members = query?.let { state.sections[it]?.data as? AssemblyResult.Members }
        LazyColumn(state = scroll, modifier = Modifier.fillMaxWidth().testTag("assembly-search-results"),
            contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (query == null) {
                item { Text("검색어 예시", style = StockTraceType.stateTitle) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (prefix in listOf("서", "김")) {
                            Box(Modifier.clip(StockTraceShapes.pill).background(StockTraceColors.card)
                                .clickable(role = Role.Button) { updateInput(prefix); focusManager.clearFocus() }
                                .sizeIn(minWidth = 52.dp, minHeight = StockTraceLayout.touchTarget),
                                contentAlignment = Alignment.Center) { Text(prefix, style = StockTraceType.actionLabel) }
                        }
                    }
                }
            } else {
                if (members != null) {
                    item {
                        Text(if (members.total == 0) "검색 결과 없음" else "검색 결과 ${members.total.grouped()}명",
                            Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                            style = StockTraceType.stateTitle)
                    }
                    if (members.total == 0) item { Note("이름을 확인하거나 다른 글자로 검색해 보세요.") }
                    items(members.items, key = { it.memberId }) { member ->
                        Row(Modifier.fillMaxWidth().clip(StockTraceShapes.card).background(StockTraceColors.card)
                            .testTag("assembly-member-${member.memberId}").clickable(role = Role.Button) {
                                focusManager.clearFocus()
                                openMember(member)
                            }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                Text(member.name, style = StockTraceType.stockName)
                                Text(member.partyName ?: "당시 소속 미확인", style = StockTraceType.stateBody,
                                    color = StockTraceColors.secondaryText)
                            }
                            Icon(painterResource(R.drawable.stock_next), null, Modifier.size(12.dp), StockTraceColors.secondaryText)
                        }
                    }
                    if (members.total > 0 && year.dataMode == "EXAMPLE") item { Note("가상 의원 · ${year.year}년 공개 예시") }
                }
                item { AssemblyLoadState(state, query, actions) }
            }
        }
    }
}

@Composable
private fun MemberSearchInput(input: String, change: (String) -> Unit, focus: FocusRequester,
                              clear: () -> Unit, submit: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = StockTraceLayout.searchHeight)
        .background(StockTraceColors.card, StockTraceShapes.pill)
        .then(if (focused) Modifier.border(1.5.dp, StockTraceColors.selectedText, StockTraceShapes.pill) else Modifier)
        .padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(R.drawable.stock_search), null, Modifier.size(22.dp), StockTraceColors.secondaryText)
        BasicTextField(value = input, onValueChange = change, singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(focus).onFocusChanged { focused = it.isFocused }
                .testTag("assembly-search-input").semantics { contentDescription = "의원 이름 입력" },
            textStyle = StockTraceType.body.copy(color = StockTraceColors.text),
            cursorBrush = SolidColor(StockTraceColors.selectedText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            decorationBox = { field ->
                Box(Modifier.heightIn(min = StockTraceLayout.touchTarget), contentAlignment = Alignment.CenterStart) {
                    if (input.isEmpty()) Text("의원 이름 입력", style = StockTraceType.body,
                        color = StockTraceColors.secondaryText, modifier = Modifier.clearAndSetSemantics {})
                    field()
                }
            })
        if (input.isNotEmpty()) IconButton(onClick = clear, modifier = Modifier.testTag("assembly-search-clear")
            .semantics { contentDescription = "검색어 지우기" }) {
            Text("×", Modifier.clearAndSetSemantics {}, style = StockTraceType.listPrice, color = StockTraceColors.secondaryText)
        }
    }
}
