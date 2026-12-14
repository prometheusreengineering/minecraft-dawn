#!/usr/bin/env bash
# Starts the recorded Dawn backend and writes verity-replay.json: verity.json's games, signed in to it. Run from the
# repository root, after .github/scripts/verity_profile.sh, so verity.json has the loader's paths and, in CI, every
# version Dawn ships.
#
# It downloads minecraft-dawn-data's snapshot (the test account's session, sanitized, with dawn-replay and
# replay-agent) into replay/, unless replay/ already holds it, and starts dawn-replay serve on 127.0.0.1:443 in the
# background. Dawn Loader asks api.dawn.gg for its version's manifest before it loads Dawn, and the recording only has
# the one it was recorded on, so serve answers the others from the ones dawn_targets.py plan downloaded.
# The profile gets replay-agent, first so it redirects api.dawn.gg before anything looks it up, the replay's CA, the
# Dawn user it signs in as (which makes verity/VerityChecks run the signed-in checks), and its test token
# (DAWN_ACCESS_TOKEN). Don't commit it.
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

# Dawn's manifest for every version dawn_targets.py plan found: deps/dawn/<target>/manifest.json for Forge and NeoForge,
# deps/dawn/fabric/<target>.json for Fabric. serve reads them as replay/manifests/<target>/manifest.json.
rm -rf replay/manifests
for manifest in deps/dawn/*/manifest.json deps/dawn/fabric/*-fabric.json; do
  [ -f "$manifest" ] || continue
  case "$manifest" in
    */manifest.json) target="$(basename "$(dirname "$manifest")")" ;;
    *) target="$(basename "$manifest" .json)" ;;
  esac
  mkdir -p "replay/manifests/$target"
  cp "$manifest" "replay/manifests/$target/manifest.json"
done
manifests=()
if [ -d replay/manifests ]; then
  manifests=(--manifests replay/manifests)
  echo "Serving Dawn's manifest for $(ls replay/manifests | wc -l) versions"
fi

rm -rf replay/ca replay/token.txt
nohup java -jar replay/dawn-replay.jar serve --recording replay/published.jsonl --ca replay/ca/ca.pem \
  --token replay/token.txt --unanswered replay/unanswered.txt "${manifests[@]}" > replay/serve.log 2>&1 &
echo $! > replay/serve.pid

# ca.pem appears once the replay listens.
for _ in $(seq 1 60); do
  [ -f replay/ca/ca.pem ] && break
  kill -0 "$(cat replay/serve.pid)" 2>/dev/null || { cat replay/serve.log >&2; echo "dawn-replay exited" >&2; exit 1; }
  sleep 0.5
done
[ -f replay/ca/ca.pem ] || { cat replay/serve.log >&2; echo "dawn-replay didn't start" >&2; exit 1; }

# a path Java on Windows reads too (D:/a/..., not /d/a/...)
root="$(cygpath -m "$PWD" 2>/dev/null || pwd)"
token="$(tr -d '\r\n' < replay/token.txt)"
user="$(jq -r 'select(.type == "http" and (.path | startswith("/v2/profile/me"))) | .body.profile.userId.value' \
  replay/published.jsonl | head -1)"
[ -n "$user" ] && [ "$user" != null ] || { echo "the recording has no profile" >&2; exit 1; }

jq --arg root "$root" --arg user "$user" --arg token "$token" '
    .name += "-replay"
    | .description = "verity.json games, signed in to a recording of the test account (.github/scripts/replay_start.sh)"
    | .mods = [{"path": "replay/replay-agent.jar", "agent": true}] + .mods
    | .jvm.args += [
        "-Dprometheus.replay.hosts=api.dawn.gg",
        "-Dprometheus.replay.address=127.0.0.1",
        "-Dprometheus.replay.ca=" + $root + "/replay/ca/ca.pem",
        "-Dprometheus.verity.dawnUser=" + $user
      ]
    | .game.env.DAWN_ACCESS_TOKEN = $token' verity.json > "$profile"
echo "dawn-replay serves api.dawn.gg on 127.0.0.1:443 as user $user, for $(jq '.targets | length' "$profile") targets"
