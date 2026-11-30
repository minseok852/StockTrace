package com.example.stocktrace.backend.rankings

import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewerCountsTest {
    @Test fun uniqueAccountsRefreshPersistAndExpireAt168Hours() {
        val path = Files.createTempDirectory("viewer-counts").resolve("views.db")
        val store = ViewerCounts(path)
        val now = Instant.parse("2026-11-30T01:00:00Z")
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            (1..24).map { pool.submit { store.record("005930", "first", now) } }.forEach { it.get() }
        }
        store.record("005930", "first", now.minusSeconds(1))
        store.record("005930", "second", now.plusSeconds(1))
        val reopened = ViewerCounts(path)
        assertEquals(mapOf("005930" to 2L), reopened.counts(now.plusSeconds(1)))
        assertEquals(mapOf("005930" to 1L), reopened.counts(now.plusSeconds(604800)))
        assertEquals(emptyMap<String, Long>(), reopened.counts(now.plusSeconds(604801)))
    }
}
