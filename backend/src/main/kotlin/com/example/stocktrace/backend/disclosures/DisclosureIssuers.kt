package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.stocks.Listing
import com.example.stocktrace.backend.stocks.readStockSnapshot
import com.example.stocktrace.backend.stocks.stockPath
import java.nio.file.Files

internal fun listedIssuerEvidence(): List<Listing> {
    val path = stockPath()
    return if (Files.notExists(path)) emptyList() else readStockSnapshot(path).listings
}

/** Link only through a shared corporate registration and an unambiguous direct DART stock-code match. */
internal fun resolveDisclosureIssuers(direct: Map<String, String>, listings: List<Listing>): Map<String, String> {
    val resolved = direct.toMutableMap()
    val registration = Regex("[0-9]{13}")
    val groups = listings.filter { stock ->
        stock.registrationNumber?.let { it.matches(registration) && it.any { digit -> digit != '0' } } == true
    }.groupBy { it.registrationNumber }
    for (stocks in groups.values) {
        val issuer = stocks.mapNotNull { direct[it.stockCode] }.distinct().singleOrNull() ?: continue
        for (stock in stocks) resolved[stock.stockCode] = issuer
    }
    return resolved
}
