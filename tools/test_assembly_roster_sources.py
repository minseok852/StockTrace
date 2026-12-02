import unittest

from assembly_roster_sources import roster_members
from assembly_snapshot import SOURCE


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
