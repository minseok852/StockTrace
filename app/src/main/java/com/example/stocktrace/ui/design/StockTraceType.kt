package com.example.stocktrace.ui.design

import android.os.Build
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.stocktrace.R

object StockTraceType {
    @OptIn(ExperimentalTextApi::class)
    val family = if (Build.VERSION.SDK_INT >= 26) {
        FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.Bold).map { weight ->
            Font(R.font.noto_sans_kr, weight = weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
        })
    } else FontFamily.SansSerif

    private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
        fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp
    )

    val stockName = style(16, 23, FontWeight.Bold)
    val listPrice = style(22, 29, FontWeight.Bold)
    val detailPrice = style(32, 42, FontWeight.Bold)
    val changeRate = style(14, 20, FontWeight.Medium)
    val supporting = style(12, 17, FontWeight.Normal)
    val stateTitle = style(18, 26, FontWeight.Bold)
    val stateBody = style(14, 22, FontWeight.Normal)

    val brand = style(29, 41, FontWeight.Bold)
    val sectionTitle = style(20, 29, FontWeight.Bold)
    val body = style(16, 23, FontWeight.Normal)
    val actionLabel = style(14, 21, FontWeight.Bold)
    val filterLabel = style(14, 17, FontWeight.Medium)
    val optionLabel = style(14, 21, FontWeight.Medium)
}
