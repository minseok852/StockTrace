package com.example.stocktrace.backend.stocks

import com.example.stocktrace.backend.error
import com.example.stocktrace.backend.respond
import com.sun.net.httpserver.HttpExchange
import java.net.URLDecoder
import java.time.LocalDate
import java.time.ZoneId

private const val base = "/api/v1/stocks"
internal val stockZone: ZoneId = ZoneId.of("Asia/Seoul")

internal fun serveStocks(exchange: HttpExchange, store: StockStore): Boolean {
    val path = exchange.requestURI.path
    if (path != base && !path.startsWith("$base/")) return false
    val parts = if (path == base) emptyList() else path.removePrefix("$base/").split('/')
    if (parts.firstOrNull() == "rankings" || parts.size > 2 || (parts.size == 2 && parts[1] != "chart")) return false
    if (exchange.requestMethod != "GET") {
        exchange.responseHeaders.set("Allow", "GET")
        exchange.error(405, "METHOD_NOT_ALLOWED", "GET 요청을 사용해 주세요.")
        return true
    }
    try {
        val params = mutableMapOf<String, String>()
        exchange.requestURI.rawQuery?.takeIf { it.isNotEmpty() }?.split('&')?.forEach { pair ->
            val name = URLDecoder.decode(pair.substringBefore('='), Charsets.UTF_8)
            val value = URLDecoder.decode(pair.substringAfter('=', ""), Charsets.UTF_8)
            require(params.put(name, value) == null)
        }
        val value = if (parts.isEmpty()) {
            store.page(StockQuery.parse(params)) ?: throw StockDataUnavailable()
        } else {
            val isChart = parts.size == 2
            require(params.isEmpty() || (isChart && params.size == 1 && params.keys.single() in setOf("filedOn", "days")))
            val days = params["days"]?.let { value ->
                require(value in setOf("7", "30", "365"))
                value.toInt()
            }
            val today = LocalDate.now(stockZone)
            val filedOn = params["filedOn"]?.let {
                require(it.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
                val date = try { LocalDate.parse(it) } catch (e: java.time.format.DateTimeParseException) {
                    throw IllegalArgumentException(e)
                }
                require(date.year > 0 && date <= today)
                date
            }
            val code = requireStockCode(parts.first())
            if (isChart) store.chart(code, today, filedOn, days)
            else (store.current() ?: throw StockDataUnavailable()).detail(code)
        }
        if (value == null) exchange.error(404, "NOT_FOUND", "등록된 종목을 찾을 수 없습니다.")
        else exchange.respond(200, value)
    } catch (_: IllegalArgumentException) {
        exchange.error(400, "INVALID_ARGUMENT", "종목코드와 조회 조건을 확인해 주세요.")
    } catch (_: StockCursorExpired) {
        exchange.error(410, "CURSOR_EXPIRED", "첫 페이지부터 다시 조회해 주세요.")
    } catch (_: StockDataUnavailable) {
        exchange.error(503, "SERVICE_UNAVAILABLE", "종목 자료를 준비 중입니다.")
    }
    return true
}
