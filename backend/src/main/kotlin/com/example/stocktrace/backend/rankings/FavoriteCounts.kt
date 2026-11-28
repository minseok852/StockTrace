package com.example.stocktrace.backend.rankings

import com.google.gson.JsonParser
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

internal class FirestoreFavoriteCounts(
    private val project: String? = System.getenv("GOOGLE_CLOUD_PROJECT"),
    private val emulatorHost: String? = System.getenv("FIRESTORE_EMULATOR_HOST"),
    private val accessToken: String? = System.getenv("FIRESTORE_ACCESS_TOKEN")
) {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()

    fun read(): Map<String, Long> {
        if (project == null || !project.matches(Regex("[a-zA-Z0-9._-]+"))) throw RankingUnavailable()
        val root = "projects/$project/databases/(default)/documents"
        val origin = emulatorHost?.let { "http://$it" } ?: "https://firestore.googleapis.com"
        val token = if (emulatorHost != null) "owner" else accessToken?.takeIf { it.isNotBlank() } ?: throw RankingUnavailable()
        val query = """{"structuredQuery":{"from":[{"collectionId":"favorites","allDescendants":true}],"select":{"fields":[{"fieldPath":"__name__"}]}}}"""
        try {
            val request = HttpRequest.newBuilder(URI("$origin/v1/$root:runQuery"))
                .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json")
                .header("Authorization", "Bearer $token").POST(HttpRequest.BodyPublishers.ofString(query)).build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) throw RankingUnavailable()
            return countFavoriteDocuments(root, response.body())
        } catch (_: IOException) {
            throw RankingUnavailable()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw RankingUnavailable()
        } catch (_: IllegalArgumentException) {
            throw RankingUnavailable()
        }
    }
}

internal fun countFavoriteDocuments(root: String, response: String): Map<String, Long> {
    try {
        val rows = JsonParser.parseString(response).asJsonArray
        require(!rows.isEmpty)
        val prefix = "$root/"
        val accounts = mutableMapOf<String, MutableSet<String>>()
        for (element in rows) {
            val row = element.asJsonObject
            require(!row.has("error"))
            if (!row.has("document")) {
                require(row["readTime"]?.asString?.isNotBlank() == true)
                continue
            }
            val path = row.getAsJsonObject("document")["name"].asString
            require(path.startsWith(prefix))
            val parts = path.removePrefix(prefix).split('/')
            if (parts.size == 4 && parts[0] == "users" && parts[2] == "favorites") {
                accounts.getOrPut(parts[3]) { mutableSetOf() }.add(parts[1])
            }
        }
        return accounts.mapValues { it.value.size.toLong() }
    } catch (_: RuntimeException) {
        throw RankingUnavailable()
    }
}
