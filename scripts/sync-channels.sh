#!/usr/bin/env bash
# Copies the published channel list into the app, where it serves the very first
# start and every start without internet. Run it before a release.
#
#   scripts/sync-channels.sh                          from GitHub (main branch)
#   scripts/sync-channels.sh ../sade-tv-data/channels.json
set -euo pipefail
cd "$(dirname "$0")/.."

source=${1:-https://raw.githubusercontent.com/order-afk/sade-tv-data/main/channels.json}
target=app/src/main/assets/default_channels.json
new=$(mktemp)
trap 'rm -f "$new"' EXIT

if [[ $source == https://* ]]; then
    curl -fsSL --max-time 30 "$source" -o "$new"
else
    cp "$source" "$new"
fi
python3 - "$new" "$target" <<'PY'
import json, sys
new = json.load(open(sys.argv[1], encoding="utf-8"))
empty = [c["name"] for c in new["channels"] if not any(s.get("url", "").strip() for s in c.get("streams", []))]
if empty or len(new["channels"]) < 40:
    sys.exit(f"Refused: {len(new['channels'])} channels, without a stream: {empty}")
with open(sys.argv[2], "w", encoding="utf-8") as file:
    json.dump(new, file, ensure_ascii=False, separators=(",", ":"))
    file.write("\n")
print(f"{len(new['channels'])} channels, {sum(len(c['streams']) for c in new['channels'])} streams, {new['updatedAt']}")
PY
