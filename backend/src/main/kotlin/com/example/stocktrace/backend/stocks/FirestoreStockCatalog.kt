package com.example.stocktrace.backend.stocks

import com.google.cloud.firestore.DocumentSnapshot
import com.google.cloud.firestore.FieldMask
import com.google.cloud.firestore.Firestore
import com.google.cloud.firestore.FirestoreOptions
import com.google.cloud.firestore.Precondition

private val catalogMask = FieldMask.of("stockName", "companyName", "isin", "catalogAsOf")

internal fun publishFirestoreCatalog(snapshot: StockSnapshot) {
    val project = System.getenv("GOOGLE_CLOUD_PROJECT")?.takeIf { it.isNotBlank() }
        ?: error("종목을 게시할 GOOGLE_CLOUD_PROJECT를 설정해 주세요.")
    FirestoreOptions.newBuilder().setProjectId(project).build().service.use { db ->
        val updated = syncStockCatalog(db, snapshot)
        println("Firestore $project 종목 ${snapshot.listings.size}건 확인, ${updated}건 반영 (${snapshot.catalogDate})")
    }
}

internal fun syncStockCatalog(db: Firestore, snapshot: StockSnapshot): Int {
    val stocks = db.collection("stocks")
    val expected = snapshot.listings.associate { listing ->
        requireStockCode(listing.stockCode) to mapOf(
            "stockName" to listing.stockName, "companyName" to listing.companyName,
            "isin" to listing.isin, "catalogAsOf" to snapshot.catalogDate
        )
    }
    require(expected.isNotEmpty() && expected.size == snapshot.listings.size)
    var written = 0
    for (codes in expected.keys.chunked(250)) {
        val references = codes.map(stocks::document).toTypedArray()
        fun read(): List<DocumentSnapshot> = db.getAll(references, catalogMask).get().also { documents ->
            check(documents.map { it.id }.toSet() == codes.toSet()) { "Firestore 종목 응답 누락" }
        }
        val batch = db.batch()
        var changes = 0
        for (doc in read()) {
            val fields = expected.getValue(doc.id)
            if (!doc.exists()) {
                batch.create(doc.reference, fields)
            } else {
                check((doc.getString("catalogAsOf") ?: "") <= snapshot.catalogDate) {
                    "Firestore에 더 최신 종목이 있습니다: ${doc.id}"
                }
                if (doc.data == fields) continue
                batch.update(doc.reference, fields, Precondition.updatedAt(requireNotNull(doc.updateTime)))
            }
            changes++
        }
        if (changes > 0) {
            batch.commit().get()
            check(read().all { it.data == expected.getValue(it.id) }) { "Firestore 종목 대조 실패" }
            written += changes
        }
    }
    return written
}
