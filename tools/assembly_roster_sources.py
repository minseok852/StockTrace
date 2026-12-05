"""Build a source-linked roster and optionally include verified official holdings for local use."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
from tempfile import NamedTemporaryFile

from assembly_snapshot import (OFFICES, PDF_HASHES, RELATIONS, SOURCE, YEARS, annual_rows, compact,
                               disclosed_positions, member_header, read_pdf, security_names)

VERIFIED_HOLDINGS_SHA256 = "e21b0b044d6254b53db61af06983ded7da5e71651eba8b0782e540a09afcfe77"


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def verified_declarations(path, year, include_holdings):
    import pymupdf

    raw = path.read_bytes()
    if hashlib.sha256(raw).hexdigest() != PDF_HASHES[year]:
        raise ValueError(f"{year}: unexpected edition hash")
    if include_holdings:
        declarations = read_pdf(raw, YEARS[year][1])
        return {name: entry.page for name, entry in declarations.items()}, declarations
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
    return starts, {}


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


def attach_verified_holdings(roster, edition):
    for key in ("year", "mode", "referenceDate"):
        if roster[key] != edition[key]:
            raise ValueError(f"holdings edition mismatch: {key}")
    by_id = {m["id"]: m for m in edition["members"]}
    if len(by_id) != len(edition["members"]) or set(by_id) != {m["id"] for m in roster["members"]}:
        raise ValueError("holdings member IDs do not match the verified roster")
    members = []
    for member in roster["members"]:
        source = by_id[member["id"]]
        expected = member["declarationSourceUrl"] if source["holdings"] is not None else None
        if source["url"] != expected or any(source[k] != member[k] for k in ("name", "party")):
            raise ValueError(f"verified holdings evidence disagrees for {member['id']}")
        members.append(dict(member, holdings=source["holdings"], url=source["url"]))
    return dict(roster, members=members)


def attach_pdf_fractions(member, year, declaration, owners, reference=None):
    if member["holdings"] is None:
        return
    if declaration.errors:
        raise ValueError("unresolved official table")
    source_rows = []
    for relation, cells in declaration.rows.items():
        reference_cells = (reference or {}).get((member["name"], relation))
        corroborated = reference_cells and compact("".join(reference_cells)) == compact("".join(cells))
        for name, whole, fraction, delta in disclosed_positions(cells):
            source_rows.append((relation, name, whole, fraction, delta if corroborated else None))
    for row, (relation, name, whole, fraction, delta) in zip(member["holdings"], source_rows, strict=True):
        position = row["position"]
        role = RELATIONS[relation]
        owner = "self" if role == "SELF" else owners.get((str(year), member["name"], relation), f"{year}/{relation}")
        if (name, whole, role, owner) != (position["name"], row["quantity"], position["relationship"], position["owner"]):
            raise ValueError("holding and PDF stock or owner disagree")
        if delta is not None:
            row["reportedDeltaSharesExact"] = delta
        if role == "FAMILY":
            row["familyRole"] = "OTHER_FAMILY" if relation in ("부", "모") else "CHILD"
        if fraction is not None:
            row["quantityExact"] = fraction


# Hash the observations, independent of pagination, field order and file formatting.
CLOSING_HASHES = {
    2025: "20cfe5bad9f6af208abc1308556699edcc9f93368530d51b452464c263530c77",
    2026: "c71f38ee98ec40a1728fca43966647bb4219faf9f30ef57f608d24dff9ba81ca",
}


def closing_sessions(folder):
    paths = {y: folder / f"prices-{y}.json" for y in YEARS}
    security_names(paths)  # reviewed annual date, market, security name, code and ISIN
    sessions = {}
    for year, path in paths.items():
        rows = json.loads(path.read_text(encoding="utf-8"))
        observed = sorted([r[k] for k in ("basDt", "srtnCd", "isinCd", "clpr")] for r in rows)
        digest = hashlib.sha256(json.dumps(observed, separators=(",", ":")).encode()).hexdigest()
        if digest != CLOSING_HASHES[year]:
            raise ValueError(f"{year}: closing prices differ from the verified session")
        day = YEARS[year][2]
        prices = {row["srtnCd"]: int(row["clpr"]) for row in rows
                  if row["mrktCtg"] in ("KOSPI", "KOSDAQ", "KONEX") and int(row["clpr"]) > 0}
        sessions[year] = dict(currency="KRW", date=f"{day[:4]}-{day[4:6]}-{day[6:]}", prices=prices)
    return sessions


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for flag in ("evidence", "editions", "catalog", "output"):
        parser.add_argument("--" + flag, type=Path, required=True)
    parser.add_argument("--verified-holdings", type=Path, help="reviewed official PDF extract for the local demo")
    parser.add_argument("--closing-prices-dir", type=Path, help="reviewed annual FSC domestic KRW closing sessions")
    parser.add_argument("--reported-rows-dir", type=Path,
                        help="cross-check the PDF quantity-change annotation with the annual listed-stock CSV")
    args = parser.parse_args()
    if args.reported_rows_dir and not args.verified_holdings:
        parser.error("--reported-rows-dir requires --verified-holdings")
    sessions = closing_sessions(args.closing_prices_dir) if args.closing_prices_dir else {}
    catalog = json.loads(args.catalog.read_text(encoding="utf-8-sig"))
    stocks = {stock["stockCode"]: stock["stockName"] for stock in catalog["listings"]}
    editions = {}
    owners = {}
    if args.verified_holdings:
        raw = args.verified_holdings.read_bytes()
        if hashlib.sha256(raw).hexdigest() != VERIFIED_HOLDINGS_SHA256:
            raise ValueError("unreviewed holdings snapshot")
        snapshot = json.loads(raw)
        editions = {edition["year"]: edition for edition in snapshot["years"]}
        if len(editions) != len(snapshot["years"]) or set(editions) != set(YEARS):
            raise ValueError("wrong holdings editions")
        stocks.update(snapshot["stocks"])
        owners = {(r["year"], r["memberName"], r["relation"]): r["ownerId"]
                  for r in read_csv(args.editions / "owners.csv")}
    years = []
    for year in YEARS:
        pages, declarations = verified_declarations(args.editions / f"{year}.pdf", year, bool(editions))
        members = roster_members(year, read_csv(args.evidence / f"audit-{year}.csv"),
                                 read_csv(args.evidence / f"identities-{year}.csv"),
                                 pages)
        roster = dict(year=year, referenceDate=f"{year-1}-12-31", mode="OFFICIAL", members=members)
        if editions:
            reference = annual_rows(args.reported_rows_dir / f"{year}-listed-stock-rows.csv", year)[0] if args.reported_rows_dir else None
            roster = attach_verified_holdings(roster, editions[year])
            for member in roster["members"]:
                attach_pdf_fractions(member, year, declarations[member["name"]], owners, reference)
        if year in sessions:
            roster["closingSession"] = sessions[year]
        years.append(roster)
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
