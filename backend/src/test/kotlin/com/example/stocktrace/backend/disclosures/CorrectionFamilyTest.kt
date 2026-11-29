package com.example.stocktrace.backend.disclosures

import org.junit.Assert.*
import org.junit.Test

class CorrectionFamilyTest {
    private val old = "20260918000188"
    private val middle = "20260919000001"
    private val latest = "20260921000101"
    private fun page(ids: List<String>, selected: String = old) = """<select id="family"><option value="null">본문</option>""" +
        ids.joinToString("") { """<option value="rcpNo=$it" ${if (it == selected) "selected" else ""}>보고서</option>""" } + "</select>"

    @Test fun resolvesOnlyOneEffectiveCorrectionInSelectedBodyFamily() {
        val html = page(listOf(latest, middle, old)) + """<select id="att"><option value="rcpNo=$middle">첨부</option></select>"""
        assertEquals(latest, latestCorrection(old, html, setOf(latest), setOf(latest)))
        assertNull(latestCorrection(old, html, setOf(latest,middle), setOf(latest)))
        assertNull(latestCorrection(old, html, emptySet(), emptySet()))
        assertNull(latestCorrection(old, html, setOf(latest), emptySet()))
        assertNull(latestCorrection(old, page(listOf(latest,old,old)), setOf(latest), setOf(latest)))
        assertNull(latestCorrection(old, page(listOf(latest,old), latest), setOf(latest), setOf(latest)))
        assertNull(latestCorrection(old, page(listOf(middle, latest, old)), setOf(latest), setOf(latest)))
    }
    @Test fun rejectsCyclicDanglingAndStalePersistedLinks() {
        fun item(id: String, corrected: Boolean) = DisclosureItem(id, "2026-09-21", "005930", "회사",
            null, null, corrected, null, emptyList(), null)
        val list = DisclosureList()
        val base = DisclosureSnapshot("2026-09-18", "2026-09-21", listOf(item(latest,true)),
            historicalItems = mapOf(old to item(old,false)))
        for (invalid in listOf(mapOf(old to latest, latest to old), mapOf(old to middle), mapOf(old to old))) {
            list.publish(base.copy(latestCorrections = invalid))
            assertNull(list.latestCorrection(old))
        }
        list.publish(base)
        assertNull(list.latestCorrection(old))
        assertNull(list.summaryDetail(old)!!.transactions)
        list.publish(base.copy(latestCorrections = mapOf(old to latest)))
        assertEquals(latest, list.latestCorrection(old))
    }}
