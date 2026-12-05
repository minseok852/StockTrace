"""Build the local annual holding snapshot from the two official Assembly bulletins."""

import argparse
from collections import Counter, defaultdict
import csv
from dataclasses import dataclass, field
import hashlib
import json
from pathlib import Path
import re
from tempfile import NamedTemporaryFile


OFFICES = {"국회의장", "국회부의장", "국회의원"}
RELATIONS = {"본인": "SELF", "배우자": "SPOUSE", **dict.fromkeys(
    ("부", "모", "장남", "차남", "삼남", "장녀", "차녀", "삼녀"), "FAMILY")}
YEARS = {2025: ("168626", 299, "20241230"), 2026: ("187346", 287, "20251230")}
SOURCE = "https://lnp.nanet.go.kr/policy/assemblyBodo/originDownload.do?controlNo={}&fileNum=3"
PDF_HASHES = {
    2025: "eb595e336bb0dd98ac9a676a2b94da1e9b4d4734557e8cf19f128baa2ab44df2",
    2026: "6ce0805e1f0e64b66f4fc648737812749e12e11ac2b8a126a8fe388beacc9974",
}
MASTER_HASHES = {
    2025: "f0e03e1ab99169d349e7c8cb03e021590d1da0afd7265a35c481bd0c7f755f20",
    2026: "a4d3a54f4acdf03290010ad481c93a65e20974233501d013be5ce66f3e90c220",
}


def compact(text):
    return "".join(text.split())


def member_header(text):
    match = re.search(r"소속\s*\n[^\n]+\n직위\s*\n([^\n]+)\n성명\s*\n([^\n]+)", text)
    if match:
        return tuple(compact(value) for value in match.groups())


def stock_cells(words, vertical, horizontal, trailing=None):
    cells = []
    for left, top, right, bottom, label, *_ in words:
        if label != "상장주식":
            continue
        x, y = (left + right) / 2, (top + bottom) / 2
        borders = sorted(set(round(xx, 1) for xx, low, high in vertical if low < y < high))
        lefts, rights = [v for v in borders if v < x], [v for v in borders if v > x]
        if len(lefts) > 2:
            continue  # The explanation column can also contain the words "listed stocks".
        if len(lefts) < 2 or len(rights) < 2:
            raise ValueError("stock label lacks adjacent table cells")
        limits = sorted(yy for yy, low, high in horizontal if low < x < high)
        start = max(v for v in limits if v < y)
        end = min(v for v in limits if v > y)

        def cell(a, b):
            return " ".join(w[4] for w in words if a < (w[0]+w[2])/2 < b and start < (w[1]+w[3])/2 < end)

        owner, details = compact(cell(*lefts[-2:])), cell(*rights[:2])
        if owner not in RELATIONS or not details:
            raise ValueError("unresolved owner or empty listed-stock cell")
        cells.append((owner, details))
        if trailing is not None and end == max(limits):
            trailing.append((owner, lefts[-2], rights[0], rights[1], x))
    return cells


def continuation(words, horizontal, edge):
    owner, left, details_left, right, x = edge
    limits = sorted(set(round(y, 1) for y, a, b in horizontal if a < x < b))
    if len(limits) < 2:
        return ""
    row = [w for w in words if limits[0] < (w[1]+w[3])/2 < limits[1]]
    if any(left < (w[0]+w[2])/2 < details_left for w in row):
        return ""
    return " ".join(w[4] for w in row if details_left < (w[0]+w[2])/2 < right)


NUMBER = r"(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]+)?"
QUANTITY = re.compile(rf"(.+?)\s+({NUMBER})\s*주"
                      r"(?:\s*\(\s*([\d,.]+)\s*주\s*(증가|감소)\s*\))?(?:\s+등)?\s*")


