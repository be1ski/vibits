#!/usr/bin/env bash
# Reads changed paths, each ended by a NUL as `git diff -z` prints them, and says which checks of ci.yml they need.
set -euo pipefail

app=false
server=false

while IFS= read -r -d '' path; do
  case "$path" in
    server/*)
      server=true
      ;;
    # The exchange starts the whole app, so every module of it can break the check of the server.
    app/* | core/* | feature/* | contract/* | gradle/* | build-logic/* | .github/* | .editorconfig | \
      build.gradle.kts | settings.gradle.kts | gradle.properties | gradlew | gradlew.bat)
      app=true
      server=true
      ;;
    *)
      app=true
      ;;
  esac
done

# Otherwise input in another form would skip every check without a word.
if [[ $app == false && $server == false ]]; then
  echo "::error::No changed path was read" >&2
  exit 1
fi

echo "app=$app"
echo "server=$server"
