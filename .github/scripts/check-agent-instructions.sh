#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

fail() {
  echo "Agent instructions: $1" >&2
  exit 1
}

regular_file() {
  [[ -f "$1" && ! -L "$1" ]] || fail "$1 must be a regular file"
}

regular_file CLAUDE.md
printf '%s\n' '@AGENTS.md' 'If the import did not load, read AGENTS.md at the repository root before working.' |
  cmp -s - CLAUDE.md || fail "Restore the AGENTS.md import and fallback in CLAUDE.md"
regular_file GEMINI.md
printf '%s\n' '@./AGENTS.md' | cmp -s - GEMINI.md || fail "GEMINI.md must contain only @./AGENTS.md"

# Local client settings stay private. Only reject overrides checked into Git.
git --icase-pathspecs ls-files -z -- ':(glob)**/CLAUDE.md' ':(glob)**/GEMINI.md' \
  ':(glob)**/AGENTS.override.md' ':(glob)**/CLAUDE.local.md' ':(glob)**/.claude/rules/**/*.md' |
  while IFS= read -r -d '' file; do
    case "$file" in
      CLAUDE.md | GEMINI.md) ;;
      *) fail "Use a shared AGENTS.md instead of $file" ;;
    esac
  done

regular_file AGENTS.md
awk '
  /^#/ { hygiene = ($0 == "## Instruction hygiene"); count += hygiene }
  hygiene && /^[[:space:]]*[^#[:space:]]/ { found = 1 }
  END { exit !(count == 1 && found) }
' AGENTS.md || fail "AGENTS.md needs one nonempty Instruction hygiene section"

# Include new guides before git add. Keep them out of build inputs and JSON fixtures.
git ls-files -z --cached --others --exclude-standard -- ':(icase,glob)**/AGENTS.md' |
  while IFS= read -r -d '' file; do
    [[ ${file##*/} == AGENTS.md ]] || fail "Use the exact name AGENTS.md in $file"
    regular_file "$file"
    [[ $(wc -c < "$file") -le 4096 ]] || fail "$file exceeds 4096 bytes"
    case "$file" in
      AGENTS.md) continue ;;
      */src/* | src/* | contract/examples/* | server/records/* | app/ios/vibits/vibits/*)
        fail "Move $file to the module root" ;;
    esac

    scope="Read the root AGENTS.md first. Apply these rules only under ${file%/*}/."
    [[ $(head -n 1 < "$file") == "$scope" ]] || fail "$file must start with: $scope"
    awk '
      /^## Instruction hygiene$/ { duplicate = 1 }
      NR > 1 && /^[[:space:]]*[^#[:space:]]/ { found = 1 }
      END { exit !(found && !duplicate) }
    ' < "$file" || fail "$file needs local rules only. Keep Instruction hygiene in the root guide."
  done
