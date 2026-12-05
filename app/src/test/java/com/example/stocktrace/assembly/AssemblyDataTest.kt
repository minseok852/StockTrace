package com.example.stocktrace.assembly

import com.example.stocktrace.account.AccountStocks
import com.example.stocktrace.home.state.HomeSection
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class AssemblyDataTest {
    private val current = """"year":2026,"referenceDate":"2025-12-31","dataMode":"EXAMPLE""""
    private val prior = """"year":2025,"referenceDate":"2024-12-31","dataMode":"EXAMPLE""""
    private val years = """{"items":[{$current},{$prior}]}"""
    private val gazette = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3"
    private fun serve(reply: (String) -> Pair<Int, String>,
                      check: suspend (AssemblyActions, List<String>) -> Unit) = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        val paths = CopyOnWriteArrayList<String>()
        server.createContext("/api/v1") { exchange ->
            exchange.use {
                val path = it.requestURI.toString().removePrefix("/api/v1")
                paths += path
                val (status, json) = reply(path)
                val bytes = json.toByteArray()
                runCatching { it.sendResponseHeaders(status, bytes.size.toLong()); it.responseBody.write(bytes) }
            }
        }
        server.start()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val api = AccountStocks("http://127.0.0.1:${server.address.port}/api/v1")
            withTimeout(8000) { check(createAssemblyActions(api, scope), paths) }
        } finally {
            scope.cancel()
            server.stop(0)
            executor.shutdownNow()
        }
    }

    private suspend fun AssemblyActions.finished(query: AssemblyQuery): HomeSection<AssemblyResult> =
        state.first { it.sections[query]?.loading == false }.sections.getValue(query)

    @Test fun stockHolderPagesKeepThePartyAndStockAndReadOnlyTheSuppliedPersonalQuantity() {
        val query = AssemblyQuery.Members(partyId = "test-party", stockCode = "123456")
        val first = "/assembly/members?year=2026&partyId=test-party&stockCode=123456&limit=20"
        fun row(id: String, quantity: String) =
            """{"memberId":"$id","name":"같은이름","partyId":"test-party","reportStatus":"LINKED"$quantity}"""
        serve({ path -> when (path) {
            "/assembly/years" -> 200 to years
            first -> 200 to """{$current,"total":2,"coverage":"PARTIAL","nextCursor":"next","items":[${row("a", ""","shares":3400""")}]}"""
            "$first&cursor=next" -> 200 to """{$current,"total":2,"coverage":"PARTIAL","items":[${row("b", "")}]}"""
            else -> error(path)
        } }) { actions, paths ->
            actions.start()
            actions.state.first { it.year != null }
            actions.load(query)
            val page = actions.finished(query).data as AssemblyResult.Members
            assertEquals("PARTIAL", page.coverage)
            assertEquals(3400L, page.items.single().shares)
            actions.loadMore(query)
            val members = actions.finished(query).data as AssemblyResult.Members
            assertEquals(listOf("a","b"), members.items.map { it.memberId })
            assertEquals(listOf(3400L, null), members.items.map { it.shares })
            assertEquals(listOf("/assembly/years", first, "$first&cursor=next"), paths)
        }
    }

    @Test fun onlyLinkedOfficialDeclarationsExposeTheSuppliedGazetteAndPdfFragment() {
        val official = current.replace("EXAMPLE", "OFFICIAL")
        val cases = listOf(
            Triple("official", "LINKED", "$gazette#page=17"),
            Triple("whole", "LINKED", gazette),
            Triple("missing", "LINKED", null),
            Triple("foreign", "LINKED", "https://example.org/report"),
            Triple("broken", "LINKED", "bad url"),
            Triple("unlinked", "UNLINKED", gazette),
            Triple("example", "LINKED", gazette)
        )
        serve({ path ->
            if (path == "/assembly/years") 200 to """{"items":[{$official},{$prior}]}"""
            else {
                val (id, status, url) = cases.single { path.contains("/" + it.first + "/") }
                val metadata = if (id == "example") prior else official
                200 to """{$metadata,"memberId":"$id","name":"신고자","reportStatus":"$status","items":[],
                    "sourceUrl":${url?.let { "\"$it\"" } ?: "null"}}"""
            }
        }) { a, _ ->
            a.start()
            a.state.first { it.year != null }
            for ((id, _, url) in cases) {
                if (id == "example") a.selectYear(2025)
                val query = AssemblyQuery.Holdings(id)
                a.load(query)
                val holdings = a.finished(query).data as AssemblyResult.Holdings
                assertEquals(id, if (id in setOf("official", "whole")) url else null, holdings.sourceUrl)
                assertEquals(id, if (id == "official") url else null, holdings.declarationSourceUrl)
            }
        }
    }

    @Test fun personalGazetteIsIndependentOfStructuredHoldingsAndValidatedAgainstItsYear() {
        val official = current.replace("EXAMPLE", "OFFICIAL")
        val pages = mapOf("valid" to "$gazette#page=8", "wrong-year" to gazette.replace("187346", "168626") + "#page=8",
            "whole" to gazette, "foreign" to "https://example.org/report#page=8")
        serve({ path ->
            if (path == "/assembly/years") 200 to """{"items":[{$official}]}"""
            else {
                val id = path.substringAfter("/members/").substringBefore('/')
                200 to """{$official,"memberId":"$id","name":"의원","reportStatus":"UNLINKED","sourceUrl":null,
                    "declarationSourceUrl":"${pages.getValue(id)}","items":[]}"""
            }
        }) { actions, _ ->
            actions.start()
            actions.state.first { it.year != null }
            for (id in pages.keys) {
                val query = AssemblyQuery.Holdings(id)
                actions.load(query)
                val holdings = actions.finished(query).data as AssemblyResult.Holdings
                assertEquals("UNLINKED", holdings.member.reportStatus)
                assertTrue(holdings.items.isEmpty())
                assertEquals(if (id == "valid") "$gazette#page=8" else null, holdings.declarationSourceUrl)
            }
        }
    }

    @Test fun unavailableYearsRetryCanReturnVerifiedEmptyWithoutInventingAYear() {
        val attempts = AtomicInteger()
        serve({ if (attempts.incrementAndGet() == 1) 503 to """{"code":"SERVICE_UNAVAILABLE"}""" else 200 to """{"items":[]}""" }) { a, paths ->
            a.start()
            a.start()
            val failed = a.state.first { it.years.failure != null }
            assertEquals(503, failed.years.failure!!.httpStatus)
            assertNull(failed.years.data)
            a.retryYears()
            val empty = a.state.first { it.years.data != null }
            assertTrue(empty.years.data!!.isEmpty())
            assertNull(empty.year)
            assertEquals(listOf("/assembly/years", "/assembly/years"), paths)
        }
    }

    @Test fun declaredShareQuantitiesPreserveExactDecimalsIntegerZeroAndUnknown() {
        val official = current.replace("EXAMPLE", "OFFICIAL")
        val values = listOf(
            """"shares":null,"sharesExact":"10.709951"""" to "10.709951주",
            """"shares":null,"sharesExact":"0.012345678901234567890"""" to "0.012345678901234567890주",
            """"shares":0,"sharesExact":null,"reportPresence":"CURRENT","previousSharesExact":"4.167491","deltaSharesExact":"-4.167491","reportedDeltaSharesExact":"-3"""" to "신고 기준일 미보유",
            """"shares":0,"sharesExact":null""" to "수량 미확인",
            """"shares":1240""" to "1,240주",
            """"shares":null,"sharesExact":null""" to "수량 미확인",
            """"shares":null""" to "수량 미확인",
            """"shares":null,"sharesExact":"1e-2"""" to "수량 미확인",
            """"shares":null,"sharesExact":1.25""" to "수량 미확인"
        )
        val rows = values.joinToString { (fields, _) ->
            """{"stockName":"테스트","relationship":"SELF","comparisonStatus":"UNKNOWN",$fields}"""
        }
        serve({ path ->
            if (path == "/assembly/years") 200 to """{"items":[{$official}]}"""
            else 200 to """{$official,"memberId":"m","name":"신고자","reportStatus":"LINKED","items":[$rows]}"""
        }) { actions, _ ->
            actions.start()
            actions.state.first { it.year != null }
            val query = AssemblyQuery.Holdings("m")
            actions.load(query)
            val result = actions.finished(query).data as AssemblyResult.Holdings
            assertEquals(values.map { it.second }, result.items.map { it.amountLabel() })
            assertEquals("4.167491", result.items[2].previousSharesExact)
            assertEquals("-4.167491", result.items[2].deltaSharesExact)
            assertEquals("신고서 기재 · 3주 감소", result.items[2].reportedChangeNote())
            assertNull(result.items[3].previousSharesExact)
        }
    }

    @Test fun partyCoverageAndHoldingsKeepZerosUnknownFamilyAndUnlinkedIndependent() = serve({ path ->
        when (path) {
            "/assembly/years" -> 200 to years
            "/assembly/parties?year=2026" -> 200 to """{$current,"items":[
                {"partyId":"people-power","partyName":"A","displayOrder":2,"memberCount":0,"stockCount":0,"coverage":"COMPLETE"},
                {"partyId":"other","partyName":"B","displayOrder":6,"memberCount":1,"stockCount":null,"coverage":"UNAVAILABLE"}]}"""
            "/assembly/members/ex-1/holdings?year=2026" -> 200 to """{$current,"memberId":"ex-1","name":"가예시","reportStatus":"LINKED",
                "previousYear":2025,"sourceUrl":null,"items":[{"stockCode":"005930","stockName":"삼성전자","relationship":"SELF","shares":1240,"comparisonStatus":"INCREASE"},
                {"stockCode":"005930","stockName":"삼성전자","relationship":"SPOUSE","shares":80,"comparisonStatus":"UNKNOWN"},
                {"stockCode":"066570","stockName":"LG전자","relationship":"SELF","previousShares":320,"shares":null,"comparisonStatus":"UNKNOWN"}]}"""
            "/assembly/members/ex-3/holdings?year=2026" -> 200 to """{$current,"memberId":"ex-3","name":"다예시","reportStatus":"UNLINKED","items":[]}"""
            else -> 404 to """{"code":"NOT_FOUND"}"""
        }
    }) { a, paths ->
        a.start()
        assertEquals("EXAMPLE", a.state.first { it.year != null }.year!!.dataMode)
        val parties = AssemblyQuery.Parties
        val holdings = AssemblyQuery.Holdings("ex-1")
        val unlinked = AssemblyQuery.Holdings("ex-3")
        val absent = AssemblyQuery.StockParties("005380")
        listOf(parties, holdings, unlinked, absent, parties).forEach(a::load)
        val rows = (a.finished(parties).data as AssemblyResult.Parties).items
        assertEquals(0, rows.first().stockCount)
        assertNull(rows.last().stockCount)
        assertEquals("UNAVAILABLE", rows.last().coverage)
        val h = a.finished(holdings).data as AssemblyResult.Holdings
        assertNull(h.sourceUrl)
        assertEquals(listOf("SELF","SPOUSE","SELF"), h.items.map { it.relationship })
        assertEquals(listOf(1240L,80L,null), h.items.map { it.shares })
        assertEquals(320L, h.items.last().previousShares)
        assertEquals("UNLINKED", (a.finished(unlinked).data as AssemblyResult.Holdings).member.reportStatus)
        assertEquals(404, a.finished(absent).failure!!.httpStatus)
        assertEquals(1, paths.count { it.startsWith("/assembly/parties?") })
    }

    @Test fun memberCursorRetryRetainsRowsAndExpiryRestartsOriginalFilters() {
        val attempts = AtomicInteger()
        val first = """{"memberId":"ex-1","name":"가예시","partyId":"other","reportStatus":"LINKED"}"""
        serve({ path ->
            when {
                path == "/assembly/years" -> 200 to years
                path.contains("cursor=") -> if (attempts.incrementAndGet() == 1) 503 to "{}" else 410 to """{"code":"CURSOR_EXPIRED"}"""
                else -> 200 to """{$current,"total":2,"items":[$first],"nextCursor":"p+/"}"""
            }
        }) { a, paths ->
            a.start()
            a.state.first { it.year != null }
            val query = AssemblyQuery.Members("other", "005930", "LINKED", " 가 ")
            a.load(query)
            assertEquals(2, (a.finished(query).data as AssemblyResult.Members).total)
            a.loadMore(query)
            a.loadMore(query)
            val failed = a.finished(query)
            assertEquals(503, failed.failure!!.httpStatus)
            assertEquals(1, (failed.data as AssemblyResult.Members).items.size)
            a.retry(query)
            assertEquals(410, a.finished(query).failure!!.httpStatus)
            a.retry(query)
            assertNull(a.finished(query).failure)
            val requests = paths.filter { it.startsWith("/assembly/members?") }
            assertTrue(requests.all { listOf("year=2026","partyId=other","stockCode=005930","reportStatus=LINKED","q=%EA%B0%80","limit=20").all(it::contains) })
            assertEquals(2, requests.count { it.contains("cursor=p%2B%2F") })
            assertEquals(requests.first(), requests.last())
        }
    }

    @Test fun partyRosterLoadsOnlySelectedDeclarationAndRetriesWrongPartyPageWithSameCursor() {
        val roster = "/assembly/members?year=2026&partyId=other&limit=20"
        val next = "$roster&cursor=page%2B2"
        val attempts = AtomicInteger()
        val linked = """{"memberId":"first","name":"첫째","partyId":"other","reportStatus":"LINKED"}"""
        val unlinked = """{"memberId":"second","name":"둘째","partyId":"other","reportStatus":"UNLINKED"}"""
        serve({ path ->
            when (path) {
                "/assembly/years" -> 200 to years
                roster -> 200 to """{$current,"items":[$linked],"total":2,"nextCursor":"page+2"}"""
                next -> {
                    val row = if (attempts.incrementAndGet() == 1) unlinked.replace("other","reform") else unlinked
                    200 to """{$current,"items":[$row],"total":2,"nextCursor":null}"""
                }
                "/assembly/members/second/holdings?year=2026" -> 200 to """{$current,"memberId":"second","name":"둘째",
                    "partyId":"other","reportStatus":"UNLINKED","sourceUrl":null,"previousYear":2025,"items":[]}"""
                else -> 404 to "{}"
            }
        }) { a, paths ->
            a.start()
            a.state.first { it.year != null }
            val query = AssemblyQuery.Members(partyId = "other")
            a.load(query)
            assertEquals("page+2", a.finished(query).data!!.nextCursor)
            a.loadMore(query)
            val failed = a.finished(query)
            assertEquals("INVALID_RESPONSE", failed.failure?.code)
            assertEquals(listOf("first"), (failed.data as AssemblyResult.Members).items.map { it.memberId })
            a.retry(query)
            val complete = a.finished(query).data as AssemblyResult.Members
            assertEquals(complete.total, complete.items.size)
            assertEquals(listOf("LINKED","UNLINKED"), complete.items.map { it.reportStatus })
            assertNull(complete.nextCursor)
            assertEquals(listOf("/assembly/years", roster, next, next), paths)

            val selected = AssemblyQuery.Holdings(complete.items.last().memberId)
            a.load(selected)
            a.load(selected)
            val detail = a.finished(selected).data as AssemblyResult.Holdings
            assertEquals("UNLINKED", detail.member.reportStatus)
            assertTrue(detail.items.isEmpty())
            a.load(query)
            assertEquals(listOf("/assembly/members/second/holdings?year=2026"), paths.filter { "/holdings?" in it })
            assertEquals(1, paths.count { it == roster })
        }
    }

    @Test fun nonzeroRosterTotalCannotBeShownAsEmptyWithoutAnotherPage() = serve({ path ->
        if (path == "/assembly/years") 200 to years else 200 to """{$current,"items":[],"total":1,"nextCursor":null}"""
    }) { a, _ ->
        a.start()
        a.state.first { it.year != null }
        val query = AssemblyQuery.Members(partyId = "reform")
        a.load(query)
        val section = a.finished(query)
        assertEquals("INVALID_RESPONSE", section.failure?.code)
        assertNull(section.data)
    }

    @Test fun onlyServerConfirmedPreviousRowsKeepTheirPresenceAcrossApiVersions() = serve({ path ->
        val template = """{"stockName":"종목","relationship":"SELF","previousShares":320,"shares":null,"comparisonStatus":"UNKNOWN"}"""
        val rows = listOf("CURRENT","PREVIOUS_ONLY","UNKNOWN","FUTURE",null).map {
            if (it == null) template else template.dropLast(1) + ""","reportPresence":"$it"}"""
        }
        if (path == "/assembly/years") 200 to years else 200 to """{$current,"memberId":"selected","name":"표본",
            "reportStatus":"LINKED","items":[${rows.joinToString(",")}]}"""
    }) { a, _ ->
        a.start()
        a.state.first { it.year != null }
        val query = AssemblyQuery.Holdings("selected")
        a.load(query)
        val rows = (a.finished(query).data as AssemblyResult.Holdings).items
        assertEquals(listOf(ReportPresence.CURRENT, ReportPresence.PREVIOUS_ONLY, ReportPresence.UNKNOWN,
            ReportPresence.UNKNOWN, ReportPresence.UNKNOWN), rows.map { it.reportPresence })
        assertTrue(rows.all { it.previousShares == 320L && it.shares == null && it.deltaShares == null })
    }

    @Test fun officialPartyStocksAppendAtOriginalYearAndLastPageRemainsCached() {
        val official = current.replace("EXAMPLE","OFFICIAL")
        val samsung = """{"stockCode":"005930","stockName":"삼성전자","holderCount":2,"shares":1920,"previousShares":1680,"deltaShares":null}"""
        val lg = """{"stockCode":"066570","stockName":"LG전자","holderCount":1,"shares":325,"previousShares":320,"deltaShares":5}"""
        serve({ path ->
            when {
                path == "/assembly/years" -> 200 to """{"items":[{$official}]}"""
                path == "/assembly/stocks/005930/parties?year=2026" -> 200 to """{$official,"stockCode":"005930","stockName":"삼성전자",
                    "coverage":"PARTIAL","holderCount":2,"shares":1920,"items":[{"partyId":"reform","partyName":"개혁신당","holderCount":1,"shares":680}]}"""
                path.startsWith("/assembly/members/official-1/holdings?") -> 200 to """{$official,"memberId":"official-1","name":"검증",
                    "reportStatus":"LINKED","sourceUrl":"$gazette","items":[]}"""
                path == "/assembly/stocks?year=2026&partyId=reform&limit=20" -> 200 to """{$official,"coverage":"PARTIAL","items":[$samsung],"nextCursor":"two"}"""
                path == "/assembly/stocks?year=2026&partyId=reform&limit=20&cursor=two" -> 200 to """{$official,"coverage":"PARTIAL","items":[$samsung,$lg],"nextCursor":null}"""
                else -> 400 to "{}"
            }
        }) { a, paths ->
            a.start()
            assertEquals("OFFICIAL", a.state.first { it.year != null }.year!!.dataMode)
            val stocks = AssemblyQuery.Stocks("reform")
            a.load(stocks)
            assertEquals("two", a.finished(stocks).data!!.nextCursor)
            a.loadMore(stocks)
            val result = a.finished(stocks).data as AssemblyResult.Stocks
            assertEquals("PARTIAL", result.coverage)
            assertEquals(listOf("005930", "066570"), result.items.map { it.stockCode })
            assertNull(result.items.first().deltaShares)
            assertEquals(5L, result.items.last().deltaShares)
            a.load(stocks)
            a.loadMore(stocks)
            val groups = AssemblyQuery.StockParties("005930")
            a.load(groups)
            val distribution = a.finished(groups).data as AssemblyResult.StockParties
            assertEquals(1920L, distribution.shares)
            assertEquals(680L, distribution.items.single().shares)
            val report = AssemblyQuery.Holdings("official-1")
            a.load(report)
            val linked = a.finished(report).data as AssemblyResult.Holdings
            assertEquals("LINKED", linked.member.reportStatus)
            assertTrue(linked.items.isEmpty())
            assertEquals(gazette, linked.sourceUrl)
            assertEquals(2, paths.count { it.startsWith("/assembly/stocks?") })
        }
    }

    @Test fun clearingANameSearchDiscardsLateResultsAndKeepsPartyRosters() {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val matching = """{"memberId":"first","name":"동명","reportStatus":"UNLINKED"},
            {"memberId":"second","name":"동명","partyId":"other","partyName":"그 외","reportStatus":"LINKED"}"""
        serve({ path ->
            when {
                path == "/assembly/years" -> 200 to years
                path.contains("q=slow") -> {
                    started.complete(Unit)
                    release.await(4, TimeUnit.SECONDS)
                    200 to """{$current,"total":0,"items":[]}"""
                }
                path == "/assembly/members?year=2026&q=new&limit=20" ->
                    200 to """{$current,"total":2,"items":[$matching]}"""
                path.contains("partyId=other") -> 200 to """{$current,"total":0,"items":[]}"""
                else -> 400 to "{}"
            }
        }) { actions, _ ->
            actions.start()
            actions.state.first { it.year != null }
            val roster = AssemblyQuery.Members(partyId = "other")
            val slow = AssemblyQuery.Members(q = "slow")
            val newer = AssemblyQuery.Members(q = "new")
            try {
                actions.load(roster)
                actions.finished(roster)
                actions.load(slow)
                started.await()
                actions.clearMemberSearch()
                actions.load(newer)
                val members = actions.finished(newer).data as AssemblyResult.Members
                assertEquals(listOf("first", "second"), members.items.map { it.memberId })
                assertNull(members.items.first().partyId)
                release.countDown()
                actions.clearMemberSearch()
                assertEquals(setOf(roster), actions.state.value.sections.keys)
            } finally { release.countDown() }
        }
    }

    @Test fun oldYearCannotPopulateNewSelectionAndWrongMetadataIsAnError() {
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        serve({ path ->
            when {
                path == "/assembly/years" -> 200 to years
                path.contains("year=2026") -> {
                    started.complete(Unit)
                    release.await(4,TimeUnit.SECONDS)
                    200 to """{$current,"coverage":"PARTIAL","items":[],"nextCursor":null}"""
                }
                else -> 200 to """{$current,"coverage":"COMPLETE","items":[],"nextCursor":null}"""
            }
        }) { a, _ ->
            val query = AssemblyQuery.Stocks("other")
            try {
                a.start()
                a.state.first { it.year != null }
                a.load(query)
                started.await()
                a.selectYear(2025)
                assertTrue(a.state.value.sections.isEmpty())
                a.load(query)
                release.countDown()
                assertEquals("INVALID_RESPONSE", a.finished(query).failure!!.code)
                assertEquals(2025, a.state.value.year!!.year)
                assertNull(a.state.value.sections[query]!!.data)
            } finally { release.countDown() }
        }
    }
}
