package com.example.stocktrace.assembly

import androidx.compose.foundation.layout.*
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
    } else if (state.sections[query]?.data?.nextCursor != null && section.failure == null) {
        OutlinedButton(onClick = { actions.loadMore(query) }, modifier = Modifier.fillMaxWidth()) { Text("더 보기") }
    }
}
