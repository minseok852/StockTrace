"""Run one Android instrumentation scenario at a time on Pixel_10_Pro using the normal APK."""
import argparse
from pathlib import Path
import re
import runpy

lib=runpy.run_path(str(Path(__file__).with_name("tracking-device.py")))
adb=lib["adb"]
pkg=lib["PACKAGE"]
runner=lib["RUNNER"]
assembly=pkg+".tracking.AssemblyLauncherQaTest"
tracking=lib["CLASS"]
out=Path("build/assembly-tracking-qa")
cases={
    "entry":(assembly,"memberTrackingOpensFromTheLauncher",18778),
    "home":(assembly,"bothRecentHomeFilingsReturnToTheirOriginalCards",18778),
    "live":(assembly,"bothYearsAndEveryPartyUseTheSelectedSnapshot",18778),
    "members":(assembly,"annualMemberAndPartyDetailsMatchTheInstalledServer",18778),
    "two-members":(assembly,"openingTheRosterFetchesOnlyTheReportsTheUserSelects",18873),
    "design":(assembly,"bothYearsAndEveryPartyUseTheSelectedSnapshot",18873),
    "narrow":(assembly,"bothYearsAndEveryPartyUseTheSelectedSnapshot",18778),
    "official":(assembly,"officialSourceLabelAndToolbarBack",18873),
    "assembly-failure":(assembly,"emptyYearsAndRetryableFailures",18873),
    "empty-years":(assembly,"emptyYearsAndRetryableFailures",18873),
    **{name:(assembly,"partySnapshotKeepsUnverifiedSeparateFromConfirmedZero",18873)
       for name in ("party-partial","party-zero","party-unavailable")},
    "disclosure-failure":(tracking,"appendFailurePreservesTheVisibleReceiptAndRetriesOnlyItsCursor",18872),
    "report-failure":(tracking,"appendFailurePreservesTheVisibleReceiptAndRetriesOnlyItsCursor",18872),
    "disclosure-progress":(tracking,"delayedFirstLookupAndExpiredPageHaveDifferentRecovery",18872),
    "reports":(tracking,"allReportsOpensOnFirstTapAndRestoresBothLists",18778),
    "states":(tracking,"emptyMissingFailureAndRetry",18872),
    "report-states":(tracking,"allReportsDistinguishesEmptyFromFailureAndRetriesTheSamePage",18872),
    "pages":(tracking,"pageRetryAndDetailReturnKeepReportFilterAndPosition",18872),
}


def run(name, narrow=False):
    assert adb("emu","avd","name").splitlines()[0]=="Pixel_10_Pro"
    klass,method,port=cases[name]
    adb("reverse","tcp:18778",f"tcp:{port}")
    size=adb("shell","wm","size")
    font=adb("shell","settings","get","system","font_scale").strip()
    captures = out / "narrow" if narrow else out
    captures.mkdir(parents=True,exist_ok=True)
    try:
        if name=="narrow" or narrow:
            adb("shell","wm","size","960x2142")
            adb("shell","settings","put","system","font_scale","1.5")
        flag="assemblyQa" if klass==assembly else "trackingQa"
        log=adb("shell","am","instrument","-w","-e",flag,name,"-e","class",klass+"#"+method,runner)
        (captures/(name+".log")).write_text(log,encoding="utf-8")
        if "OK (1 test)" not in log:
            print(name, log[:750].encode("ascii","backslashreplace").decode(), flush=True)
            return False
        files=adb("shell","run-as",pkg,"ls","files").splitlines()
        prefix=("assembly-" if klass==assembly else "tracking-")+name+"-"
        for file in files:
            if file.startswith(prefix) and file.endswith((".png",".json")):
                (captures/file).write_bytes(adb("exec-out","run-as",pkg,"cat","files/"+file,binary=True))
        print(name, "PASS", flush=True)
        return True
    finally:
        if name=="narrow" or narrow:
            override=re.search(r"Override size: (\d+x\d+)",size)
            adb("shell","wm","size",override.group(1) if override else "reset")
            if font=="null":
                adb("shell","settings","delete","system","font_scale")
            else:
                adb("shell","settings","put","system","font_scale",font)
        adb("reverse","tcp:18778","tcp:18778")


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--narrow",action="store_true",help="Exercise these scenarios at 320dp and font scale 1.5")
    parser.add_argument("cases",nargs="+",choices=cases)
    args=parser.parse_args()
    out.mkdir(parents=True,exist_ok=True)
    outcomes=[run(name,args.narrow) for name in args.cases]
    raise SystemExit(0 if all(outcomes) else 1)
