#!/bin/bash

# Downloads the plugins and dependencies of the Gradle builds in docs/examples into the Gradle user
# home.  The plugins are resolved when a build is configured.  These builds run only in exampleTests
# and in the clean task, in jobs that read the Gradle cache but do not write it, so on master the job
# that writes the cache runs this script to cache them, too.

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" &> /dev/null && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/../.." && pwd)"

status=0
for settings in "$ROOT_DIR"/docs/examples/*/settings.gradle; do
  dir="$(dirname "$settings")"
  case "$dir" in
    # These consume the artifacts that their test scripts build and publish locally, and need
    # project properties that those scripts set.
    */afu-consumer | */publish-smoketest) continue ;;
  esac
  echo "=== Resolving the dependencies of ${dir#"$ROOT_DIR"/}"
  if ! "$ROOT_DIR"/gradlew --project-dir "$dir" --init-script "$SCRIPT_DIR/resolve-dependencies.init.gradle" \
    --quiet resolveDependencies; then
    echo "Could not resolve the dependencies of ${dir#"$ROOT_DIR"/}."
    status=1
  fi
done
exit $status
