#!/bin/bash

# Prints a digest of the files of a Guava checkout that determine which Maven artifacts its build
# downloads: every pom.xml and the files in .mvn.  The digest covers their paths relative to the
# checkout and their contents, so it does not depend on where the checkout is.  It is part of the key
# of the Maven cache of the guava CI job; see .github/actions/setup-test-env/action.yml.
# Usage: guava-maven-fingerprint.sh [GUAVA_DIRECTORY]   (default: ../guava)

set -eo pipefail

dir="${1:-../guava}"
if [ ! -f "$dir/pom.xml" ]; then
  echo "$0: $dir/pom.xml does not exist" >&2
  exit 1
fi
cd "$dir"
find . \( -name .git -o -name target \) -prune -o \( -name pom.xml -o -path ./.mvn/\* \) -type f -print \
  | LC_ALL=C sort | xargs -d '\n' sha256sum | sha256sum | cut -d' ' -f1
