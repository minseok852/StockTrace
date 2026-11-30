package com.example.stocktrace.backend.rankings

import com.example.stocktrace.backend.error
import com.example.stocktrace.backend.stocks.StockStore
import com.example.stocktrace.backend.stocks.requireStockCode
import com.sun.net.httpserver.HttpExchange
import java.time.Instant

internal fun recordStockView(exchange: HttpExchange, code: String, stocks: StockStore, views: ViewerCounts,
                             verify: (String) -> String?) {
    if (exchange.requestMethod != "POST") {
        exchange.responseHeaders.set("Allow", "POST")
        return exchange.error(405, "METHOD_NOT_ALLOWED", "POST 요청을 사용해 주세요.")
    }
    if (runCatching { requireStockCode(code) }.isFailure || exchange.requestURI.rawQuery != null ||
        exchange.requestBody.read() != -1) return exchange.error(400, "INVALID_ARGUMENT", "종목코드와 요청을 확인해 주세요.")
    val header = exchange.requestHeaders["Authorization"]?.singleOrNull().orEmpty()
    val token = Regex("Bearer ([^\\s,]+)", RegexOption.IGNORE_CASE).matchEntire(header)?.groupValues?.get(1)
    try {
        val uid = token?.let(verify)
        if (uid == null) {
            exchange.responseHeaders.set("WWW-Authenticate", "Bearer")
            return exchange.error(401, "UNAUTHENTICATED", "로그인이 필요합니다.")
        }
        val catalog = stocks.current() ?: throw RankingUnavailable()
        if (catalog.listing(code) == null) return exchange.error(404, "NOT_FOUND", "등록된 종목이 없습니다.")
        views.record(code, uid, Instant.now())
    } catch (_: Exception) {
        return exchange.error(503, "SERVICE_UNAVAILABLE", "조회 기록을 저장할 수 없습니다.")
    }
    exchange.sendResponseHeaders(204, -1)
}
