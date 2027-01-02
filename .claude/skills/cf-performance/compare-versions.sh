#!/usr/bin/env bash
# Compares versions of the Checker Framework, such as this fork before and after an import and a
# typetools release, by running one checker on the Java files of a library.
#
# Usage: compare-versions.sh [-n ROUNDS] [-a ROUNDS] [-p PROCESSOR] [-c CLASSPATH] [-o OPTION]...
#          SOURCES VERSION...
#   -n ROUNDS     number of timed rounds (default 3)
#   -a ROUNDS     number of allocation measurements (default 3)
#   -p PROCESSOR  the checker (default nullness)
#   -c CLASSPATH  what the library needs to compile
#   -o OPTION     an option for all versions; repeat it for more than one
#   SOURCES       a directory with the Java files of the library; see fetch-libraries.sh
#   VERSION       a directory that contains checker/dist/checker.jar: an unzipped release, or a
#                 worktree after `./gradlew assembleForJavac`. Options for this version only follow
#                 after commas: /path/to/release,-AassumeInitialized
# Uses the java of JAVA_HOME, or else of the PATH. Run nothing else at the same time.
#
# Every round runs every version once, so that a slow phase of the machine affects all of them.
# Allocation is measured in separate runs, because recording it perturbs the timing.
#
# A run counts only if the compiler finished: it succeeded, or it reported errors in source files,
# such as a missing class. A run fails if the JVM or the compiler does not start, the processor is
# not found, the checker crashes (it then skips code), or the allocation cannot be read. Failed runs
# are not part of the medians. A crash in type argument inference is only a warning; it is counted.
#
# Exit status: 0 if all runs are valid and the runs of each version agree; 1 if a run failed or the
# runs of a version report different numbers of diagnostics (the output of all runs is then kept);
# 2 for wrong arguments.

set -euo pipefail

usage() {
  echo "usage: compare-versions.sh [-n ROUNDS] [-a ROUNDS] [-p PROCESSOR] [-c CLASSPATH]" \
    "[-o OPTION]... SOURCES VERSION..." >&2
  exit 2
}

die() {
  echo "compare-versions.sh: $1" >&2
  exit 2
}

ROUNDS=3
ALLOC_ROUNDS=3
PROCESSOR=nullness
CLASSPATH_ARG=
OPTIONS=()
while getopts "n:a:p:c:o:" opt; do
  case "$opt" in
    n) ROUNDS="$OPTARG" ;;
    a) ALLOC_ROUNDS="$OPTARG" ;;
    p) PROCESSOR="$OPTARG" ;;
    c) CLASSPATH_ARG="$OPTARG" ;;
    o) OPTIONS+=("$OPTARG") ;;
    *) usage ;;
  esac
done
shift $((OPTIND - 1))
[ "$#" -ge 2 ] || usage
for count in "$ROUNDS" "$ALLOC_ROUNDS"; do
  [[ "$count" =~ ^[1-9][0-9]*$ ]] || die "the number of rounds must be a positive integer: '$count'"
done

SOURCES="$1"
shift
SKILL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -n "${JAVA_HOME:-}" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
fi
command -v java > /dev/null || die "no java in JAVA_HOME or on the PATH"
[ -d "$SOURCES" ] || die "no directory $SOURCES"
for version in "$@"; do
  [ -f "${version%%,*}/checker/dist/checker.jar" ] \
    || die "no checker/dist/checker.jar in ${version%%,*}"
done

OUT="$(mktemp -d "${TMPDIR:-/tmp}/compare-versions.XXXXXX")"
find "$SOURCES" -name '*.java' ! -name module-info.java | LC_ALL=C sort > "$OUT/files"
if [ ! -s "$OUT/files" ]; then
  rm -r "$OUT"
  die "no Java files in $SOURCES"
fi
PROBLEMS=0

# Prints the number of lines of the file $2 that match the pattern $1.
count() { grep -cE "$1" "$2" || true; }

