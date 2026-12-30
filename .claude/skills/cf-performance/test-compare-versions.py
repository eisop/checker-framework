#!/usr/bin/env python3
"""Tests how compare-versions.sh handles failed and inconsistent runs.

The tests put a fake `java` on the PATH, which prints prepared output, so they take no time and need
neither a JDK nor a build of the Checker Framework.  Run this file to run the tests.
"""

import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "compare-versions.sh"
"""The script to test."""

FAKE_JAVA = """#!/usr/bin/env bash
# A run of the checker number N prints the file N.out, or else default.out, and exits with the number
# in N.status, or else default.status.  It writes N.jfr, or else default.jfr, as the recording.
cd "$FAKE" || exit 99
case "$1" in
  -version) echo 'openjdk version "21"' >&2 ;;
  -jar)
    n=$(($(cat calls) + 1))
    echo "$n" > calls
    echo "$*" >> arguments
    pick() { if [ -e "$n.$1" ]; then echo "$n.$1"; else echo "default.$1"; fi; }
    for argument in "$@"; do
      case "$argument" in
        -J-XX:StartFlightRecording=*)
          recording="${argument#*filename=}"
          source="$(pick jfr)"
          [ ! -s "$source" ] || cp "$source" "${recording%%,*}"
          ;;
      esac
    done
    cat "$(pick out)"
    exit "$(cat "$(pick status)")"
    ;;
  *alloc-total.java) grep -v '^corrupt' "$2" ;;
esac
"""
"""The fake `java`; the environment variable FAKE names the directory with the prepared files."""

WARNING = "src/A.java:3: warning: [dereference.of.nullable] dereference of possibly-null reference x\n"
"""A warning of a checker."""

COMPILE_ERROR = "src/A.java:1: error: package missing does not exist\n1 error\n"
"""An error for a missing dependency."""

FRAMEWORK_CRASH = """error: SourceChecker.visitDeclaration: unexpected Throwable (AssertionError) while \
processing src/A.java
  ; The Checker Framework crashed.  Please report the crash.  Version: Checker Framework 3.55.1.
  Checker: class org.checkerframework.checker.nullness.NullnessChecker
1 error
"""
"""One crash of a checker, which two lines report."""

MESSAGE_CRASH = """error: Enclosing type not found: type: Object supertype: List<E>
  ; The Checker Framework crashed.  Please report the crash.  Version: Checker Framework 3.55.1.
  Compilation unit: src/A.java
1 error
"""
"""One crash of a checker that has its own message, so only the second line says that it is a crash."""

INFERENCE_CRASH = """src/A.java:5: warning: [type.argument.inference.crashed] Type argument inference \
crashed for Mono.defer
    error: unexpected Throwable
  ; The Checker Framework crashed.  Please report the crash.  Version: Checker Framework 3.55.1.
"""
"""One crash in type argument inference, which is a warning and which three lines report."""

JVM_ERROR = """Unrecognized VM option 'InvalidOption'
Error: Could not create the Java Virtual Machine.
"""
"""The output of a JVM that does not start."""


def recording(size: int) -> str:
    """Return the text that the fake `java` prints for a recording.

    Args:
        size: the number of bytes allocated

    Returns:
        the line that alloc-total.java prints
    """
    return (
        f"ThreadAllocationStatistics events=5 threads=1  TOTAL ALLOCATED = {size:,} bytes ="
        f" {size / 1048576:.1f} MB\n"
    )


