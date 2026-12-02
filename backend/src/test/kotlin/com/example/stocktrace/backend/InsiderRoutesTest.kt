package com.example.stocktrace.backend

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.example.stocktrace.backend.disclosures.*
import com.example.stocktrace.backend.stocks.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.URI
import java.net.http.*
import java.nio.file.Files
import java.util.zip.*

class InsiderRoutesTest {
    @get:Rule val folder = TemporaryFolder()
    private val dir get() = folder.root.toPath()
    private val receipt = "20261125000001"
    private val date = "2026-11-25"
    private fun item(id: String = receipt, filed: String = date, code: String = "261200") =
        DisclosureItem(id, filed, code, "예시 회사", null, null, false, null, emptyList(), null)

    private fun snapshot(items: List<DisclosureItem> = listOf(item())) {
        Files.writeString(dir.resolve("disclosures.json"), Gson().toJson(DisclosureSnapshot("2026-08-01",date,items)))
    }

    private fun archive(report: DisclosureItem = item(), kind: String = "개인(국내)", identity: String = "800101",
                        preferredBuys: List<Pair<Int,Int>> = emptyList()) {
        fun cell(code: String, value: String) = """<TE ACODE="$code">$value</TE>"""
        fun trade(reason: String, qty: Int, price: Int, security: String = "보통주") = "<TR>" + cell("RPT_RSN", reason) +
            cell("STR_KND",security) + cell("MDF_STK_CNT",qty.toString()) + cell("ACI_AMT2",price.toString()) + "</TR>"
        val trades = if (preferredBuys.isEmpty()) {
            trade("장내매수",2000,2365) + trade("수증",3,10) + trade("장내매수",1200,2480) + trade("장내매도",-10,2500)
        } else preferredBuys.joinToString("") { (qty,price) -> trade("장내매수",qty,price,"우선주") }
        val xml = "<DOCUMENT><BODY>" + cell("CRP_CD",report.stockCode) + cell("CRP_NM",report.companyName) +
            cell("IFR_TP",kind) + cell("STF_RYN","등기임원") + cell("IFR_NM","테스트") + cell("IFR_ID2",identity) +
            """<TABLE-GROUP ACLASS="RPT_RSN">""" + trades + "</TABLE-GROUP></BODY></DOCUMENT>"
        ZipOutputStream(Files.newOutputStream(dir.resolve("${report.receiptNo}.zip"))).use {
            it.putNextEntry(ZipEntry("${report.receiptNo}.xml"))
            it.write(xml.toByteArray())
        }
    }

    private fun publishCatalog(version: String, price: Long) {
        val path = dir.resolve("catalog.json")
        val listings = listOf("261200","000001").map { Listing(it,"예시","예시 회사","KR" + it) }
        val closes = listings.map { DailyClose(it.stockCode,date,price,null,null,null,date + "T08:00:00Z") }
        Files.writeString(path,Gson().toJson(StockSnapshot(version,date,listings,closes)))
    }

