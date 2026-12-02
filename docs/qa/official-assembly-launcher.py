"""Drive the normal Android launcher and signed-out Chrome on the temporary QA user."""
import sys,time,json,re,runpy
from io import BytesIO
from pathlib import Path
from urllib.parse import unquote
import xml.etree.ElementTree as ET
from PIL import Image
lib=runpy.run_path("docs/qa/tracking-device.py")
adb=lib["adb"]
out=Path("build/official-assembly-qa")
out.mkdir(parents=True,exist_ok=True)
year=int(sys.argv[1])
assert year in (2025,2026)
user=adb("shell","am","get-current-user").strip()
assert user.isdigit() and int(user)>0 and f"{user}:StockTrace-QA:" in adb("shell","pm","list","users")
pkg=lib["PACKAGE"]
def get_tree():
    path="/data/local/tmp/qa-assembly-links.xml"
    for _ in range(4):
        if "dumped" in adb("shell","uiautomator","dump",path):
            return ET.fromstring(adb("shell","cat",path))
    raise RuntimeError("No window tree")
def match(n,label):
    return label in [n.get("text"),n.get("content-desc"),n.get("resource-id")]
def tap_node(n):
    l,t,r,b=map(int,re.findall(r"\d+",n.get("bounds")))
    adb("shell","input","tap",str((l+r)//2),str((t+b)//2))
def action(label,optional=False,scroll=False):
    for i in range(6 if not optional else 1):
        root=get_tree()
        target=next((n for n in root.iter("node") if match(n,label)),None)
        if target is not None:
            tap_node(target)
            return True
        if scroll and i>0: adb("shell","input","swipe","650","2200","650","1400","300")
        time.sleep(.3)
    if not optional:raise RuntimeError("Missing action "+label)
    return False
def contains(label,root=None):
    if root is None:root=get_tree()
    return any(label in n.get("text","") for n in root.iter("node"))
def capture(name):
    raw=adb("exec-out","screencap","-p",binary=True)
    (out/f"launcher-{year}-{name}.png").write_bytes(raw)
    return Image.open(BytesIO(raw)).convert("RGB")
def has_cover(img):
    img.thumbnail((320,760))
    area=img.crop((img.width//16,img.height//10,img.width*3//4,img.height//2))
    return sum(b>r+40 and b>g+20 and r<150 for r,g,b in area.getdata())>80
def current():
    return next((s.strip() for s in adb("shell","dumpsys","activity","activities").splitlines() if "topResumedActivity=" in s),"")
prefix="공개목록(제2025-4호)" if year==2025 else "공개목록 제2026-3호"
init=adb("reverse","--list")
assert "tcp:18778 tcp:18778" in init
try:
    adb("reverse","tcp:18778","tcp:18882")
    adb("shell","am","force-stop","--user",user,pkg)
    adb("shell","am","force-stop","--user",user,"com.android.chrome")
    adb("shell","am","start","--user",user,"-W","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER","-n",pkg+"/.MainActivity")
    for label in ["주식 추적","국회의원",f"{year}년","정당별","더불어민주당","당시 소속이 확인된 정기공개 신고자","가예시"]:
        action(label,scroll=label in ["더불어민주당","가예시"])
    assert contains("가예시 의원") and contains("PDF 1쪽부터")
    capture("member")
    action("원문 열기")
    observed=[]
    expected="controlNo="+("168626" if year==2025 else "187346")+"&fileNum=3#page=1"
    saw_url=False
    reader=False
    for attempt in range(25):
        root=get_tree()
        nodes=list(root.iter("node"))
        labels=[n.get("text","") for n in nodes]
        saw_url |= any(expected in t for t in labels)
        if any("chrome-native://pdf/" in t for t in labels) or "PdfViewerActivity" in current():
            if has_cover(capture("reader")):
                if any(prefix in t for t in labels):
                    proof=prefix
                else:
                    media=re.search(r"content://media/external/downloads/(\d+)",unquote(" ".join(labels)))
                    assert media,labels
                    copy=adb("exec-out","content","read","--user",user,"--uri",media[0],binary=True)
                    assert copy==(out/f"{year}.pdf").read_bytes()
                    proof=media[0]
                reader=True
                break
            time.sleep(.7)
            continue
        buttons=["Download again"] if "Download file again?" in labels else (
            ["Download"] if "Choose where to download" in labels else [])
        # A file row can have Chrome's duplicate suffix; no other document is selected.
        chosen=next((n for t in buttons for n in nodes if match(n,t)),None)
        if chosen is None and "Downloads" in labels:
            chosen=next((n for n in nodes if n.get("text","").startswith(prefix) and n.get("text","").endswith(".pdf")),None)
            if chosen is None: chosen=next((n for n in nodes if match(n,"Downloads") and n.get("resource-id","").endswith("/menu_item_text")),None)
            if chosen is None: chosen=next((n for n in nodes if match(n,"Downloads")),None)
        if chosen is None and not buttons:
            chosen=next((n for n in nodes if match(n,"Details") or match(n,"Open")),None)
        if chosen is None:
            chosen=next((n for n in nodes if match(n,"com.android.chrome:id/menu_button")),None)
        if chosen is not None:
            observed.append(chosen.get("text") or chosen.get("content-desc"))
            tap_node(chosen)
        time.sleep(1)
    assert reader and saw_url,(observed,reader,saw_url)
    for _ in range(12):
        if pkg+"/.MainActivity" in current():break
        adb("shell","input","keyevent","4")
        time.sleep(.65)
    assert contains("가예시 의원") and contains(f"{year}년 공개")
    capture("return")
    adb("shell","input","keyevent","4")
    assert contains("가예시") and contains("당시 소속이 확인된 정기공개 신고자")
    (out/f"launcher-{year}.json").write_text(json.dumps(dict(year=year,expectedQuery=expected,reader=reader,
        visibleUri=saw_url,readerDocument=proof,navigation=observed,backToMember=True,backToRoster=True),ensure_ascii=False,indent=2),encoding="utf-8")
    print(year,"PASS")
finally:
    adb("reverse","tcp:18778","tcp:18778")