def disclosed_amounts(item):
    item = re.sub(r"(\d)\s*,\s*(?=\d{3})", r"\1,", item.strip())
    item = re.sub(r"감\s+소(?=\s*\))", "감소", item)
    item = re.sub(r"증\s+가(?=\s*\))", "증가", item)
    m = QUANTITY.fullmatch(item)
    if not m:
        return item.strip(), None, None, None
    name, quantity, change, direction = m.groups()
    delta = None
    if change and re.fullmatch(NUMBER, change) and not re.search(r"\d\s*주", name):
        amount = change.replace(",", "")
        if not amount.strip("0."):
            delta = "0"
        else:
            integer, dot, fraction = amount.partition(".")
            delta = ("-" if direction == "감소" else "") + (integer.lstrip("0") or "0") + dot + fraction
    digits = quantity.replace(",", "")
    if "." in digits and set(digits.split(".")[1]) != {"0"}:
        return name, None, digits, delta
    return name, int(digits.split(".")[0]), None, delta


def quantity_fields(item):
    return disclosed_amounts(item)[:3]


def read_quantity(item):
    name, whole, _ = quantity_fields(item)
    return name, whole


def disclosed_positions(rows):
    # A long PDF cell can continue on the next page, in the middle of a name or amount.
    text = ""
    for row in rows:
        if text and QUANTITY.fullmatch(re.split(r"(?<=주),|(?<=\)),", text)[-1].strip()):
            text += ", "
        else:
            text += " "
        text += row.strip()
    # A comma between digits belongs to a share quantity; commas inside company names
    # are retained unless following a complete share expression.
    return [disclosed_amounts(item) for item in re.split(r"(?<=주),\s*|(?<=\)),\s*", text.strip()) if item]


def position_fields(rows):
    return [fields[:3] for fields in disclosed_positions(rows)]


def positions(rows):
    return [(name, whole) for name, whole, _ in position_fields(rows)]


@dataclass
class Declaration:
    office: str
    page: int
    rows: dict = field(default_factory=lambda: defaultdict(list))
    pages: dict = field(default_factory=lambda: defaultdict(set))
    errors: list = field(default_factory=list)


def read_pdf(path, expected_count):
    import pymupdf

    roster = {}
    member = None
    edge = None
    document = pymupdf.open(stream=path, filetype="pdf") if isinstance(path, bytes) else pymupdf.open(path)
    with document as pdf:
        for page_no, page in enumerate(pdf, start=1):
            text = page.get_text()
            header = member_header(text)
            if header:
                edge = None
                office, name = header
                member = None
                if office in OFFICES:
                    if name in roster:
                        raise ValueError(f"duplicate elected member header at page {page_no}")
                    member = roster[name] = Declaration(office, page_no)
            if member is None or (edge is None and "상장주식" not in compact(text)):
                continue
            words = page.get_text("words")
            rects = [p["rect"] for p in page.get_drawings()]
            vertical = [(r.x0, r.y0, r.y1) for r in rects if r.width < .2 and r.height > 4]
            horizontal = [(r.y0, r.x0, r.x1) for r in rects if r.height < .2 and r.width > 20]
            try:
                if edge:
                    rest = continuation(words, horizontal, edge)
                    if rest:
                        member.rows[edge[0]][-1] += " " + rest
                        member.pages[edge[0]].add(page_no)
                trailing = []
                for owner, details in stock_cells(words, vertical, horizontal, trailing):
                    member.rows[owner].append(details)
                    member.pages[owner].add(page_no)
                edge = trailing[-1] if trailing else None
            except ValueError as error:
                edge = None
                member.errors.append((page_no, str(error)))
    if len(roster) != expected_count:
        raise ValueError(f"expected {expected_count} elected disclosures, read {len(roster)}")
    return roster


