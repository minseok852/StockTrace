package com.example.stocktrace.account

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class AccountStock(val code: String, val name: String, val price: Long?, val tradingDate: String? = null)

internal class AccountStocks(private val baseUrl: String) {
    suspend fun search(query: String) = withContext(Dispatchers.IO) {
        fetch("q=" + URLEncoder.encode(query, "UTF-8"))
    }

    suspend fun favorites(codes: Set<String>) = withContext(Dispatchers.IO) {
        codes.chunked(50).flatMap { batch ->
            val stocks = fetch("codes=" + batch.joinToString(",")).associateBy { it.code }
            batch.map { stocks[it] ?: AccountStock(it, it, null) }
        }
    }

    suspend fun detail(code: String): AccountStock = withContext(Dispatchers.IO) {
        require(code.matches(Regex("[0-9A-Z]{6}")))
        readStock(request("/stocks/" + code)).also { check(it.code == code) }
    }

    private fun fetch(query: String): List<AccountStock> {
        val items = request("/stocks?" + query).getJSONArray("items")
        return List(items.length()) { readStock(items.getJSONObject(it)) }
    }

    private fun readStock(item: JSONObject): AccountStock {
        val quote = item.optJSONObject("quote")
        return AccountStock(item.getString("stockCode"), item.getString("stockName"),
            quote?.takeUnless { it.isNull("priceKrw") }?.getLong("priceKrw"),
            quote?.takeUnless { it.isNull("tradingDate") }?.getString("tradingDate"))
    }

    private fun request(path: String): JSONObject {
        val connection = URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            check(connection.responseCode == 200)
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
