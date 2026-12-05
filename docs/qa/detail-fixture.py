"""Synthetic detail, search and home responses for the isolated Android launcher."""
from collections import Counter
from copy import deepcopy
from http.server import ThreadingHTTPServer
from pathlib import Path
import re
import runpy
from threading import Lock
from urllib.parse import parse_qs, urlsplit

search = runpy.run_path(str(Path(__file__).with_name("search-fixture.py")))
catalog = {x["stockCode"]: x for x in search["catalog"]}
period = {"from": "2026-10-27", "to": "2026-11-25"}
day = "2026-11-25"
people = [("노태문", 3045, 230000, "BUY"), ("양준철", -1250, 270000, "SELL")]
names = {"BUY": "장내매수", "SELL": "장내매도"}
guard = Lock()
counts = Counter()


def trade(index):
    name, shares, unit, side = people[index]
    return dict(receiptNo=f"2026112500000{index+1}", rowNo=1, filedOn=day, stockCode="005930",
                companyName="삼성전자", reporterName=name, position="임원", reason=names[side],
                tradeType=side, changedOn="2026-11-23", deltaShares=shares,
                unitPriceKrw=unit, amountKrw=abs(shares)*unit)


def disclosure(i):
    row = trade(i)
    preview = {k: row[k] for k in ("rowNo", "reason", "changedOn", "deltaShares", "unitPriceKrw")}
    return dict(receiptNo=row["receiptNo"], filedOn=day, stockCode="005930", companyName="삼성전자",
                reporterName=row["reporterName"], position="임원", isCorrection=False,
                holdingDeltaShares=row["deltaShares"], direction="INCREASE" if i == 0 else "DECREASE",
                tradePreview=[preview], tradeRowCount=1)


def contribution(code, side):
    i = 0 if side == "BUY" else 1
    row = trade(i)
    if code == "005930":
        return row
    stock = catalog[code]
    shares = {"000660": (1200, -810), "005380": (300, -266)}[code][i]
    price = stock["quote"]["priceKrw"]
    return dict(row, receiptNo=f"20261125{int(code)+i:06}", stockCode=code, companyName=stock["stockName"],
                reporterName="모의 보고자", deltaShares=shares, unitPriceKrw=price, amountKrw=abs(shares)*price)


