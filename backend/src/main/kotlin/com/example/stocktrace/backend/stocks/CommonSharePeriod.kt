package com.example.stocktrace.backend.stocks

import com.google.gson.JsonObject
import java.time.LocalDate

/** Every calendar day in this inclusive interval has an observation for the containing listing. */
data class CommonSharePeriod(val from: String, val through: String, val parKrw: Long, val issuedShares: Long) {
    internal fun sameUnits(other: CommonSharePeriod) = parKrw == other.parKrw && issuedShares == other.issuedShares
}

internal fun Listing.recordCommonShareDay(day: LocalDate, records: List<JsonObject>, prior: Listing?,
                                         registerReceived: Boolean): Listing {
    val history = prior?.commonSharePeriods.orEmpty()
    if (!registerReceived) return copy(commonShareOn = prior?.commonShareOn, commonSharePeriods = history)
    val listing = withCommonShareEvidence(day, records)
    val date = day.toString()
    val periods = history.toMutableList()
    val yesterday = day.minusDays(1).toString()
    // A new publication for the same date replaces that observation, including a withdrawal.
    if (periods.lastOrNull()?.through == date) {
        val old = periods.removeAt(periods.lastIndex)
        if (old.from < date) periods.add(old.copy(through = yesterday))
    }
    val row = records.singleOrNull()
    val par = row?.field("stckParPrc")?.toLongOrNull()
    val count = row?.field("issuStckCnt")?.toLongOrNull()
    if (listing.commonShareOn == date && par != null && par > 0 && count != null && count > 0) {
        val observation = CommonSharePeriod(date, date, par, count)
        val previous = periods.lastOrNull()
        if (previous != null && previous.through == yesterday && previous.sameUnits(observation))
            periods[periods.lastIndex] = previous.copy(through = date)
        else periods.add(observation)
    }
    return listing.copy(commonSharePeriods = periods)
}
