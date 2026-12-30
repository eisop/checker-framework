#!/usr/bin/env bash
# Downloads the sources and dependencies of the libraries that performance-notes.md compares versions
# on, from Maven Central. For each library, creates DIRECTORY/LIBRARY/src and DIRECTORY/LIBRARY/deps.
# All sources compile without errors on JDK 21.
#
# Usage: fetch-libraries.sh DIRECTORY
# Then: compare-versions.sh -c "$(echo DIRECTORY/guava/deps/*.jar | tr ' ' :)" DIRECTORY/guava/src ...

set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "usage: fetch-libraries.sh DIRECTORY" >&2
  exit 2
fi
mkdir -p "$1"
cd "$1"

MAVEN=https://repo1.maven.org/maven2
# Downloads the jar GROUP:ARTIFACT:VERSION[:CLASSIFIER] into the directory $2.
fetch() {
  local g a v c
  IFS=: read -r g a v c <<< "$1"
  mkdir -p "$2"
  curl -sSf -o "$2/$a-$v${c:+-$c}.jar" "$MAVEN/${g//./\/}/$a/$v/$a-$v${c:+-$c}.jar"
}
# Downloads and unzips the sources $2 of the library $1, and its dependencies.
library() {
  local name="$1" sources="$2" dependency
  shift 2
  if [ -e "$name" ]; then
    echo "$PWD/$name exists; not downloading it again"
    return
  fi
  # Rename at the end, so that a failed download is not taken for a complete one.
  rm -rf "$name.partial"
  fetch "$sources:sources" "$name.partial"
  unzip -q "$name.partial"/*-sources.jar -d "$name.partial/src"
  for dependency in "$@"; do fetch "$dependency" "$name.partial/deps"; done
  mv "$name.partial" "$name"
}

library guava com.google.guava:guava:33.5.0-jre \
  com.google.guava:failureaccess:1.0.3 com.google.errorprone:error_prone_annotations:2.41.0 \
  com.google.j2objc:j2objc-annotations:3.1 org.jspecify:jspecify:1.0.0
library caffeine com.github.ben-manes.caffeine:caffeine:3.3.1 \
  com.google.errorprone:error_prone_annotations:2.41.0 org.jspecify:jspecify:1.0.1
library spring-core org.springframework:spring-core:7.1.1 \
  com.google.code.findbugs:jsr305:3.0.2 commons-logging:commons-logging:1.3.5 \
  io.micrometer:context-propagation:1.2.1 io.netty:netty-buffer:4.2.9.Final \
  io.netty:netty-common:4.2.9.Final io.projectreactor.tools:blockhound:1.0.13.RELEASE \
  io.projectreactor:reactor-core:3.9.1 io.reactivex.rxjava3:rxjava:3.1.12 \
  io.smallrye.reactive:mutiny:1.10.0 net.sf.jopt-simple:jopt-simple:5.0.4 \
  org.aspectj:aspectjweaver:1.9.27 org.eclipse.jetty:jetty-io:12.1.16 \
  org.graalvm.sdk:nativeimage:25.6.5.1 org.jetbrains.kotlin:kotlin-reflect:2.5.0 \
  org.jetbrains.kotlin:kotlin-stdlib:2.5.0 \
  org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0 \
  org.jetbrains.kotlinx:kotlinx-coroutines-reactive:1.11.0 \
  org.jetbrains.kotlinx:kotlinx-coroutines-reactor:1.11.0 org.jspecify:jspecify:1.0.1 \
  org.reactivestreams:reactive-streams:1.0.4