# Prints two numbers for the file $1: the diagnostics that report a crash, and those of them that are
# errors without a file, which end the checking of a class. The text of one crash has several lines,
# more than one of which can say that something crashed.
count_crashes() {
  LC_ALL=C awk '
    function finish() { n += crash; fatal += crash && no_file; crash = 0 }
    /^(error|warning): / || /\.java:[0-9]+: (error|warning): / { finish(); no_file = /^error: / }
    /unexpected Throwable|The Checker Framework crashed|\[type\.argument\.inference\.crashed\]/ {
      crash = 1
    }
    END { finish(); print n + 0, fatal + 0 }' "$1"
}

now_ms() { python3 -c 'import time; print(int(time.time() * 1000))'; }

# Prints the median and the difference between maximum and minimum of the numbers in the file $1,
# divided by $2; prints "- -" if there are none.
median_spread() {
  [ -s "$1" ] || {
    echo "- -"
    return
  }
  LC_ALL=C sort -n "$1" | LC_ALL=C awk -v unit="$2" '{ a[NR] = $1 }
    END { m = NR % 2 ? a[(NR + 1) / 2] : (a[NR / 2] + a[NR / 2 + 1]) / 2
          printf "%.1f %.1f\n", m / unit, (a[NR] - a[1]) / unit }'
}

# Runs the version $1 (with its options), whose results go to the files $2-*, with the output in the
# file $3 and the remaining arguments as further options. Appends the numbers of warnings, errors,
# and crashes to $2-diagnostics. Sets MILLIS to the wall clock time. If the run is not valid, says
# why and returns 1.
run() {
  local version="$1" results="$2" output="$3" status=0 start options=() reason=
  shift 3
  local dist="${version%%,*}/checker/dist"
  if [ "$version" != "${version%%,*}" ]; then
    IFS=, read -r -a options <<< "${version#*,}"
  fi
  start="$(now_ms)"
  java -jar "$dist/checker.jar" -J-Duser.language=en -J-Xms6g -J-Xmx6g "$@" \
    -processor "$PROCESSOR" -proc:only \
    -cp "$dist/checker-qual.jar${CLASSPATH_ARG:+:$CLASSPATH_ARG}" \
    -Awarns -Xmaxwarns 99999 -Xmaxerrs 99999 -XDignore.symbol.file \
    ${OPTIONS[@]+"${OPTIONS[@]}"} ${options[@]+"${options[@]}"} \
    "@$OUT/files" > "$output" 2>&1 || status=$?
  MILLIS=$(($(now_ms) - start))

  local warnings errors crashes fatal
  warnings="$(count '\.java:[0-9]+: warning: ' "$output")"
  errors="$(count '\.java:[0-9]+: error: ' "$output")"
  read -r crashes fatal <<< "$(count_crashes "$output")"
  # The compiler exits with 1 for errors in source files, but so does a JVM that does not start.
  # An error without a file is a crash of the checker or a wrong argument.
  if [ "$fatal" -ne 0 ]; then
    reason="the checker crashed, and skipped code"
  elif [ "$(count '^error: ' "$output")" -ne 0 ]; then
    reason="the compiler reported an error that is not in a source file"
  elif [ "$status" -gt 1 ] || { [ "$status" -eq 1 ] && [ "$errors" -eq 0 ]; }; then
    reason="the compiler did not run to the end"
  fi
  echo "    $warnings warnings, $errors errors, $crashes crashes" >&2
  if [ -n "$reason" ]; then
    fail "$results" "$reason (exit status $status)" "$output"
    return 1
  fi
  echo "$warnings $errors $crashes" >> "$results-diagnostics"
}

# Records that a run of the version with the results $1 failed for the reason $2, and shows the
# first lines of its output $3 from the first error without a file on, if there is one.
fail() {
  PROBLEMS=1
  echo "$2" >> "$1-failed"
  echo "    FAILED: $2; see $3:" >&2
  { grep -m 1 -A 4 '^error: ' "$3" || head -n 5 "$3"; } | cut -c 1-200 | sed 's/^/      /' >&2
}

# Appends the allocation that the recording $2 shows, in bytes, to $1-alloc.
read_allocation() {
  local text bytes
  [ -s "$2" ] || {
    echo "no recording" > "$2.txt"
    return 1
  }
  text="$(java "$SKILL_DIR/alloc-total.java" "$2" 2>&1)" || {
    echo "$text" > "$2.txt"
    return 1
  }
  bytes="$(sed -n 's/.*TOTAL ALLOCATED = \([0-9,]*\) bytes.*/\1/p' <<< "$text" | tr -d ,)"
  [[ "$bytes" =~ ^[1-9][0-9]*$ ]] || {
    echo "$text" > "$2.txt"
    return 1
  }
  echo "$bytes" >> "$1-alloc"
}

