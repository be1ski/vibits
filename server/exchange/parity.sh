#!/usr/bin/env bash
# Compares how the released app and the server read the same records, real ones too. Only reads, prints counts and dates and no
# texts, and ends with 0 only when nothing differs.
# Usage: server/exchange/parity.sh <settings.json>, with the settings
# {"memos": {"url": "…", "tokenFile": "…"}, "server": {"url": "…", "keyFile": "…"}, "zone": "Europe/Berlin",
#  "elapsed": {"prefix": "elapsed", "zone": "UTC"}}
set -euo pipefail

settings=${1:?Usage: parity.sh <settings.json>}
PARITY_SETTINGS="$(cd "$(dirname "$settings")" && pwd)/$(basename "$settings")"

cd "$(dirname "$0")/../.."
source server/exchange/tests.sh

dir=$(mktemp -d)

finish() {
  git worktree remove --force "$dir/released-app" 2> /dev/null || true
  rm -rf "$dir"
}
trap finish EXIT

released_app "$dir/released-app"
export PARITY_SETTINGS
run_parity "$dir/released-app"
