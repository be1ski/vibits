# Vibits server

An HTTP server between the clients of Vibits and one [Memos](https://github.com/usememos/memos) account. Clients know only the server. The server keeps everything in Memos and no copy of its own, so back up the database of Memos.
The released app does not use it yet.

## Setup

```yaml
services:
  vibits-server:
    image: ghcr.io/be1ski/vibits-server:1.1.0
    restart: unless-stopped
    user: "1000:1000"
    ports: ["127.0.0.1:8080:8080"]
    volumes:
      - ./config.json:/config/config.json:ro
      - ./memos-token:/config/memos-token:ro
```

- Name an exact version, never `latest`. Otherwise you do not know what to roll back to.
- The server speaks plain HTTP. The port is bound to `127.0.0.1`, and a proxy with HTTPS stands in front of it. The web and Android apps do not talk to a plain address.
- `user` is not root. It must be able to read both files.

## Settings

`config.json`:

```json
{"port": 8080,
 "memos": {"url": "http://memos:5230", "tokenFile": "/config/memos-token"},
 "webOrigins": ["https://vibits.example.org"],
 "elapsed": {"prefix": "elapsed", "zone": "UTC"},
 "keys": {"phone": "9b1c…", "bot": "41ae…"}}
```

| Field | Meaning |
|---|---|
| `port` | The port the server listens on |
| `memos.url` | The address of Memos as the container reaches it. The name of a service works only in a network that both share |
| `memos.tokenFile` | The file that holds the Memos access token |
| `webOrigins` | The origins a browser may call from. Each is exact, without a slash at the end |
| `elapsed.prefix` | The first part of the tag that the records of elapsed habits carry in Memos. Up to 24 letters, digits or hyphens |
| `elapsed.zone` | The zone in which these records write their times. It must have no clock changes; `UTC` is the safe choice |
| `keys` | A name for each key, with the SHA-256 of the key |

An unknown or missing field, or a value in a wrong form, stops the start with a message.
Set `elapsed.prefix` and `elapsed.zone` once. A later change hides the records already made.

## Keys

Make one key for each device or agent:

```sh
key=$(openssl rand -hex 32); echo "$key"; printf %s "$key" | openssl dgst -sha256
```

The first line it prints goes to the client, the hex digits of the second into `keys`.
To withdraw a key, delete its line and restart.

## Operation

### First start

Write the settings and put the token into its file. Run `docker compose up -d`.
Then call `GET /api/v1/meta` with `Authorization: Bearer <key>`. It should show `"storage": "ok"`.

| `storage` | Meaning | What to do |
|---|---|---|
| `unreachable` | Memos does not answer, or answers with a 5xx | Check Memos and `memos.url`. Clients repeat their commands |
| `refused` | Memos refuses the token | Put a new token into its file and restart |
| `unexpected` | The server does not understand the answer of Memos, for example after an update. The log names the call and the missing field | Go back to the previous Memos, or use a newer server |

The server starts even while Memos is down.

### Update and rollback

Put the new version into the compose file, run `docker compose up -d` and check `meta`. Clients repeat the commands that arrive during the restart.
To roll back, put the previous version back the same way. There is nothing to convert. A command that the older server does not know is answered with `invalid`, and the client keeps it.
The settings of 1.0.0 differ: it needs the field `oldTexts`, a folder it can write to, and later versions refuse the field.

### A new version of Memos

There is no list of supported versions. Before you update, run the tests below with the new version: `"storage": "ok"` is not enough, because `meta` only reads.
Then connect each other client of the same records to a throwaway Memos of that version: change a record there and another one through the server, synchronize, and check that both sides show both changes.

## Tests with a real Memos and the released app

```sh
server/exchange/run.sh 26.11.3
```

starts a throwaway Memos of that version in Docker with the server in front of it. It plays the examples of the contract over them, and then the last app that talks to Memos itself and the server work on the same records, at the end at random. The seed is printed; give it as the second argument to repeat the run.
It needs what the build of the app needs, and Docker, `jq` and `python3`. CI runs it with every change of the server.

```sh
server/exchange/parity.sh settings.json
```

compares what that app and a running server make of the same records, real ones too. It only reads, prints counts and dates and no texts, and fails when something differs. The script shows the form of its settings.

## Release

The tag `server-vX.Y.Z` on main builds the image `X.Y.Z` for amd64 and arm64.
No GitHub release is made.
