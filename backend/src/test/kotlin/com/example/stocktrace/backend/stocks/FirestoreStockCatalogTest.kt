package com.example.stocktrace.backend.stocks

import com.google.cloud.firestore.FirestoreOptions
import java.util.UUID
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class FirestoreStockCatalogTest {
    @Test fun repairsEveryBatchAndPreservesUnmanagedFieldsOnRetry() {
        val host = System.getenv("FIRESTORE_EMULATOR_HOST")
        assumeTrue("로컬 Firestore 에뮬레이터 필요", host?.startsWith("127.0.0.1:") == true)
        val project = "demo-catalog-" + UUID.randomUUID().toString().take(8)
        FirestoreOptions.newBuilder().setEmulatorHost(host).setProjectId(project).build().service.use { db ->
            val rows = (1..503).map {
                val code = it.toString().padStart(5, '0') + "A"
                Listing(code, "종목 $it", "법인 $it", "ISIN$it")
            }
            val catalog = StockSnapshot("one", "2026-11-27", rows, emptyList())
            val stocks = db.collection("stocks")
            val first = stocks.document(rows.first().stockCode)
            first.set(mapOf("other" to "keep")).get()
            val newer = stocks.document(rows[300].stockCode)
            newer.set(mapOf("catalogAsOf" to "2026-11-28")).get()
            assertThrows(IllegalStateException::class.java) { syncStockCatalog(db, catalog) }
            assertEquals(251, stocks.get().get().size())
            assertEquals("2026-11-28", newer.get().get().getString("catalogAsOf"))

            newer.delete().get()
            assertEquals(253, syncStockCatalog(db, catalog))
            assertEquals(0, syncStockCatalog(db, catalog))
            assertEquals("keep", first.get().get().getString("other"))
            first.delete().get()
            val added = Listing("0061P0", "신규 종목", "신규 법인", "NEW")
            assertEquals(2, syncStockCatalog(db, catalog.copy(listings = rows + added)))
            assertEquals((rows + added).map { it.stockCode }.toSet(), stocks.get().get().documents.map { it.id }.toSet())
        }
    }
}
