#!/usr/bin/env python3
"""Tests the import record of typetools-import-check.py, through its command line.

The tests need git, but no network and no typetools commits: they create a small repository with a
merge commit in a temporary directory.  Run this file to run the tests.
"""

import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "typetools-import-check.py"
"""The script to test."""

ENV = {name: value for name, value in os.environ.items() if not name.startswith("GIT_")} | {
    "GIT_CONFIG_GLOBAL": os.devnull,
    "GIT_CONFIG_NOSYSTEM": "1",
    "GIT_AUTHOR_NAME": "Test",
    "GIT_AUTHOR_EMAIL": "test@example.com",
    "GIT_COMMITTER_NAME": "Test",
    "GIT_COMMITTER_EMAIL": "test@example.com",
    # Equal dates, so that only the topological order puts a commit after its parents.
    "GIT_AUTHOR_DATE": "2026-01-01T00:00:00Z",
    "GIT_COMMITTER_DATE": "2026-01-01T00:00:00Z",
}
"""The environment of git, independent of the user's configuration."""


class ImportRecordTest(unittest.TestCase):
    """Tests `--start-record` and `--check-record`."""

    def setUp(self) -> None:
        """Create a repository whose range v1..v2 has five non-merge commits and one merge."""
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.repo = Path(directory.name)
        self.git("init", "--quiet", "--initial-branch=main")
        self.commit("Release 1")
        self.git("tag", "v1")
        self.commits = [self.commit("Same subject"), self.commit("Same subject")]
        self.git("checkout", "--quiet", "-b", "side")
        side = self.commit("On the side branch")
        self.git("checkout", "--quiet", "main")
        self.commits += [self.commit("Tab\tin the subject"), side]
        self.git("merge", "--quiet", "--no-ff", "-m", "Merge side", "side")
        self.merge = self.git("rev-parse", "HEAD")
        self.commits.append(self.commit("Release 2"))
        self.git("tag", "v2")

    def git(self, *args: str) -> str:
        """Run git in the repository.

        Args:
            args: the arguments of the git command

        Returns:
            the standard output of the command, without surrounding whitespace
        """
        result = subprocess.run(
            ["git", *args], cwd=self.repo, env=ENV, capture_output=True, text=True, check=True
        )
        return result.stdout.strip()

    def commit(self, subject: str) -> str:
        """Create an empty commit.

        Args:
            subject: the message of the commit

        Returns:
            the full hash of the commit
        """
        self.git("commit", "--quiet", "--allow-empty", "-m", subject)
        return self.git("rev-parse", "HEAD")

    def run_script(self, *args: str) -> subprocess.CompletedProcess[str]:
        """Run the script in the repository.

        Args:
            args: the arguments of the script

        Returns:
            the finished process
        """
        return subprocess.run(
            [sys.executable, str(SCRIPT), *args],
            cwd=self.repo,
            env=ENV,
            capture_output=True,
            text=True,
            check=False,
        )

    def start(self) -> list[str]:
        """Return the lines of a new record of v1..v2.

        Returns:
            the lines, three of which are the header
        """
        result = self.run_script("--start-record", "v1..v2")
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.splitlines()

    def completed(self) -> list[str]:
        """Return the lines of a record of v1..v2 in which every commit is applied.

        Returns:
            the lines, three of which are the header
        """
        return [line.replace("\ttodo\t", "\tapplied\t") for line in self.start()]

    def check(self, lines: list[str], *args: str) -> subprocess.CompletedProcess[str]:
        """Run `--check-record` on a record.

        Args:
            lines: the lines of the record
            args: further arguments of the script

        Returns:
            the finished process
        """
        record = self.repo / "record.tsv"
        record.write_text("\n".join(lines) + "\n", encoding="utf-8")
        return self.run_script("--check-record", str(record), *args)

    def assert_passes(self, lines: list[str], *args: str) -> None:
        """Assert that a record is accepted.

        Args:
            lines: the lines of the record
            args: further arguments of the script
        """
        result = self.check(lines, *args)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def assert_fails(self, lines: list[str], message: str, *args: str) -> None:
        """Assert that a record is rejected.

        Args:
            lines: the lines of the record
            message: a part of the expected output
            args: further arguments of the script
        """
        result = self.check(lines, *args)
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn(message, result.stdout + result.stderr)
        self.assertNotIn("Traceback", result.stderr)

    def with_decision(self, status: str, reason: str) -> list[str]:
        """Return a completed record whose first row has another status and reason.

        Args:
            status: the status
            reason: the reason

        Returns:
            the lines of the record
        """
        lines = self.completed()
        lines[3] = lines[3].replace("\tapplied\t", f"\t{status}\t{reason}")
        return lines

    def test_start_record(self) -> None:
        """A new record has one row for every non-merge commit, and each has four columns."""
        rows = [line.split("\t") for line in self.start()[3:]]
        self.assertTrue(all(len(row) == 4 for row in rows), rows)
        hashes = [row[0] for row in rows]
        self.assertCountEqual(hashes, [commit[:12] for commit in self.commits])
        self.assertNotIn(self.merge[:12], hashes)
        self.assertEqual([row[3] for row in rows[:2]], ["Same subject", "Same subject"])
        self.assertIn("Tab in the subject", [row[3] for row in rows])

    def test_order_is_that_of_the_cherry_pick(self) -> None:
        """The rows are in the order of the command that the instructions pass to cherry-pick."""
        order = self.git("rev-list", "--reverse", "--topo-order", "--no-merges", "v1..v2")
        rows = [line.split("\t")[0] for line in self.start()[3:]]
        self.assertEqual(rows, [commit[:12] for commit in order.split()])

    def test_completed_record(self) -> None:
        """A completed record passes, also with --final."""
        self.assert_passes(self.completed())
        self.assert_passes(self.completed(), "--final")
        self.assert_passes(self.with_decision("skipped", "Not for us"), "--final")

    def test_missing_commit(self) -> None:
        """A commit without a row is a problem, also if another commit has the same subject."""
        lines = self.completed()
        missing = lines.pop(4).split("\t")[0]
        self.assert_fails(lines, f"no row for {missing}")

    def test_duplicate_commit(self) -> None:
        """A second row for a commit is a problem."""
        lines = self.completed()
        self.assert_fails([*lines, lines[3]], "has two rows")

    def test_commit_outside_range(self) -> None:
        """A row for a commit before the range, or for a merge commit, is a problem."""
        for commit in (self.git("rev-parse", "v1"), self.merge):
            row = f"{commit[:12]}\tapplied\t\tOther"
            self.assert_fails([*self.completed(), row], "is not a non-merge commit of v1..v2")

    def test_wrong_subject(self) -> None:
        """A subject that is not that of the commit is a problem."""
        lines = self.completed()
        lines[3] = lines[3].replace("Same subject", "Other subject")
        self.assert_fails(lines, "has the subject 'Other subject', not 'Same subject'")

    def test_status(self) -> None:
        """An unknown status and "todo" are problems."""
        self.assert_fails(self.with_decision("done", ""), "unknown status 'done'")
        self.assert_fails(self.start(), "is not decided")

    def test_missing_reason(self) -> None:
        """An empty or blank reason is a problem for a status that needs one."""
        for status in ("adapted", "ours", "nothing", "skipped", "open"):
            for reason in ("", "  "):
                with self.subTest(status=status, reason=reason):
                    self.assert_fails(self.with_decision(status, reason), "without a reason")

    def test_open(self) -> None:
        """An open row is a problem only with --final."""
        lines = self.with_decision("open", "Finish this")
        self.assert_passes(lines)
        self.assert_fails(lines, "still open", "--final")

    def test_malformed_row(self) -> None:
        """A row with too few or too many columns is a problem."""
        for change in (("\tapplied\t", "\tapplied"), ("\tapplied\t", "\tapplied\t\t")):
            lines = self.completed()
            lines[3] = lines[3].replace(*change)
            self.assert_fails(lines, "expected 4 tab-separated fields")

    def test_range_header(self) -> None:
        """A record without a range, or with two, is rejected."""
        lines = self.completed()
        self.assert_fails([lines[0], *lines[2:]], "got 0")
        self.assert_fails([lines[1], *lines], "got 2")

    def test_bad_ranges(self) -> None:
        """A range without non-merge commits, or that git cannot list, is rejected everywhere."""
        self.git("checkout", "--quiet", "--orphan", "unrelated")
        self.commit("Unrelated")
        ranges = {
            "v1..v1": "contains no non-merge commits",
            "v2..v1": "is not an ancestor",
            "unrelated..v2": "is not an ancestor",
            f"{self.merge}^2..{self.merge}^2": "contains no non-merge commits",
            "v1..v3": "unknown revision 'v3'",
            "v1": "expected a range",
        }
        for commit_range, message in ranges.items():
            with self.subTest(commit_range=commit_range):
                result = self.run_script("--start-record", commit_range)
                self.assertEqual(result.returncode, 1)
                self.assertEqual(result.stdout, "")
                self.assertIn(message, result.stderr)
                self.assertIn(commit_range if "unknown" not in message else "v3", result.stderr)
                self.assert_fails(["# range: " + commit_range], message, "--final")

    def test_git_failure(self) -> None:
        """A failure of git to list the commits is an error, not an empty range."""
        parent = self.git("rev-parse", "v2~2")
        (self.repo / ".git" / "objects" / parent[:2] / parent[2:]).unlink()
        result = self.run_script("--start-record", "v1..v2")
        self.assertEqual(result.returncode, 1)
        self.assertEqual(result.stdout, "")
        self.assertRegex(result.stderr, "git rev-list .* failed: ")


if __name__ == "__main__":
    unittest.main()