echo "$(wc -l < "$OUT/files" | tr -d ' ') files, processor $PROCESSOR," \
  "$ROUNDS timed and $ALLOC_ROUNDS allocation round(s)"
java -version 2>&1 | head -n 1
for round in $(seq "$ROUNDS"); do
  i=0
  for version in "$@"; do
    i=$((i + 1))
    echo "round $round: $version" >&2
    if run "$version" "$OUT/v$i" "$OUT/v$i-time$round.txt"; then
      echo "$MILLIS" >> "$OUT/v$i-wall"
      echo "    $((MILLIS / 1000)) s" >&2
    fi
  done
done
for round in $(seq "$ALLOC_ROUNDS"); do
  i=0
  for version in "$@"; do
    i=$((i + 1))
    echo "allocation round $round: $version" >&2
    recording="$OUT/v$i-alloc$round.jfr"
    if run "$version" "$OUT/v$i" "$OUT/v$i-alloc$round.txt" \
      "-J-XX:StartFlightRecording=settings=profile,filename=$recording,dumponexit=true"; then
      if read_allocation "$OUT/v$i" "$recording"; then
        rm "$recording"
      else
        fail "$OUT/v$i" "cannot read the allocation from $recording" "$recording.txt"
      fi
    fi
  done
done

# Prints the different values of column $1 of the file $2, separated by slashes; "-" if none.
values() {
  [ -s "$2" ] || {
    echo "-"
    return
  }
  cut -d ' ' -f "$1" "$2" | LC_ALL=C sort -n -u | paste -s -d / -
}

echo
format='%9s %9s %10s %10s %9s %8s %8s %7s  %s\n'
# shellcheck disable=SC2059
printf "$format" 'wall(s)' 'spread' 'alloc(MB)' 'spread' warnings errors crashes failed version
i=0
for version in "$@"; do
  i=$((i + 1))
  v="$OUT/v$i"
  read -r wall wall_spread <<< "$(median_spread "$v-wall" 1000)"
  read -r alloc alloc_spread <<< "$(median_spread "$v-alloc" 1048576)"
  failed=0
  [ ! -f "$v-failed" ] || failed="$(wc -l < "$v-failed" | tr -d ' ')"
  # shellcheck disable=SC2059
  printf "$format" "$wall" "$wall_spread" "$alloc" "$alloc_spread" \
    "$(values 1 "$v-diagnostics")" "$(values 2 "$v-diagnostics")" "$(values 3 "$v-diagnostics")" \
    "$failed/$((ROUNDS + ALLOC_ROUNDS))" "$version"
  if [ -f "$v-diagnostics" ]; then
    LC_ALL=C sort -u "$v-diagnostics" > "$v-distinct"
    cat "$v-distinct" >> "$OUT/all-diagnostics"
    if [ "$(wc -l < "$v-distinct")" -gt 1 ]; then
      PROBLEMS=1
      echo "$version" >> "$OUT/inconsistent"
    fi
  fi
done
echo "Medians of the runs that did not fail; spread is maximum minus minimum."

if [ -f "$OUT/inconsistent" ]; then
  echo "INCONSISTENT: runs of the same version report different numbers of diagnostics:"
  sed 's/^/  /' "$OUT/inconsistent"
elif [ -f "$OUT/all-diagnostics" ] && [ "$(LC_ALL=C sort -u "$OUT/all-diagnostics" | wc -l)" -gt 1 ]; then
  echo "NOTE: the versions report different numbers of diagnostics, so they did different work."
fi
if [ -f "$OUT/all-diagnostics" ] && cut -d ' ' -f 2 "$OUT/all-diagnostics" | grep -qv '^0$'; then
  echo "NOTE: there are compilation errors; code with errors is not checked. See -c."
fi
if [ "$PROBLEMS" -ne 0 ]; then
  echo "INVALID: do not draw conclusions about a version with failed or inconsistent runs." \
    "The output of all runs is in $OUT"
  exit 1
fi
rm -r "$OUT"
