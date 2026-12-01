package com.example.stocktrace.backend.stocks

import com.example.stocktrace.backend.decodedPublicDataKey

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.*
import java.nio.file.StandardOpenOption.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter.BASIC_ISO_DATE
import java.util.UUID

internal typealias StockFetch = (String, Map<String, String>) -> JsonObject
private const val listingsApi = "GetKrxListedInfoService_V2/getItemInfo_V2"
internal const val pricesApi = "GetStockSecuritiesInfoService_V2/getStockPriceInfo_V2"

internal fun JsonObject.field(name: String): String? =
    get(name)?.takeUnless { it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() && it != "-" }

internal fun pages(endpoint: String, params: Map<String,String>, fetch: StockFetch): List<JsonObject> {
    val rows = mutableListOf<JsonObject>()
    var page = 1
    var expected: Int? = null
    do {
        val query = params + mapOf("pageNo" to page.toString(), "numOfRows" to "1000", "resultType" to "json")
        val response = fetch(endpoint, query).getAsJsonObject("response")
        check(response.getAsJsonObject("header").field("resultCode") == "00") { "공급처 응답 상태를 확인해 주세요." }
        val body = response.getAsJsonObject("body")
        val total = body["totalCount"].asInt
        check(total >= 0 && (expected == null || total == expected) && body["pageNo"].asInt == page)
        expected = total
        if (total == 0) return emptyList()
        val items = body.getAsJsonObject("items").getAsJsonArray("item")
        check(items.size() > 0)
        rows += items.map { it.asJsonObject }
        check(rows.size <= total)
        page++
    } while (rows.size < total)
    return rows
}

internal fun shortCode(raw: String): String =
    requireStockCode(if (raw.length == 7 && raw.startsWith('A')) raw.substring(1) else raw)

private fun listedOn(day: LocalDate, fetch: StockFetch): List<JsonObject> {
    val date = day.format(BASIC_ISO_DATE)
    val rows = pages(listingsApi, mapOf("basDt" to date), fetch)
    return rows.filter {
        check(it.field("basDt") == date)
        requireNotNull(it.field("mrktCtg")) in listedMarkets
    }.also {
        check(rows.isEmpty() || it.isNotEmpty())
        check(it.distinctBy { row -> shortCode(row.field("srtnCd")!!) }.size == it.size)
    }
}

