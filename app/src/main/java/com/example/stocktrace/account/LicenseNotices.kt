package com.example.stocktrace.account

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stocktrace.ui.design.*

internal enum class LicenseDocument(val title: String, val file: String) {
    APACHE("Apache License 2.0", "AndroidX-Apache-2.0.txt"),
    NOTO("Noto Sans KR", "NotoSansKR-OFL.txt"),
    GOOGLE("Google Sans", "GoogleSans-OFL.txt"),
    TRADEMARK("Google Sans 상표 고지", "GoogleSans-TRADEMARKS.md");

    val screenTitle get() = if (this == TRADEMARK) "상표 고지" else "라이선스 전문"
    val subtitle get() = when (this) {
        APACHE -> libraryLicenses.joinToString(", ") { it.name }
        NOTO, GOOGLE -> "SIL Open Font License 1.1"
        TRADEMARK -> "Google Sans Trademarks"
    }
}

internal data class LicenseEntry(val id: String, val name: String, val version: String, val document: LicenseDocument)

internal val libraryLicenses = listOf(
    LicenseEntry("activity", "AndroidX Activity Compose", "1.13.0", LicenseDocument.APACHE),
    LicenseEntry("material3", "Compose Material 3", "1.4.0", LicenseDocument.APACHE),
    LicenseEntry("core", "AndroidX Core KTX", "1.19.1", LicenseDocument.APACHE),
    LicenseEntry("lifecycle", "Lifecycle Runtime Compose", "2.11.0", LicenseDocument.APACHE)
)
internal val fontLicenses = listOf(
    LicenseEntry("noto", "Noto Sans KR", "2.004-H2", LicenseDocument.NOTO),
    LicenseEntry("google", "Google Sans", "14.000", LicenseDocument.GOOGLE)
)

// Reflow the printed page's line wraps at the current width. Keep titles and separator lines intact.
internal fun noticeParagraphs(source: String): List<String> =
    source.trim().replace("\r\n", "\n").split(Regex("\n[\\s]*\n")).mapIndexed { index, block ->
        val lines = block.lines().map(String::trim)
        val heading = index == 0 || lines.any { it.all { char -> char == '-' || char == '=' } }
        lines.joinToString(if (heading) "\n" else " ")
    }

private val lineBox = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val sectionStyle = StockTraceType.sectionTitle.copy(fontSize = 19.sp, lineHeight = 29.sp, lineHeightStyle = lineBox)
private val rowTitleStyle = StockTraceType.stockName.copy(fontSize = 15.sp, lineHeightStyle = lineBox)
private val versionStyle = StockTraceType.supporting.copy(lineHeight = 18.sp, lineHeightStyle = lineBox)
private val bodyStyle = StockTraceType.stateBody.copy(lineHeight = 21.sp, lineHeightStyle = lineBox)

@Composable
internal fun LicenseTable(scroll: ScrollState, open: (LicenseDocument) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val narrow = maxWidth < 360.dp
        val licenseWidth = if (narrow) 75.dp else 92.dp
        Column(Modifier.fillMaxWidth().testTag("license-table").verticalScroll(scroll)
            .padding(horizontal = if (narrow) 16.dp else StockTraceLayout.pageInset)
            .padding(top = 20.dp, bottom = 24.dp)) {
            SectionHeading("라이브러리")
            Row(Modifier.fillMaxWidth().background(StockTraceColors.card, StockTraceShapes.badge)
                .padding(horizontal = 8.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val style = versionStyle.copy(fontWeight = FontWeight.Medium)
                Text("이름 · 버전", Modifier.weight(1f), style = style, color = StockTraceColors.secondaryText)
                Text("라이선스", Modifier.width(licenseWidth), style = style, color = StockTraceColors.secondaryText)
                Spacer(Modifier.width(12.dp))
            }
            libraryLicenses.forEach { LicenseRow(it, licenseWidth, open) }
            Spacer(Modifier.height(16.dp))
            SectionHeading("글꼴")
            fontLicenses.forEach { LicenseRow(it, licenseWidth, open) }
            Spacer(Modifier.height(18.dp))
            SectionHeading("상표 고지")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().testTag("license-row-trademark")
                .background(StockTraceColors.card, RoundedCornerShape(8.dp))
                .clickable(role = Role.Button) { open(LicenseDocument.TRADEMARK) }.heightIn(min = 52.dp)
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(LicenseDocument.TRADEMARK.title, Modifier.weight(1f), style = rowTitleStyle.copy(fontWeight = FontWeight.Medium))
                RowArrow()
            }
        }
    }
}

@Composable
private fun SectionHeading(label: String) {
    Text(label, Modifier.semantics { heading() }, style = sectionStyle)
}

@Composable
private fun LicenseRow(entry: LicenseEntry, licenseWidth: Dp, open: (LicenseDocument) -> Unit) {
    Row(Modifier.fillMaxWidth().testTag("license-row-${entry.id}").clickable(role = Role.Button) { open(entry.document) }
        .heightIn(min = 62.dp).padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.name, style = rowTitleStyle)
            Text(entry.version, style = versionStyle, color = StockTraceColors.secondaryText)
        }
        Text(if (entry.document == LicenseDocument.APACHE) "Apache 2.0" else "SIL OFL 1.1",
            Modifier.width(licenseWidth), style = StockTraceType.optionLabel.copy(fontSize = 13.sp, lineHeight = 20.sp),
            color = StockTraceColors.selectedText)
        RowArrow()
    }
    HorizontalDivider(color = StockTraceColors.divider)
}

@Composable
private fun RowArrow() {
    Text("›", Modifier.width(12.dp).clearAndSetSemantics {}, style = StockTraceType.optionLabel.copy(fontSize = 18.sp),
        color = StockTraceColors.secondaryText)
}

@Composable
internal fun LicenseReader(document: LicenseDocument) {
    val assets = LocalContext.current.assets
    val paragraphs = remember(document, assets) {
        assets.open("licenses/${document.file}").bufferedReader(Charsets.UTF_8).use { noticeParagraphs(it.readText()) }
    }
    val paragraphGap = with(LocalDensity.current) { 21.sp.toDp() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().testTag("license-reader").verticalScroll(rememberScrollState())
            .padding(horizontal = if (maxWidth < 360.dp) 16.dp else StockTraceLayout.pageInset)
            .padding(top = 22.dp, bottom = 28.dp)) {
            Text(document.title, Modifier.semantics { heading() }, style = sectionStyle.copy(fontSize = 22.sp, lineHeight = 33.sp))
            Spacer(Modifier.height(12.dp))
            Text(document.subtitle, style = bodyStyle, color = StockTraceColors.secondaryText)
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = StockTraceColors.divider)
            Spacer(Modifier.height(12.dp))
            paragraphs.forEachIndexed { index, paragraph ->
                if (index > 0) Spacer(Modifier.height(paragraphGap))
                Text(paragraph, Modifier.testTag("license-paragraph-$index"), style = bodyStyle)
            }
        }
    }
}
