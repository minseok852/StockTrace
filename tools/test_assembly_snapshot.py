import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import assembly_snapshot as annual
from assembly_snapshot import member_header, positions, read_quantity, stock_cells


class OfficialTablesTest(unittest.TestCase):
    def test_exact_fraction_is_parsed_from_current_quantity_only(self):
        self.assertEqual(annual.position_fields(["다우 10.709951주(0.1주 감소), 영 0주, 미기재"]), [
            ("다우", None, "10.709951"), ("영", 0, None), ("미기재", None, None)])
    def test_multi_asset_zero_parenthetic_change_and_split_page(self):
        rows = ["삼성전자 0주(9주 감소), SK하이", "닉스 1,240주(20주 증가), 외국A 0.25주",
                "안랩 1,860,000주"]
        self.assertEqual(positions(rows), [
            ("삼성전자", 0), ("SK하이 닉스", 1240), ("외국A", None), ("안랩", 1860000)])
        self.assertEqual(read_quantity("ETF(ADR) 3주(1주 증가)"), ("ETF(ADR)", 3))
        self.assertEqual(read_quantity("읽기 어려움"), ("읽기 어려움", None))
        self.assertEqual(read_quantity("상장사 7주(7주 증가) 등"), ("상장사", 7))

    def test_member_markers_distinguish_next_office_and_identity(self):
        self.assertEqual(member_header("소속\n국회 \n직위\n국회의원\n성명\n홍길동\n(단위 : 천원)"),
                         ("국회의원", "홍길동"))
        self.assertEqual(member_header("소속\n국회사무처\n직위\n사무총장\n성명\n가나다\n(단위 : 천원)"),
                         ("사무총장", "가나다"))
        self.assertIsNone(member_header("본문에 국회의원과 성명을 언급"))

    def test_pdf_table_uses_grid_for_owner_and_amount_not_adjacent_won_or_reason(self):
        words = [(2,10,7,15,"배우자"), (12,10,28,15,"상장주식"), (32,6,38,11,"삼성전자"),
                 (32,15,42,20,"1,000주"), (55,10,58,15,"9000"), (32,26,44,30,"다른행")]
        vertical = [(x,0,40) for x in (0,10,30,50,60)]
        horizontal = [(y,0,60) for y in (0,23,40)]
        self.assertEqual(stock_cells(words, vertical, horizontal), [("배우자", "삼성전자 1,000주")])

    def test_reference_master_rejects_missing_rows_before_resolving_a_name(self):
        with TemporaryDirectory() as temp:
            path = Path(temp) / "master.json"
            path.write_text('[{"basDt":"20241230","mrktCtg":"KOSPI","itmsNm":"S","srtnCd":"111111","isinCd":"X"}]')
            with self.assertRaisesRegex(ValueError, "differs"):
                annual.security_names({2025:path})

    def test_snapshot_requires_full_roster_and_retains_unlinked_unmapped_and_explicit_zero(self):
        import hashlib
        year = 2025
        pdf = b"fixture PDF"
        roster = {"A": annual.Declaration("국회의원", 3), "B": annual.Declaration("국회의원", 7),
                  "C": annual.Declaration("국회의원", 12)}
        roster["A"].rows["본인"] = ["국내주 0주(3주 감소), 기타주 1.5주"]
        roster["A"].rows["배우자"] = ["국내주 5주"]
        roster["C"].rows["본인"] = ["국내주 10주"]
        reference = {("A","본인"):roster["A"].rows["본인"], ("A","배우자"):roster["A"].rows["배우자"],
                     ("C","본인"):["국내주 100주"]}
        with TemporaryDirectory() as temp, patch.dict(annual.YEARS, {year:("1",3,"20241230")}, clear=True), \
                patch.dict(annual.PDF_HASHES, {year:hashlib.sha256(pdf).hexdigest()}), \
                patch.object(annual, "read_pdf", return_value=roster), \
                patch.object(annual, "security_names", return_value={year:{"국내주":("123456","국내주")}}), \
                patch.object(annual, "annual_rows", return_value=(reference, {k:[i] for i,k in enumerate(reference)})), \
                patch.object(annual, "annual_members", return_value={(n,d.office) for n,d in roster.items()}) as members:
            root = Path(temp)
            (root / "2025.pdf").write_bytes(pdf)
            result, audit = annual.build_snapshot(root, root, {}, {(year,"A"):"known-id"}, {})
            a, b, c = result["years"][0]["members"]
            self.assertEqual("known-id", a["id"])
            self.assertTrue(a["url"].endswith("#page=3"))
            self.assertIsNone(a["party"])
            self.assertEqual([0, None, 5], [h["quantity"] for h in a["holdings"]])
            self.assertIsNone(a["holdings"][1]["position"]["code"])
            self.assertEqual("2025/배우자", a["holdings"][2]["position"]["owner"])
            self.assertIsNone(b["holdings"])
            self.assertIsNone(c["holdings"])
            self.assertEqual(["본인"], audit[0]["rejected"][0]["rejectedRelations"])
            members.return_value = {("A","국회의원")}
            with self.assertRaisesRegex(ValueError, "roster differs"):
                annual.build_snapshot(root, root, {}, {}, {})


if __name__ == "__main__":
    unittest.main()
