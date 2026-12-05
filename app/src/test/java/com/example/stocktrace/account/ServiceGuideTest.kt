package com.example.stocktrace.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceGuideTest {
    @Test fun faqPointsToTheDetailSectionAndQuotesItsConfirmedEmptyMessage() {
        assertEquals("종목 상세의 ‘임원·주요주주 거래 내역’에서 확인하세요. 등록된 공시가 없으면 ‘이 기업에 등록된 공시가 없어요.’라고 표시돼요.",
            ServiceGuide.FAQ.sections.toMap()["기업의 공시는 어디에서 확인하나요?"])
    }

    @Test fun privacyExplainsTheDataRecordedAndSeparatesTheRankingWindowFromRetention() {
        val privacy = ServiceGuide.PRIVACY.sections.toMap()
        val views = privacy.getValue("종목 상세 조회 기록")
        for (term in listOf("로그인", "사용자 ID", "종목코드", "마지막 조회 시각", "최근 7일", "한 번", "집계 기간"))
            assertTrue(term, views.contains(term))
        assertTrue(privacy.getValue("공개 전 확정 사항").contains("보관 기간"))
        val rankings = ServiceGuide.SOURCES.sections.toMap().getValue("종목 순위")
        assertTrue(rankings.contains("최근 7일"))
        assertTrue(rankings.contains("로그인 계정 수"))
    }

    @Test fun releaseLibrariesShareTheirAarNoticeAndEachFontKeepsItsOwnNotice() {
        assertEquals(listOf("AndroidX Activity Compose" to "1.13.0", "Compose Material 3" to "1.4.0",
            "AndroidX Core KTX" to "1.19.1", "Lifecycle Runtime Compose" to "2.11.0"),
            libraryLicenses.map { it.name to it.version })
        assertEquals(setOf("AndroidX-Apache-2.0.txt"), libraryLicenses.map { it.document.file }.toSet())
        assertEquals(listOf("Noto Sans KR" to "2.004-H2", "Google Sans" to "14.000"),
            fontLicenses.map { it.name to it.version })
        assertEquals(listOf("NotoSansKR-OFL.txt", "GoogleSans-OFL.txt"), fontLicenses.map { it.document.file })
        assertEquals("GoogleSans-TRADEMARKS.md", LicenseDocument.TRADEMARK.file)
    }

    @Test fun readerReflowsPrintLineBreaksAndKeepsAllOriginalWordsAndPunctuation() {
        val raw = "   First paper\r\n   Version 2.0\r\n\r\n   A sentence\r\n   spans lines.\r\n\r\nCopyright © Test\r\n"
        assertEquals(listOf("First paper\nVersion 2.0", "A sentence spans lines.", "Copyright © Test"),
            noticeParagraphs(raw))
    }
}