class CompareVersionsTest(unittest.TestCase):
    """Tests compare-versions.sh with a fake `java`."""

    def setUp(self) -> None:
        """Create two versions, a library, and a fake `java` whose runs all succeed."""
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        root = Path(directory.name)
        self.fake = root / "fake"
        self.fake.mkdir()
        self.out = root / "out"
        self.out.mkdir()
        self.library = root / "src"
        self.library.mkdir()
        (self.library / "A.java").write_text("class A {}\n", encoding="utf-8")
        self.versions = []
        for name in ("v1", "v2"):
            jar = root / name / "checker" / "dist" / "checker.jar"
            jar.parent.mkdir(parents=True)
            jar.touch()
            self.versions.append(str(root / name))
        java = root / "bin" / "java"
        java.parent.mkdir()
        java.write_text(FAKE_JAVA, encoding="utf-8")
        java.chmod(0o755)
        self.path = f"{java.parent}{os.pathsep}{os.environ['PATH']}"
        self.prepare("calls", "0")
        self.prepare("default.out", WARNING)
        self.prepare("default.status", "0")
        self.prepare("default.jfr", recording(100 * 1048576))

    def prepare(self, name: str, content: str) -> None:
        """Write a file for the fake `java`.

        Args:
            name: the name of the file, such as `2.out` for the output of the second run
            content: the content of the file
        """
        (self.fake / name).write_text(content, encoding="utf-8")

    def compare(self, *args: str, versions: int = 1) -> subprocess.CompletedProcess[str]:
        """Run the script.

        Args:
            args: the options; without any, two timed rounds and one allocation round
            versions: the number of versions to compare

        Returns:
            the finished process
        """
        bash = shutil.which("bash")
        assert bash is not None
        options = args or ("-n", "2", "-a", "1")
        # The CI scripts export SHELLOPTS with xtrace, which adds lines to what the fake `java` prints.
        ignored = {"JAVA_HOME", "SHELLOPTS"}
        env = {name: value for name, value in os.environ.items() if name not in ignored}
        env |= {"PATH": self.path, "FAKE": str(self.fake), "TMPDIR": str(self.out)}
        return subprocess.run(
            [bash, str(SCRIPT), *options, str(self.library), *self.versions[:versions]],
            env=env,
            capture_output=True,
            text=True,
            check=False,
        )

    def row(self, result: subprocess.CompletedProcess[str], version: int = 0) -> list[str]:
        """Return the columns of the table for a version.

        Args:
            result: a finished run of the script
            version: the index of the version

        Returns:
            wall clock, spread, allocation, spread, warnings, errors, crashes, failed runs, version
        """
        for line in result.stdout.splitlines():
            if line.endswith("  " + self.versions[version]) and not line.startswith("  /"):
                return line.split()
        self.fail(result.stdout + result.stderr)

    def assert_invalid(self, result: subprocess.CompletedProcess[str], message: str) -> None:
        """Assert that the script reports a problem and keeps the output of the runs.

        Args:
            result: a finished run of the script
            message: a part of the expected output
        """
        self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
        self.assertIn(message, result.stdout + result.stderr)
        self.assertIn("INVALID", result.stdout)
        kept = list(self.out.glob("compare-versions.*"))
        self.assertEqual(len(kept), 1)
        self.assertIn(str(kept[0]), result.stdout)
        self.assertTrue((kept[0] / "v1-time1.txt").is_file())

    def test_success(self) -> None:
        """Valid runs give medians, exit status 0, and no files left."""
        for n, size in ((3, 300), (4, 100), (5, 200)):
            self.prepare(f"{n}.jfr", recording(size * 1048576))
        result = self.compare("-n", "2", "-a", "3")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.row(result)[2:8], ["200.0", "200.0", "1", "0", "0", "0/5"])
        self.assertEqual(list(self.out.iterdir()), [])

    def test_default_rounds(self) -> None:
        """Without options, there are three timed and three allocation rounds."""
        result = self.compare("-p", "nullness")
        self.assertEqual(self.row(result)[7], "0/6")

    def test_jvm_does_not_start(self) -> None:
        """A JVM that does not start is a failed run, although it exits like a compiler error."""
        self.prepare("default.out", JVM_ERROR)
        self.prepare("default.status", "1")
        result = self.compare()
        self.assert_invalid(result, "Unrecognized VM option")
        self.assertEqual(self.row(result)[0:8], ["-", "-", "-", "-", "-", "-", "-", "3/3"])

    def test_unknown_processor(self) -> None:
        """An error that is not in a source file is a failed run."""
        self.prepare("default.out", "error: Annotation processor 'no.Such' not found\n")
        self.prepare("default.status", "1")
        result = self.compare()
        self.assert_invalid(result, "Annotation processor 'no.Such' not found")

    def test_other_exit_status(self) -> None:
        """An abnormal exit is a failed run, also after errors in source files."""
        self.prepare("default.out", COMPILE_ERROR)
        for status in ("2", "3", "4", "137"):
            with self.subTest(status=status):
                shutil.rmtree(self.out)
                self.out.mkdir()
                self.prepare("default.status", status)
                self.assert_invalid(self.compare(), f"(exit status {status})")

    def test_compilation_errors(self) -> None:
        """Errors in source files, such as a missing dependency, are counted and are valid."""
        self.prepare("default.out", WARNING + COMPILE_ERROR)
        self.prepare("default.status", "1")
        result = self.compare()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.row(result)[4:8], ["1", "1", "0", "0/3"])
        self.assertIn("NOTE: there are compilation errors", result.stdout)

    def test_failed_round_then_success(self) -> None:
        """A failed round is not part of the median, and later rounds do not hide it."""
        self.prepare("1.out", JVM_ERROR)
        self.prepare("1.status", "1")
        result = self.compare()
        self.assert_invalid(result, "the compiler did not run to the end")
        self.assertEqual(self.row(result)[1], "0.0")
        self.assertEqual(self.row(result)[7], "1/3")

    def check_crash(self, crash: str) -> None:
        """Check that a run with the given crash of the checker fails, and that it counts once.

        Args:
            crash: what the checker prints for the crash.
        """
        self.prepare("1.out", WARNING * 10 + crash)
        self.prepare("1.status", "1")
        result = self.compare()
        self.assert_invalid(result, "the checker crashed")
        self.assertIn("10 warnings, 0 errors, 1 crashes", result.stderr)
        self.assertIn(crash.splitlines()[0], result.stderr)
        self.assertEqual(self.row(result)[7], "1/3")

    def test_framework_crash(self) -> None:
        """A crash of the checker is a failed run, and counts once although two lines report it."""
        self.check_crash(FRAMEWORK_CRASH)

    def test_framework_crash_with_message(self) -> None:
        """A crash is recognized if only its second line says that it is one."""
        self.check_crash(MESSAGE_CRASH)

    def test_inference_crash(self) -> None:
        """A crash in type argument inference is counted once, and is valid."""
        self.prepare("default.out", INFERENCE_CRASH + WARNING + INFERENCE_CRASH)
        result = self.compare()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(self.row(result)[4:8], ["3", "0", "2", "0/3"])

    def test_inconsistent_runs(self) -> None:
        """Different diagnostics in any run of a version are reported, also of an allocation run."""
        for run in ("1", "3"):
            with self.subTest(run=run):
                shutil.rmtree(self.out)
                self.out.mkdir()
                for old in self.fake.glob("[0-9].out"):
                    old.unlink()
                self.prepare("calls", "0")
                self.prepare(f"{run}.out", WARNING * 2)
                result = self.compare()
                self.assert_invalid(result, "INCONSISTENT")
                self.assertEqual(self.row(result)[4], "1/2")

    def test_versions_differ(self) -> None:
        """Different diagnostics of two versions are valid, but are pointed out."""
        self.prepare("2.out", WARNING * 2)
        self.prepare("4.out", WARNING * 2)
        result = self.compare("-n", "1", "-a", "1", versions=2)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual([self.row(result, i)[4] for i in (0, 1)], ["1", "2"])
        self.assertIn("the versions report different numbers of diagnostics", result.stdout)

    def test_recording(self) -> None:
        """A missing or unreadable recording is a failed run."""
        for content, message in (("", "no recording"), ("corrupt\n", ""), ("0 bytes\n", "0 bytes")):
            with self.subTest(content=content):
                shutil.rmtree(self.out)
                self.out.mkdir()
                self.prepare("default.jfr", content)
                result = self.compare()
                self.assert_invalid(result, "cannot read the allocation")
                self.assertIn(message, result.stderr)
                self.assertEqual(self.row(result)[2:4], ["-", "-"])

    def test_options(self) -> None:
        """Options after a comma are for one version only; those of -o are for all."""
        self.versions[1] += ",-AassumeInitialized,-Alint=x"
        result = self.compare("-n", "1", "-a", "1", "-o", "-Aall", versions=2)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        runs = (self.fake / "arguments").read_text(encoding="utf-8").splitlines()
        self.assertTrue(all(" -Aall " in run for run in runs))
        self.assertEqual(
            [" -AassumeInitialized -Alint=x " in run for run in runs], [False, True, False, True]
        )

    def test_wrong_arguments(self) -> None:
        """A number of rounds that is not a positive integer is rejected before any run."""
        for option in ("-n", "-a"):
            for value in ("0", "-1", "1.5", "two", "", "03"):
                with self.subTest(option=option, value=value):
                    result = self.compare(option, value)
                    self.assertEqual(result.returncode, 2)
                    self.assertIn("must be a positive integer", result.stderr)
        self.assertEqual((self.fake / "calls").read_text(encoding="utf-8"), "0")


if __name__ == "__main__":
    unittest.main()
