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

check_guide() {
  local file=$1
  regular_file "$file"
  [[ $(wc -c < "$file") -le 4096 ]] || fail "$file exceeds 4096 bytes"

  # The root owns instruction hygiene. A module needs rules below its scope line.
  awk '
    NR == 1 { root = (FILENAME == "./AGENTS.md") }
    !root && NR == 1 { next }
    /^[[:space:]]*#/ {
      hygiene = (tolower($0) ~ /^[[:space:]]*#+[[:space:]]+instruction[[:space:]]+hygiene[[:space:]#]*$/)
      count += hygiene
      next
    }
    NF { if (hygiene) policy = 1; else rules = 1 }
    END { exit !(rules && count == root && (!root || policy)) }
  ' "./$file" || fail "$file needs rules and only the root needs one nonempty Instruction hygiene section"
}

check_guide AGENTS.md

# Include new guides before git add. Skip unstaged deletions, but catch dangling symlinks.
git ls-files -z --cached --others --exclude-standard -- ':(icase,glob)**/AGENTS.md' |
  while IFS= read -r -d '' file; do
    [[ $file != AGENTS.md ]] || continue
    [[ -e "$file" || -L "$file" ]] || continue
    [[ ${file##*/} == AGENTS.md ]] || fail "Use the exact name AGENTS.md in $file"

    # Keep guides out of build inputs and JSON fixtures.
    case "$file" in
      */src/* | src/* | contract/examples/* | server/records/* | app/ios/vibits/vibits/*)
        fail "Move $file to the module root" ;;
    esac

    check_guide "$file"
    scope="Read the root AGENTS.md first. Apply these rules only under ${file%/*}/."
    [[ $(head -n 1 < "$file") == "$scope" ]] || fail "$file must start with: $scope"
  done
