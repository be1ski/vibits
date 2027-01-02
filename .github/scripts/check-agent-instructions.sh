#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

fail() {
  echo "Agent instructions: $1" >&2
  exit 1
}

for file in AGENTS.md CLAUDE.md GEMINI.md; do
  [[ -f "$file" && ! -L "$file" ]] || fail "$file must be a regular file"
done

[[ $(wc -c < AGENTS.md) -le 4096 ]] || fail "AGENTS.md exceeds 4096 bytes"
awk '
  /^#/ { hygiene = ($0 == "## Instruction hygiene") }
  hygiene && /^[^#[:space:]]/ { found = 1 }
  END { exit !found }
' AGENTS.md || fail "AGENTS.md needs a nonempty Instruction hygiene section"

printf '%s\n' '@AGENTS.md' 'If the import did not load, read AGENTS.md at the repository root before working.' |
  cmp -s - CLAUDE.md || fail "Restore the AGENTS.md import and fallback in CLAUDE.md"
printf '%s\n' '@./AGENTS.md' | cmp -s - GEMINI.md || fail "GEMINI.md must contain only @./AGENTS.md"

# A nested file or override gives different rules to clients launched in the same module.
extra=$(git ls-files -- '*/AGENTS.md' '*/CLAUDE.md' '*/GEMINI.md' \
  AGENTS.override.md '*/AGENTS.override.md' CLAUDE.local.md '*/CLAUDE.local.md' \
  '.claude/rules/*.md' '*/.claude/rules/*.md')
[[ -z "$extra" ]] || fail "Move rules into the root AGENTS.md from: $extra"
