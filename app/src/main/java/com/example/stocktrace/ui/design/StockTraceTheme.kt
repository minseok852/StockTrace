package com.example.stocktrace.ui.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val prototypeColors = with(StockTraceColors) {
    lightColorScheme(
        primary = primaryAction, onPrimary = page,
        primaryContainer = selectedBackground, onPrimaryContainer = selectedText,
        secondary = selectedText, onSecondary = page,
        secondaryContainer = selectedBackground, onSecondaryContainer = selectedText,
        background = page, onBackground = text, surface = page, onSurface = text,
        surfaceVariant = card, onSurfaceVariant = secondaryText, surfaceTint = page,
        surfaceContainerLowest = page, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = card,
        outline = secondaryText, outlineVariant = divider
    )
}

private val prototypeType = with(StockTraceType) {
    Typography(
        displayLarge = detailPrice, displayMedium = detailPrice, displaySmall = detailPrice,
        headlineLarge = brand, headlineMedium = listPrice, headlineSmall = sectionTitle,
        titleLarge = sectionTitle, titleMedium = stateTitle, titleSmall = stockName,
        bodyLarge = body, bodyMedium = stateBody, bodySmall = supporting,
        labelLarge = actionLabel, labelMedium = optionLabel, labelSmall = supporting
    )
}

@Composable
fun StockTraceTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = prototypeColors,
        typography = prototypeType,
        shapes = Shapes(small = StockTraceShapes.badge, medium = StockTraceShapes.card),
        content = content
    )
}