class DetailFixture(search["SearchFixture"]):
    mode = "normal"

    def do_POST(self):
        path = urlsplit(self.path).path
        if path.startswith("/qa/detail/"):
            mode = path.split("/")[-1]
            if mode not in {"normal", "ranks", "missing", "older", "close", "chart-error", "party-error", "issuer-error", "partial-zero"}:
                return self.reply(400, {})
            with guard:
                DetailFixture.mode = mode
            return self.reply(200, {})
        if re.fullmatch(r"/api/v1/stocks/[0-9A-Z]{6}/views", path):
            if not self.headers.get("Authorization", "").startswith("Bearer "):
                return self.reply(401, {})
            with guard:
                counts["view:" + path.split("/")[-2]] += 1
            self.send_response(204)
            self.end_headers()
            return
        super().do_POST()

    def do_GET(self):
        url = urlsplit(self.path)
        path = url.path.removeprefix("/api/v1/")
        args = {k: v[0] for k, v in parse_qs(url.query).items()}
        mode = DetailFixture.mode
        if path == "/qa/counts":
            with guard:
                return self.reply(200, dict(counts))
        with guard:
            counts[self.path] += 1
        if path == "insider-trades/rankings":
            codes = list(catalog) if mode == "ranks" else ["005930"]
            rows = [dict(rank=i+1, stock=catalog[c], amountKrw=contribution(c, args.get("side", "BUY"))["amountKrw"],
                         executiveCount=1) for i, c in enumerate(codes)]
            return self.reply(200, dict(period=period, items=rows, asOf=day+"T10:21:00+09:00", nextCursor=None))
        if path == "stocks" and "codes" in args:
            rows = [catalog[c] for c in args["codes"].split(",") if c in catalog]
            return self.reply(200, dict(total=len(rows), items=rows, nextCursor=None))
        if path == "disclosures" and "stockCode" in args:
            if mode == "issuer-error":
                return self.reply(503, {"code": "SERVICE_UNAVAILABLE"})
            rows = [disclosure(i) for i in range(2)] if args["stockCode"] == "005930" else []
            return self.reply(200, dict(items=rows, counts=dict(total=len(rows), increase=len(rows)//2,
                decrease=len(rows)//2, unchanged=0, unknown=0), period=None, nextCursor=None))
        if path.startswith("disclosures/"):
            receipt = path.split("/")[-1]
            for i in range(len(people)):
                row = trade(i)
                if row["receiptNo"] == receipt:
                    return self.reply(200, dict(disclosure(i), transactions=[dict(row, securityType="보통주")]))
            return self.reply(404, {"code": "NOT_FOUND"})
        if path == "insider-trades":
            latest = args.get("period") == "LATEST_COMPLETE" and "to" not in args
            pinned = args.get("to") == period["to"] and "period" not in args
            if args.get("scope") != "RANKED_EXECUTIVES" or args.get("days") != "30" or not (latest or pinned):
                return self.reply(400, {"code": "INVALID_QUERY"})
            code, side = args.get("stockCode"), args.get("tradeType")
            rows = [contribution(code, side)] if code in catalog and side in names and (mode == "ranks" or code == "005930") else []
            return self.reply(200, dict(items=rows, period=period, nextCursor=None))
        if path == "assembly/years":
            return self.reply(200, {"items": [dict(year=2026, referenceDate="2025-12-31", dataMode="EXAMPLE")]})
        if path == "assembly/members" and args.get("stockCode") == "005930" and args.get("year") == "2026":
            rows = [dict(memberId=str(i), name=name, partyName="예시 정당") for i, name in enumerate(["의원 가나다", "의원 라마바"])]
            return self.reply(200, dict(year=2026, referenceDate="2025-12-31", dataMode="EXAMPLE",
                                        total=2, items=rows, nextCursor=None))
        if path.startswith("assembly/stocks/"):
            c = path.split("/")[2]
            if mode == "party-error":
                return self.reply(503, {"code": "SERVICE_UNAVAILABLE"})
            if c == "005380":
                return self.reply(404, {"code": "NOT_FOUND"})
            rows = [] if c != "005930" else [dict(partyId="test", partyName="예시 정당", holderCount=2, shares=1920)]
            count = 2 if rows else 0
            return self.reply(200, dict(year=2026, referenceDate="2025-12-31", dataMode="EXAMPLE",
                stockCode=c, stockName=catalog[c]["stockName"], coverage="PARTIAL" if mode == "partial-zero" or rows else "COMPLETE",
                holderCount=count, shares=1920 if rows else 0, items=rows))
        parts = path.split("/")
        if len(parts) >= 2 and parts[0] == "stocks" and parts[1] in catalog:
            c = parts[1]
            stock = deepcopy(catalog[c])
            quote = stock["quote"]
            close = quote["priceKrw"]
            close_day = {"older": "2026-11-19", "close": "2026-11-24"}.get(mode, day)
            delta = {"005930": 800, "000660": -3000, "005380": 0}[c]
            quote.update(source="QA", tradingDate=close_day, previousCloseKrw=close-delta, changeKrw=delta,
                         changePercent=round(100*delta/(close-delta), 2))
            if parts[2:] == ["chart"]:
                if mode == "chart-error":
                    return self.reply(503, {"code": "SERVICE_UNAVAILABLE"})
                points = [] if mode == "missing" else [
                    dict(date=d, priceKrw=p) for d, p in [("2026-11-03", close-1500),
                    ("2026-11-06", close+1800), ("2026-11-18", close-700), (close_day, close)]]
                return self.reply(200, dict(stockCode=c, period=period, source="QA",
                    status="AVAILABLE" if points else "UNAVAILABLE", points=points))
            if len(parts) == 2:
                if mode == "missing":
                    stock["quote"] = dict(kind="UNAVAILABLE", priceKrw=None, tradingDate=None, source="QA",
                        changeKrw=None, changePercent=None, volumeShares=None, fetchedAt=None, asOf=None)
                return self.reply(200, stock)
        super().do_GET()


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 18769), DetailFixture).serve_forever()
