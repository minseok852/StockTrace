"""Synthetic stock-search responses, reusing the home QA fixtures on loopback."""
import json
import runpy
from http.server import ThreadingHTTPServer
from pathlib import Path
from threading import Event
from urllib.parse import parse_qs, urlsplit

home = runpy.run_path(str(Path(__file__).with_name("home-fixture.py")))
catalog = home["stocks"]
deep = [dict(catalog[0], stockCode=f"9{i:05}", stockName=f"모의종목{i:02}") for i in range(41)]
fail_search = Event()
fail_disclosures = Event()


class SearchFixture(home["Fixture"]):
    def reply(self, status, payload):
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        if self.path == "/qa/fail-search":
            fail_search.set()
        elif self.path == "/qa/fail-disclosures":
            fail_disclosures.set()
        elif self.path == "/qa/reset":
            fail_search.clear()
            fail_disclosures.clear()
        else:
            return self.reply(404, {})
        self.reply(200, {})

    def do_GET(self):
        url = urlsplit(self.path)
        path = url.path.removeprefix("/api/v1/")
        if path == "disclosures" and fail_disclosures.is_set():
            return self.reply(503, {"code": "SERVICE_UNAVAILABLE"})
        if path == "stocks":
            params = parse_qs(url.query)
            q = params.get("q", [""])[0].strip()
            if q == "삼성전자" and fail_search.is_set():
                self.close_connection = True
                return
            rows = catalog if not q else [s for s in catalog + deep if q in s["stockName"] or q == s["stockCode"]]
            start = int(params.get("cursor", ["0"])[0])
            end = start + int(params.get("limit", ["20"])[0])
            return self.reply(200, dict(total=len(rows), items=rows[start:end],
                                        nextCursor=str(end) if end < len(rows) else None))
        if path.startswith("stocks/") and path != "stocks/rankings":
            stock = next((s for s in catalog + deep if s["stockCode"] == path.split("/")[1]), None)
            return self.reply(200 if stock else 404, stock or {})
        super().do_GET()


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 18769), SearchFixture).serve_forever()
