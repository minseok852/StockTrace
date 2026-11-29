package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.stocks.Listing
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.time.LocalDate

class IssuerDisclosureTest {
    private val today = LocalDate.parse("2026-11-26")
    @get:Rule val temporary = TemporaryFolder()

    @Test fun collectionPublishesVerifiedShareClassEvenWithoutFilings() {
        val directory = temporary.root.toPath()
        val listings = listOf(Listing("005930", "A", "A", "KR7005930003", "1301110006246"),
            Listing("005935", "B", "A", "KR7005931001", "1301110006246"))
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use {
            it.putNextEntry(ZipEntry("CORPCODE.xml"))
            it.write("<result><list><stock_code>005930</stock_code><corp_code>00126380</corp_code></list></result>".toByteArray())
        }
        collectDisclosures(directory, today, listings) { endpoint, _ ->
            when (endpoint) {
                "corpCode.xml" -> buffer.toByteArray()
                "list.json" -> """{"status":"013"}""".toByteArray()
                else -> error(endpoint)
            }
        }
        val published = requireNotNull(readSnapshot(directory))
        assertEquals(mapOf("005930" to "00126380", "005935" to "00126380"), published.issuers)
        val index = DisclosureList()
        index.publish(published)
        assertEquals(0, index.page(mapOf("stockCode" to "005935"), today).counts.total)
    }

    @Test fun onlyOneDartIssuerForAValidSharedRegistrationCanLinkAnotherListing() {
        fun listing(code: String, number: String?) = Listing(code, "같은 이름", "같은 법인명", "ISIN$code", number)
        val valid = "1301110006246"
        val direct = mapOf("005930" to "00126380", "333333" to "33333333")
        val stocks = listOf(listing("005930", valid), listing("005935", valid), listing("005936", null),
            listing("005937", "0000000000000"), listing("333333", "0000000000000"))
        assertEquals(direct + ("005935" to "00126380"), resolveDisclosureIssuers(direct, stocks))
        assertEquals(direct, resolveDisclosureIssuers(direct, stocks.filterNot { it.stockCode == "333333" } + listing("333333", valid)))
    }

    @Test fun earlierPublishedFilesWithoutRegistrationOrIssuerMapRemainReadable() {
        val gson = Gson()
        val oldListing = gson.fromJson("""{"stockCode":"005935","stockName":"우","companyName":"회사","isin":"KR7005931001"}""", Listing::class.java)
        assertEquals(emptyMap<String,String>(), resolveDisclosureIssuers(emptyMap(), listOf(oldListing)))
        val old = gson.fromJson("""{"from":"2026-11-26","to":"2026-11-26","items":[]}""", DisclosureSnapshot::class.java)
        val index = DisclosureList()
        index.publish(old)
        assertEquals(0, index.page(emptyMap(), today).counts.total)
        assertThrows(CoverageUnavailable::class.java) { index.page(mapOf("stockCode" to "005935"), today) }
    }

    @Test fun shareClassesReadOneIssuerSelectionAndCursor() {
        val issuers = mapOf("005930" to "00126380", "005935" to "00126380", "111111" to "11111111", "222222" to "22222222")
        fun row(n: Int, code: String) = DisclosureItem("2026112600000$n", today.toString(), code,
            "회사", null, null, false, n.toLong(), emptyList(), null)
        val rows = listOf(row(1,"005930"), row(2,"005930"), row(3,"111111"))
        val index = DisclosureList()
        index.publish(DisclosureSnapshot(today.toString(), today.toString(), rows, issuers))
        fun page(code: String) = index.page(mapOf("stockCode" to code, "limit" to "1"), today)
        assertEquals(page("005930"), page("005935"))
        val continuation = mapOf("cursor" to page("005930").nextCursor!!, "limit" to "1")
        assertEquals(listOf(rows[0]), index.page(continuation + ("stockCode" to "005935"), today).items)
        assertThrows(IllegalArgumentException::class.java) { index.page(continuation + ("stockCode" to "111111"), today) }
        assertEquals(2, page("005935").counts.total)
        assertEquals(1, page("111111").counts.total)
        assertEquals(0, page("222222").counts.total)
        assertEquals(3, index.page(emptyMap(), today).counts.total)
        assertThrows(CoverageUnavailable::class.java) { page("999999") }
    }
}
