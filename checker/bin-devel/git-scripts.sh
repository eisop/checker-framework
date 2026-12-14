#!/bin/bash

# Clones or updates https://github.com/eisop-plume-lib/git-scripts in checker/bin-devel/.git-scripts,
# and sets GIT_SCRIPTS to that directory.  To be sourced, as by clone-related.sh and clone-guava.sh.

# Using `(cd "$CHECKERFRAMEWORK" && ./gradlew getGitScripts -q)` leads to infinite regress.
GIT_SCRIPTS="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" &> /dev/null && pwd)/.git-scripts"
if [ -d "$GIT_SCRIPTS" ]; then
  (cd "$GIT_SCRIPTS" && (git pull -q || true))
else
  (cd "$(dirname "$GIT_SCRIPTS")" \
    && (git clone --depth=1 -q https://github.com/eisop-plume-lib/git-scripts.git .git-scripts \
      || (sleep 60 && git clone --depth=1 -q https://github.com/eisop-plume-lib/git-scripts.git .git-scripts)))
fi
