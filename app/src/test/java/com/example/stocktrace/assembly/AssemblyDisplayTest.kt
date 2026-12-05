package com.example.stocktrace.assembly

import org.junit.Assert.assertEquals
import org.junit.Test

class AssemblyDisplayTest {
    @Test fun holderSummaryIdentifiesPartialCoverageAlongsideTheCountAndQuantity() {
        val holders = AssemblyResult.Members(emptyList(), 2, null, "PARTIAL")
        assertEquals("일부 자료에서 확인된 본인 보유분\n2명 · 129주", holders.holderSummary(129))
        assertEquals("일부 자료에서 확인된 본인 보유분\n2명 · 수량 미확인", holders.holderSummary(null))
        assertEquals("본인 명의 2명 · 129주", holders.copy(coverage = "COMPLETE").holderSummary(129))
        assertEquals("본인 보유분 (자료 범위 미확인)\n2명 · 수량 미확인", holders.copy(coverage = null).holderSummary(null))
    }

    @Test fun rosterCaptionIdentifiesTheYearAndWhoIsIncluded() {
        val year = AssemblyYear(2026, "2025-12-31", "EXAMPLE")
        assertEquals("2026년 공개 기준 · 가상 의원 명단", year.rosterCaption())
        assertEquals("2025년 공개 기준 · 당시 소속이 확인된 정기공개 신고자",
            year.copy(year = 2025, dataMode = "OFFICIAL").rosterCaption())
    }

    @Test fun rosterLabelsDistinguishConnectedAndUnconnectedDeclarations() {
        val member = AssemblyMember("second", "둘째", "p", "정당", "UNLINKED")
        assertEquals("신고 미연결", member.reportLinkLabel("EXAMPLE"))
        assertEquals("신고 확인", member.reportLinkLabel("OFFICIAL"))
        assertEquals("신고 보기", member.copy(reportStatus = "LINKED").reportLinkLabel("OFFICIAL"))
    }

    @Test fun declarationBadgeIsVisibleOnlyForOfficialData() {
        assertEquals(null, assemblyModeBadge("EXAMPLE"))
        assertEquals(null, assemblyModeBadge(null))
        assertEquals("공식 자료", assemblyModeBadge("OFFICIAL"))
    }

    @Test fun officialPartyMemberCountNamesItsAnnualDisclosurePopulation() {
        val year = AssemblyYear(2026, "2025-12-31", "OFFICIAL")
        assertEquals("당시 소속이 확인된 정기공개 신고자", year.partyMembersLabel)
        assertEquals("소속 의원", year.copy(dataMode = "EXAMPLE").partyMembersLabel)
    }

    @Test fun personalPagesAndAnnualVolumesUseTheSelectedYearAndDeclarationMode() {
        val year = AssemblyYear(2026, "2025-12-31", "OFFICIAL")
        val download = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do"
        val volume = "$download?controlNo=187346&fileNum=3"
        val oldVolume = "$download?controlNo=168626&fileNum=3"
        assertEquals("$volume#page=81", year.verifiedPersonalSource("$volume#page=81"))
        assertEquals(null, year.verifiedPersonalSource(volume))
        assertEquals(null, year.verifiedPersonalSource("$oldVolume#page=10"))
        assertEquals(null, year.annualDeclarationFallback("LINKED"))
        assertEquals(volume, year.annualDeclarationFallback("UNLINKED"))
        assertEquals(oldVolume, year.copy(year = 2025).annualDeclarationFallback("UNLINKED"))
        val example = year.copy(dataMode = "EXAMPLE")
        assertEquals(null, example.verifiedPersonalSource("$volume#page=81"))
        assertEquals("$volume#page=1", example.annualDeclarationFallback("LINKED"))
        assertEquals(volume, example.annualDeclarationFallback("UNLINKED"))
        assertEquals(null, example.copy(year = 2027).annualDeclarationFallback("LINKED"))
    }

    @Test fun sourceCaptionUsesOnlyThePdfPageSuppliedInTheDownloadLink() {
        val pdf = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo=187346&fileNum=3"
        val entry = "https://www.assembly.go.kr/portal/cnts/cntsCont/dataA.do?cntsDivCd=NAMGZN&pdfClsCd=CPR&pdfId=379837"
        assertEquals(pdf, verifiedDeclarationSource("OFFICIAL", "LINKED", pdf))
        assertEquals(entry, verifiedDeclarationSource("OFFICIAL", "LINKED", entry))
        assertEquals(17, gazettePdfPage("$pdf#page=17"))
        listOf(pdf, "$pdf#page=0", "$pdf#section=17", "$entry#page=17").forEach {
            assertEquals(null, gazettePdfPage(it))
        }
        listOf(pdf.replace("https://", "http://"), pdf.replace("lnp.nanet.go.kr", "lnp.nanet.go.kr.example.org"),
            pdf.replace("lnp.nanet.go.kr", "other@lnp.nanet.go.kr"), pdf.replace("fileNum=3", "fileNum=")).forEach {
            assertEquals(null, verifiedDeclarationSource("OFFICIAL", "LINKED", it))
        }
    }

