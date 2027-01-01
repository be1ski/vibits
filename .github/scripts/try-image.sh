#!/usr/bin/env bash
# Starts an image of the server with a made-up key and no Memos, and checks what it answers.
# Usage: try-image.sh <image> <version>
set -euo pipefail

image=$1
version=$2

dir=$(mktemp -d)
container=

finish() {
  local status=$?
  if [[ -n $container ]]; then
    if [[ $status -ne 0 ]]; then
      docker logs "$container"
    fi
    docker rm --force "$container" > /dev/null
  fi
  rm -r "$dir"
}
trap finish EXIT

key=$(openssl rand -hex 32)
digest=$(printf %s "$key" | openssl dgst -sha256 | sed 's/.* //')
echo "no token" > "$dir/memos-token"
cat > "$dir/config.json" << JSON
{"port": 8080, "oldTexts": "/old-texts",
 "memos": {"url": "http://127.0.0.1:1", "tokenFile": "/config/memos-token"},
 "webOrigins": ["https://vibits.example.org"],
 "elapsed": {"prefix": "elapsed", "zone": "UTC"},
 "keys": {"try": "$digest"}}
JSON

container=$(docker run --detach --publish 127.0.0.1::8080 --tmpfs /old-texts:uid=1000,mode=700 \
  --volume "$dir/config.json:/config/config.json:ro" --volume "$dir/memos-token:/config/memos-token:ro" "$image")
meta="http://$(docker port "$container" 8080/tcp)/api/v1/meta"

status=$(curl --silent --show-error --output /dev/null --write-out '%{http_code}' --max-time 10 \
  --retry 30 --retry-delay 1 --retry-max-time 60 --retry-all-errors "$meta")
if [[ $status != 401 ]]; then
  echo "::error::Without a key the image answers $status instead of 401"
  exit 1
fi

answer=$(curl --silent --show-error --fail --max-time 40 --header "Authorization: Bearer $key" "$meta")
echo "$answer"
if ! jq --exit-status --arg version "$version" '.server == $version and .storage == "unreachable"' <<< "$answer" > /dev/null; then
  echo "::error::The image should be $version and find no Memos"
  exit 1
fi