def read_csv(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


def annual_members(path):
    rows = read_csv(path)
    cols = {compact(label): label for label in rows[0]}
    name = cols.get("성명", cols.get("이름"))
    return {(compact(row[name]), compact(row[cols["직위"]])) for row in rows if compact(row[cols["직위"]]) in OFFICES}


def annual_rows(path, year):
    groups = defaultdict(list)
    records = defaultdict(list)
    seen = set()
    for row in read_csv(path):
        num = int(row["sourceRecord"])
        if (int(row["publicYear"]) != year or row["referenceDate"] != f"{year-1}-12-31" or
                num in seen or row["position"] not in OFFICES or row["reportedRelationship"] not in RELATIONS):
            raise ValueError(f"invalid listed-stock reference at {year}/{num}")
        seen.add(num)
        key = compact(row["memberName"]), row["reportedRelationship"]
        groups[key].append(row["reportedListedStocks"])
        records[key].append(num)
    return groups, records


def crosswalk(paths, value_key):
    result = {}
    for path in paths:
        for row in read_csv(path):
            key = int(row["year"]), compact(row["memberName"])
            if key in result or not row[value_key] or not row["sourceUrl"].startswith("https://"):
                raise ValueError(f"invalid {value_key} evidence at {key}")
            result[key] = row[value_key]
    return result


def security_names(files):
    observations = {}
    isins = defaultdict(set)
    for year, path in files.items():
        rows = json.loads(path.read_text(encoding="utf-8"))
        if not rows or any(r["basDt"] != YEARS[year][2] for r in rows):
            raise ValueError("wrong stock master reference date")
        keys = ("basDt", "mrktCtg", "itmsNm", "srtnCd", "isinCd")
        evidence = sorted([r[k] for k in keys] for r in rows)
        digest = hashlib.sha256(json.dumps(evidence, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()
        if digest != MASTER_HASHES[year]:
            raise ValueError(f"{year}: reference market list differs from reviewed FSC response")
        observations[year] = defaultdict(set)
        for row in rows:
            if row["mrktCtg"] not in {"KOSPI", "KOSDAQ", "KONEX"}:
                continue
            code = row["srtnCd"]
            if not re.fullmatch(r"[0-9A-Z]{6}", code) or not row["isinCd"]:
                raise ValueError("missing short code or ISIN")
            observations[year][compact(row["itmsNm"])].add((code, row["itmsNm"]))
            isins[code].add(row["isinCd"])
    return {y: {name: next(iter(hits)) for name, hits in names.items()
                if len(hits) == 1 and len(isins[next(iter(hits))[0]]) == 1}
            for y, names in observations.items()}


def build_snapshot(inputs, rows_dir, parties, ids, owners):
    stocks, years, audits = {}, [], []
    masters = security_names({y: inputs/f"master-{y}.json" for y in YEARS})
    used_keys = set()
    for year, (control, expected, _) in YEARS.items():
        pdf = inputs/f"{year}.pdf"
        if hashlib.sha256(pdf.read_bytes()).hexdigest() != PDF_HASHES[year]:
            raise ValueError(f"{year}: unreviewed source PDF")
        roster = read_pdf(pdf, expected)
        if annual_members(inputs/f"roster-source-{year}.csv") != {(n, d.office) for n, d in roster.items()}:
            raise ValueError(f"{year}: full reference roster differs from the official PDF")
        reference, records = annual_rows(rows_dir/f"{year}-listed-stock-rows.csv", year)
        if any(name not in roster for name, owner in reference):
            raise ValueError(f"{year}: listed-stock reference has an unknown filer")
        members = []
        counts, issues = Counter(), []
        unverified, verified_groups = [], []
        for name, declaration in roster.items():
            key = year, name
            used_keys.add(key)
            # Unknown cross-year identity stays local to this disclosure edition.
            member_id = ids.get(key, f"{year}-" + hashlib.sha256(name.encode()).hexdigest()[:20])
            holdings = None
            url = None
            raw = declaration.rows
            relations = set(raw) | {rel for n, rel in reference if n == name}
            mismatch = [rel for rel in sorted(relations)
                        if compact("".join(reference.get((name,rel), []))) != compact("".join(raw.get(rel, [])))]
            if declaration.errors or mismatch:
                issues.append({"page": declaration.page, "rejectedRelations": mismatch, "errors": declaration.errors})
            elif raw:
                holdings = []
                url = SOURCE.format(control) + f"#page={declaration.page}"
                for owner, cells in raw.items():
                    verified_groups.append(dict(memberId=member_id, reportedOwner=owner,
                                                pdfPages=sorted(declaration.pages[owner]),
                                                sourceRecords=records[name, owner]))
                    role = RELATIONS[owner]
                    if any(re.search(r"\s등\s*$", cell) for cell in cells):
                        counts["qualifiedOwnerGroups"] += 1
                    # Ordinal family labels alone do not establish the same person in a different year.
                    owner_id = "self" if role == "SELF" else owners.get((year, name, owner), f"{year}/{owner}")
                    for label, qty in positions(cells):
                        match = masters[year].get(compact(label))
                        code = None
                        if match:
                            code, official_name = match
                            stocks[code] = official_name
                        counts["positions"] += 1
                        counts["mappedPositions"] += int(code is not None)
                        counts["unknownQuantity"] += int(qty is None)
                        counts["explicitZero"] += int(qty == 0)
                        if not match or qty is None:
                            unverified.append({"memberId": member_id, "firstPage": declaration.page,
                                               "reportedOwner": owner, "reportedName": label,
                                               "codeUnverified": not match, "quantityUnverifiedOrFractional": qty is None})
                        holdings.append({"position": {"code": code, "name": label, "owner": owner_id,
                                                      "relationship": role}, "quantity": qty})
                counts["linked"] += 1
            members.append({"id": member_id, "name": name, "party": parties.get(key),
                            "holdings": holdings, "url": url})
        if len({m["id"] for m in members}) != len(members):
            raise ValueError(f"{year}: duplicate member identity")
        years.append(dict(year=year, referenceDate=f"{year-1}-12-31", mode="OFFICIAL", members=members))
        audits.append(dict(year=year, roster=len(roster), source=SOURCE.format(control), pdfSha256=PDF_HASHES[year],
                           linkedParty=sum(m["party"] is not None for m in members),
                           identified=sum((year,n) in ids for n in roster),
                           referenceRows=sum(map(len,reference.values())),
                           pdfCells=sum(len(group) for d in roster.values() for group in d.rows.values()),
                           ownerGroups=len(reference), counts=counts, rejected=issues, unverified=unverified,
                           verifiedGroups=verified_groups))
    if not (set(parties) | set(ids)) <= used_keys:
        raise ValueError("crosswalk references non-reporting member")
    return dict(stocks=stocks, years=years), audits


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with NamedTemporaryFile(dir=path.parent, delete=False) as out:
        tmp = Path(out.name)
    try:
        with tmp.open("w", encoding="utf-8") as out:
            json.dump(value, out, ensure_ascii=False, separators=(",", ":"))
        tmp.replace(path)
    finally:
        tmp.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--inputs", required=True, type=Path, help="annual PDF, full source CSV and stock master directory")
    parser.add_argument("--rows-dir", required=True, type=Path)
    parser.add_argument("--parties", type=Path, nargs="+", default=[], help="verified year,memberName,partyId,sourceUrl CSVs")
    parser.add_argument("--identities", type=Path, nargs="+", default=[], help="verified year,memberName,assemblyId,sourceUrl CSVs")
    parser.add_argument("--owners", type=Path, help="year,memberName,relation,ownerId,sourceUrl CSV; only verified links")
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--audit", required=True, type=Path)
    args = parser.parse_args()
    owners = {}
    for row in read_csv(args.owners) if args.owners else []:
        key = int(row["year"]), row["memberName"], row["relation"]
        if key in owners or row["relation"] not in RELATIONS or not row["ownerId"] or not row["sourceUrl"].startswith("https://"):
            parser.error("invalid owner identity evidence")
        owners[key] = row["ownerId"]
    result, audit = build_snapshot(args.inputs, args.rows_dir, crosswalk(args.parties,"partyId"),
                                   crosswalk(args.identities,"assemblyId"), owners)
    if args.output.resolve() == args.audit.resolve():
        parser.error("use distinct output and audit paths")
    write_json(args.audit, audit)
    write_json(args.output, result)
