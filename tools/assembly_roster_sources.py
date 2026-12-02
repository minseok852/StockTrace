"""Build a roster with annual PDF locators, without loading any structured holdings."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
from tempfile import NamedTemporaryFile

from assembly_snapshot import OFFICES, PDF_HASHES, SOURCE, YEARS, member_header


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def pdf_pages(path, year):
    import pymupdf

    raw = path.read_bytes()
    if hashlib.sha256(raw).hexdigest() != PDF_HASHES[year]:
        raise ValueError(f"{year}: unexpected edition hash")
    starts = {}
    with pymupdf.open(stream=raw, filetype="pdf") as pdf:
        for page_number, page in enumerate(pdf, 1):
            header = member_header(page.get_text())
            if header and header[0] in OFFICES:
                name = header[1]
                if name in starts:
                    raise ValueError(f"{year}: ambiguous declaration name")
                starts[name] = page_number
    if len(starts) != YEARS[year][1]:
        raise ValueError(f"{year}: incomplete PDF roster")
    return starts


def roster_members(year, rows, identities, pages):
    identifiers = {row["memberName"]: row["assemblyId"] for row in identities}
    if (len(identifiers) != len(identities) or len(set(identifiers.values())) != len(identities)
            or not all(row["year"] == str(year) and row["assemblyId"].strip() for row in identities)
            or set(identifiers) != set(pages) or len(rows) != len(pages)
            or {row["memberName"] for row in rows} != set(pages)):
        raise ValueError(f"{year}: roster, identities and PDF declarations disagree")
    members = []
    annual = SOURCE.format(YEARS[year][0])
    for row in rows:
        name = row["memberName"]
        url = annual + f"#page={pages[name]}"
        party = row["partyId"] or None
        if (row["year"] != str(year) or row["assemblyId"] != identifiers[name]
                or row["declarationSource"] != url or (party and not row["sourceUrl"])):
            raise ValueError(f"{year}: invalid roster evidence for {name}")
        members.append(dict(id=identifiers[name], name=name, party=party, holdings=None,
                            url=None, declarationSourceUrl=url))
    return members


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for flag in ("evidence", "editions", "catalog", "output"):
        parser.add_argument("--" + flag, type=Path, required=True)
    args = parser.parse_args()
    catalog = json.loads(args.catalog.read_text(encoding="utf-8-sig"))
    stocks = {stock["stockCode"]: stock["stockName"] for stock in catalog["listings"]}
    years = []
    for year in YEARS:
        members = roster_members(year, read_csv(args.evidence / f"audit-{year}.csv"),
                                 read_csv(args.evidence / f"identities-{year}.csv"),
                                 pdf_pages(args.editions / f"{year}.pdf", year))
        years.append(dict(year=year, referenceDate=f"{year-1}-12-31", mode="OFFICIAL", members=members))
    data = json.dumps(dict(stocks=stocks, years=years), ensure_ascii=False).encode("utf-8")
    if args.output.exists() and args.output.read_bytes() == data:
        return
    with NamedTemporaryFile(dir=args.output.parent, delete=False) as temp:
        temp.write(data)
    try:
        os.replace(temp.name, args.output)
    finally:
        Path(temp.name).unlink(missing_ok=True)


if __name__ == "__main__":
    main()
