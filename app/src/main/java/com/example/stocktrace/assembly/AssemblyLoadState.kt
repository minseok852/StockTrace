package com.example.stocktrace.assembly

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.stocktrace.ui.design.*

@Composable
internal fun AssemblyLoadState(state: AssemblyState, query: AssemblyQuery, actions: AssemblyActions) {
    val section = if (state.year == null) state.years else state.sections[query]
    if (section == null || section.loading || section.data == null && section.failure == null) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Note("재산공개 자료를 불러오는 중이에요.")
        }
    } else if (section.failure != null) {
        Column(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.card)
            .padding(horizontal = 20.dp, vertical = 24.dp)) {
            val partyLookup = query is AssemblyQuery.Stocks && query.partyId != null
            val title = when {
                state.year == null -> "공개 연도를 불러오지 못했어요"
                query is AssemblyQuery.Stocks -> "보유 종목을 불러오지 못했어요"
                query is AssemblyQuery.Members -> "의원 명단을 불러오지 못했어요"
                query is AssemblyQuery.Holdings -> "재산 신고를 불러오지 못했어요"
                else -> "보유 자료를 불러오지 못했어요"
            }
            Text(title, style = StockTraceType.stateTitle)
            Spacer(Modifier.height(8.dp))
            Text(if (partyLookup && state.year != null) "같은 연도와 정당으로 다시 조회할 수 있어요."
                else "잠시 후 다시 시도해 주세요.", style = StockTraceType.stateBody, color = StockTraceColors.secondaryText)
            Spacer(Modifier.height(19.dp))
            Button(onClick = { if (state.year == null) actions.retryYears() else actions.retry(query) },
                modifier = Modifier.heightIn(min = StockTraceLayout.touchTarget),
                contentPadding = PaddingValues(horizontal = 16.dp)) { Text("다시 불러오기") }
        }
    } else if (state.year == null && state.years.data?.isEmpty() == true) {
        Note("조회할 수 있는 공개 연도가 없어요.")
    } else if (state.sections[query]?.data?.nextCursor != null) {
        OutlinedButton(onClick = { actions.loadMore(query) }, modifier = Modifier.fillMaxWidth()) { Text("더 보기") }
    }
}
