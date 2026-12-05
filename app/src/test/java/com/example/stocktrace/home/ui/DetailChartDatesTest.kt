package com.example.stocktrace.home.ui

import com.example.stocktrace.detail.ClosePoint
import com.example.stocktrace.detail.StockChart
import org.junit.Assert.*
import org.junit.Test

class DetailChartDatesTest {
    private val points = listOf(ClosePoint("2026-11-27", 269000), ClosePoint("2026-11-30", 282000))
    private val chart = StockChart("2026-11-25", "2026-12-01", "source", "AVAILABLE", points)

    @Test fun missingTodayGetsASelectableDateWithNoPrice() {
        val dates = chartDates(chart, null, "2026-12-01")
        assertEquals(listOf("2026-11-27", "2026-11-30", "2026-12-01"), dates)
        assertNull(points.find { it.date == dates.last() })
        assertEquals("11.30 월", dateLabel(dates[1], "2026-12-01"))
        assertEquals("12.01 오늘", dateLabel(dates.last(), "2026-12-01"))
    }

    @Test fun historicalWindowUsesActualClosesAndOnlyTheFilingMarker() {
        assertEquals(points.map { it.date }, chartDates(chart, null, "2026-12-02"))
        assertEquals(listOf("2026-11-27", "2026-11-28", "2026-11-30"),
            chartDates(chart, "2026-11-28", "2026-12-01"))
    }

    @Test fun closedWeekIncludesFiveLabelsButOnlyPublishedPrices() {
        val weekdays = (21..25).map { "2026-12-$it" }
        val week = chart.copy(from = weekdays.first(), to = weekdays.last(), weekdays = weekdays,
            points = listOf(ClosePoint(weekdays.first(), 269000)))
        assertEquals(weekdays, chartDates(week, null, "2026-12-26"))
        assertNull(week.pendingDate(null, "2026-12-25"))
        assertEquals("2026-12-01", chart.pendingDate(null, "2026-12-01"))
    }
}
