"""Collect common-share denomination evidence for named ISINs (one request per day and ISIN)."""
import argparse
from datetime import date, timedelta
import json
import os
from pathlib import Path
from tempfile import NamedTemporaryFile
from urllib.parse import urlencode
from urllib.request import urlopen

ENDPOINT = "https://apis.data.go.kr/1160100/GetStocIssuInfoService_V3/getItemBasiInfo_V3"


def observation(day, isin, key):
    bas_dt = day.strftime("%Y%m%d")
    query = urlencode(dict(basDt=bas_dt, isinCd=isin, resultType="json", numOfRows=2,
                           pageNo=1, serviceKey=key))
    with urlopen(f"{ENDPOINT}?{query}", timeout=45) as response:
        data = json.load(response)["response"]
    if data["header"]["resultCode"] != "00":
        raise ValueError("Issuance query failed")
    body = data["body"]
    if int(body["totalCount"]) != 1:
        return None
    row, = body["items"]["item"]
    if (row["basDt"] != bas_dt or row["isinCd"] != isin or row["scrsItmsKcd"] != "0101"
            or not row["lstgDt"] or row["lstgDt"] > bas_dt
            or (row["lstgAbolDt"] and row["lstgAbolDt"] <= bas_dt)):
        return None
    par, count = int(row["stckParPrc"]), int(row["issuStckCnt"])
    if min(par, count) <= 0:
        return None
    return f"{day}\t{row['itmsShrtnCd']}\t{isin}\t{par}\t{count}\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("start", type=date.fromisoformat)
    parser.add_argument("end", type=date.fromisoformat)
    parser.add_argument("isins", nargs="+")
    args = parser.parse_args()
    if args.start > args.end:
        parser.error("start must precede end")
    key = os.environ["DATA_GO_KR_SERVICE_KEY"]
    lines = []
    day = args.start
    while day <= args.end:
        for isin in sorted(set(args.isins)):
            line = observation(day, isin, key)
            if line:
                lines.append(line)
        day += timedelta(days=1)
    with NamedTemporaryFile("w", encoding="utf-8", dir=args.output.parent, delete=False) as out:
        out.write("# date\tstockCode\tISIN (listed common stock, 0101)\tparKrw\tissuedShares\n")
        out.writelines(lines)
    Path(out.name).replace(args.output)


if __name__ == "__main__":
    main()
