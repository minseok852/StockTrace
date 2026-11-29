package com.example.stocktrace.account

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class AccountStock(val code: String, val name: String, val price: Long?)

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

    private fun fetch(query: String): List<AccountStock> {
        val connection = URL(baseUrl.trimEnd('/') + "/stocks?" + query).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            check(connection.responseCode == 200)
            val items = JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getJSONArray("items")
            return List(items.length()) { index ->
                val item = items.getJSONObject(index)
                val quote = item.optJSONObject("quote")
                AccountStock(item.getString("stockCode"), item.getString("stockName"),
                    quote?.takeUnless { it.isNull("priceKrw") }?.getLong("priceKrw"))
            }
        } finally {
            connection.disconnect()
        }
    }
}