internal fun collectStocks(path: Path, today: LocalDate, publish: (StockSnapshot) -> Unit = {}, fetch: StockFetch) {
    val target = path.toAbsolutePath()
    Files.createDirectories(target.parent)
    FileChannel.open(target.resolveSibling(target.fileName.toString() + ".lock"), CREATE, WRITE).use { channel ->
        checkNotNull(channel.tryLock()) { "종목 수집이 이미 진행 중입니다." }.use {
            val windowStart = today.minusDays(29)
            var date = today
            var basic = listedOn(date, fetch)
            while (basic.isEmpty() && date > windowStart) {
                date = date.minusDays(1)
                basic = listedOn(date, fetch)
            }
            check(basic.isNotEmpty()) { "기준일의 전체 종목 목록이 없습니다." }
            val asOf = mapOf("basDt" to date.format(BASIC_ISO_DATE))
            val daily = pages(pricesApi, asOf, fetch)
            check(daily.isNotEmpty()) { "기준일 시세 목록 미수신: 게시를 보류합니다." }
            val issuance = lazy {
                pages("GetStocIssuInfoService_V3/getItemBasiInfo_V3", asOf, fetch)
                    .groupBy { it.field("isinCd") }
            }
            val master = resolveStockMaster(date, basic, daily) { issuance.value }
            val listings = master.listings
            val old = if (Files.exists(target)) readStockSnapshot(target) else null
            check(old == null || old.catalogDate <= date.toString())
            // Backfill interrupted collection intervals before comparing consecutive market days.
            val from = minOf(windowStart, old?.catalogDate?.let(LocalDate::parse) ?: windowStart)
            val identity = listings.associate { it.stockCode to it.isin }
            if (old != null) verifyRemovedListings(old, date, identity) { issuance.value }
            val unchanged = old?.listings.orEmpty().filter { it.isin == identity[it.stockCode] }.map { it.stockCode }.toSet()
            val previousCloses = old?.closes.orEmpty().filter { it.stockCode in unchanged }
            val closes = previousCloses.filter { it.date < from.toString() }.toMutableList()
            val expectedHistory = previousCloses.filter { it.date >= from.toString() }.mapTo(mutableSetOf()) { it.stockCode to it.date }
            var start = from
            while (start <= today) {
                val end = minOf(start.plusDays(29), today)
                // The provider's date range can omit the boundary itself. Filter to the inclusive window below.
                val params = mapOf("beginBasDt" to start.minusDays(1).format(BASIC_ISO_DATE),
                    "endBasDt" to end.plusDays(1).format(BASIC_ISO_DATE))
                val rows = pages(pricesApi, params, fetch)
                val fetched = Instant.now().toString()
                val bySecurityAndDate = mutableMapOf<Pair<String,String>, DailyClose>()
                val exactDay = if (date in start..end) daily else emptyList()
                for (row in rows.asSequence() + exactDay.asSequence()) {
                    val code = row.field("srtnCd") ?: continue
                    val isin = identity[code] ?: continue
                    if (row.field("isinCd") != isin) continue
                    val tradingDate = LocalDate.parse(row.field("basDt"), BASIC_ISO_DATE)
                    if (tradingDate !in start..end) continue
                    val price = row.field("clpr")?.toLong() ?: continue
                    val close = DailyClose(code, tradingDate.toString(), price, row.field("vs")?.toLong(),
                        row.field("fltRt")?.toBigDecimal(), row.field("trqu")?.toLong(), fetched)
                    val prior = bySecurityAndDate.put(code to close.date, close)
                    check(prior == null || prior == close) { "같은 종목·거래일의 종가가 다릅니다." }
                }
                expectedHistory.removeAll(bySecurityAndDate.keys)
                closes += bySecurityAndDate.values
                start = end.plusDays(1)
            }
            check(expectedHistory.isEmpty()) { "기존 종목·거래일 종가 ${expectedHistory.size}건 누락. 게시를 보류합니다." }
            val register = try {
                issuance.value
            } catch (failure: InterruptedException) {
                throw failure
            } catch (failure: Exception) {
                // Master reconciliation already succeeded. Quotes can still publish without optional basis evidence.
                System.err.println("Share basis register unavailable: " + failure.javaClass.simpleName)
                null
            }
            val priorListings = old?.listings.orEmpty().associateBy { it.stockCode }
            val evidencedListings = listings.map { stock ->
                val prior = priorListings[stock.stockCode]?.takeIf { it.isin == stock.isin }
                stock.recordCommonShareDay(date, register?.get(stock.isin).orEmpty(), prior, register != null)
            }
            val snapshot = StockSnapshot(UUID.randomUUID().toString(), date.toString(), evidencedListings, closes, master.coverage)
            val temp = Files.createTempFile(target.parent, "stock-", ".tmp")
            try {
                Files.newBufferedWriter(temp).use { stockJson.toJson(snapshot, it) }
                publish(snapshot)
                Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }
}

internal fun collectConfiguredStocks(today: LocalDate = LocalDate.now(stockZone)) {
    val key = System.getenv("DATA_GO_KR_SERVICE_KEY")?.takeIf { it.isNotBlank() }
        ?: error("DATA_GO_KR_SERVICE_KEY에 공공데이터포털 일반 인증키(Decoding)를 설정해 주세요.")
    collectStocks(stockPath(), today, publish = ::publishFirestoreCatalog, fetch = publicStockFetch(key))
    println("종목 목록과 거래일 종가 수집 및 Firestore 동기화 완료")
}

internal fun publicStockFetch(key: String): StockFetch {
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    return { endpoint, params ->
        val query = (params + ("serviceKey" to decodedPublicDataKey(key))).entries.joinToString("&") { (name, value) ->
            name + "=" + URLEncoder.encode(value, Charsets.UTF_8)
        }
        val url = URI.create("https://apis.data.go.kr/1160100/$endpoint?$query")
        val request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(45)).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "공급처 HTTP ${response.statusCode()}" }
        JsonParser.parseString(response.body()).asJsonObject
    }
}
