"""Run on the exclusively assigned emulator with the QA APK installed and API running."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("output", type=Path)
parser.add_argument("mode", choices=["frames", "offline", "large", "reconnect", "inspect", "partial", "edge"])
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
adb = [str(Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk/platform-tools/adb.exe"), "-s", "emulator-5582"]


def run(*cmd):
    return subprocess.check_output([*adb, *cmd], timeout=45)


def tree():
    for attempt in range(10):
        try:
            run("shell", "rm", "-f", "/data/local/tmp/home-qa.xml")
            run("shell", "uiautomator", "dump", "/data/local/tmp/home-qa.xml")
            data = run("exec-out", "cat", "/data/local/tmp/home-qa.xml")
            ET.fromstring(data)
            return data
        except (ET.ParseError, subprocess.SubprocessError):
            if attempt == 9:
                raise
            time.sleep(2)


def launch():
    run("shell", "am", "force-stop", "com.example.stocktrace")
    run("shell", "am", "start", "-W", "-a", "android.intent.action.MAIN", "-c",
        "android.intent.category.LAUNCHER", "-n", "com.example.stocktrace/.MainActivity")
    time.sleep(6)


def capture(name):
    data = tree()
    (args.output / (name + ".xml")).write_bytes(data)
    (args.output / (name + ".png")).write_bytes(run("exec-out", "screencap", "-p"))
    print(name, [n.get("text") for n in ET.fromstring(data).iter() if n.get("text")], flush=True)


def tap(label):
    for _ in range(5):
        tab_bounds = None
        for node in ET.fromstring(tree()).iter():
            if node.get("text") in ("급상승", "급하락", "거래량순", "많이 본 종목"):
                tab_bounds = node.get("bounds")
            retry_label = label == "조회 실패" and node.get("text", "").startswith("조회 실패")
            if retry_label or label in (node.get("text"), node.get("content-desc")):
                x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                run("shell", "input", "tap", str((x + right) // 2), str((y + bottom) // 2))
                time.sleep(1)
                return
        if label in ("많이 본 종목", "급상승", "급하락", "거래량순") and tab_bounds:
            left, top, right, bottom = map(int, re.findall(r"\d+", tab_bounds))
            start, end = (560, 100) if label == "많이 본 종목" else (100, 560)
            mid = str((top + bottom) // 2)
            run("shell", "input", "swipe", str(start), mid, str(end), mid, "300")
            continue
        run("shell", "input", "swipe", "420", "1330", "420", "980", "450")
    raise RuntimeError("Missing action " + label)


if args.mode == "edge":
    launch()
    for element in ET.fromstring(tree()).iter():
        if element.get("clickable") == "true" and any(n.get("text") == "급하락" for n in element.iter()):
            left, top, right, bottom = map(int, re.findall(r"\d+", element.get("bounds")))
            assert bottom - top >= 96 and right - left >= 96, element.get("bounds")
            run("shell", "input", "tap", str((left + right) // 2), str(top + 2))
            break
    else:
        raise AssertionError("Missing 급하락 touch target on 427dp screen")
    capture("edge-losers")
    assert any(n.get("selected") == "true" and any(child.get("text") == "급하락" for child in n.iter())
               for n in ET.fromstring((args.output / "edge-losers.xml").read_bytes()).iter())
    tap("매도액 순")
    capture("insider-sell")
    texts = [n.get("text") for n in ET.fromstring((args.output / "insider-sell.xml").read_bytes()).iter()]
    assert "9,600만 원 매도" in texts and "매도 임원 2명" in texts and "7.2억 원 매수" not in texts
elif args.mode == "inspect":
    capture("current")
elif args.mode == "reconnect":
    tap("다시 연결")
    capture("reconnected")
elif args.mode == "partial":
    import tempfile
    flag = Path(tempfile.gettempdir()) / "stocktrace-home-qa-device/market-failure"
    flag.touch()
    try:
        launch()
        capture("market-failed")
    finally:
        flag.unlink()
    delay = flag.with_name("market-delay")
    delay.touch()
    try:
        tap("조회 실패")
        (args.output / "market-loading.png").write_bytes(run("exec-out", "screencap", "-p"))
        time.sleep(8)
    finally:
        delay.unlink()
    capture("market-recovered")
else:
    launch()
    capture({"frames": "87-875", "offline": "103-1215", "large": "large-home"}[args.mode])
    if args.mode == "large":
        tap("전체 보기")
        capture("large-full")
        tap("많이 본 종목")
        capture("large-viewers")
        run("shell", "input", "keyevent", "4")
        time.sleep(1)
        capture("large-returned")
    if args.mode == "frames":
        for label, frame in [("많이 본 종목", "103-911"), ("급상승", "123-2262"),
                             ("급하락", "123-2364")]:
            tap(label)
            run("shell", "input", "swipe", "400", "400", "400", "1300", "350")
            time.sleep(.5)
            capture(frame)
        tap("전체 보기")
        capture("123-2563")
        for label, frame in [("급상승", "123-2466"), ("거래량순", "103-1021"),
                             ("많이 본 종목", "103-1118")]:
            tap(label)
            capture(frame)
        run("shell", "input", "keyevent", "4")
        time.sleep(1)
        capture("returned")
