package com.example.stocktrace.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object StockTraceColors {
    val page = Color.White
    val card = Color(0xFFF4F6F8)
    val text = Color(0xFF191F28)
    val secondaryText = Color(0xFF4B5563)
    val selectedText = Color(0xFF126457)
    val selectedBackground = Color(0xFFE6F5F1)
    val primaryAction = Color(0xFF242424)
    val rising = Color(0xFFC73545)
    val falling = Color(0xFF245BC2)
    val divider = Color(0xFFDEDEDE)
}

object StockTraceLayout {
    val pageInset = 24.dp
    val cardGap = 8.dp
    val touchTarget = 48.dp
    val searchHeight = 52.dp
    val bottomBarHeight = 68.dp
    val iconSize = 24.dp
    val logoSize = 32.dp
    val pillHorizontalPadding = 16.dp
    val pillVerticalPadding = 7.dp
}

object StockTraceShapes {
    val badge = RoundedCornerShape(6.dp)
    val card = RoundedCornerShape(12.dp)
    val filter = RoundedCornerShape(18.dp)
    val pill = RoundedCornerShape(50)
}
