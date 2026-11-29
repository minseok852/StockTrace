package com.example.stocktrace.backend.disclosures

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

private val familySelect = Regex("""<select\b[^>]*\sid="family"[^>]*>(.*?)</select>""", RegexOption.DOT_MATCHES_ALL)
private val optionTag = Regex("""<option\b([^>]*)>""")
private val valueAttribute = Regex("""\svalue="([^"]+)"""")
private val receiptValue = Regex("""rcpNo=([0-9]{14})""")
private val selectedAttribute = Regex("""\sselected(?:\s|=|$)""")

/** DART's 본문 selector lists the latest document first. Ignore attachments and references. */
internal fun latestCorrection(receipt: String, viewer: String, effective: Set<String>, corrections: Set<String>): String? {
    val body = familySelect.findAll(viewer).singleOrNull()?.groupValues?.get(1) ?: return null
    val family = mutableListOf<String>()
    val selected = mutableListOf<String>()
    for (tag in optionTag.findAll(body)) {
        val attrs = tag.groupValues[1]
        val value = valueAttribute.find(attrs)?.groupValues?.get(1) ?: return null
        if (value == "null") continue
        val id = receiptValue.matchEntire(value)?.groupValues?.get(1) ?: return null
        family += id
        if (selectedAttribute.containsMatchIn(attrs)) selected += id
    }
    if (selected.singleOrNull() != receipt || family.distinct().size != family.size || receipt in effective) return null
    val target = family.firstOrNull() ?: return null
    return target.takeIf { it in corrections && family.filter(effective::contains).singleOrNull() == it }
}

internal class DartViewer {
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()

    fun fetch(receipt: String): String {
        val uri = URI.create("https://dart.fss.or.kr/dsaf001/main.do?rcpNo=$receipt")
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        if (response.statusCode() != 200) throw java.io.IOException("DART viewer HTTP ${response.statusCode()}")
        return response.body()
    }
}
