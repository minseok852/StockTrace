import unittest

from assembly_roster_sources import roster_members, attach_verified_holdings, attach_pdf_fractions
from assembly_snapshot import SOURCE, Declaration


class RosterSourcesTest(unittest.TestCase):
    def setUp(self):
        self.url = SOURCE.format("187346") + "#page=17"
        self.row = dict(year="2026", memberName="가상", assemblyId="test",
                        partyId="other", sourceUrl="https://example.test/evidence",
                        declarationSource=self.url)
        self.identities = [dict(year="2026", memberName="가상", assemblyId="test")]

    def members(self, rows):
        return roster_members(2026, rows, self.identities, {"가상": 17})

    def test_verified_source_only(self):
        self.assertEqual(self.members([self.row]), [dict(id="test", name="가상", party="other",
            holdings=None, url=None, declarationSourceUrl=self.url)])

    def test_exact_pdf_quantity_requires_matching_stock_owner_and_current_row(self):
        declaration = Declaration("국회의원", 17)
        declaration.rows["배우자"] = ["표본 10.709951주(1주 증가)"]
        row = dict(position=dict(name="표본", owner="2026/배우자", relationship="SPOUSE"), quantity=None)
        member = dict(name="가상", holdings=[row])
        attach_pdf_fractions(member, 2026, declaration, {})
        self.assertEqual("10.709951", row["quantityExact"])
        for change in (dict(name="유사"), dict(owner="self"), dict(relationship="FAMILY")):
            wrong = dict(member, holdings=[dict(row, position=dict(row["position"], **change))])
            with self.assertRaises(ValueError):
                attach_pdf_fractions(wrong, 2026, declaration, {})

    def test_reported_deltas_require_unambiguous_source_and_matching_reference(self):
        texts = ["ETF(ADR) 0주(4.167491주 감 소), 가상 0.25주(0.250주 증가), 영 2주(0주 감소), "
                 "미기재 4주, 모호 4주(1,2주 감소), 겹침 1주(3주 감소) 외국 2주(1주 증가)"]
        from assembly_snapshot import position_fields
        declaration = Declaration("국회의원", 17)
        declaration.rows["본인"] = texts
        def read(reference):
            rows = [dict(position=dict(name=name, owner="self", relationship="SELF"), quantity=whole)
                    for name, whole, _ in position_fields(texts)]
            attach_pdf_fractions(dict(name="가상", holdings=rows), 2026, declaration, {}, reference)
            return [r.get("reportedDeltaSharesExact") for r in rows]
        self.assertEqual(["-4.167491", "0.250", "0", None, None, None],
                         read({("가상","본인"): texts}))
        self.assertEqual([None] * 6, read({("가상","본인"): [texts[0].replace("4.167491", "4.17")]}))
        self.assertEqual([None] * 6, read({("가상","배우자"): texts}))

    def test_only_source_verified_children_enter_the_spouse_and_children_filter(self):
        for relationship, expected in [("장녀", "CHILD"), ("모", "OTHER_FAMILY")]:
            declaration = Declaration("국회의원", 17)
            declaration.rows[relationship] = ["표본 1주"]
            row = dict(position=dict(name="표본", owner="audited-person", relationship="FAMILY"), quantity=1)
            attach_pdf_fractions(dict(name="가상", holdings=[row]), 2026, declaration,
                                 {("2026", "가상", relationship): "audited-person"})
            self.assertEqual(expected, row["familyRole"])

    def test_holdings_are_joined_by_release_and_id_only_with_matching_evidence(self):
        roster = dict(year=2026, mode="OFFICIAL", referenceDate="2025-12-31", members=self.members([self.row]))
        holdings = [dict(position=dict(name="가상", code=None, owner="spouse", relationship="SPOUSE"), quantity=0),
                    dict(position=dict(name="미확인", code=None, owner="self", relationship="SELF"), quantity=None)]
        member = dict(id="test", name="가상", party="other", url=self.url, holdings=holdings)
        candidate = dict(roster, members=[member])
        joined = attach_verified_holdings(roster, candidate)
        self.assertEqual(joined["members"][0]["holdings"], holdings)
        self.assertEqual(joined["members"][0]["url"], self.url)
        missing = attach_verified_holdings(roster, dict(candidate, members=[dict(member, holdings=None, url=None)]))
        self.assertIsNone(missing["members"][0]["holdings"])
        self.assertEqual(self.url, missing["members"][0]["declarationSourceUrl"])
        for invalid in (dict(candidate, year=2025), dict(candidate, referenceDate="2024-12-31"),
                        dict(candidate, mode="EXAMPLE"), dict(candidate, members=[]),
                        *(dict(candidate, members=[dict(member, **changes)]) for changes in
                          (dict(id="another"), dict(url=self.url+"0"), dict(name="다른이"), dict(party=None)))):
            with self.assertRaises(ValueError):
                attach_verified_holdings(roster, invalid)

    def test_mismatches_do_not_publish(self):
        for change in (dict(year="2025"), dict(memberName="다른"), dict(assemblyId="other"),
                       dict(declarationSource=""), dict(declarationSource=self.url.replace("17", "18")),
                       dict(declarationSource=self.url.replace("187346", "168626")),
                       dict(declarationSource=self.url.replace("nanet.go.kr", "example.test"))):
            with self.subTest(change=change), self.assertRaises(ValueError):
                self.members([self.row | change])
        for rows in ([], [self.row, self.row]):
            with self.assertRaises(ValueError):
                self.members(rows)
