package com.example.stocktrace.home.data

import android.content.Context
import com.example.stocktrace.R
import com.example.stocktrace.home.state.*
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal data class SavedResponse(val body: String, val savedAt: Long)
internal interface HomeCache {
    fun get(key: String): SavedResponse?
    fun put(key: String, response: SavedResponse)
}

fun createHomeActions(context: Context, scope: CoroutineScope): HomeActions {
    val prefs = context.applicationContext.getSharedPreferences("home-responses-v1", Context.MODE_PRIVATE)
    val cache = object : HomeCache {
        override fun get(key: String) = prefs.getString(key, null)?.let {
            SavedResponse(it, prefs.getLong(key + ".savedAt", 0))
        }
        override fun put(key: String, response: SavedResponse) {
            prefs.edit().putString(key, response.body).putLong(key + ".savedAt", response.savedAt).apply()
        }
    }
    val app = context.applicationContext
    return HomeController(scope, context.getString(R.string.account_stock_api), cache,
        idToken = { signedInIdToken(app) })
}

private suspend fun signedInIdToken(context: Context): String? {
    val firebase = FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME } ?: return null
    val auth = FirebaseAuth.getInstance(firebase)
    val user = auth.currentUser?.takeUnless { it.isAnonymous } ?: return null
    val result = suspendCancellableCoroutine<String?> { continuation ->
        user.getIdToken(false).addOnCompleteListener { task ->
            continuation.resume(if (task.isSuccessful) task.result.token else null)
        }
    }
    return result.takeIf { auth.currentUser?.uid == user.uid && auth.currentUser?.isAnonymous == false }
}

internal class StatusException(val status: Int, val code: String?) : IOException()
internal suspend fun readHomeResponse(url: String) = requestHome(url, null)

internal suspend fun postStockView(url: String, idToken: String) {
    requestHome(url, idToken)
}

private suspend fun requestHome(url: String, viewToken: String?): String = withContext(Dispatchers.IO) {
    suspendCancellableCoroutine { result ->
        val connection = URL(url).openConnection() as HttpURLConnection
        result.invokeOnCancellation {
            Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() }
        }
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 10000
            if (viewToken != null) {
                connection.requestMethod = "POST"
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Authorization", "Bearer $viewToken")
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(0)
                connection.outputStream.close()
            }
            val status = connection.responseCode
            if (status != (if (viewToken == null) 200 else 204)) {
                val code = runCatching {
                    connection.errorStream?.bufferedReader()?.use {
                        JsonParser.parseReader(it).asJsonObject.text("code")
                    }
                }.getOrNull()
                throw StatusException(status, code)
            }
            result.resume(if (viewToken != null) "" else connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (e: Exception) {
            result.resumeWithException(e)
        } finally {
            connection.disconnect()
        }
    }
}

private fun JsonObject.optional(key: String) = get(key)?.takeUnless { it.isJsonNull }
private fun JsonObject.text(key: String) = optional(key)?.asString
private fun JsonObject.number(key: String) = optional(key)?.asBigDecimal
private fun JsonObject.long(key: String) = number(key)?.longValueExact()
private fun JsonObject.required(key: String) = requireNotNull(text(key)) { key }
private fun JsonObject.rows() = getAsJsonArray("items").map { it.asJsonObject }

internal fun marketRows(body: JsonObject) = body.rows().map { row ->
    with(row) {
        MarketIndicator(required("symbol"), required("unit"), required("source"), required("status"),
            number("value"), number("changeValue"), number("changePercent"),
            text("referenceDate"), text("fetchedAt"), text("asOf"))
    }
}
internal fun disclosureRows(body: JsonObject) = body.rows().map { row ->
    with(row) {
        RecentDisclosure(required("receiptNo"), required("filedOn"), text("stockCode"), required("companyName"),
            text("reporterName"), text("position"), get("isCorrection").asBoolean, long("holdingDeltaShares"),
            required("direction"))
    }
}
internal fun rankPage(body: JsonObject, insiders: Boolean = false, viewed: Boolean = false): RankPage {
    val period = if (insiders) requireNotNull(body.getAsJsonObject("period")) else null
    val rows = body.rows().map { row ->
        val stock = row.getAsJsonObject("stock")
        with(stock.getAsJsonObject("quote")) {
            RankedStock(row.get("rank").asInt, stock.required("stockCode"), stock.required("stockName"),
                long("priceKrw"), number("changePercent"), long("volumeShares"), text("tradingDate"),
                required("kind"), text("fetchedAt"), text("asOf"), required("source"),
                if (insiders) requireNotNull(row.number("amountKrw")) else null,
                if (insiders) row.get("executiveCount").asInt else null,
                if (viewed) requireNotNull(row.long("viewerCount")).also { require(it > 0) } else null)
        }
    }
    return RankPage(rows, body.required("asOf"), body.text("nextCursor"), period?.required("from"), period?.required("to"))
}