    private fun checkApi(catalogConnected: Boolean = true, block: ((String, Int) -> JsonObject) -> Unit) {
        if (catalogConnected) publishCatalog("fixture",9200)
        val server = createServer(dir,0,StockStore(dir.resolve("catalog.json")))
        server.start()
        try {
            val client = HttpClient.newHttpClient()
            block { suffix, expected ->
                val route = if (suffix.startsWith("/disclosures")) suffix else "/insider-trades$suffix"
                val url = "http://127.0.0.1:${server.address.port}/api/v1$route"
                val response = client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString())
                assertEquals(response.body(), expected, response.statusCode())
                JsonParser.parseString(response.body()).asJsonObject
            }
        } finally { server.stop(0) }
    }

    @Test fun rankingReconcilesWithEveryContributingOriginalRow() {
        snapshot()
        archive()
        checkApi { get ->
            val rank = get("/rankings?to=$date",200)["items"].asJsonArray.single().asJsonObject
            val quote = rank["stock"].asJsonObject.getAsJsonObject("quote")
            assertNotNull("종목 저장소의 시세 요약 누락",quote)
            assertEquals(date,quote["tradingDate"].asString)
            assertEquals(9200,quote["priceKrw"].asInt)
            assertEquals(7706000,rank["amountKrw"].asInt)
            assertEquals(1,rank["executiveCount"].asInt)
            val query = "?to=$date&stockCode=261200&scope=RANKED_EXECUTIVES&tradeType=BUY&days=30&limit=1"
            val first = get(query,200)
            val continuation = query + "&cursor=" + first["nextCursor"].asString
            val second = get(continuation,200)
            assertEquals(second,get(continuation,200))
            assertEquals("INVALID_ARGUMENT",get(continuation.replace("tradeType=BUY","tradeType=SELL"),400)["code"].asString)
            val rows = listOf(first, second).map { it["items"].asJsonArray.single().asJsonObject }
            assertEquals(listOf(1,3),rows.map { it["rowNo"].asInt })
            assertEquals(rank["amountKrw"].asInt,rows.sumOf { it["amountKrw"].asInt })
            assertTrue(second["nextCursor"].isJsonNull)
            assertEquals("OTHER",get("?to=$date",200)["items"].asJsonArray[1].asJsonObject["tradeType"].asString)
            assertEquals(25000,get("/rankings?side=SELL&to=$date",200)["items"].asJsonArray.single().asJsonObject["amountKrw"].asInt)
        }
    }

    @Test fun unavailableRangeAndInvalidRequestsAreDistinctFromEmpty() {
        snapshot()
        checkApi { get ->
            assertEquals("SERVICE_UNAVAILABLE",get("/rankings?to=$date",503)["code"].asString)
            assertEquals("SERVICE_UNAVAILABLE",get("?to=$date",503)["code"].asString)
            assertEquals("INVALID_ARGUMENT",get("?scope=RANKED_EXECUTIVES",400)["code"].asString)
            assertEquals("INVALID_ARGUMENT",get("/rankings?limit=51",400)["code"].asString)
            assertEquals("CURSOR_EXPIRED",get("?cursor=00000000-0000-4000-8000-000000000000",410)["code"].asString)
            assertEquals("INVALID_ARGUMENT",get("?to=2099-01-01",400)["code"].asString)
            assertEquals(0,get("/rankings?to=2026-11-24",200)["items"].asJsonArray.size())
        }
    }

    @Test fun latestCompletePeriodSkipsIncompleteFilingDaysAndKeepsStrictDates() {
        val verified = item("20261120000001","2026-11-20")
        snapshot(listOf(verified, item("20261124000001","2026-11-24"), item()))
        archive(verified)
        checkApi { get ->
            for (side in listOf("BUY", "SELL")) {
                val result = get("/rankings?period=LATEST_COMPLETE&side=$side",200)
                assertEquals("2026-10-25",result["period"].asJsonObject["from"].asString)
                assertEquals("2026-11-23",result["period"].asJsonObject["to"].asString)
                assertEquals(1,result["items"].asJsonArray.size())
            }
            get("/rankings?to=$date",503)
            get("/rankings?period=LATEST_COMPLETE&to=$date",400)
        }
    }

    @Test fun incompleteArchiveDoesNotInventAThirtyDayWindow() {
        Files.writeString(dir.resolve("disclosures.json"),Gson().toJson(DisclosureSnapshot(date,date,emptyList())))
        checkApi { get -> get("/rankings?period=LATEST_COMPLETE",503) }
    }

    @Test fun trackingFindsCompletePeriodAcrossAllIssuersAndPinsBothKindsOfPages() {
        val first = item("20261120000001", "2026-11-20").copy(holdingDeltaShares = 100)
        val second = item("20261121000001", "2026-11-21").copy(holdingDeltaShares = -9)
        val missing = item("20261124000009", "2026-11-24", "000001")
        Files.writeString(dir.resolve("disclosures.json"), Gson().toJson(DisclosureSnapshot("2026-10-01", date,
            listOf(first, second, missing))))
        archive(first)
        archive(second)
        checkApi(catalogConnected = false) { get ->
            for (days in listOf(7,30)) {
                val args = "days=$days&period=LATEST_COMPLETE&limit=1"
                val reports = get("/disclosures?$args",200)
                val end = "2026-11-23"
                val window = reports.getAsJsonObject("period")
                assertEquals(end, window["to"].asString)
                assertEquals(java.time.LocalDate.parse(end).minusDays(days - 1L).toString(), window["from"].asString)
                assertEquals(2,reports.getAsJsonObject("counts")["total"].asInt)
                val cursor = reports["nextCursor"].asString
                assertEquals(first.receiptNo,get("/disclosures?$args&cursor=$cursor",200)["items"].asJsonArray.single().asJsonObject["receiptNo"].asString)
                get("/disclosures?days=$days&to=$end&limit=1&cursor=$cursor",400)
                val buys = get("?$args&stockCode=261200&tradeType=BUY",200)
                assertEquals(window,buys["period"])
                val next = get("?$args&stockCode=261200&tradeType=BUY&cursor=" + buys["nextCursor"].asString,200)
                assertEquals(window,next["period"])
                assertEquals(3,next["items"].asJsonArray.single().asJsonObject["rowNo"].asInt)
                val filtered = get("/disclosures?days=$days&direction=DECREASE&to=$end",200)
                assertEquals(window,filtered["period"])
                assertEquals(second.receiptNo,filtered["items"].asJsonArray.single().asJsonObject["receiptNo"].asString)
            }
            for (prefix in listOf("?", "/disclosures?")) {
                get(prefix + "days=90&period=LATEST_COMPLETE",503)
                get(prefix + "days=7&period=LATEST_COMPLETE&to=$date",400)
                get(prefix + "days=7&period=UNKNOWN",400)
            }
            get("/disclosures?to=$date",400)
            get("/disclosures?days=7&to=2026-02-30",400)
            get("/disclosures?days=7&to=2099-01-01",400)
            assertEquals(0,get("/disclosures?days=7&to=2026-10-20",200).getAsJsonObject("counts")["total"].asInt)
        }
    }

    @Test fun coverageIncludesVerifiedDaysWithNoFilings() {
        Files.writeString(dir.resolve("disclosures.json"), Gson().toJson(DisclosureSnapshot("2026-11-19",date,emptyList())))
        checkApi(catalogConnected = false) { get ->
            val counts = get("/disclosures?days=7&period=LATEST_COMPLETE",200)
            assertEquals(date,counts.getAsJsonObject("period")["to"].asString)
            assertEquals(0,counts.getAsJsonObject("counts")["total"].asInt)
            assertEquals(0,get("?days=7&period=LATEST_COMPLETE",200)["items"].asJsonArray.size())
            get("/disclosures?days=30&period=LATEST_COMPLETE",503)
        }
    }

    @Test fun countsPeopleAcrossFilingsAndRanksTiesByCodeWithinInclusivePeriod() {
        val reports = listOf(item(), item("20261027000001","2026-10-27"),
            item("20261026000001","2026-10-26"), item("20261125000002",date,"000001"),
            item("20261125000003",date,"000001"), item("20261125000004"), item("20261125000005"))
        snapshot(reports)
        reports.take(5).forEach { archive(it) }
        archive(reports[5],kind="국내법인")
        archive(reports[6],identity="-")
        checkApi { get ->
            val ranks = get("/rankings?to=$date",200)["items"].asJsonArray
            assertEquals(listOf("000001","261200"), ranks.map { it.asJsonObject["stock"].asJsonObject["stockCode"].asString })
            for (row in ranks) {
                assertEquals(15412000,row.asJsonObject["amountKrw"].asInt)
                assertEquals(1,row.asJsonObject["executiveCount"].asInt)
            }
        }
    }

    @Test fun unconnectedCatalogDisablesOnlyRanking() {
        snapshot()
        archive()
        checkApi(catalogConnected = false) { get ->
            assertEquals("SERVICE_UNAVAILABLE",get("/rankings?to=$date",503)["code"].asString)
            assertEquals(4,get("?to=$date",200)["items"].asJsonArray.size())
        }
    }

    @Test fun cursorKeepsOriginalQuoteWhenNewCatalogIsPublished() {
        val reports = listOf(item(),item("20261125000002",date,"000001"))
        snapshot(reports)
        reports.forEach { archive(it) }
        checkApi { get ->
            val path = "/rankings?to=$date&limit=1"
            fun price(page: JsonObject) = page["items"].asJsonArray.single().asJsonObject["stock"]
                .asJsonObject["quote"].asJsonObject["priceKrw"].asLong
            val cursor = get(path,200)["nextCursor"].asString
            publishCatalog("next-version",19200)
            assertEquals(19200L,price(get(path,200)))
            assertEquals(9200L,price(get("$path&cursor=$cursor",200)))
        }
    }

    @Test fun preferredBuysWithoutIssueIdentityRemainVisibleAndDoNotEnterCommonStockRankings() {
        // Actual D002 quantities and prices. These five filings identify the class only as 우선주.
        val filings = mapOf(
            item("20260903000010","2026-09-03","006340") to listOf(20400 to 9764, 30000 to 9861),
            item("20260911000303","2026-09-11","006340") to listOf(10000 to 9954, 20000 to 10018, 8201 to 9980),
            item("20260917000002","2026-09-17","006340") to listOf(11399 to 9800),
            item("20260922000009","2026-09-22","006340") to listOf(24834 to 9736),
            item("20260921000336","2026-09-21","005380") to listOf(2 to 181000, 10 to 181500, 1 to 181900,
                5 to 182000, 1 to 182400, 1 to 182800, 3 to 183000, 2 to 183100, 1 to 183400, 2 to 184000, 7 to 185000),
        )
        snapshot(filings.keys.toList())
        filings.forEach { (report,buys) -> archive(report,preferredBuys = buys) }
        checkApi { get ->
            val query = "?to=2026-09-29"
            val buys = get("$query&tradeType=BUY",200)["items"].asJsonArray.map { it.asJsonObject }
            assertEquals(18,buys.size)
            assertTrue(buys.all { it["stockCode"].isJsonNull })
            val (hyundai, daewon) = buys.partition { it["receiptNo"].asString == "20260921000336" }
            assertEquals(11,hyundai.size)
            assertEquals(6395700L,hyundai.sumOf { it["amountKrw"].asLong })
            assertEquals(1230255604L,daewon.sumOf { it["amountKrw"].asLong })
            assertEquals(0,get("/rankings$query&side=BUY",200)["items"].asJsonArray.size())
            assertEquals(0,get("$query&tradeType=SELL",200)["items"].asJsonArray.size())
        }
    }

    @Test fun missingArchiveDirectoryReturnsRetryableJson() {
        snapshot()
        checkApi { get ->
            Files.move(dir, dir.resolveSibling(dir.fileName.toString() + "-moved")).also { moved ->
                try {
                    assertEquals("SERVICE_UNAVAILABLE",get("?to=$date",503)["code"].asString)
                } finally { Files.move(moved,dir) }
            }
        }
    }
}
