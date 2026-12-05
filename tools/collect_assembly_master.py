"""Save the FSC reference-year closing-session security names, short codes and ISINs."""

import argparse
import json
import os
from pathlib import Path
from urllib.parse import unquote, urlencode
from urllib.request import urlopen

from assembly_snapshot import YEARS, write_json

ENDPOINT = "https://apis.data.go.kr/1160100/GetStockSecuritiesInfoService_V2/getStockPriceInfo_V2"


def collect(day, key, prices=False, expect_closed=False):
    rows = []
    total = None
    page = 1
    while total is None or len(rows) < total:
        query = urlencode(dict(serviceKey=unquote(key), resultType="json", basDt=day, numOfRows=1000, pageNo=page))
        try:
            with urlopen(ENDPOINT + "?" + query, timeout=60) as response:
                envelope = json.load(response)["response"]
        except OSError:
            raise RuntimeError(f"FSC request failed for {day} page {page}") from None
        body = envelope["body"]
        count = int(body["totalCount"])
        if expect_closed:
            if envelope["header"]["resultCode"] != "00" or count != 0:
                raise ValueError(f"unexpected closing-session evidence for {day}")
            return []
        batch = body["items"]["item"]
        if (envelope["header"]["resultCode"] != "00" or not batch or int(body["pageNo"]) != page or
                (total is not None and count != total) or any(r["basDt"] != day for r in batch)):
            raise ValueError(f"incomplete response for {day} page {page}")
        total = count
        keys = ("basDt", "mrktCtg", "itmsNm", "srtnCd", "isinCd") + (("clpr",) if prices else ())
        rows.extend({k: r[k] for k in keys} for r in batch)
        page += 1
    if len(rows) != total or len({r["isinCd"] for r in rows}) != total:
        raise ValueError("duplicate or missing securities")
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output_dir", type=Path)
    parser.add_argument("year", type=int, choices=YEARS)
    parser.add_argument("--prices", action="store_true", help="verify the year-end closure and include closing prices")
    args = parser.parse_args()
    key = os.environ["DATA_GO_KR_SERVICE_KEY"]
    if args.prices:
        collect(f"{args.year-1}1231", key, expect_closed=True)
    rows = collect(YEARS[args.year][2], key, prices=args.prices)
    target = args.output_dir / f"{'prices' if args.prices else 'master'}-{args.year}.json"
    write_json(target, rows)
    print(args.year, len(rows))
