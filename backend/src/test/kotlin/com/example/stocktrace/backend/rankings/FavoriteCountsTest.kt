package com.example.stocktrace.backend.rankings

import org.junit.Assert.*
import org.junit.Test

class FavoriteCountsTest {
    private val root = "projects/demo/databases/(default)/documents"
    private fun row(path: String) = """{"document":{"name":"$root/$path"}}"""

    @Test fun countsUniqueActiveAccountDocumentsOnly() {
        val rows = listOf("users/A/favorites/005930", "users/B/favorites/005930",
            "users/A/favorites/005930", "teams/T/favorites/000001").map(::row)
        assertEquals(mapOf("005930" to 2L), countFavoriteDocuments(root, rows.joinToString(",", "[", "]")))
        assertTrue(countFavoriteDocuments(root, """[{"readTime":"2026-11-28T00:00:00Z"}]""").isEmpty())
    }
    @Test fun malformedReadIsUnavailable() {
        for (body in listOf("{}", "[]", "[{}]", """[{"error":{"code":403}}]"""))
            assertThrows(RankingUnavailable::class.java) { countFavoriteDocuments(root, body) }
    }
}
