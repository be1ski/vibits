#!/usr/bin/env bash
# The server, the released app and a throwaway Memos on the same records.
# Usage: server/exchange/run.sh <version of Memos> [seed of the random test]
set -euo pipefail

version=${1:?Usage: run.sh <version of Memos> [seed]}
export EXCHANGE_SEED=${2:-$RANDOM}

cd "$(dirname "$0")/../.."
source server/exchange/tests.sh

# A Gradle task and a class of it. Each test finds the address of the server in EXCHANGE_SERVER and a file with a key for it
# in EXCHANGE_KEY_FILE, the Memos behind it in EXCHANGE_MEMOS and a file with its token in EXCHANGE_TOKEN_FILE.
# A test empties the Memos before it begins, so they run one after the other.
TESTS=(
  ":server:desktopTest space.be1ski.vibits.server.RealMemosFactsTest"
  ":server:desktopTest space.be1ski.vibits.server.RealMemosTest"
)
TESTS_IN_RELEASED_APP=(
  ":feature:sync:data:desktopTest space.be1ski.vibits.exchange.ExchangeTest"
  ":feature:sync:data:desktopTest space.be1ski.vibits.exchange.RandomExchangeTest"
)

dir=$(mktemp -d)
server=

finish() {
  local status=$?
  if [[ -n $server ]]; then
    kill "$server" || true
    if [[ $status -ne 0 ]]; then
      echo "The last lines of the server:"
      tail -n 20 "$dir/server.log"
    fi
  fi
  # Docker writes the id as soon as there is a container, also when it does not start.
  if [[ -s $dir/container ]] && ! docker rm --force --volumes "$(< "$dir/container")" > /dev/null && [[ $status -eq 0 ]]; then
    status=1
  fi
  git worktree remove --force "$dir/released-app" 2> /dev/null || true
  rm -rf "$dir"
  exit "$status"
}
trap finish EXIT

answer_of() {
  curl --silent --show-error --fail-with-body --max-time 10 --header 'Content-Type: application/json' "$@"
}

echo "== Memos $version, seed $EXCHANGE_SEED"
# Without the limit: 600 requests a minute are not enough here.
docker run --detach --name "vibits-exchange-$$" --cidfile "$dir/container" --publish 127.0.0.1::5230 "neosmemo/memos:$version" \
  --rate-limit=false > /dev/null
EXCHANGE_MEMOS="http://$(docker port "$(< "$dir/container")" 5230/tcp)"
answer_of --retry 30 --retry-delay 1 --retry-all-errors "$EXCHANGE_MEMOS/api/instance/profile" | jq --raw-output .version

# The tests empty only the Memos of an account with this name.
account='{"username": "exchange", "password": "exchange-password"}'
answer_of --data "$(jq '. + {role: "ADMIN"}' <<< "$account")" "$EXCHANGE_MEMOS/api/users" > /dev/null
session=$(answer_of --data "{\"passwordCredentials\": $account}" "$EXCHANGE_MEMOS/api/auth/signin" | jq --raw-output .accessToken)
EXCHANGE_TOKEN_FILE="$dir/memos-token"
answer_of --header "Authorization: Bearer $session" --data '{"description": "exchange"}' \
  "$EXCHANGE_MEMOS/api/users/exchange/personalAccessTokens" | jq --exit-status --raw-output .token > "$EXCHANGE_TOKEN_FILE"

echo "== The server from its folder of jars"
./gradlew :server:installDesktopDist --quiet
EXCHANGE_KEY_FILE="$dir/key"
openssl rand -hex 32 > "$EXCHANGE_KEY_FILE"
port=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')
mkdir "$dir/old-texts"
jq --null-input --arg memos "$EXCHANGE_MEMOS" --arg dir "$dir" --argjson port "$port" \
  --arg digest "$(tr -d '\n' < "$EXCHANGE_KEY_FILE" | openssl dgst -sha256 | sed 's/.* //')" '{
    port: $port, oldTexts: "\($dir)/old-texts", memos: {url: $memos, tokenFile: "\($dir)/memos-token"}, webOrigins: [],
    elapsed: {prefix: "elapsed", zone: "UTC"}, keys: {exchange: $digest}}' > "$dir/config.json"
java -cp "server/build/install/vibits-server-desktop/lib/*" space.be1ski.vibits.server.MainKt "$dir/config.json" > "$dir/server.log" 2>&1 &
server=$!
EXCHANGE_SERVER="http://127.0.0.1:$port"
answer_of --retry 30 --retry-delay 1 --retry-all-errors --header "Authorization: Bearer $(< "$EXCHANGE_KEY_FILE")" \
  "$EXCHANGE_SERVER/api/v1/meta" | jq --exit-status --compact-output 'select(.storage == "ok")'

export EXCHANGE_MEMOS EXCHANGE_TOKEN_FILE EXCHANGE_SERVER EXCHANGE_KEY_FILE
for test in "${TESTS[@]}"; do
  # shellcheck disable=SC2086 # two words on purpose
  run_test . $test
done
released_app "$dir/released-app"
for test in "${TESTS_IN_RELEASED_APP[@]}"; do
  # shellcheck disable=SC2086
  run_test "$dir/released-app" $test
done
# On what the random test has left.
export PARITY_SETTINGS="$dir/parity.json"
jq --null-input --arg memos "$EXCHANGE_MEMOS" --arg server "$EXCHANGE_SERVER" --arg dir "$dir" '{
  memos: {url: $memos, tokenFile: "\($dir)/memos-token"}, server: {url: $server, keyFile: "\($dir)/key"},
  zone: "Europe/Berlin", elapsed: {prefix: "elapsed", zone: "UTC"}}' > "$PARITY_SETTINGS"
run_parity "$dir/released-app"
echo "== All tests of the exchange have run, seed $EXCHANGE_SEED"
