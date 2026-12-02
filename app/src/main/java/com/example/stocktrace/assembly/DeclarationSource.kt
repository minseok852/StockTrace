package com.example.stocktrace.assembly

import java.net.URI

private const val gazetteDownloadPath = "/policy/assemblyBodo/originDownload.do"

internal fun verifiedDeclarationSource(dataMode: String, reportStatus: String, sourceUrl: String?): String? {
    if (dataMode != "OFFICIAL" || reportStatus != "LINKED" || sourceUrl.isNullOrBlank()) return null
    val uri = runCatching { URI(sourceUrl) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null || uri.port !in setOf(-1, 443)) return null
    val fields = uri.rawQuery.orEmpty().split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }.toMap()
    fun positiveId(key: String) = (fields[key]?.toLongOrNull() ?: 0L) > 0L
    val isGazette = when (uri.host?.lowercase()) {
        "lnp.nanet.go.kr" -> uri.rawPath == gazetteDownloadPath && positiveId("controlNo") && positiveId("fileNum")
        "www.assembly.go.kr" -> uri.rawPath == "/portal/cnts/cntsCont/dataA.do" &&
            fields["cntsDivCd"] == "NAMGZN" && fields["pdfClsCd"] == "CPR" && positiveId("pdfId")
        else -> false
    }
    return sourceUrl.takeIf { isGazette }
}

internal fun gazettePdfPage(sourceUrl: String): Int? {
    val uri = runCatching { URI(sourceUrl) }.getOrNull() ?: return null
    if (uri.rawPath != gazetteDownloadPath) return null
    return Regex("page=([1-9][0-9]*)").matchEntire(uri.rawFragment.orEmpty())
        ?.groupValues?.get(1)?.toIntOrNull()
}
