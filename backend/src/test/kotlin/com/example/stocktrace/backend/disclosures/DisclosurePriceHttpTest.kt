package com.example.stocktrace.backend.disclosures

import com.example.stocktrace.backend.createServer
import com.example.stocktrace.backend.stocks.StockStore
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.net.URI
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DisclosurePriceHttpTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun joinsTheLatestCloseByIsinAndKeepsTheReportWhenStockDataBreaks() {
        val root = directory.root.toPath()
        val receipt = "20261127000001"
        val xml = """<DOCUMENT><BODY><TE ACODE="CRP_CD">471800</TE><TE ACODE="CRP_NM">예시</TE>
            <TE ACODE="AFR_UN_CNT">15</TE><TABLE-GROUP ACLASS="RPT_RSN"><TR>
            <TU AUNIT="RPT_RSN">장내매도(-)</TU><TU AUNIT="MDF_DM" AUNITVALUE="20261125"/>
            <TU AUNIT="STR_KND">보통주</TU><TE ACODE="ACI_AMT2">120</TE></TR></TABLE-GROUP></BODY></DOCUMENT>"""
        ZipOutputStream(Files.newOutputStream(root.resolve("$receipt.zip"))).use {
            it.putNextEntry(ZipEntry("$receipt.xml"))
            it.write(xml.toByteArray())
            it.closeEntry()
        }
        val path = root.resolve("stocks.json")
        fun stock(isin: String) = """{"version":"demo","catalogDate":"2026-11-26",
            "listings":[{"stockCode":"471800","stockName":"예시","companyName":"예시","isin":"$isin"}],
            "closes":[{"stockCode":"471800","date":"2026-11-26","priceKrw":100,"fetchedAt":"2026-11-27T00:00:00Z"},
            {"stockCode":"471800","date":"2026-11-25","priceKrw":90,"fetchedAt":"2026-11-27T00:00:00Z"}]}"""
        val latest = "20261127000002"
        fun filing(id: String, correction: Boolean) = DisclosureItem(id, "2026-11-27", "471800", "예시",
            null, null, correction, null, emptyList(), null)
        val snapshot = DisclosureSnapshot("2026-11-27", "2026-11-27", listOf(filing(latest, true)),
            latestCorrections = mapOf(receipt to latest), historicalItems = mapOf(receipt to filing(receipt, false)))
        Files.writeString(root.resolve("disclosures.json"), Gson().toJson(snapshot))
        val server = createServer(root, 0, StockStore(path))
        server.start()
        try {
            val url = URI("http://127.0.0.1:${server.address.port}/api/v1/disclosures/$receipt").toURL()
            fun get() = JsonParser.parseString(url.readText()).asJsonObject.also {
                assertEquals(latest, it["latestReceiptNo"].asString)
                assertEquals(receipt, it["receiptNo"].asString)
                assertEquals(15, it["holdings"].asJsonObject["currentShares"].asInt)
                assertEquals(1, it["transactions"].asJsonArray.size())
            }
            fun status() = get()["transactions"].asJsonArray.single().asJsonObject["priceComparison"].asJsonObject["status"].asString
            Files.writeString(path, stock("KR7471800003"))
            assertEquals("AVAILABLE", status())
            assertEquals(100, get()["comparisonQuote"].asJsonObject["priceKrw"].asInt)
            Files.writeString(path, stock("DIFFERENT-ISIN"))
            assertEquals("BASIS_UNVERIFIED", status())
            Files.writeString(path, "{")
            assertEquals("NO_QUOTE", status())
        } finally {
            server.stop(0)
        }
    }
}
