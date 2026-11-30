"""Replay one detail 503 before forwarding to the local installed backend."""
import http.client
import re
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Lock
from urllib.parse import urlsplit


class Proxy(BaseHTTPRequestHandler):
    failed_once = False
    guard = Lock()

    def forward(self):
        path = urlsplit(self.path).path
        with Proxy.guard:
            fail = not Proxy.failed_once and self.command == "GET" and re.fullmatch(r"/api/v1/stocks/[0-9A-Z]{6}", path) is not None
            if fail:
                Proxy.failed_once = True
        if fail:
            status = 503
            data = b'{"code":"SERVICE_UNAVAILABLE","message":"QA","requestId":"qa-detail-first"}'
        else:
            upstream = http.client.HTTPConnection("127.0.0.1", 18765, timeout=25)
            try:
                headers = {k: self.headers[k] for k in ("Content-Length", "Authorization") if k in self.headers}
                upstream.request(self.command, self.path, headers=headers)
                result = upstream.getresponse()
                status, data = result.status, result.read()
            finally:
                upstream.close()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    do_GET = forward
    do_POST = forward


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 18767), Proxy).serve_forever()
