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
        val shipped = requireNotNull(System.getProperty("stocktrace.releaseLibraries")).split(",")
        assertEquals(shipped.size, libraryLicenses.size)
        val ids = mapOf("activity" to "androidx.activity:activity-compose", "material3" to "androidx.compose.material3:material3",
            "core" to "androidx.core:core-ktx", "lifecycle" to "androidx.lifecycle:lifecycle-runtime-compose",
            "coil" to "io.coil-kt:coil-compose", "gson" to "com.google.code.gson:gson",
            "firebase-auth" to "com.google.firebase:firebase-auth", "firestore" to "com.google.firebase:firebase-firestore",
            "credentials" to "androidx.credentials:credentials",
            "credentials-play-services-auth" to "androidx.credentials:credentials-play-services-auth",
            "googleid" to "com.google.android.libraries.identity.googleid:googleid", "kotlin" to "org.jetbrains.kotlin:kotlin-stdlib")
        assertEquals(shipped.sorted(), libraryLicenses.map { "${ids.getValue(it.id)}:${it.version}" }.sorted())
        assertEquals(listOf("Noto Sans KR" to "2.004-H2", "Google Sans" to "14.000"),
            fontLicenses.map { it.name to it.version })
        assertEquals(listOf("NotoSansKR-OFL.txt", "GoogleSans-OFL.txt"), fontLicenses.map { it.document.files.single() })
        assertEquals("GoogleSans-TRADEMARKS.md", LicenseDocument.TRADEMARK.files.single())
    }

    @Test fun sdkAgreementsKeepTheNoticesFromEachDistributedAar() {
        assertEquals(listOf("Android-SDK-Terms.txt", "FirebaseAuth-ThirdParty.txt"), LicenseDocument.AUTH.files.toList())
        assertEquals(listOf("Android-SDK-Terms.txt", "GoogleID-ThirdParty.txt"), LicenseDocument.GOOGLE_ID.files.toList())
        assertEquals("Android SDK 약관", LicenseDocument.AUTH.label)
        assertEquals("Android SDK 약관", LicenseDocument.GOOGLE_ID.label)
        assertEquals(setOf("activity", "material3", "core", "lifecycle", "credentials", "credentials-play-services-auth"),
            libraryLicenses.filter { it.document == LicenseDocument.APACHE }.map { it.id }.toSet())
    }

    @Test fun readerReflowsPrintLineBreaksAndKeepsAllOriginalWordsAndPunctuation() {
        val raw = "   First paper\r\n   Version 2.0\r\n\r\n   A sentence\r\n   spans lines.\r\n\r\nCopyright © Test\r\n"
        assertEquals(listOf("First paper\nVersion 2.0", "A sentence spans lines.", "Copyright © Test"),
            noticeParagraphs(raw))
    }
}
