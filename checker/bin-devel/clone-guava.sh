#!/bin/bash

# Clones the fork and branch of Guava that the Guava test builds into ../guava, or pulls it if it
# exists.  Run it in the Checker Framework checkout: git-clone-related chooses the branch that
# matches the branch of that checkout.

set -e

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" &> /dev/null && pwd)"
source "$SCRIPT_DIR"/git-scripts.sh
"$GIT_SCRIPTS/git-clone-related" eisop guava
