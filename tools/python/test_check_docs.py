"""Tests for check_docs.py, each in a made-up repository.

Usage: python3 tools/python/test_check_docs.py
"""

from __future__ import annotations

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "check_docs.py"


class CheckDocs(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.environment = {name: value for name, value in os.environ.items() if not name.startswith("GIT_")}
        subprocess.run(["git", "init", "-q"], cwd=self.root, env=self.environment, check=True)
        self.write(".gitignore", "out/\n")
        self.write("docs/guide.md", "The guide.\n")
        self.write("src/main.txt", "code\n")

    def write(self, name: str, text: str) -> None:
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def check(self, *documents: str) -> tuple[int, str]:
        run = subprocess.run(
            [sys.executable, SCRIPT, *documents], cwd=self.root, env=self.environment, capture_output=True, text=True
        )
        self.assertEqual(run.stderr, "")
        return run.returncode, run.stdout

    def assert_passes(self, readme: str) -> None:
        self.write("README.md", readme)
        self.assertEqual(self.check(), (0, "2 documents: every file they name exists\n"))

    def test_missing_link(self) -> None:
        self.write("README.md", "Text.\n\nSee [the guide](docs/guide.md) and [more](docs/gone.md#part).\n")
        self.assertEqual(self.check(), (1, "README.md:3: docs/gone.md doesn't exist\n"))

    def test_link_is_relative_to_its_document(self) -> None:
        self.write("docs/other.md", "[the guide](guide.md)\n[the code](src/main.txt)\n")
        self.assertEqual(self.check(), (1, "docs/other.md:2: src/main.txt doesn't exist\n"))

    def test_missing_name(self) -> None:
        self.write("README.md", "`src/main.txt` is there,\n`src/gone.txt` is not.\n")
        self.assertEqual(self.check(), (1, "README.md:2: src/gone.txt doesn't exist\n"))

    def test_document_with_an_umlaut_in_its_name(self) -> None:
        self.write("docs/übersicht.md", "`src/gone.txt`\n")
        self.assertEqual(self.check(), (1, "docs/übersicht.md:1: src/gone.txt doesn't exist\n"))

    def test_code_block(self) -> None:
        self.assert_passes("```\n`src/gone.txt` [gone](docs/gone.md)\n```\n")

    def test_after_a_code_block(self) -> None:
        self.write("README.md", "```\ncode\n```\n`src/gone.txt`\n")
        self.assertEqual(self.check(), (1, "README.md:4: src/gone.txt doesn't exist\n"))

    def test_placeholder(self) -> None:
        self.assert_passes("`docs/plans/sNN-plan.md`\n")

    def test_dots(self) -> None:
        self.assert_passes("`docs/...` and [a link](docs/...)\n")

    def test_ignored_file(self) -> None:
        self.write("out/there.txt", "so that out/ is a folder\n")
        subprocess.run(["git", "add", "-f", "out/there.txt"], cwd=self.root, env=self.environment, check=True)
        self.assert_passes("`out/s12/look.html`\n")

    def test_ignored_folder_that_is_not_there(self) -> None:
        self.write(".gitignore", "src/.venv/\n")
        self.assert_passes("`src/.venv` and `src/.venv/`\n")

    def test_unknown_first_folder(self) -> None:
        self.assert_passes("`and/or` and `application/json`\n")

    def test_which_documents(self) -> None:
        for name in (".claude/skills/step/SKILL.md", "docs/plans/s1-plan.md", "notes.md"):
            self.write(name, "`src/gone.txt`\n")
        self.assert_passes("Text.\n")
        self.assertEqual(self.check("notes.md"), (1, "notes.md:1: src/gone.txt doesn't exist\n"))


if __name__ == "__main__":
    unittest.main()
