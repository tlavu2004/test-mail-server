"""Require a stable release tag matching the direct project version."""

import argparse
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

MAVEN_NAMESPACE = "{http://maven.apache.org/POM/4.0.0}"


class PomTreeBuilder(ET.TreeBuilder):
    def doctype(self, name: str, pubid: str | None, system: str | None) -> None:
        raise ValueError("DOCTYPE declarations are not allowed in a Maven POM")


def read_project_version(pom: Path) -> str:
    parser = ET.XMLParser(target=PomTreeBuilder())
    project = ET.parse(pom, parser=parser).getroot()
    if project.tag == f"{MAVEN_NAMESPACE}project":
        namespace = MAVEN_NAMESPACE
    elif project.tag == "project":
        namespace = ""
    else:
        raise ValueError("Expected a Maven project POM")

    version = project.findtext(f"{namespace}version")
    if version is None:
        raise ValueError(f"Missing project version in {pom}")
    return version.strip()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("pom", type=Path)
    parser.add_argument("tag")
    args = parser.parse_args()

    try:
        version = read_project_version(args.pom)
    except (OSError, ET.ParseError, ValueError) as error:
        print(f"Invalid POM: {error}", file=sys.stderr)
        return 1

    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version) or args.tag != f"v{version}":
        print(
            f"Release tag '{args.tag}' must match a stable project version (found '{version}').",
            file=sys.stderr,
        )
        return 1

    print(f"Release tag '{args.tag}' matches project version '{version}'.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
