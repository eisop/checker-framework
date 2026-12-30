#!/usr/bin/env bash
# Compares versions of the Checker Framework, such as this fork before and after an import and a
# typetools release, by running one checker on the Java files of a library.
#
# Each DIST is a directory that contains checker/dist/checker.jar: an unzipped release, or a
# worktree after `./gradlew assembleForJavac`. The rounds are interleaved (every version once per
# round), so that a slow phase of the machine affects all versions. Allocation is measured in one
# separate run, because recording it perturbs the timing.
#
# Compare the numbers only if the versions did the same work: look at the numbers of errors
# (missing classes, for example), crashes, and warnings. Run nothing else at the same time.
#
# Usage: compare-versions.sh [-n ROUNDS] [-p PROCESSOR] [-c CLASSPATH] [-o OPTION]... SOURCES DIST...
# Uses the java of JAVA_HOME, or else of the PATH.

set -euo pipefail

usage() {
  echo "usage: compare-versions.sh [-n ROUNDS] [-p PROCESSOR] [-c CLASSPATH] [-o OPTION]... SOURCES DIST..." >&2
  exit 2
}

ROUNDS=2
PROCESSOR=nullness
CLASSPATH_ARG=
OPTIONS=()
while getopts "n:p:c:o:" opt; do
  case "$opt" in
    n) ROUNDS="$OPTARG" ;;
    p) PROCESSOR="$OPTARG" ;;
    c) CLASSPATH_ARG="$OPTARG" ;;
    o) OPTIONS+=("$OPTARG") ;;
    *) usage ;;
  esac
done
shift $((OPTIND - 1))
[ "$#" -ge 2 ] || usage

SOURCES="$1"
shift
SKILL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [ -n "${JAVA_HOME:-}" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
fi
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

for dist in "$@"; do
  [ -f "$dist/checker/dist/checker.jar" ] || {
    echo "no checker/dist/checker.jar in $dist" >&2
    exit 1
  }
done
find "$SOURCES" -name '*.java' ! -name module-info.java | sort > "$TMP/files"
[ -s "$TMP/files" ] || {
  echo "no Java files in $SOURCES" >&2
  exit 1
}

# Runs the checker of the version $1, with the output in $2 and the remaining arguments for java.
run() {
  local dist="$1/checker/dist" output="$2"
  shift 2
  java -jar "$dist/checker.jar" -J-Xms6g -J-Xmx6g "$@" -processor "$PROCESSOR" -proc:only \
    -cp "$dist/checker-qual.jar${CLASSPATH_ARG:+:$CLASSPATH_ARG}" \
    -Awarns -Xmaxwarns 99999 -Xmaxerrs 99999 -XDignore.symbol.file \
    ${OPTIONS[@]+"${OPTIONS[@]}"} "@$TMP/files" > "$output" 2>&1 || true
}

# Prints the number of lines of the file $2 that match the pattern $1.
count() { grep -cE "$1" "$2" || true; }

echo "$(wc -l < "$TMP/files") files, processor $PROCESSOR, $ROUNDS interleaved round(s)"
for round in $(seq "$ROUNDS"); do
  i=0
  for dist in "$@"; do
    i=$((i + 1))
    start="$(date +%s%N)"
    run "$dist" "$TMP/out-$i"
    ms=$((($(date +%s%N) - start) / 1000000))
    echo "$ms" >> "$TMP/wall-$i"
    echo "round $round: $((ms / 1000)) s  $dist" >&2
  done
done

printf '%10s %10s %12s %9s %8s %8s  %s\n' "wall(s)" "spread(s)" "alloc(MB)" warnings errors crashes version
i=0
for dist in "$@"; do
  i=$((i + 1))
  run "$dist" "$TMP/jfr-out" \
    "-J-XX:StartFlightRecording=settings=profile,filename=$TMP/r.jfr,dumponexit=true"
  alloc="$(java "$SKILL_DIR/alloc-total.java" "$TMP/r.jfr" 2> /dev/null \
    | grep -oE '= [0-9.]+ MB' | grep -oE '[0-9]+' | head -1 || echo '?')"
  rm -f "$TMP/r.jfr"
  # Median and maximum minus minimum, from milliseconds.
  wall="$(sort -n "$TMP/wall-$i" | awk '{ a[NR] = $1 }
    END { m = NR % 2 ? a[(NR + 1) / 2] : (a[NR / 2] + a[NR / 2 + 1]) / 2
          printf "%.1f %.1f", m / 1000, (a[NR] - a[1]) / 1000 }')"
  printf '%10s %10s %12s %9s %8s %8s  %s\n' "${wall% *}" "${wall#* }" "$alloc" \
    "$(count '\.java:[0-9]+: warning' "$TMP/out-$i")" \
    "$(count '\.java:[0-9]+: error|^error:' "$TMP/out-$i")" \
    "$(count 'crashed|unexpected Throwable' "$TMP/out-$i")" "$dist"
done
