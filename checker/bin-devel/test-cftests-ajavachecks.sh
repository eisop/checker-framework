#!/bin/bash

set -e
# set -o verbose
set -o xtrace
export SHELLOPTS
echo "SHELLOPTS=${SHELLOPTS}"

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" &> /dev/null && pwd)"
source "$SCRIPT_DIR"/clone-related.sh

# See test-cftests-junit.sh about the build cache.
# -PajavaChecks affects only the CheckerFrameworkPerDirectoryTest subclasses, which are all in the
# *.test.junit packages of the framework and checker projects. The other tests do the same work as
# in the cftests-junit jobs, so this job does not run them. A CheckerFrameworkPerDirectoryTest
# subclass in another package would not be run here.
./gradlew checkAjavaChecksProperty :framework:test :checker:test --tests '*.test.junit.*' -PajavaChecks -x javadoc -x allJavadoc --console=plain --warning-mode=all
