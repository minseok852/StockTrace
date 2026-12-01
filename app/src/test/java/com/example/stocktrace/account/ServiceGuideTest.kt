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

    @Test fun licenseDraftRemainsVisibleAlongsideTheBundledNotices() {
        val sections = ServiceGuide.LICENSES.sections.toMap()
        assertEquals("배포 버전을 기준으로 라이브러리별 버전과 라이선스 전문을 제공할 예정이에요.",
            sections["라이선스 고지 · 시안"])
        assertTrue(sections.getValue("글꼴과 상표 고지").contains("SIL Open Font License 1.1"))
    }
}
