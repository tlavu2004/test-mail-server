"""Render the five project-level JaCoCo counters in a GitHub Actions summary."""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET


def main() -> None:
    report = ET.parse(Path(sys.argv[1])).getroot()
    counters = {counter.attrib["type"]: counter.attrib for counter in report.findall("counter")}
    print("## JaCoCo coverage")
    print()
    print("| Metric | Covered | Total | Coverage |")
    print("| --- | ---: | ---: | ---: |")
    for metric in ("LINE", "BRANCH", "INSTRUCTION", "METHOD", "CLASS"):
        covered = int(counters[metric]["covered"])
        total = covered + int(counters[metric]["missed"])
        percentage = f"{covered / total:.2%}" if total else "N/A"
        print(f"| {metric} | {covered} | {total} | {percentage} |")


if __name__ == "__main__":
    main()
