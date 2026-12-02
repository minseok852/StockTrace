"""Loopback-only assembly Figma samples and controlled failures. No account or external API calls."""
import json
from collections import deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlsplit

PARTIES = {"democratic":"더불어민주당","people-power":"국민의힘","rebuilding":"조국혁신당",
           "reform":"개혁신당","progressive":"진보당","other":"그 외·무소속"}
STOCKS = {"005930":"삼성전자","066570":"LG전자"}
MODES = {"design","official","empty-years","years-error","parties-error","stocks-error","stock-parties-error",
         "party-partial","party-zero","party-failed","party-unavailable","two-members"}
mode = "design"
requests = deque(maxlen=80)


def edition(year):
    return {"year":year,"dataMode":"OFFICIAL" if mode=="official" else "EXAMPLE","referenceDate":f"{year-1}-12-31"}


def dataset(year):
    current = year == 2026
    numbers = [(1920,760,2),(325,320,1)] if current else [(760,None,1),(320,None,1)]
    return [dict(stockCode=code,stockName=name,holderCount=n[2],shares=n[0],previousShares=n[1],
                 deltaShares=n[0]-n[1] if n[1] is not None else None)
            for (code,name),n in zip(STOCKS.items(),numbers)]


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, body):
        if self.command == "GET" and self.path.startswith("/api/v1/assembly/"):
            requests.append({"path": self.path, "status": status, "mode": mode})
        raw = json.dumps(body,ensure_ascii=False).encode()
        self.send_response(status)
        self.send_header("Content-Type","application/json; charset=utf-8")
        self.send_header("Content-Length",str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_POST(self):
        global mode
        requested=self.path.removeprefix("/_qa/")
        if self.path!="/_qa/"+requested or requested not in MODES:
            return self.reply(404,{})
        mode=requested
        if mode == "two-members":
            requests.clear()
        self.reply(200,{"mode":mode})

    def do_GET(self):
        url=urlsplit(self.path)
        if url.path=="/_qa":
            return self.reply(200,{"fixture":"assembly-qa","mode":mode,"requests":list(requests)})
        if not url.path.startswith("/api/v1/assembly/"):
            return self.reply(503,{"code":"SERVICE_UNAVAILABLE","message":"격리 범위 밖"})
        route=url.path.removeprefix("/api/v1/assembly/")
        problem = {"years":"years-error","parties":"parties-error","stocks":"stocks-error"}.get(route)
        if mode==problem or (mode=="stock-parties-error" and route.startswith("stocks/")):
            return self.reply(503,{"code":"SERVICE_UNAVAILABLE","message":"QA 요청 오류"})
        if route=="years":
            years=[] if mode=="empty-years" else [edition(2026),edition(2025)]
            return self.reply(200,{"items":years})
        params=parse_qs(url.query)
        year=int(params.get("year",["0"])[0])
        if year not in (2026,2025):
            return self.reply(404,{})
        header=edition(year)
        stocks=dataset(year)
        party_mode = {"party-partial":"PARTIAL","party-failed":"PARTIAL","party-zero":"COMPLETE",
                      "party-unavailable":"UNAVAILABLE","two-members":"PARTIAL"}.get(mode)
        if mode == "two-members":
            people = [
                {"memberId": uid, "name": name, "partyId": "democratic", "partyName": PARTIES["democratic"],
                 "reportStatus": "LINKED"}
                for uid, name in (("qa-first","첫째예시"),("qa-second","둘째예시"))
            ]
            if route == "members":
                if params.get("partyId") != ["democratic"] or params.get("reportStatus") != ["LINKED"] or year != 2026:
                    return self.reply(400, {})
                return self.reply(200, dict(header, items=people, total=2, nextCursor=None))
            for member, shares in zip(people, (110,230)):
                if route == "members/" + member["memberId"] + "/holdings" and year == 2026:
                    holding = dict(stockCode="005930",stockName="삼성전자",relationship="SELF",
                                   shares=shares,previousShares=None,deltaShares=None,comparisonStatus="UNKNOWN")
                    return self.reply(200, dict(header, **member, previousYear=2025, sourceUrl=None, items=[holding]))
        if route=="parties":
            rows=[dict(partyId=pid,partyName=name,displayOrder=i+1,memberCount=2 if pid=="other" else 1,
                       stockCount=2 if pid=="other" else None,coverage="COMPLETE" if pid=="other" else "UNAVAILABLE")
                  for i,(pid,name) in enumerate(PARTIES.items())]
            if party_mode:
                rows[0].update(memberCount=2 if mode=="two-members" else 1,stockCount={"PARTIAL":1,"COMPLETE":0,"UNAVAILABLE":None}[party_mode],
                               coverage=party_mode)
            return self.reply(200,dict(header,items=rows))
        if route=="stocks":
            if party_mode and params.get("partyId")==["democratic"]:
                if mode=="party-failed":
                    return self.reply(503,{"code":"SERVICE_UNAVAILABLE","message":"격리 정당 조회 실패"})
                rows=[dict(stocks[0],shares=1240,previousShares=None,deltaShares=None,holderCount=1)] if party_mode=="PARTIAL" else []
                if mode == "two-members":
                    rows[0].update(shares=340,holderCount=2)
                return self.reply(200,dict(header,items=rows,nextCursor=None,coverage=party_mode))
            supplied=params.get("partyId",[None])[0] in (None,"other")
            return self.reply(200,dict(header,items=stocks if supplied else [],nextCursor=None,
                                       coverage="COMPLETE" if supplied else "UNAVAILABLE"))
        bits=route.split("/")
        if len(bits)==3 and bits[0]=="stocks" and bits[2]=="parties":
            stock=next((s for s in stocks if s["stockCode"]==bits[1]),None)
            if stock:
                row=dict(partyId="other",partyName=PARTIES["other"],holderCount=stock["holderCount"],shares=stock["shares"])
                return self.reply(200,dict(header,**stock,coverage="COMPLETE",items=[row]))
        self.reply(404,{})


if __name__=="__main__":
    ThreadingHTTPServer(("127.0.0.1",18873),Handler).serve_forever()
