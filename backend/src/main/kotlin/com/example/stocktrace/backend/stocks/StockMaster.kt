package com.example.stocktrace.backend.stocks

import com.google.gson.JsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter.BASIC_ISO_DATE

internal val listedMarkets = setOf("KOSPI", "KOSDAQ", "KONEX")
data class StockMasterCoverage(val basicCount: Int, val issuanceCount: Int, val noticeCodes: List<String>)
internal data class StockMaster(val listings: List<Listing>, val coverage: StockMasterCoverage)

private data class ReviewedNotice(val from: LocalDate, val stock: Listing, val market: String)

private val notices by lazy {
    checkNotNull(StockMaster::class.java.getResourceAsStream("/stocks/reviewed-notices.tsv"))
        .bufferedReader().useLines { lines ->
            lines.drop(1).filter(String::isNotBlank).map { line ->
                val f = line.split('\t')
                require(f.size == 8 && f[6].isNotBlank() && f[7].startsWith("https://kind.krx.co.kr/external/"))
                ReviewedNotice(LocalDate.parse(f[0]), Listing(requireStockCode(f[1]), f[4], f[5], f[2]), f[3])
            }.toList()
        }
}

private fun JsonObject.required(name: String): String = checkNotNull(field(name)) { "공급처 필수 필드 누락: $name" }
private val corporationNumber = Regex("[0-9]{13}")
private val shareTypes = setOf("0101", "0201", "0202", "0203", "0204")

private fun JsonObject.issuerFor(quote: JsonObject, date: LocalDate, basicIssuers: Map<String,List<JsonObject>>): String? {
    if (field("itmsShrtnCd") != quote.field("srtnCd") || field("basDt") != date.format(BASIC_ISO_DATE)) return null
    val start = field("lstgDt")?.let { LocalDate.parse(it, BASIC_ISO_DATE) } ?: return null
    val end = field("lstgAbolDt")?.let { LocalDate.parse(it, BASIC_ISO_DATE) }
    if (date < start || (end != null && date >= end) || field("scrsItmsKcd") !in shareTypes) return null
    val number = field("crno") ?: return null
    if (!corporationNumber.matches(number) || number.all { it == '0' }) return null
    if (field("stckIssuCmpyNm") == null) return null
    val existing = basicIssuers[number] ?: return null
    return existing.filter { it.field("mrktCtg") == quote.field("mrktCtg") }.map { it.required("corpNm") }.distinct().singleOrNull()
}

internal fun Listing.withCommonShareEvidence(day: LocalDate, records: List<JsonObject>): Listing {
    val issue = records.singleOrNull() ?: return this
    val date = day.format(BASIC_ISO_DATE)
    val start = issue.field("lstgDt") ?: return this
    val end = issue.field("lstgAbolDt")
    if (issue.field("basDt") != date || issue.field("itmsShrtnCd") != stockCode ||
        issue.field("isinCd") != isin || issue.field("scrsItmsKcd") != "0101" ||
        !start.matches(Regex("[0-9]{8}")) || start == "00000000" || start > date || (end != null && end <= date)) return this
    return copy(commonShareOn = day.toString())
}

internal fun resolveStockMaster(date: LocalDate, basic: List<JsonObject>, daily: List<JsonObject>,
    issuanceByIsin: () -> Map<String?, List<JsonObject>>): StockMaster {
    val stocks = basic.map {
        Listing(shortCode(it.required("srtnCd")), it.required("itmsNm"), it.required("corpNm"), it.required("isinCd"), it.field("crno"))
    }.associateBy { it.stockCode }.toMutableMap()
    val basicCount = stocks.size
    val markets = basic.associate { shortCode(it.required("srtnCd")) to it.required("mrktCtg") }
    val marketRows = daily.filter {
        check(it.field("basDt") == date.format(BASIC_ISO_DATE)) { "기준일 시세 날짜 불일치" }
        it.required("mrktCtg") in listedMarkets
    }
    check(marketRows.distinctBy { it.required("srtnCd") }.size == marketRows.size) { "기준일 시세 코드 중복" }
    val candidates = marketRows.filter { quote ->
        val code = requireStockCode(quote.required("srtnCd"))
        val isin = quote.required("isinCd")
        val stock = stocks[code]
        check(stock == null || (stock.isin == isin && markets[code] == quote.field("mrktCtg"))) {
            "같은 기준일의 식별자 또는 시장 불일치: $code"
        }
        stock == null
    }
    val basicIssuers = basic.groupBy { it.field("crno").orEmpty() }
    val noticeCodes = mutableListOf<String>()
    val unresolved = mutableListOf<String>()
    for (quote in candidates) {
        val code = quote.required("srtnCd")
        val isin = quote.required("isinCd")
        val name = quote.required("itmsNm")
        val matches = issuanceByIsin()[isin].orEmpty()
        val issuer = matches.singleOrNull()?.issuerFor(quote, date, basicIssuers)
        if (issuer != null) {
            stocks[code] = Listing(code, name, issuer, isin, matches.single().field("crno"))
            continue
        }
        val notice = if (matches.isEmpty()) notices.singleOrNull {
            it.from <= date && it.stock.stockCode == code && it.stock.isin == isin &&
                it.stock.stockName == name && it.market == quote.field("mrktCtg")
        } else null
        if (notice == null) unresolved += "$code/$isin"
        else {
            stocks[code] = notice.stock
            noticeCodes += code
        }
    }
    check(unresolved.isEmpty()) { "$date 종목 미확인 ${unresolved.size}건: ${unresolved.joinToString()}. 새 목록을 게시하지 않았습니다." }
    return StockMaster(stocks.values.toList(), StockMasterCoverage(basicCount, candidates.size - noticeCodes.size, noticeCodes))
}

internal fun verifyRemovedListings(previous: StockSnapshot, date: LocalDate, identity: Map<String, String>,
    issuanceByIsin: () -> Map<String?, List<JsonObject>>) {
    val previousDate = LocalDate.parse(previous.catalogDate)
    val missing = previous.listings.filter { identity[it.stockCode] != it.isin }
    val unresolved = missing.filterNot { stock ->
        if (date <= previousDate) return@filterNot false
        val issue = issuanceByIsin()[stock.isin]?.singleOrNull() ?: return@filterNot false
        if (issue.field("basDt") != date.format(BASIC_ISO_DATE) || issue.field("itmsShrtnCd") != stock.stockCode)
            return@filterNot false
        val start = issue.field("lstgDt")?.let { LocalDate.parse(it, BASIC_ISO_DATE) } ?: return@filterNot false
        val end = issue.field("lstgAbolDt")?.let { LocalDate.parse(it, BASIC_ISO_DATE) } ?: return@filterNot false
        start <= previousDate && end > previousDate && end <= date
    }
    check(unresolved.isEmpty()) {
        "$date 기존 종목 상장 종료 미확인: ${unresolved.joinToString { "${it.stockCode}/${it.isin}" }}. 게시를 보류합니다."
    }
}
