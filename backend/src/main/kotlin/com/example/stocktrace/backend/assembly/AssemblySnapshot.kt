package com.example.stocktrace.backend.assembly

import com.example.stocktrace.backend.disclosures.stockCodePattern
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.time.LocalDate

internal fun configuredAssemblyApi(file: String?): AssemblyApi {
    if (file == null) return AssemblyApi { assemblyExamples }
    val repository = try {
        SnapshotRepository(Path.of(file))
    } catch (invalid: java.nio.file.InvalidPathException) {
        return AssemblyApi { throw IOException("Invalid snapshot path", invalid) }
    }
    return AssemblyApi(repository::read)
}

private data class FileVersion(val modified: FileTime, val created: FileTime, val size: Long, val key: Any?)

private class SnapshotRepository(private val file: Path) {
    private var cache: Pair<FileVersion, AssemblyReports>? = null

    private fun version(): FileVersion {
        val attrs = Files.readAttributes(file, BasicFileAttributes::class.java)
        if (!attrs.isRegularFile) throw IOException("Expected annual snapshot file")
        return FileVersion(attrs.lastModifiedTime(), attrs.creationTime(), attrs.size(), attrs.fileKey())
    }

    @Synchronized fun read(): AssemblyReports {
        val version = version()
        cache?.takeIf { it.first == version }?.let { return it.second }
        val reports = try {
            Files.newBufferedReader(file).use { input ->
                val reader = JsonReader(input).apply { strictness = Strictness.STRICT }
                val root = JsonParser.parseReader(reader).asJsonObject
                require(reader.peek() == JsonToken.END_DOCUMENT)
                decode(root)
            }
        } catch (failure: RuntimeException) {
            throw IOException("Invalid annual snapshot", failure)
        }
        if (version() != version) throw IOException("Annual snapshot changed during read")
        cache = version to reports
        return reports
    }
}

private fun JsonElement.text(): String {
    require(isJsonPrimitive && asJsonPrimitive.isString)
    return asString.also { require(it.isNotBlank()) }
}

private fun JsonObject.field(name: String): JsonElement = requireNotNull(get(name))
private fun JsonObject.optionalText(name: String) = field(name).takeUnless { it.isJsonNull }?.text()

private fun decode(root: JsonObject): AssemblyReports {
    val stocks = root.field("stocks").asJsonObject.entrySet().associate { (code, name) ->
        require(code.matches(stockCodePattern))
        code to name.text()
    }
    val years = root.field("years").asJsonArray.map { value ->
        val annual = value.asJsonObject
        val mode = annual.field("mode").text()
        require(mode in setOf("EXAMPLE", "OFFICIAL"))
        val year = annual.field("year")
        require(year.isJsonPrimitive && year.asJsonPrimitive.isNumber && year.toString().matches(Regex("[0-9]{4}")))
        val date = LocalDate.parse(annual.field("referenceDate").text())
        val members = annual.field("members").asJsonArray.map { decodeMember(it.asJsonObject, stocks.keys, mode, year.asInt) }
        require(members.distinctBy { it.id }.size == members.size)
        val session = annual.get("closingSession")?.takeUnless { it.isJsonNull }?.asJsonObject?.let { quotes ->
            val tradingDay = LocalDate.parse(quotes.field("date").text())
            require(!tradingDay.isAfter(date))
            val prices = quotes.field("prices").asJsonObject.entrySet().associate { (code, close) ->
                require(code.matches(stockCodePattern) && close.isJsonPrimitive && close.asJsonPrimitive.isNumber)
                code to close.toString().toLong().also { require(it > 0) }
            }
            ClosingSession(tradingDay.toString(), quotes.field("currency").text(), prices)
        }
        AnnualReport(year.asInt, date.toString(), mode, members, session)
    }
    require(years.distinctBy { it.year }.size == years.size)
    require(years.map { it.mode }.distinct().size <= 1)
    return AssemblyReports(years, stocks)
}

private fun isAnnualDeclarationPage(year: Int, url: String): Boolean {
    val (control, pages) = when (year) {
        2025 -> "168626" to 958
        2026 -> "187346" to 893
        else -> return false
    }
    val prefix = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=$control&fileNum=3#page="
    if (!url.startsWith(prefix)) return false
    val page = url.removePrefix(prefix)
    val number = page.toIntOrNull() ?: return false
    return number in 1..pages && number.toString() == page
}

private val reportedDeltaPattern = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?")

private fun decodeMember(row: JsonObject, codes: Set<String>, mode: String, year: Int): Member {
    val party = row.optionalText("party")
    require(party == null || party in parties)
    val holdings = row.field("holdings").takeUnless { it.isJsonNull }?.asJsonArray?.map {
        val entry = it.asJsonObject
        val position = entry.field("position").asJsonObject
        val code = position.optionalText("code")
        require(code == null || code in codes)
        val relationship = position.field("relationship").text()
        require(relationship in setOf("SELF", "SPOUSE", "FAMILY"))
        val qty = entry.field("quantity").takeUnless { q -> q.isJsonNull }?.let { q ->
            require(q.isJsonPrimitive && q.asJsonPrimitive.isNumber)
            q.toString().toLong().also { amount -> require(amount >= 0) }
        }
        val exact = entry.get("quantityExact")?.takeUnless { it.isJsonNull }?.text()
        require(exact == null || (qty == null && exact.matches(Regex("(0|[1-9][0-9]*)\\.[0-9]+"))))
        val familyRole = entry.get("familyRole")?.takeUnless { it.isJsonNull }?.text()
        require(familyRole == null || (relationship == "FAMILY" && familyRole in setOf("CHILD", "OTHER_FAMILY")))
        val delta = entry.get("reportedDeltaSharesExact")?.takeUnless { it.isJsonNull }?.text()
        require(delta == null || delta.matches(reportedDeltaPattern))
        Holding(Position(code, position.field("name").text(), position.field("owner").text(), relationship), qty, exact,
            familyRole, delta)
    }
    val url = row.optionalText("url")
    if (mode == "OFFICIAL" && holdings != null) {
        val uri = URI.create(requireNotNull(url))
        require(uri.scheme in setOf("https", "http") && uri.host != null)
    } else require(url == null)
    val id = row.field("id").text()
    require('/' !in id && id != "." && id != "..")
    val declaration = row.get("declarationSourceUrl")?.takeUnless { it.isJsonNull }?.text()
    require(declaration == null || (mode == "OFFICIAL" && isAnnualDeclarationPage(year, declaration)))
    return Member(id, row.field("name").text(), party, holdings, url,
        declaration ?: url?.takeIf { isAnnualDeclarationPage(year, it) })
}
