"""Save the FSC reference-year closing-session security names, short codes and ISINs."""

import argparse
import json
import os
from pathlib import Path
from urllib.parse import unquote, urlencode
from urllib.request import urlopen

from assembly_snapshot import YEARS, write_json

ENDPOINT = "https://apis.data.go.kr/1160100/GetStockSecuritiesInfoService_V2/getStockPriceInfo_V2"


def collect(day, key):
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
        batch = body["items"]["item"]
        if (envelope["header"]["resultCode"] != "00" or not batch or int(body["pageNo"]) != page or
                (total is not None and count != total) or any(r["basDt"] != day for r in batch)):
            raise ValueError(f"incomplete response for {day} page {page}")
        total = count
        rows.extend({k: r[k] for k in ("basDt", "mrktCtg", "itmsNm", "srtnCd", "isinCd")} for r in batch)
        page += 1
    if len(rows) != total or len({r["isinCd"] for r in rows}) != total:
        raise ValueError("duplicate or missing securities")
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output_dir", type=Path)
    parser.add_argument("year", type=int, choices=YEARS)
    args = parser.parse_args()
    rows = collect(YEARS[args.year][2], os.environ["DATA_GO_KR_SERVICE_KEY"])
    target = args.output_dir / f"master-{args.year}.json"
    write_json(target, rows)
    print(args.year, len(rows))
