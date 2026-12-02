"""Extract elected members' listed-stock disclosure rows from an annual CSV."""

import argparse
import csv
import pathlib
import tempfile
from datetime import date


OFFICES = {"국회의원", "국회의장", "국회부의장"}
OUTPUT_FIELDS = (
    "publicYear", "referenceDate", "publishedOn", "sourceRecord", "memberName",
    "position", "reportedRelationship", "reportedListedStocks",
)


def extract(source, output, published_on, reference_date):
    if source.resolve() == output.resolve() or reference_date > published_on:
        raise ValueError("입출력 경로와 공개일·기준일을 확인하세요.")
    with source.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        headers = {"".join(label.split()): label for label in reader.fieldnames or []}
        name = "성명" if "성명" in headers else "이름"
        required = [name, "직위", "재산구분", "재산의종류", "본인과의관계", "소재지면적등권리의명세"]
        cols = [headers[key] for key in required]
        records = []
        for number, row in enumerate(reader, start=2):
            if None in row or any(row[c] is None for c in cols):
                raise ValueError(f"CSV {number}번째 레코드의 열 수를 확인하세요.")
            member, office, category, kind, relation, details = (row[c] for c in cols)
            if office.strip() not in OFFICES or (category.strip(), kind.strip()) != ("증권", "상장주식"):
                continue
            records.append((published_on.year, reference_date, published_on, number,
                            member, office, relation, details))
    if not records:
        raise ValueError("상장주식 신고 행이 없습니다. 연도별 열 이름과 분류를 확인하세요.")
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as tmp:
        pending = pathlib.Path(tmp.name)
    try:
        with pending.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.writer(stream, quoting=csv.QUOTE_ALL, lineterminator="\n")
            writer.writerow(OUTPUT_FIELDS)
            writer.writerows(records)
        pending.replace(output)
    finally:
        pending.unlink(missing_ok=True)
    return len(records)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    parser.add_argument("--published-on", required=True, type=date.fromisoformat)
    parser.add_argument("--reference-date", required=True, type=date.fromisoformat)
    args = parser.parse_args()
    print(extract(args.source, args.output, args.published_on, args.reference_date), "rows")
