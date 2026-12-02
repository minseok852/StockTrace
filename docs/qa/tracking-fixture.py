"""Loopback-only synthetic tracking fixture. Run with Python 3; no Firebase or external traffic."""
from datetime import date, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from collections import deque
import json
import sys
import time
from urllib.parse import urlsplit, parse_qs

AS_OF = date(2026, 7, 31)
MODES = {"figma", "zero", "missing", "unavailable", "summary-error", "list-error", "reports-error", "pages",
         "append-error", "expired", "published", "first-delay", "append-delay"}
mode = "figma"
requests_seen = deque(maxlen=128)


def report(no, day, code, name, person, role, reason, qty, delta, direction, count=1):
    return dict(receiptNo=no, filedOn=day, stockCode=code, companyName=name, reporterName=person,
                position=role, isCorrection=False, holdingDeltaShares=delta, direction=direction,
                tradeRowCount=count, tradePreview=[] if count is None else [
                    dict(rowNo=1, changedOn="2026-07-10", reason=reason, deltaShares=qty, unitPriceKrw=None)
                ])


def trade(r, row, kind, reason, qty):
    return {**{k: r[k] for k in ("receiptNo", "filedOn", "stockCode", "companyName", "reporterName", "position")},
            "rowNo": row, "tradeType": kind, "reason": reason, "changedOn": "2026-07-10",
            "deltaShares": qty, "unitPriceKrw": None, "amountKrw": None}


def records():
    a = report("20260731002365", "2026-07-31", "005930", "삼성전자", "노태문", "대표사장",
               "장내매수", 3045, 3045, "INCREASE")
    b = report("20260729002298", "2026-07-29", "005930", "삼성전자", "양준철", "부사장",
               "장내매도", -1250, -1250, "DECREASE")
    c = report("20260712000001", "2026-07-12", None, "예시기업", "가상나눔재단", "기관 주요주주",
               "수증", 500, 500, "INCREASE")
    reports = [a,b,c]
    trades = [trade(a,1,"BUY","장내매수",3045), trade(b,1,"SELL","장내매도",-1250), trade(c,1,"OTHER","수증",500)]
    if mode == "zero":
        return [], []
    if mode == "missing":
        a.update(holdingDeltaShares=None, direction="UNKNOWN", tradePreview=[], tradeRowCount=None)
        trades[0].update(deltaShares=None, changedOn=None, stockCode=None, position=None, reporterName=None)
    if mode in {"pages","append-error","expired","published","first-delay","append-delay"}:
        a.update(holdingDeltaShares=3052, tradeRowCount=2)
        trades.insert(1,trade(a,2,"OTHER","수증",7))
        for i in range(24):
            r=report("2026072800%04d" % i,"2026-07-28","012345","검증기업%02d" % i,"검증보고자","임원",
                     "장내매도",-10,-10,"DECREASE")
            reports.append(r)
            trades.append(trade(r,1,"SELL","장내매도",-10))
    return reports, trades


class Handler(BaseHTTPRequestHandler):
    def reply(self, code, body):
        if self.path.startswith("/api/v1/"):
            requests_seen.append({"path":self.path, "http":code, "mode":mode})
        data = json.dumps(body, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        global mode
        name = self.path.removeprefix("/_qa/")
        if name not in MODES or self.path != "/_qa/" + name:
            return self.reply(404, {})
        mode = name
        self.reply(200, {"mode": mode})

    def do_GET(self):
        parts = urlsplit(self.path)
        args = {k: v[0] for k,v in parse_qs(parts.query).items()}
        endpoint = parts.path.removeprefix("/api/v1/")
        if parts.path == "/_qa":
            return self.reply(200, {"fixture": "tracking-qa", "mode": mode, "requests":list(requests_seen)})
        if endpoint.startswith("disclosures/"):
            reports, trades = records()
            receipt = endpoint.rsplit("/", 1)[1]
            item = next((r for r in reports if r["receiptNo"] == receipt), None)
            if item is None:
                return self.reply(404, {"code":"NOT_FOUND","message":"접수번호가 없습니다."})
            rows = [dict(rowNo=r["rowNo"], changedOn=r["changedOn"], securityType="보통주",
                         reason=r["reason"], deltaShares=r["deltaShares"], unitPriceKrw=r["unitPriceKrw"],
                         priceComparison=dict(status="BASIS_UNVERIFIED",differenceKrw=None,differencePercent=None))
                    for r in trades if r["receiptNo"] == receipt]
            return self.reply(200, dict(receiptNo=receipt, filedOn=item["filedOn"], reportAsOf=item["filedOn"],
                stockCode=item["stockCode"], companyName=item["companyName"], reporterName=item["reporterName"],
                relationship=None, position=item["position"], ownershipPercent=None, isCorrection=False,
                holdings=dict(previousShares=None,currentShares=None,deltaShares=item["holdingDeltaShares"],changePercent=None),
                transactions=rows, latestReceiptNo=None, comparisonQuote=None, sourceUrl=None))
        if endpoint not in ("disclosures","insider-trades") or "days" not in args:
            return self.reply(503, {"code":"SERVICE_UNAVAILABLE","message":"격리 QA 범위 밖입니다."})
        days = int(args["days"])
        if ("to" in args) == ("period" in args) or ("period" in args and args["period"] != "LATEST_COMPLETE"):
            return self.reply(400, {"code":"INVALID_PERIOD","message":"종료일 또는 최신 완결 기간을 선택하세요."})
        end_date = (date.fromisoformat(args["to"]) if "to" in args else
                    AS_OF + timedelta(days=1) if mode=="published" else AS_OF)
        start = end_date - timedelta(days=days-1)
        period = {"from":start.isoformat(), "to":end_date.isoformat()}
        reports,trades = records()
        reports=[r for r in reports if r["filedOn"] >= period["from"]]
        trades=[r for r in trades if r["filedOn"] >= period["from"]]
        limit=int(args.get("limit","20"))
        offset=int(args.get("cursor","0"))
        direction=args.get("direction","ALL")
        kind=args.get("tradeType","ALL")
        if (mode=="first-delay" and limit==1) or (mode=="append-delay" and offset):
            time.sleep(8)
        if (mode=="unavailable" or (mode=="list-error" and (endpoint=="insider-trades" or direction!="ALL"))
                or (mode=="reports-error" and endpoint=="disclosures" and direction=="ALL" and limit>1)
                or (mode=="summary-error" and endpoint=="disclosures" and direction=="ALL")
                or (mode=="append-error" and offset)):
            return self.reply(503, {"code":"SERVICE_UNAVAILABLE","message":"해당 범위의 공시 자료를 준비 중입니다."})
        if mode=="expired" and offset:
            return self.reply(410, {"code":"CURSOR_EXPIRED","message":"첫 페이지부터 다시 조회해 주세요."})
        if endpoint=="disclosures":
            counts={k.lower():sum(r["direction"]==k for r in reports) for k in ("INCREASE","DECREASE","UNCHANGED","UNKNOWN")}
            extra={"counts":dict(total=len(reports),**counts)}
            rows=[r for r in reports if direction in ("ALL",r["direction"])]
        else:
            extra={}
            rows=[r for r in trades if kind in ("ALL",r["tradeType"])]
        rows.sort(key=lambda r:(r["filedOn"],r["receiptNo"]),reverse=True)
        end=offset+limit
        self.reply(200, dict(period=period,items=rows[offset:end],
                             nextCursor=str(end) if end < len(rows) else None,**extra))


if __name__=="__main__":
    ThreadingHTTPServer(("127.0.0.1",int(sys.argv[1]) if len(sys.argv)>1 else 18872), Handler).serve_forever()
