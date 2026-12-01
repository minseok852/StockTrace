package com.example.stocktrace.account

import com.example.stocktrace.home.data.readHomeResponse
import com.example.stocktrace.api.*
import java.math.BigDecimal
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder

internal data class AccountStock(val code: String, val name: String, val price: Long?, val tradingDate: String? = null,
    val changeKrw: Long? = null, val changePercent: BigDecimal? = null, val volumeShares: Long? = null,
    val quoteKind: String? = null, val source: String? = null, val fetchedAt: String? = null, val asOf: String? = null)
internal data class StockSearchPage(val total: Int, val items: List<AccountStock>, val nextCursor: String?)

internal class AccountStocks(private val baseUrl: String) {
    suspend fun search(query: String) = searchPage(query).items

    suspend fun searchPage(query: String, cursor: String? = null): StockSearchPage {
        val term = query.trim()
        val path = buildString {
            append("/stocks?")
            if (term.isNotEmpty()) append("q=").append(encode(term)).append('&')
            append("limit=20")
            if (cursor != null) append("&cursor=").append(encode(cursor))
        }
        val page = request(path)
        return StockSearchPage(page.get("total").asInt, rows(page), page.get("nextCursor").takeUnless { it.isJsonNull }?.asString)
    }

    suspend fun favorites(codes: Set<String>): List<AccountStock> =
        codes.chunked(50).flatMap { batch ->
            val stocks = rows(request("/stocks?codes=" + batch.joinToString(","))).associateBy { it.code }
            batch.map { stocks[it] ?: AccountStock(it, it, null) }
        }

    suspend fun detail(code: String): AccountStock {
        require(code.matches(Regex("[0-9A-Z]{6}")))
        return readStock(request("/stocks/" + code)).also { check(it.code == code) }
    }

    private fun rows(page: JsonObject) = page.getAsJsonArray("items").map { readStock(it.asJsonObject) }

    private fun readStock(item: JsonObject): AccountStock {
        val quote = item.optional("quote")?.asJsonObject
        return AccountStock(item.required("stockCode"), item.required("stockName"), quote?.long("priceKrw"),
            quote?.text("tradingDate"), quote?.long("changeKrw"), quote?.number("changePercent"), quote?.long("volumeShares"),
            quote?.text("kind"), quote?.text("source"), quote?.text("fetchedAt"), quote?.text("asOf"))
    }

    internal suspend fun request(path: String) = JsonParser.parseString(readHomeResponse(baseUrl.trimEnd('/') + path)).asJsonObject
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
}
