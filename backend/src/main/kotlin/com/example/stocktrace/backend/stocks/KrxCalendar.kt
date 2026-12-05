package com.example.stocktrace.backend.stocks

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters.previousOrSame

// Weekends are calculated. The resource contains additional weekday closures.
private val holidays = checkNotNull(StockCatalog::class.java.getResourceAsStream("/krx-weekday-closures.txt"))
    .bufferedReader().useLines { lines -> lines.filter { it.isNotBlank() }.map(LocalDate::parse).toSet() }

private fun isClosed(day: LocalDate) = day.dayOfWeek == DayOfWeek.SATURDAY ||
    day.dayOfWeek == DayOfWeek.SUNDAY || day in holidays

internal fun closedMarketWeek(today: LocalDate): List<String> {
    if (!isClosed(today)) return emptyList()
    var friday = today.with(previousOrSame(DayOfWeek.FRIDAY))
    while (true) {
        val monday = friday.minusDays(4)
        val weekdays = (0L..4L).map(monday::plusDays)
        if (weekdays.any { !isClosed(it) }) return weekdays.map(LocalDate::toString)
        friday = friday.minusWeeks(1)
    }
}
