"""Independent offline and loopback HTTP checks for the two local public filings.

Source page indexes must be built from the official PDFs separately from the publisher.
No source PDF, extracted holdings, or local CSV is copied into version control.
"""
import argparse
import csv
import hashlib
import json
import re
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen


def rows(path):
    with path.open(encoding="utf-8-sig", newline="") as file:
        return list(csv.DictReader(file))


def load(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def actual_positions(member):
    return member.get("holdings") or []


def page_index(folder, year):
    file=folder/f"{year}-member-pages.json"
    if file.is_file():
        return load(file)
    from pypdf import PdfReader
    header=re.compile(r"소속\s*국회\s*직위\s*(?:국회의원|국회의장|국회부의장)\s*성명\s*([가-힣 ]+?)(?:\s*\n|\s*\()")
    index={}
    for page_number,page in enumerate(PdfReader(folder/f"{year}.pdf").pages,1):
        match=header.search(page.extract_text())
        if match:
            name=match[1].replace(" ","")
            assert name not in index
            index[name]=[page_number]
    return index


def qualified_members(members, code, party=None):
    quantities = {}
    for m in members:
        if party is not None and m["party"] != party:
            continue
        n = sum(h["quantity"] for h in actual_positions(m)
                if h["position"]["relationship"] == "SELF" and h["position"]["code"] == code
                and h["quantity"] is not None and h["quantity"] > 0)
        if n:
            quantities[m["id"]] = n
    return quantities


def offline(args, edition, previous):
    y = edition["year"]
    members = edition["members"]
    index = page_index(args.output,y)
    raw = rows(args.csv/f"{y}-listed-stock-rows.csv")
    assert edition["referenceDate"] == f"{y-1}-12-31" and edition["mode"] == "OFFICIAL"
    assert len(members) == len({m["id"] for m in members}) == len(index) == {2025:299, 2026:287}[y]
    assert set(index) == {m["name"] for m in members}
    verified = {r["memberName"]: r["partyId"] for r in rows(args.party) if int(r["year"])==y}
    assert {m["name"]:m["party"] for m in members if m["party"] is not None} == verified
    source = f"https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo={168626 if y==2025 else 187346}&fileNum=3"
    csv_names = {r["memberName"] for r in raw}
    owner_map = {"본인":"SELF","배우자":"SPOUSE"}
    raw_groups = {(r["memberName"],owner_map.get(r["reportedRelationship"],"FAMILY")) for r in raw}
    categories = Counter()
    actual_groups = set()
    for m in members:
        assert not m["id"].startswith("ex-") and "예시" not in m["name"]
        if m["holdings"] is None:
            assert m["url"] is None
            continue
        assert m["url"] == source + f"#page={index[m['name']][0]}"
        assert m["name"] in csv_names
        for h in m["holdings"]:
            p = h["position"]
            actual_groups.add((m["name"],p["relationship"]))
            categories["positions"]+=1
            categories["mapped"]+=p["code"] is not None
            categories["unknownQty"]+=h["quantity"] is None
            categories["explicitZero"]+=h["quantity"]==0
        if m["id"] in previous:
            assert m["name"] == previous[m["id"]]["name"]
    assert csv_names == {m["name"] for m in members if m["holdings"] is not None}
    assert raw_groups == actual_groups, (raw_groups ^ actual_groups)
    members_by_name = {m["name"]:m for m in members}
    checks = [("고동진","SELF","005930",48500,36000),("고동진","SPOUSE","005930",13433,13683),
              ("고동진","FAMILY","005930",11853,12073),("안철수","SELF","053800",1860000,1860000),
              ("윤종오","SELF","005380",70,70)]
    for name, relationship, code, first, second in checks:
        holdings = actual_positions(members_by_name[name])
        assert [h["quantity"] for h in holdings
                if (h["position"]["code"],h["position"]["relationship"])==(code,relationship)] == [first if y==2025 else second]
    if y==2025:
        assert any(h["position"]["code"]=="005940" and h["quantity"]==0 for h in actual_positions(members_by_name["고동진"]))
    return dict(year=y, referenceDate=edition["referenceDate"], reporters=len(index), csvRows=len(raw),
                linked=len(csv_names), partyVerified=len(verified), partyUnknown=len(members)-len(verified),
                pdfSHA256=sha(args.output/f"{y}.pdf"), csvSHA256=sha(args.csv/f"{y}-listed-stock-rows.csv"),
                sourcePositions=dict(categories), crossEditionIds=len(previous.keys() & {m["id"] for m in members}))


def http(args, edition, previous):
    y = edition["year"]
    members = edition["members"]
    byid = {m["id"]:m for m in members}
    def fetch(path, **params):
        encoded = urlencode(dict(year=y,**params))
        with urlopen(f"http://127.0.0.1:{args.port}/api/v1/assembly/{path}?{encoded}",timeout=30) as response:
            assert response.status == 200
            data=json.load(response)
        assert (data["year"],data["dataMode"],data["referenceDate"])==(y,"OFFICIAL",edition["referenceDate"])
        return data
    def all_pages(path, **params):
        pages=[]
        seen=set()
        while True:
            p=fetch(path, limit=50, **params)
            pages.append(p)
            token=p.get("nextCursor")
            if not token:
                break
            assert token not in seen, "repeated cursor"
            seen.add(token)
            params["cursor"]=token
        values=[row for p in pages for row in p["items"]]
        if "total" in pages[0]:
            assert len(values)==pages[0]["total"]
        return values, pages[0].get("coverage")
    public,_=all_pages("members")
    assert len(public)==len(byid) and {m["memberId"] for m in public}==byid.keys()
    def inspect_member(m):
        uid=m["memberId"]
        raw=byid[uid]
        detail=fetch(f"members/{uid}/holdings")
        assert detail["sourceUrl"]==raw["url"] and detail["memberId"]==uid
        assert detail["name"]==raw["name"] and m["partyId"]==raw["party"]==detail["partyId"]
        assert m["reportStatus"]==("UNLINKED" if raw["holdings"] is None else "LINKED")
        assert detail["previousYear"]==(2025 if y==2026 else None)
        if raw["holdings"] is None:
            assert not detail["items"]
            return
        def identified(member):
            amounts=defaultdict(list)
            for h in actual_positions(member):
                p=h["position"]
                if p["code"]:
                    amounts[(p["owner"],p["code"],p["relationship"])].append(h["quantity"])
            return {k:sum(nums) if None not in nums else None for k,nums in amounts.items()}
        cur=identified(raw)
        old=identified(previous[uid]) if uid in previous else {}
        expected=Counter((code,rel,old.get((owner,code,rel)),cur.get((owner,code,rel)))
                         for owner,code,rel in cur.keys()|old.keys())
        got=Counter((r["stockCode"],r["relationship"],r["previousShares"],r["shares"])
                    for r in detail["items"] if r["stockCode"])
        assert got==expected,(y,uid,"annual identified rows")
        unmatched=Counter((h["position"]["name"],h["position"]["relationship"],None,h["quantity"])
                          for h in actual_positions(raw) if h["position"]["code"] is None)
        if uid in previous:
            unmatched.update((h["position"]["name"],h["position"]["relationship"],h["quantity"],None)
                             for h in actual_positions(previous[uid]) if h["position"]["code"] is None)
        received=Counter((r["stockName"],r["relationship"],r["previousShares"],r["shares"])
                         for r in detail["items"] if r["stockCode"] is None)
        assert unmatched==received,(y,uid,"unmapped positions or invented annual comparison")
        for r in detail["items"]:
            old_qty,now=r["previousShares"],r["shares"]
            delta=None if None in (old_qty,now) else now-old_qty
            assert r["deltaShares"]==delta
            assert r["comparisonStatus"]==("UNKNOWN" if delta is None else
                                          "DECREASE" if delta<0 else "INCREASE" if delta>0 else "UNCHANGED")
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(inspect_member,public))
    stock_rows,coverage=all_pages("stocks")
    codes={p["position"]["code"] for m in members for p in actual_positions(m) if p["position"]["code"]
           and p["position"]["relationship"]=="SELF" and (p["quantity"] or 0)>0}
    assert len(stock_rows)==len(codes) and {r["stockCode"] for r in stock_rows}==codes
    def check_stocks(row):
        code=row["stockCode"]
        expected=qualified_members(members,code)
        detail=fetch(f"stocks/{code}/parties")
        holders,_=all_pages("members",stockCode=code)
        assert {m["memberId"] for m in holders}==expected.keys()
        assert sum(expected.values())==row["shares"]==detail["shares"]
        assert len(expected)==row["holderCount"]==detail["holderCount"]
        pg=defaultdict(list)
        for uid,qty in expected.items():
            pg[byid[uid]["party"]].append(qty)
        if None in pg:
            assert detail["coverage"]=="PARTIAL"
            del pg[None]
        assert {k:(len(v),sum(v)) for k,v in pg.items()}=={r["partyId"]:(r["holderCount"],r["shares"]) for r in detail["items"]}
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(check_stocks,stock_rows))
    parties=fetch("parties")["items"]
    for p in parties:
        pid=p["partyId"]
        roster,_=all_pages("members",partyId=pid)
        assert {m["memberId"] for m in roster}=={m["id"] for m in members if m["party"]==pid}
        assert len(roster)==p["memberCount"]
        stocks,part_coverage=all_pages("stocks",partyId=pid)
        assert part_coverage==p["coverage"]
        if any(m["party"] is None for m in members):
            assert part_coverage!="COMPLETE"
        assert p["stockCount"]==(len(stocks) if stocks or part_coverage=="COMPLETE" else None)
        expected={code:values for code in codes if (values:=qualified_members(members,code,pid))}
        assert {s["stockCode"]:(s["holderCount"],s["shares"]) for s in stocks}=={c:(len(v),sum(v.values())) for c,v in expected.items()}
    return dict(year=y, coverage=coverage, memberDetails=len(public), partyGroups=len(parties), stocks=len(codes),
                selfStockHolders=sum(r["holderCount"] for r in stock_rows), selfShares=sum(r["shares"] for r in stock_rows))


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--snapshot",type=Path,required=True)
    parser.add_argument("--party",type=Path,required=True)
    parser.add_argument("--csv",type=Path,default=Path("C:/stocktrace/docs/assembly-data"))
    parser.add_argument("--output",type=Path,default=Path("build/official-assembly-qa"))
    parser.add_argument("--port",type=int)
    args=parser.parse_args()
    baseline=load(args.snapshot)
    evidence={"snapshotSha256":sha(args.snapshot),"source":[],"http":[]}
    previous={}
    for edition in sorted(baseline["years"],key=lambda e:e["year"]):
        evidence["source"].append(offline(args,edition,previous))
        if args.port:
            evidence["http"].append(http(args,edition,previous))
        previous={m["id"]:m for m in edition["members"]}
    report=args.output/f"audit-{args.port or 'offline'}.json"
    report.write_text(json.dumps(evidence,ensure_ascii=False,indent=2),encoding="utf-8")
    print(report)
