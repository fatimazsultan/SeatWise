#!/usr/bin/env python3
"""Collect real GQM metrics from a finished `mvn clean verify` run.

Usage (from the repo root, after mvn clean verify):
    python scripts/collect_metrics.py

Reads  target/surefire-reports/TEST-*.xml  and  target/site/jacoco/jacoco.csv.
Prints a markdown table you can paste into the GQM document. Nothing is estimated.
"""
import csv
import glob
import sys
import xml.etree.ElementTree as ET


def surefire():
    rows = []
    for path in sorted(glob.glob("target/surefire-reports/TEST-*.xml")):
        root = ET.parse(path).getroot()
        rows.append((root.get("name").split(".")[-1], int(root.get("tests")), int(root.get("failures")),
                     int(root.get("errors")), int(root.get("skipped"))))
    return rows


def jacoco():
    path = "target/site/jacoco/jacoco.csv"
    try:
        with open(path, newline="", encoding="utf8") as handle:
            rows = list(csv.DictReader(handle))
    except FileNotFoundError:
        return None
    by_package = {}
    for row in rows:
        pkg = row["PACKAGE"].replace("com.seatwise.", "")
        covered = by_package.setdefault(pkg, [0, 0])
        covered[0] += int(row["LINE_COVERED"])
        covered[1] += int(row["LINE_MISSED"])
    return by_package


def main():
    tests = surefire()
    if not tests:
        sys.exit("No surefire reports found. Run `mvn clean verify` first.")
    print("| Test class | Tests | Failures | Errors | Skipped |")
    print("|---|---|---|---|---|")
    for name, total, failed, errors, skipped in tests:
        print(f"| {name} | {total} | {failed} | {errors} | {skipped} |")
    print(f"| **Total** | **{sum(t[1] for t in tests)}** | **{sum(t[2] for t in tests)}** "
          f"| **{sum(t[3] for t in tests)}** | **{sum(t[4] for t in tests)}** |")
    print()
    coverage = jacoco()
    if coverage is None:
        print("JaCoCo CSV not found (target/site/jacoco/jacoco.csv).")
        return
    print("| Package | Lines covered | Lines total | Coverage |")
    print("|---|---|---|---|")
    covered_all = total_all = 0
    for pkg, (covered, missed) in sorted(coverage.items()):
        total = covered + missed
        covered_all += covered
        total_all += total
        pct = 100.0 * covered / total if total else 0.0
        print(f"| {pkg} | {covered} | {total} | {pct:.1f}% |")
    if total_all:
        print(f"| **All packages** | **{covered_all}** | **{total_all}** | **{100.0 * covered_all / total_all:.1f}%** |")


if __name__ == "__main__":
    main()
