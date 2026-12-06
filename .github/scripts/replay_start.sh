#!/usr/bin/env bash
# Starts the recorded Dawn backend for verity-replay.json and points the profile at it. Run from the repository root.
#
# It downloads minecraft-dawn-data's snapshot (the test account's session, sanitized, with dawn-replay and
# replay-agent) into replay/, unless replay/ already holds it, starts dawn-replay serve on 127.0.0.1:443 in the
# background, and writes into verity-replay.json the replay's CA, the Dawn user it signs in as, its test token
# (DAWN_ACCESS_TOKEN), and the targets the snapshot was recorded on (its manifest.json): Dawn Loader asks api.dawn.gg
# for a manifest per Minecraft version before it loads Dawn, and the recording only has its own target's. Then run .github/scripts/verity_profile.sh verity-replay.json for the loader's paths. Don't
# commit the rewritten profile.
#
# Requests the recording couldn't answer are listed in replay/unanswered.txt; .github/scripts/replay_stop.sh stops it.
set -euo pipefail

snapshot="${DAWN_DATA_SNAPSHOT:-https://raw.githubusercontent.com/prometheusreengineering/minecraft-dawn-data/snapshot}"
profile=verity-replay.json

mkdir -p replay
for file in manifest.json published.jsonl dawn-replay.jar replay-agent.jar; do
  if [ ! -f "replay/$file" ]; then
    curl -fsSL --retry 5 --retry-all-errors "$snapshot/$file" -o "replay/$file"
  fi
done

recorded="$(jq -r .recordedAt replay/manifest.json)"
echo "Replaying the session recorded at $recorded ($(jq -r .run replay/manifest.json))"
# The data repo records every 6 hours and opens an issue when that keeps failing; an old snapshot still works.
age=$(( $(date -u +%s) - $(date -u -d "$recorded" +%s 2>/dev/null || echo "$(date -u +%s)") ))
if [ "$age" -gt $(( 2 * 24 * 3600 )) ]; then
  echo "::warning::The Dawn recording is $(( age / 3600 )) hours old (recorded $recorded); minecraft-dawn-data's record workflow may be failing."
fi

# Dawn's websocket only connects to port 443.
if [ "$(uname -s)" = Linux ] && [ "$(id -u)" != 0 ]; then
  if [ "$(sysctl -n net.ipv4.ip_unprivileged_port_start)" -gt 443 ]; then
    echo "Port 443 needs: sudo sysctl -w net.ipv4.ip_unprivileged_port_start=443" >&2
    exit 1
  fi
fi

rm -rf replay/ca replay/token.txt
nohup java -jar replay/dawn-replay.jar serve --recording replay/published.jsonl --ca replay/ca/ca.pem \
  --token replay/token.txt --unanswered replay/unanswered.txt > replay/serve.log 2>&1 &
echo $! > replay/serve.pid

# ca.pem appears once the replay listens.
for _ in $(seq 1 60); do
  [ -f replay/ca/ca.pem ] && break
  kill -0 "$(cat replay/serve.pid)" 2>/dev/null || { cat replay/serve.log >&2; echo "dawn-replay exited" >&2; exit 1; }
  sleep 0.5
done
[ -f replay/ca/ca.pem ] || { cat replay/serve.log >&2; echo "dawn-replay didn't start" >&2; exit 1; }

# a path Java on Windows reads too (D:/a/..., not /d/a/...)
ca="$(cygpath -m "$PWD/replay/ca/ca.pem" 2>/dev/null || echo "$PWD/replay/ca/ca.pem")"
token="$(tr -d '\r\n' < replay/token.txt)"
user="$(jq -r 'select(.type == "http" and (.path | startswith("/v2/profile/me"))) | .body.profile.userId.value' \
  replay/published.jsonl | head -1)"
[ -n "$user" ] && [ "$user" != null ] || { echo "the recording has no profile" >&2; exit 1; }

jq --arg ca "$ca" --arg user "$user" --arg token "$token" --argjson targets "$(jq -c .targets replay/manifest.json)" \
   '.jvm.args += ["-Dprometheus.replay.ca=" + $ca, "-Dprometheus.verity.dawnUser=" + $user]
    | .game.env.DAWN_ACCESS_TOKEN = $token
    | .targets = $targets' "$profile" > replay/profile.json
mv replay/profile.json "$profile"
echo "dawn-replay serves api.dawn.gg on 127.0.0.1:443 as user $user," \
  "for $(jq -r '[.targets[] | .minecraft + "-" + .loader] | join(", ")' "$profile")"
