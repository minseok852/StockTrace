"""Serve synthetic source states on loopback. Pass 'cover' for the annual public gazette cover."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import urlopen
import json,sys

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if not self.path.startswith("/api/v1/assembly/"):
            self.send_error(503)
            return
        with urlopen("http://127.0.0.1:18778"+self.path,timeout=10) as r:
            data=json.load(r)
        if "dataMode" in data:
            allowed=data["dataMode"]=="EXAMPLE"
        else:
            allowed=self.path=="/api/v1/assembly/years" and all(row.get("dataMode")=="EXAMPLE" for row in data.get("items",[]))
        if not allowed:
            self.send_error(503,"Expected the example server")
            return
        def mark(obj):
            if isinstance(obj,dict):
                if "dataMode" in obj:
                    assert obj["dataMode"]=="EXAMPLE"
                    obj["dataMode"]="OFFICIAL"
                if "sourceUrl" in obj:
                    obj["sourceUrl"]=None
                    if sys.argv[1:]==["cover"] and obj.get("memberId")=="ex-1":
                        control=187346 if obj["year"]==2026 else 168626
                        obj["sourceUrl"]=f"https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo={control}&fileNum=3#page=1"
                for child in obj.values(): mark(child)
            if isinstance(obj,list):
                for entry in obj: mark(entry)
        mark(data)
        raw=json.dumps(data).encode()
        self.send_response(200)
        self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

ThreadingHTTPServer(("127.0.0.1",18882 if sys.argv[1:]==["cover"] else 18881),Handler).serve_forever()
