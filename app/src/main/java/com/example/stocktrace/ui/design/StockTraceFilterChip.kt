package com.example.stocktrace.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight

@Composable
fun StockTraceFilterChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .sizeIn(minWidth = StockTraceLayout.touchTarget, minHeight = StockTraceLayout.touchTarget)
            .selectable(selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) StockTraceColors.selectedText else StockTraceColors.text,
            style = StockTraceType.filterLabel,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier
                .background(if (selected) StockTraceColors.selectedBackground else StockTraceColors.card, StockTraceShapes.filter)
                .padding(horizontal = StockTraceLayout.pillHorizontalPadding, vertical = StockTraceLayout.pillVerticalPadding)
        )
    }
}
