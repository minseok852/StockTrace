"""Local rendering fixture for the nine Figma frames. Bind only to loopback."""
import json
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import gettempdir
from urllib.parse import urlsplit, parse_qs

day = "2026-11-25"
as_of = "2026-11-25T10:21:00+09:00"
flags = Path(gettempdir()) / "stocktrace-home-qa-device"
stocks = []
for code, name, price, change, shares in [
    ("005930", "삼성전자", 174700, -7.76, 12450000),
    ("000660", "SK하이닉스", 218000, -1.36, 8320000),
    ("005380", "현대차", 246500, 0, 2160000),
]:
    stocks.append(dict(stockCode=code, stockName=name, companyName=name,
        quote=dict(kind="CLOSE", priceKrw=price, changePercent=change, volumeShares=shares,
                   tradingDate=day, source="QA", asOf=None, fetchedAt=as_of)))


class Fixture(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlsplit(self.path)
        path = url.path.removeprefix("/api/v1/")
        query = parse_qs(url.query)
        status = 200
        if path == "market/indicators":
            if (flags / "market-delay").exists():
                time.sleep(8)
            body = dict(items=[dict(symbol=s, unit=u, source="QA", status="AVAILABLE",
                value=v, changePercent=p, changeValue=d, referenceDate=day, fetchedAt=as_of)
                for s, u, v, p, d in [("KOSPI", "POINT", 2645.8, .62, None),
                ("KOSDAQ", "POINT", 842.35, -.41, None), ("USD_KRW", "KRW_PER_USD", 1384.5, None, 3.2)]])
            if (flags / "market-failure").exists():
                status, body = 503, dict(code="SERVICE_UNAVAILABLE")
        elif path == "disclosures":
            body = dict(items=[dict(receiptNo="20260731000755", filedOn="2026-07-31", stockCode="005930",
                companyName="삼성전자", reporterName="노태문", position="대표사장", isCorrection=False,
                holdingDeltaShares=3045, direction="INCREASE")])
        elif path == "stocks/rankings":
            sort = query.get("sort", ["VOLUME"])[0]
            indexes = {"VOLUME": [0, 1, 2], "GAINERS": [], "LOSERS": [0, 1], "MOST_VIEWED": [1, 2, 0]}[sort]
            body = dict(items=[dict(rank=i + 1, stock=stocks[b], viewerCount=[128, 96, 74][i]
                if sort == "MOST_VIEWED" else None) for i, b in enumerate(indexes)], asOf=as_of, nextCursor=None)
        elif path == "insider-trades/rankings":
            if query.get("side") == ["SELL"]:
                items = [dict(rank=1, stock=stocks[2], amountKrw=96000000, executiveCount=2)]
            else:
                items = [dict(rank=i + 1, stock=s, amountKrw=[720000000, 480000000, 96000000][i],
                    executiveCount=4-i) for i, s in enumerate(stocks)]
            body = dict(items=items, asOf=as_of, nextCursor=None, period={"from": "2026-10-27", "to": day})
        else:
            status, body = 404, dict(code="NOT_FOUND")
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 18766), Fixture).serve_forever()
