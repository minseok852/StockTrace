"""Run against the installed StockTrace instrumentation APK on the designated Pixel."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
from urllib.request import urlopen
from urllib.parse import quote


SERIAL = "emulator-5554"
PACKAGE = "com.example.stocktrace"
RUNNER = PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"
CLASS = PACKAGE + ".tracking.TrackingLauncherQaTest"
METHODS = {
    "figma": "periodsAndFiltersMatchTheirPublicResponses",
    "live": "periodsAndFiltersMatchTheirPublicResponses",
    "narrow": "periodsAndFiltersMatchTheirPublicResponses",
    "states": "emptyMissingFailureAndRetry",
    "period-routes": "changingPeriodsKeepsEachSelectedFilterAcrossAllSixRoutes",
    "reset-errors": "selectedTrackingTabLeavesInitialAndAppendErrorsAtTheFirstPage",
    "pages": "pageRetryAndDetailReturnKeepReportFilterAndPosition",
    "source": "realTradeOpensItsFiledDocumentAndReturnsToTheSameCard",
    "source-page": "realTradeOpensItsFiledDocumentAndReturnsToTheSameCard",
    "reports": "allReportsOpensOnFirstTapAndRestoresBothLists",
    "report-figma": "everyFigmaOriginOpensTheFullReportList",
    "report-states": "allReportsDistinguishesEmptyFromFailureAndRetriesTheSamePage",
}
OUT = Path("build/tracking-qa")
ADB = Path(os.environ.get("ANDROID_HOME", Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")) / "platform-tools/adb.exe"


def adb(*args, binary=False):
    result = subprocess.run([str(ADB), "-s", SERIAL, *args], check=True, stdout=subprocess.PIPE)
    return result.stdout if binary else result.stdout.decode("utf-8", errors="replace")


def public_pages():
    base = "http://127.0.0.1:18778/api/v1/"
    def get(path):
        with urlopen(base + path, timeout=90) as response:
            return json.load(response)
    result = {}
    for days in [7,30,90]:
        summary = get(f"disclosures?days={days}&period=LATEST_COMPLETE&limit=1")
        cutoff = summary["period"]["to"]
        sample = {"period":summary["period"], "counts":summary["counts"], "firstPages":{}}
        for key in ["ALL","BUY","SELL","INCREASE","DECREASE"]:
            endpoint = "disclosures?direction=" if key in {"INCREASE","DECREASE"} else "insider-trades?tradeType="
            page = get(f"{endpoint}{key}&days={days}&to={cutoff}&limit=20")
            assert page["period"] == summary["period"]
            sample["firstPages"][key] = {"first":page["items"][0] if page["items"] else None,
                                        "length":len(page["items"]), "hasMore":bool(page["nextCursor"])}
        seen = set()
        cursor = None
        types = {}
        receipts = set()
        while True:
            path = f"insider-trades?days={days}&to={cutoff}&tradeType=ALL&limit=50"
            batch = get(path + ("&cursor="+quote(cursor) if cursor else ""))
            assert batch["period"] == summary["period"]
            for trade in batch["items"]:
                identity = (trade["receiptNo"],trade["rowNo"])
                assert identity not in seen
                assert summary["period"]["from"] <= trade["filedOn"] <= cutoff
                seen.add(identity)
                receipts.add(identity[0])
                kind = trade["tradeType"]
                types[kind] = types.get(kind,0)+1
            cursor = batch["nextCursor"]
            if not cursor:
                break
        sample.update(tradeRows=len(seen),receiptsWithTradeRows=len(receipts),tradeTypes=types)
        report_ids = set()
        directions = dict(increase=0, decrease=0, unchanged=0, unknown=0)
        page_count = 0
        cursor = None
        while True:
            path = f"disclosures?direction=ALL&days={days}&to={cutoff}&limit=20"
            batch = get(path + ("&cursor="+quote(cursor) if cursor else ""))
            assert batch["counts"] == summary["counts"] and batch["period"] == summary["period"]
            for report in batch["items"]:
                assert report["receiptNo"] not in report_ids
                assert summary["period"]["from"] <= report["filedOn"] <= cutoff
                report_ids.add(report["receiptNo"])
                directions[report["direction"].lower()] += 1
            page_count += 1
            cursor = batch["nextCursor"]
            if not cursor:
                break
        assert dict(total=len(report_ids), **directions) == summary["counts"]
        sample.update(reportPages=page_count, uniqueReports=len(report_ids), directions=directions)
        result[days] = sample
    (OUT / "public-api.json").write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding="utf-8")


def run(mode):
    model = adb("emu","avd","name").splitlines()[0]
    assert model == "Pixel_10_Pro", model
    local = 18778 if mode in {"live","source","source-page","smoke","reports"} else 18872
    adb("reverse","tcp:18778","tcp:" + str(local))
    original = {}
    try:
        if mode == "narrow":
            original["size"] = adb("shell","wm","size")
            original["font"] = adb("shell","settings","get","system","font_scale").strip()
            adb("shell","wm","size","960x2142")
            adb("shell","settings","put","system","font_scale","1.5")
        if mode == "smoke":
            args = ["-e","class",PACKAGE+".tracking.TrackingTabQaTest,"+PACKAGE+".tracking.TrackingScreenTest"]
        else:
            args = ["-e","trackingQa",mode,"-e","class",CLASS+"#"+METHODS[mode]]
        output = adb("shell","am","instrument","-w",*args,RUNNER)
        (OUT / (mode+".log")).write_text(output,encoding="utf-8")
        print(mode,output[-2200:].encode("ascii","backslashreplace").decode(),flush=True)
        files = adb("shell","run-as",PACKAGE,"ls","files").splitlines()
        for name in files:
            if name.startswith("tracking-"+mode+"-") and name.endswith((".png",".json")):
                (OUT / name).write_bytes(adb("exec-out","run-as",PACKAGE,"cat","files/"+name,binary=True))
        return bool(re.search(r"OK \(\d+ tests?\)",output))
    finally:
        if "size" in original:
            size = re.search(r"Override size: (\d+x\d+)",original["size"])
            adb("shell","wm","size",size.group(1) if size else "reset")
            if original["font"] == "null":
                adb("shell","settings","delete","system","font_scale")
            else:
                adb("shell","settings","put","system","font_scale",original["font"])
        adb("reverse","tcp:18778","tcp:18778")


if __name__=="__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("modes",nargs="+",choices=[*METHODS,"api","smoke"])
    modes = parser.parse_args().modes
    OUT.mkdir(parents=True,exist_ok=True)
    ok = True
    for mode in modes:
        if mode == "api":
            public_pages()
        else:
            ok = run(mode) and ok
    raise SystemExit(0 if ok else 1)
