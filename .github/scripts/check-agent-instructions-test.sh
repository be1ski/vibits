#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
check=.github/scripts/check-agent-instructions.sh
mkdir -p "$tmp/.github/scripts" "$tmp/feature/two words"
cp "$check" "$tmp/$check"
cp AGENTS.md CLAUDE.md GEMINI.md "$tmp/"
# Hooks can otherwise point git add at the caller's index.
git_vars=$(git rev-parse --local-env-vars)
for name in $git_vars; do unset "$name"; done
cd "$tmp"
git init -q

reject() {
  if "$check" >log 2>&1; then
    echo "Unexpectedly accepted $1" >&2
    exit 1
  fi
  grep -F "$1" log >/dev/null || { cat log >&2; exit 1; }
}

guide='feature/two words/AGENTS.md'
printf '%s\n' 'Read the root AGENTS.md first. Apply these rules only under feature/two words/.' > "$guide"
reject "$guide"
echo 'Test both themes.' >> "$guide"
git add -f -- "$guide"
"$check"

cp "$guide" original
printf '%s\n' 'Read the root AGENTS.md first. Apply these rules only under server/.' 'Test both themes.' > "$guide"
reject "$guide"
cp original "$guide"
printf '%4096s' x >> "$guide"
reject "$guide"
cp original "$guide"
echo '### Instruction Hygiene' >> "$guide"
reject "$guide"
mv "$guide" saved
"$check"
ln -s absent "$guide"
reject "$guide"