    @Test fun declarationKeepsUnknownCurrentAndKnownPreviousWithoutInventingChanges() {
        val unknown = DeclaredHolding(null, "종목", "SELF", 320, null, null, "UNKNOWN")
        assertEquals("수량 미확인", unknown.amountLabel())
        assertEquals("직전 320주", unknown.comparisonNote("OFFICIAL"))
        val family = unknown.copy(relationship = "SPOUSE", previousShares = null, shares = 80)
        assertEquals("80주", family.amountLabel())
        val compared = unknown.copy(previousShares = 1000, shares = 1240, deltaShares = 240, comparisonStatus = "INCREASE")
        assertEquals("1,240주", compared.amountLabel())
        assertEquals("직전 1,000주 · 240주 증가", compared.comparisonNote("OFFICIAL"))
        assertEquals(null, compared.comparisonNote("EXAMPLE"))
        assertEquals("직전 1,000주", compared.copy(comparisonStatus = "UNKNOWN").comparisonNote("OFFICIAL"))
        assertEquals(null, family.comparisonNote("OFFICIAL"))
        val zero = compared.copy(shares = 0, deltaShares = -1000L, comparisonStatus = "DECREASE", reportPresence = ReportPresence.CURRENT)
        assertEquals("신고 기준일 미보유", zero.amountLabel())
        assertEquals("직전 1,000주 · 이번 0주 · 1,000주 감소", zero.comparisonNote("OFFICIAL"))
        assertEquals("수량 미확인", zero.copy(reportPresence = ReportPresence.PREVIOUS_ONLY).amountLabel())
        assertEquals("수량 미확인", zero.copy(reportPresence = ReportPresence.UNKNOWN).amountLabel())
        val reduced = zero.copy(previousShares = 10, shares = 6, deltaShares = -4)
        assertEquals("직전 10주 · 이번 6주 · 4주 감소", reduced.comparisonNote("OFFICIAL"))
        val fraction = zero.copy(previousShares = null, previousSharesExact = "4.167491", deltaShares = null,
            deltaSharesExact = "-4.167491")
        assertEquals("직전 4.167491주 · 이번 0주 · 4.167491주 감소", fraction.comparisonNote("OFFICIAL"))
        assertEquals("직전 4.167491주 · 이번 0주", fraction.copy(comparisonStatus = "UNKNOWN").comparisonNote("OFFICIAL"))
        assertEquals("직전 4.167491주", fraction.copy(shares = null, reportPresence = ReportPresence.PREVIOUS_ONLY).comparisonNote("OFFICIAL"))
    }

    @Test fun filingStatementAndAnnualComparisonHaveDistinctEvidence() {
        val same = DeclaredHolding("005930", "표본", "SELF", 10, 6, -4, "DECREASE",
            ReportPresence.CURRENT, reportedDeltaSharesExact = "-4.000")
        assertEquals("직전 10주 · 이번 6주", same.comparisonNote("OFFICIAL"))
        assertEquals("신고서 기재 · 4주 감소", same.reportedChangeNote())
        val different = same.copy(reportedDeltaSharesExact = "-3")
        assertEquals("직전 신고 대비 · 직전 10주 · 이번 6주 · 4주 감소", different.comparisonNote("OFFICIAL"))
        assertEquals("신고서 기재 · 3주 감소", different.reportedChangeNote())
        val unmatched = same.copy(stockCode = null, previousShares = null, shares = 0, deltaShares = null,
            comparisonStatus = "UNKNOWN", reportedDeltaSharesExact = "-4.167491")
        assertEquals(null, unmatched.comparisonNote("OFFICIAL"))
        assertEquals("신고서 기재 · 4.167491주 감소", unmatched.reportedChangeNote())
        assertEquals(null, unmatched.copy(reportPresence = ReportPresence.PREVIOUS_ONLY).reportedChangeNote())
    }

    @Test fun partyCountDistinguishesVerifiedZeroPartialCountsAndMissingRecords() {
        fun label(count: Int?, coverage: String) =
            AssemblyParty("p", "정당", 1, 1, count, coverage).stockCountLabel()
        assertEquals("0종목", label(0, "COMPLETE"))
        assertEquals("2종목 · 일부 자료", label(2, "PARTIAL"))
        assertEquals("보유 자료 미확인", label(null, "UNAVAILABLE"))
    }

    @Test fun shareChangesUseOnlyTheReportedDifference() {
        val row = AssemblyStock("005930", "테스트", 2, 1920, null, null)
        assertEquals("2명 · 1,920주", row.quantityLabel(showChange = false))
        assertEquals("2명 · 1,920주 · 증감 미확인", row.quantityLabel(showChange = true))
        assertEquals("2명 · 1,920주 · 0주 변동 없음", row.copy(deltaShares = 0).quantityLabel(true))
    }
}
