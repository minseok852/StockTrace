package com.example.stocktrace.backend.assembly

import com.example.stocktrace.backend.serve
import com.example.stocktrace.backend.disclosures.DartArchiveRepository
import com.example.stocktrace.backend.disclosures.DisclosureList
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.*
import java.nio.file.Path
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class AssemblyTest {
    @Test fun reportedChangeStaysOnItsCurrentDisclosureRowAndDoesNotSupplyPriorShares() {
        val path = java.nio.file.Files.createTempFile("reported-change", ".json")
        val api = configuredAssemblyApi(path.toString())
        server.createContext("/api/v1/assembly/members") { exchange -> exchange.use(api::serve) }
        fun row(code: String, name: String, qty: Long, delta: String? = null): String {
            val extra = delta?.let { ""","reportedDeltaSharesExact":"$it"""" }.orEmpty()
            return """{"position":{"code":$code,"name":"$name","owner":"self","relationship":"SELF"},"quantity":$qty$extra}"""
        }
        val code = """"000001""""
        fun year(y: Int, rows: List<String>) =
            """{"year":$y,"referenceDate":"${y-1}-12-31","mode":"EXAMPLE","members":[{"id":"qa","name":"가상","party":null,"url":null,"holdings":[${rows.joinToString()}]}]}"""
        val prior = year(2025,listOf(row(code,"국내",8),row("null","해외",2,"1")))
        fun publish(rows: List<String>) = java.nio.file.Files.writeString(path,
            """{"stocks":{"000001":"국내"},"years":[$prior,${year(2026,rows)}]}""")
        fun read() = get("members/qa/holdings?year=2026")
        try {
            val current = listOf(row("null","해외",0,"-4.167491"),row(code,"국내",4,"-2"),
                row("null","명시 영",3,"0"),row("null","기존",1))
            publish(current)
            val result = read()
            val items = result["items"].asJsonArray.map { it.asJsonObject }
            val foreign = items.single { it["stockName"].asString == "해외" && it["reportPresence"].asString == "CURRENT" }
            assertEquals("-4.167491", foreign["reportedDeltaSharesExact"]?.asString)
            assertTrue(foreign["previousShares"].isJsonNull && foreign["deltaSharesExact"].isJsonNull)
            val domestic = items.single { it["stockName"].asString == "국내" }
            assertEquals(-4L, domestic["deltaShares"].asLong)
            assertEquals("-2", domestic["reportedDeltaSharesExact"].asString)
            assertTrue(items.last()["reportedDeltaSharesExact"].isJsonNull)
            val stocks = result["portfolio"].asJsonObject["filters"].asJsonObject["ALL"].asJsonObject["stocks"].asJsonArray
            fun ownerDelta(name: String) = stocks.single { it.asJsonObject["stockName"].asString == name }
                .asJsonObject["owners"].asJsonArray.single().asJsonObject["reportedDeltaSharesExact"]
            assertEquals("-4.167491", ownerDelta("해외").asString)
            assertEquals("0", ownerDelta("명시 영").asString)
            assertTrue(ownerDelta("기존").isJsonNull)
            publish(listOf(row(code,"국내",3,"1"),row(code,"국내",1,"-2")))
            val merged = read()
            assertTrue(merged["items"].asJsonArray.first().asJsonObject["reportedDeltaSharesExact"].isJsonNull)
            val firstStock = merged["portfolio"].asJsonObject["filters"].asJsonObject["ALL"].asJsonObject["stocks"].asJsonArray.first()
            assertTrue(firstStock.asJsonObject["owners"].asJsonArray.single().asJsonObject["reportedDeltaSharesExact"].isJsonNull)
            publish(listOf(row(code,"국내",3,"1E4")))
            assertEquals("SERVICE_UNAVAILABLE",get("members/qa/holdings?year=2026",503)["code"].asString)
        } finally { java.nio.file.Files.deleteIfExists(path) }
    }
    @Test fun portfolioUsesOnlyAnnualClosesAndCurrentRowsAcrossOwnerFilters() {
        val path = java.nio.file.Files.createTempFile("portfolio", ".json")
        val api = configuredAssemblyApi(path.toString())
        server.createContext("/api/v1/assembly/members") { exchange -> exchange.use(api::serve) }
        fun row(code: String, relationship: String, shares: String, extra: String = "") =
            """{"position":{"code":"$code","name":"$code","owner":"$relationship","relationship":"$relationship"},"quantity":$shares$extra}"""
        val codes = (1..8).map { it.toString().padStart(6, '0') }
        val stocks = codes.joinToString { """"$it":"$it"""" }
        val prices = codes.take(7).joinToString { """"$it":100""" }
        val rows = codes.mapIndexed { i, code -> row(code,"SELF",(8-i).toString()) } +
            row(codes[0],"SPOUSE","null",""","quantityExact":"0.25"""") +
            row(codes[5],"FAMILY","3",""","familyRole":"CHILD"""") +
            row(codes[3],"FAMILY","4",""","familyRole":"OTHER_FAMILY"""") +
            row(codes[6],"SELF","null") + row(codes[2],"SPOUSE","0")
        val snapshot = """{"stocks":{$stocks},"years":[{"year":2026,"mode":"EXAMPLE","referenceDate":"2025-12-31",
            "closingSession":{"date":"2025-12-30","currency":"KRW","prices":{$prices}},
            "members":[{"id":"one","name":"가상","party":null,"url":null,"holdings":[${rows.joinToString()}]}]}]}"""
        fun filter(key: String) = get("members/one/holdings?year=2026").getAsJsonObject("portfolio")
            .getAsJsonObject("filters").getAsJsonObject(key)
        try {
            java.nio.file.Files.writeString(path, snapshot)
            val all = filter("ALL")
            assertEquals("PARTIAL", all["coverage"].asString)
            assertEquals(2, all["excludedRowCount"].asInt)
            assertEquals("4225", all["totalValueKrw"].asString)
            assertEquals(8, all["stocks"].asJsonArray.size())
            val family = filter("FAMILY")
            assertEquals("325", family["totalValueKrw"].asString)
            assertEquals("COMPLETE", family["coverage"].asString)
            val familyStocks = family["stocks"].asJsonArray.map { it.asJsonObject }
            assertEquals("0", familyStocks.single { it["stockCode"].asString == codes[2] }["quantity"].asString)
            assertEquals(2, family["slices"].asJsonArray.size())
            assertEquals(codes[5], familyStocks.first()["stockCode"].asString)
            assertEquals(codes[5], family["slices"].asJsonArray.first().asJsonObject["stockCode"].asString)
            assertEquals("3500", filter("SELF")["totalValueKrw"].asString)
            val slots = all["stocks"].asJsonArray.map { it.asJsonObject }.associate { it["stockCode"].asString to it["slot"].asInt }
            assertEquals(codes[3], slots.keys.single { slots[it] == 1 })
            assertEquals(codes[2], slots.keys.single { slots[it] == 4 }) // tied with code 000006
            assertEquals(0, slots[codes[4]])
            assertEquals(0, all["slices"].asJsonArray.last().asJsonObject["slot"].asInt)
            familyStocks.forEach { assertEquals(slots[it["stockCode"].asString], it["slot"].asInt) }
            val mixed = all["stocks"].asJsonArray.map { it.asJsonObject }.single { it["stockCode"].asString == codes[6] }
            assertTrue(mixed["quantity"].isJsonNull)
            assertEquals("200", mixed["valueKrw"].asString) // verified subset
            val absent = snapshot.replace("""{"date":"2025-12-30","currency":"KRW","prices":{$prices}}""","null")
            java.nio.file.Files.writeString(path, absent)
            assertEquals("UNAVAILABLE", filter("ALL")["coverage"].asString)
            assertTrue(filter("ALL")["totalValueKrw"].isJsonNull)
            java.nio.file.Files.writeString(path, snapshot.replace("2025-12-30","2026-12-01"))
            assertEquals("SERVICE_UNAVAILABLE", get("members/one/holdings?year=2026",503)["code"].asString)
        } finally { java.nio.file.Files.deleteIfExists(path) }
    }
    @Test fun confirmedZeroStocksMoveLastWithinEachOwnerFilterOnly() {
        fun row(code: String, whole: Long?, role: String = "SELF", exact: String? = null) =
            Holding(Position(code, code, role, role), whole, exact)
        val rows = listOf(
            row("A", 0), row("B", 0), row("B", 2, "SPOUSE"),
            row("C", 0), row("C", null, "SPOUSE"), // known subtotal 0, other owner unknown
            row("D", null, exact = "0.005"), row("E", null), row("F", 0),
            row("G", null, exact = "0.001"), row("H", 7), row("I", 0), row("I", null, "SPOUSE", "0.00"))
        val session = ClosingSession("2025-12-30", "KRW", listOf("A","B","C","G","I").associateWith { 100L })
        val filters = com.google.gson.Gson().toJsonTree(portfolio(rows, session)).asJsonObject["filters"].asJsonObject
        fun codes(filter: String, field: String) = filters[filter].asJsonObject[field].asJsonArray
            .map { it.asJsonObject["stockCode"].asString }
        assertEquals(listOf("B","G","C","D","E","H","A","I","F"), codes("ALL","stocks"))
        assertEquals(listOf("G","D","E","H","A","B","C","I","F"), codes("SELF","stocks"))
        assertEquals(listOf("B","C","I"), codes("FAMILY","stocks"))
        assertEquals(listOf("B","G"), codes("ALL","slices"))
        assertEquals(listOf("G"), codes("SELF","slices"))
        assertEquals("200.1", filters["ALL"].asJsonObject["totalValueKrw"].asString)
    }

    @Test fun portfolioPreservesUnresolvedStocksUnknownFamilyAndEmptyResults() {
        val self = Position("005930", "가상", "self", "SELF")
        val unknownFamily = self.copy(relationship = "FAMILY", owner = "relative")
        val unmapped = self.copy(code = null)
        val rows = listOf(Holding(self, 0), Holding(unknownFamily, null, "0.0123456789"),
            Holding(unmapped, 1), Holding(unmapped, 3))
        fun filters(rows: List<Holding>, currency: String) = com.google.gson.GsonBuilder().serializeNulls().create()
            .toJsonTree(portfolio(rows, ClosingSession("2025-12-30",currency,mapOf("005930" to 1000))))
            .asJsonObject["filters"].asJsonObject
        val groups = filters(rows,"KRW")
        val all = groups["ALL"].asJsonObject
        assertEquals("12.3456789", all["totalValueKrw"].asString)
        assertEquals(3, all["stocks"].asJsonArray.size())
        assertEquals(3, all["stocks"].asJsonArray.map { it.asJsonObject["stockKey"].asString }.distinct().size)
        assertEquals(2, all["excludedRowCount"].asInt)
        assertTrue(groups["FAMILY"].asJsonObject["totalValueKrw"].isJsonNull)
        assertEquals(1, groups["FAMILY"].asJsonObject["excludedRowCount"].asInt)
        val none = filters(listOf(Holding(self,0)),"KRW")["ALL"].asJsonObject
        assertEquals("0", none["totalValueKrw"].asString)
        assertEquals(0, none["slices"].asJsonArray.size())
        assertTrue(filters(rows,"USD")["ALL"].asJsonObject["totalValueKrw"].isJsonNull)
        assertEquals("0", filters(emptyList(),"KRW")["ALL"].asJsonObject["totalValueKrw"].asString)
        val report = assemblyExamples.years.first()
        assertNull(assemblyExamples.detail(report, report.members.single { it.holdings == null })["portfolio"])
    }

    @Test fun exactFractionKeepsOriginalPrecisionAndLegacyWholeShares() {
        val path = java.nio.file.Files.createTempFile("fraction", ".json")
        val api = configuredAssemblyApi(path.toString())
        server.createContext("/api/v1/assembly/members") { exchange -> exchange.use(api::serve) }
        fun holding(code: String, qty: String, extra: String = "") =
            """{"position":{"name":"표본","code":$code,"owner":"self","relationship":"SELF"},"quantity":$qty$extra}"""
        val half = holding("\"005930\"", "null", ""","quantityExact":"10.709951"""")
        val whole = holding("\"005930\"", "2")
        val unknown = holding("null", "null")
        val zero = holding("null", "0")
        fun write(rows: List<String>) = java.nio.file.Files.writeString(path,
            """{"stocks":{"005930":"표본"},"years":[{"year":2026,"referenceDate":"2025-12-31","mode":"OFFICIAL",
                "members":[{"id":"qa","name":"가상","party":"other","url":"https://example.test","holdings":[${rows.joinToString(",")}]}]}]}""")
        fun read() = get("members/qa/holdings?year=2026")["items"].asJsonArray.map { it.asJsonObject }
        try {
            write(listOf(half, unknown, zero))
            val rows = read()
            assertEquals("10.709951", rows.first()["sharesExact"]?.asString)
            assertTrue(rows.first()["shares"].isJsonNull && rows.first()["deltaShares"].isJsonNull)
            assertTrue(rows[1]["sharesExact"].isJsonNull && rows[1]["shares"].isJsonNull)
            assertTrue(rows[2]["sharesExact"].isJsonNull && rows[2]["shares"].asLong == 0L)
            write(listOf(half, whole))
            assertEquals("12.709951", read().single()["sharesExact"].asString)
            write(listOf(half, holding("\"005930\"", "null")))
            assertTrue(read().single()["sharesExact"].isJsonNull)
        } finally { java.nio.file.Files.deleteIfExists(path) }
    }
    @Test fun officialDeclarationCanBeReadWithoutImportingHoldings() {
        val path = java.nio.file.Files.createTempFile("declaration-source", ".json")
        val api = configuredAssemblyApi(path.toString())
        server.createContext("/api/v1/assembly/members") { exchange -> exchange.use(api::serve) }
        val base = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3"
        val source = base + "#page=19"
        val member = """{"id":"one","name":"가상","party":"other","holdings":null,"url":null}"""
        fun write(row: String) = java.nio.file.Files.writeString(path,
            """{"stocks":{},"years":[{"year":2026,"referenceDate":"2025-12-31","mode":"OFFICIAL","members":[$row]}]}""")
        fun withSource(url: String) = member.dropLast(1) + ""","declarationSourceUrl":"$url"}"""
        fun detail() = get("members/one/holdings?year=2026")
        try {
            write(withSource(source))
            val result = detail()
            assertEquals(source, result["declarationSourceUrl"]?.asString)
            assertTrue(result["sourceUrl"].isJsonNull && result["items"].asJsonArray.size() == 0)
            assertEquals("UNLINKED", result["reportStatus"].asString)
            assertEquals(0, get("members?year=2026&reportStatus=LINKED")["total"].asInt)
            assertEquals(1, get("members?year=2026&reportStatus=UNLINKED")["total"].asInt)
            write(member)
            assertTrue(detail()["declarationSourceUrl"].isJsonNull)
            write(member.replace("""null,"url":null""", """[],"url":"$source"""") )
            assertEquals(source, detail()["declarationSourceUrl"].asString)
            for (bad in listOf(base, source.replace("187346", "168626"), source.replace("nanet.go.kr", "example.org"), base + "#page=0")) {
                write(withSource(bad))
                assertEquals("SERVICE_UNAVAILABLE", get("members/one/holdings?year=2026", 503)["code"].asString)
            }
        } finally { java.nio.file.Files.deleteIfExists(path) }
    }
    @Test fun invalidConfiguredPathIsAServiceError() {
        val api = configuredAssemblyApi("bad\u0000path")
        server.createContext("/api/v1/assembly/years") { exchange -> exchange.use(api::serve) }
        assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
    }
    @Test fun configuredSnapshotDisappearsRecoversAndExpiresOldCursor() {
        val directory = java.nio.file.Files.createTempDirectory("assembly-test")
        val path = directory.resolve("annual.json")
        val api = configuredAssemblyApi(path.toString())
        for (route in listOf("years", "members", "stocks", "parties")) {
            server.createContext("/api/v1/assembly/" + route) { exchange -> exchange.use(api::serve) }
        }
        try {
            assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
            val gson = com.google.gson.GsonBuilder().serializeNulls().create()
            val text = gson.toJson(mapOf("stocks" to assemblyExamples.stocks, "years" to assemblyExamples.years))
            java.nio.file.Files.writeString(path, text)
            val cursor = get("members?year=2026&limit=1")["nextCursor"].asString
            fun reformShares() = get("stocks?year=2026&partyId=reform")["items"].asJsonArray.single().asJsonObject["shares"].asLong
            fun reformCount() = get("parties?year=2026")["items"].asJsonArray.map { it.asJsonObject }
                .single { it["partyId"].asString == "reform" }["memberCount"].asInt
            assertEquals(680L, reformShares())
            assertEquals(1, reformCount())
            java.nio.file.Files.delete(path)
            assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
            java.nio.file.Files.writeString(path, "{}")
            assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
            java.nio.file.Files.writeString(path, text.replace("democratic", "reform"))
            assertEquals(2, get("years").getAsJsonArray("items").size())
            assertEquals(1920L, reformShares())
            assertEquals(2, reformCount())
            assertEquals("CURSOR_EXPIRED", get("members?year=2026&limit=1&cursor=" + cursor, 410)["code"].asString)
            java.nio.file.Files.writeString(path, """{"stocks":{},"years":[]}""")
            assertEquals("CURSOR_EXPIRED", get("members?year=2026&limit=1&cursor=" + cursor, 410)["code"].asString)
            java.nio.file.Files.writeString(path, text.replace("ex-1", "bad/id"))
            assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
        } finally {
            java.nio.file.Files.deleteIfExists(path)
            java.nio.file.Files.delete(directory)
        }
    }
    @Test fun partialHoldingKeepsConfirmedQuantityAndHolder() {
        val report = assemblyExamples.years.first()
        val row = report.members.first().holdings!!.first()
        val member = report.members.first().copy(holdings = listOf(row.copy(quantity = 100), row.copy(quantity = null)))
        val partial = report.copy(members = listOf(member))
        assertEquals(100L, partial.totals(null, "005930")["shares"])
        assertEquals(1, partial.totals(null, "005930")["holderCount"])
        assertEquals("PARTIAL", partial.coverage(null, "005930"))
        assertNull(member.positions().single().quantity)
    }

    @Test fun compareByVerifiedStockAndOwnerAcrossYears() {
        val before = assemblyExamples.years.last()
        val member = before.members.first()
        val row = member.holdings!!.first()
        val unknown = Holding(row.position.copy(code = null, name = "미확인 종목"), 10)
        val old = before.copy(members = listOf(member.copy(holdings = listOf(row, unknown))))
        val renamed = row.copy(position = row.position.copy(name = "변경된 표시명"), quantity = row.quantity!! + 20)
        val now = member.copy(holdings = listOf(renamed, unknown))
        val current = old.copy(year = old.year + 1, members = listOf(now))
        val reports = AssemblyReports(listOf(old, current), assemblyExamples.stocks)
        val items = reports.detail(current, now)["items"] as List<*>
        val rows = items.map { it as Map<*, *> }
        assertEquals(20L, rows.single { it["stockCode"] == "005930" }["deltaShares"])
        assertTrue(rows.filter { it["stockCode"] == null }.all { it["comparisonStatus"] == "UNKNOWN" })
    }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        val repo = DartArchiveRepository(Path.of("build/unused-assembly-test"))
        val index = DisclosureList()
        createContext("/") { exchange -> exchange.use { serve(it, repo, index) } }
        start()
    }
    private val client = HttpClient.newHttpClient()
    @After fun close() { server.stop(0); client.close() }

    private fun get(path: String, status: Int = 200): JsonObject {
        val uri = URI("http://127.0.0.1:" + server.address.port + "/api/v1/assembly/" + path)
        val result = client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(result.body(), status, result.statusCode())
        return JsonParser.parseString(result.body()).asJsonObject
    }

    @Test fun exampleTotalsAndYearlyAffiliation() {
        val years = get("years").getAsJsonArray("items")
        assertEquals(listOf(2026, 2025), years.map { it.asJsonObject["year"].asInt })
        assertTrue(years.all { it.asJsonObject["dataMode"].asString == "EXAMPLE" })
        val totals = get("stocks/005930/parties?year=2026")
        assertEquals(1920L, totals["shares"].asLong)
        assertEquals(2, totals["holderCount"].asInt)
        val filtered = get("stocks?year=2026&partyId=reform").getAsJsonArray("items").first().asJsonObject
        assertEquals(680L, filtered["deltaShares"].asLong)
        assertEquals(6, get("parties?year=2026").getAsJsonArray("items").size())
    }

    @Test fun detailPreservesFamilyAndUnknownAndUnlinked() {
        val rows = get("members/ex-1/holdings?year=2026").getAsJsonArray("items").map { it.asJsonObject }
        assertEquals(80L, rows.single { it["relationship"].asString == "SPOUSE" }["shares"].asLong)
        val lg = rows.single { it["stockCode"].asString == "066570" }
        assertEquals(320L, lg["previousShares"].asLong)
        assertTrue(lg["shares"].isJsonNull && lg["deltaShares"].isJsonNull)
        assertEquals("UNKNOWN", lg["comparisonStatus"].asString)
        assertEquals("CURRENT", lg["reportPresence"].asString)
        val missing = get("members/ex-3/holdings?year=2026")
        assertEquals("UNLINKED", missing["reportStatus"].asString)
        assertTrue(missing["sourceUrl"].isJsonNull && missing.getAsJsonArray("items").size() == 0)
        assertEquals("UNAVAILABLE", get("stocks?year=2026&partyId=other")["coverage"].asString)
    }

    @Test fun reportPresenceComparesSourceRowsIndependentlyOfTheirQuantity() {
        val lg = Position("066570", "LG전자", "self", "SELF")
        val before = Member("qa-member", "검증", "other", listOf(Holding(lg, 320)))
        val old = AnnualReport(2025, "2024-12-31", "EXAMPLE", listOf(before))
        fun rows(vararg current: Holding, prior: Holding = Holding(lg, 320)): List<Map<*, *>> {
            val member = before.copy(holdings = current.toList())
            val year = AnnualReport(2026, "2025-12-31", "EXAMPLE", listOf(member))
            val previous = old.copy(members = listOf(before.copy(holdings = listOf(prior))))
            val api = AssemblyReports(listOf(year, previous), assemblyExamples.stocks)
            return (api.detail(year, member)["items"] as List<*>).map { it as Map<*, *> }
        }
        val missingQuantity = rows(Holding(lg, null)).single()
        val priorOnly = rows().single()
        for (row in listOf(missingQuantity, priorOnly)) {
            assertEquals(320L, row["previousShares"])
            assertNull(row["shares"])
            assertNull(row["deltaShares"])
            assertEquals("UNKNOWN", row["comparisonStatus"])
        }
        assertEquals("CURRENT", missingQuantity["reportPresence"])
        assertEquals("PREVIOUS_ONLY", priorOnly["reportPresence"])
        val zero = rows(Holding(lg, 0)).single()
        assertEquals("CURRENT", zero["reportPresence"])
        assertEquals(-320L, zero["deltaShares"])

        val priorFraction = Holding(lg, null, "4.167491")
        val exactZero = rows(Holding(lg, 0), prior = priorFraction).single()
        assertEquals("4.167491", exactZero["previousSharesExact"])
        assertEquals("-4.167491", exactZero["deltaSharesExact"])
        assertEquals("DECREASE", exactZero["comparisonStatus"])
        assertNull(exactZero["previousShares"])
        assertNull(exactZero["deltaShares"])
        val tiny = rows(Holding(lg, null, "0.00000001"), prior = Holding(lg, 1)).single()
        assertEquals("-0.99999999", tiny["deltaSharesExact"])
        val noCurrent = rows(Holding(lg, null), prior = priorFraction).single()
        assertEquals("4.167491", noCurrent["previousSharesExact"])
        assertNull(noCurrent["deltaSharesExact"])
        assertEquals("UNKNOWN", noCurrent["comparisonStatus"])
        val differentOwner = rows(Holding(lg.copy(owner = "other"), 0), prior = priorFraction)
        assertTrue(differentOwner.all { it["deltaSharesExact"] == null })
        assertNull(zero["deltaSharesExact"])

        val unidentified = lg.copy(code = null)
        assertEquals(listOf("CURRENT", "UNKNOWN"), rows(Holding(unidentified, 30)).map { it["reportPresence"] })
        assertEquals("UNKNOWN", rows(prior = Holding(unidentified, 320)).single()["reportPresence"])
        val child = lg.copy(owner = "edition-A", relationship = "FAMILY")
        val otherKey = child.copy(owner = "edition-B")
        val uncertainOwner = rows(Holding(otherKey, 300), prior = Holding(child, 320))
        assertEquals(listOf("CURRENT", "UNKNOWN"), uncertainOwner.map { it["reportPresence"] })
        assertTrue(uncertainOwner.all { it["deltaShares"] == null })
    }

    @Test fun stockFilteredRosterReturnsConfirmedSelfSharesAcrossPages() {
        val report = assemblyExamples.years.first()
        val original = report.members.first()
        val sameStock = original.holdings!!.first().position
        val extra = Member("extra", "라예시", "democratic", listOf(Holding(sameStock, 9), Holding(sameStock, null)))
        val familyOnly = Member("relative", "마예시", "democratic",
            listOf(Holding(sameStock.copy(owner = "spouse", relationship = "SPOUSE"), 123), Holding(sameStock, 0)))
        val data = AssemblyReports(listOf(report.copy(members = report.members + extra + familyOnly)), assemblyExamples.stocks)
        val fixture = AssemblyApi { data }
        server.createContext("/api/v1/assembly/members") { exchange -> exchange.use(fixture::serve) }
        val query = "members?year=2026&partyId=democratic&stockCode=005930&limit=1"
        val first = get(query)
        assertEquals("PARTIAL", first["coverage"]?.asString)
        assertEquals("2025-12-31", first["referenceDate"].asString)
        assertEquals(2, first["total"].asInt)
        val one = first["items"].asJsonArray.single().asJsonObject
        assertEquals(original.id, one["memberId"].asString)
        assertEquals(1240L, one["shares"].asLong)
        val cursor = first["nextCursor"].asString
        val next = get("$query&cursor=$cursor")
        assertTrue(next["nextCursor"].isJsonNull)
        assertEquals(9L, next["items"].asJsonArray.single().asJsonObject["shares"].asLong)
        get(query.replace("democratic", "reform") + "&cursor=$cursor", 400)
        get(query.replace("005930", "066570") + "&cursor=$cursor", 400)
        val basic = get("members?partyId=democratic&year=2026")
        assertFalse(basic.has("coverage"))
        assertTrue(basic["items"].asJsonArray.none { it.asJsonObject.has("shares") })
        for ((party, coverage) in listOf("progressive" to "COMPLETE", "other" to "UNAVAILABLE")) {
            val empty = get(query.replace("democratic", party))
            assertEquals(coverage, empty["coverage"].asString)
            assertEquals(0, empty["total"].asInt)
        }
    }

    @Test fun pagingFiltersAndErrors() {
        val first = get("members?year=2026&limit=1")
        val cursor = first["nextCursor"].asString
        val next = get("members?year=2026&limit=1&cursor=" + cursor)
        assertNotEquals(first["items"], next["items"])
        assertEquals("INVALID_ARGUMENT", get("members?year=2025&limit=1&cursor=" + cursor, 400)["code"].asString)
        assertEquals(0, get("members?year=2026&reportStatus=UNLINKED&stockCode=005930")["total"].asInt)
        assertEquals("INVALID_ARGUMENT", get("members", 400)["code"].asString)
        assertEquals("NOT_FOUND", get("members?year=1999", 404)["code"].asString)
        assertEquals("NOT_FOUND", get("stocks/999999/parties?year=2026", 404)["code"].asString)
    }

    @Test fun verifiedEmptyAndMissingDataDiffer() {
        val parties = get("parties?year=2026").getAsJsonArray("items").map { it.asJsonObject }
        val missing = parties.single { it["partyId"].asString == "other" }
        assertEquals(1, missing["memberCount"].asInt)
        assertTrue(missing["stockCount"].isJsonNull)
        val empty = parties.single { it["partyId"].asString == "progressive" }
        assertEquals("COMPLETE", empty["coverage"].asString)
        assertEquals(0, empty["stockCount"].asInt)
        assertEquals("PARTIAL", get("stocks?year=2026")["coverage"].asString)
    }

    @Test fun readFailureAndEmptyCatalog() {
        val unavailable = AssemblyApi { throw java.io.IOException("test") }
        // Mount on a supported route so the failure occurs during the repository read.
        server.createContext("/api/v1/assembly/years") { exchange ->
            exchange.use { unavailable.serve(it) }
        }
        assertEquals("SERVICE_UNAVAILABLE", get("years", 503)["code"].asString)
        server.removeContext("/api/v1/assembly/years")
        val empty = AssemblyApi { AssemblyReports(emptyList(), emptyMap()) }
        server.createContext("/api/v1/assembly/years") { exchange -> exchange.use { empty.serve(it) } }
        assertEquals(0, get("years").getAsJsonArray("items").size())
    }

    @Test fun unconfirmedAffiliationLimitsPartyBreakdown() {
        val report = assemblyExamples.years.first()
        val unknown = report.members.first().copy(party = null)
        val snapshot = report.copy(members = listOf(unknown))
        val breakdown = assemblyExamples.stockParties(snapshot, "005930")
        assertEquals("PARTIAL", breakdown["coverage"])
        assertEquals(1, breakdown["holderCount"])
        assertEquals(emptyList<Fields>(), breakdown["items"])
    }
}
