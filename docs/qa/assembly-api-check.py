"""Verify public assembly aggregates and save the local 18778 sample used for Android QA."""
import json
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen


BASE = "http://127.0.0.1:18778/api/v1/assembly/"
OUT = Path("build/assembly-tracking-qa")


def read(path, **query):
    with urlopen(BASE + path + ("?" + urlencode(query) if query else ""), timeout=30) as response:
        assert response.status == 200
        return json.load(response)


def inspect():
    years = read("years")["items"]
    evidence = {"years": years, "snapshots": []}
    for edition in years:
        year = edition["year"]
        def scoped(path, **query):
            reply = read(path, year=year, **query)
            assert all(reply[k] == edition[k] for k in ("year", "dataMode", "referenceDate"))
            return reply

        parties = scoped("parties")
        members = scoped("members", limit=50)
        assert len(members["items"]) == members["total"]
        holdings = {m["memberId"]: scoped("members/" + m["memberId"] + "/holdings") for m in members["items"]}
        stocks = scoped("stocks", limit=50)
        by_stock = {}
        for stock in stocks["items"]:
            code = stock["stockCode"]
            detail = scoped("stocks/" + code + "/parties")
            holders = scoped("members", stockCode=code, limit=50)
            self_rows = [(uid,r) for uid,h in holdings.items() for r in h["items"]
                         if r["relationship"]=="SELF" and r["stockCode"]==code and r["shares"] is not None and r["shares"]>0]
            assert {uid for uid,_ in self_rows} == {m["memberId"] for m in holders["items"]}
            assert stock["holderCount"] == detail["holderCount"] == holders["total"]
            assert sum(r["shares"] for _,r in self_rows) == detail["shares"] == stock["shares"]
            by_stock[code] = {"parties": detail, "members": holders}
        by_party = {}
        for party in parties["items"]:
            pid = party["partyId"]
            rows = scoped("stocks", partyId=pid, limit=50)
            roster = scoped("members", partyId=pid, limit=50)
            assert roster["total"] == party["memberCount"]
            if party["stockCount"] is not None:
                assert len(rows["items"]) == party["stockCount"]
            by_party[pid] = {"stocks": rows, "members": roster}
        evidence["snapshots"].append(dict(edition=edition, parties=parties, stocks=stocks, members=members,
                                          holdings=holdings, partyQueries=by_party, stockQueries=by_stock))
    return evidence


if __name__=="__main__":
    OUT.mkdir(parents=True,exist_ok=True)
    actual=inspect()
    (OUT/"assembly-api.json").write_text(json.dumps(actual,indent=2,ensure_ascii=False),encoding="utf-8")
    print([(s["edition"]["year"], s["edition"]["dataMode"], len(s["parties"]["items"]), s["members"]["total"]) for s in actual["snapshots"]])
