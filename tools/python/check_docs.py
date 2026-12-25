"""Checks that the files the documents name exist, so that a stale name is found.

Usage: python3 tools/python/check_docs.py [<document>...]

Without arguments it reads STATUS.md, CLAUDE.md, README.md and docs/, but not docs/plans/,
which describes the past, nor .claude/skills/, which names files that not every project has.
It checks relative links, and names in backticks that start with a top-level folder of the
repository. Code blocks, names with a placeholder (sNN, docs/...) and files git ignores are
left out. Exit status 1 if a file is missing.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

LINK = re.compile(r"\]\((?!https?:|mailto:|#)([^)\s#]+)")
NAME = re.compile(r"`([\w.-]+(?:/[\w.-]+)+/?)`")


def git(*arguments: str) -> list[str]:
    return subprocess.run(["git", *arguments], check=True, capture_output=True, text=True).stdout.split("\0")


def is_ignored(path: str) -> bool:
    # Also as a folder: "tools/.venv/" in .gitignore doesn't match the bare name of a folder that isn't there.
    return subprocess.run(["git", "check-ignore", path, f"{path}/"], capture_output=True).returncode == 0


def missing(document: str, folders: set[str]) -> list[str]:
    found, in_code = [], False
    for number, line in enumerate(Path(document).read_text(encoding="utf-8").splitlines(), 1):
        if line.lstrip().startswith("```"):
            in_code = not in_code
        if in_code:
            continue
        links = [(Path(document).parent / target, target) for target in LINK.findall(line)]
        names = [(Path(name), name) for name in NAME.findall(line) if name.split("/")[0] in folders]
        for path, name in links + names:
            if "NN" not in name and "..." not in name and not path.exists() and not is_ignored(str(path)):
                found.append(f"{document}:{number}: {name} doesn't exist")
    return found


def main() -> int:
    files = git("ls-files", "-coz", "--exclude-standard")
    folders = {file.split("/")[0] for file in files if "/" in file}
    documents = sys.argv[1:] or [
        file for file in files
        if file.endswith(".md") and Path(file).exists() and not file.startswith("docs/plans/")
        and (file in ("STATUS.md", "CLAUDE.md", "README.md") or file.startswith("docs/"))
    ]  # fmt: skip
    found = [line for document in documents for line in missing(document, folders)]
    print("\n".join(found) or f"{len(documents)} documents: every file they name exists")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
