#!/usr/bin/env bash
# Plays a table of changed paths over changed.sh.
set -euo pipefail

cd "$(dirname "$0")"
failed=0

# expect <app> <server> <path>...
expect() {
  local wanted="app=$1"$'\n'"server=$2"
  shift 2
  local got
  got=$(printf '%s\0' "$@" | ./changed.sh)
  if [[ "$got" != "$wanted" ]]; then
    echo "::error::$*: wanted ${wanted//$'\n'/ }, got ${got//$'\n'/ }"
    failed=1
  fi
}

expect false true server/README.md
expect false true server/src/desktopMain/kotlin/Main.kt
expect false true 'server/records/день "1".json'

expect true true contract/examples/x.json
expect true true gradle/libs.versions.toml
expect true true build-logic/config/detekt.yml
expect true true .github/codecov.yml
expect true true settings.gradle.kts
expect true true build.gradle.kts
expect true true gradle.properties
expect true true gradlew
expect true true .editorconfig
expect true true feature/journal/x.kt

expect true true feature/habits/a.kt
expect true true app/android/build.gradle.kts
expect true true core/platform/a.kt

expect true false README.md
expect true false serverless.txt
expect true false docs/server/a.md

expect true true server/a.kt README.md
expect true true README.md server/a.kt
expect false true server/a.kt server/b.kt

if printf 'server/a.kt\nfeature/habits/a.kt\n' | ./changed.sh 2> /dev/null; then
  echo "::error::Paths without a NUL were accepted"
  failed=1
fi

exit "$failed"
