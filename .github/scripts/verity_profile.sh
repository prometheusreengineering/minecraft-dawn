#!/usr/bin/env bash
# Points a profile's games (verity.json, or the one given) at this checkout's jars. Run from the repository root, with
# target/ (the patch) and loader/ (stage 0, the core and patches.json, from the build job) already downloaded.
#
# The game only gets stage 0 and Dawn Loader (verity.json's mods); the core and the patch come from the paths below, as
# -Dprometheus.core.path and -Dprometheus.patch.minecraft-dawn.path, and the core reads patches.json from the
# prometheus folder's cache, offline, so a run never asks GitHub for anything.
#
# Each game gets its own prometheus folder: ./prometheus is copied to .prometheus in its game directory (the profile's
# files), and -Dprometheus.folder names it relative to the game's working directory. Verity runs several games at once
# on a runner, and with one shared folder a game's saves (equipped.json) overwrite another's between its save and check.
#
# With jacoco/jacocoagent.jar present (the verity and live jobs download it), every game also runs with the JaCoCo
# agent, measuring the patch's classes into coverage/game.exec; verity/Coverage writes it before Verity stops the game.
# The game's class loaders change the patch's bytecode, so the agent keeps the classes as each game ran them in
# coverage/classes: the data only matches those ("$PROMETHEUS_CI/game_coverage.py").
set -euo pipefail
profile="${1:-verity.json}"

# a path Java on Windows reads too (D:/a/..., not /d/a/...)
root="$(cygpath -m "$PWD" 2>/dev/null || pwd)"
patch="$(ls target/prometheus-*-dawn.jar)"
# not ./prometheus, the old relative folder the patch moves its files out of
folder=".prometheus"

mkdir -p prometheus/cache
cp loader/patches.json prometheus/cache/patches.json

agent=""
if [ -f jacoco/jacocoagent.jar ]; then
  mkdir -p coverage
  # inclnolocationclasses: the game's class loaders define the patch's classes without a code source
  agent="-javaagent:$root/jacoco/jacocoagent.jar=destfile=$root/coverage/game.exec,append=true,classdumpdir=$root/coverage/classes,inclnolocationclasses=true,includes=ing.prometheusreengineer.minecraft.dawn.*,excludes=ing.prometheusreengineer.minecraft.dawn.shadow.*"
fi

# Every version Dawn ships (dawn_targets.py plan, in the build job), so every job runs the same targets.
if [ "$profile" = verity.json ] && [ -f deps/dawn/verity.json ]; then
  cp deps/dawn/verity.json verity.json
  # artifacts drop empty folders, and dawn_targets.py fetch fills them only where the games run
  for manifest in deps/dawn/*/manifest.json; do mkdir -p "$(dirname "$manifest")/mods"; done
fi
# Dawn Loader's files, which the profiles copy into each game: dawn_targets.py seed fills it where the games run.
mkdir -p deps/dawn/seed

# Dawn needs Java 17, but Minecraft 1.17 asks for Java 16 (the only version that does): Verity runs Java 16 games with
# the runner's Java 17 instead.
java17="${JAVA_HOME_17_X64:-${JAVA_HOME_17_ARM64:-}}"
if [ -n "$java17" ]; then
  mkdir -p .verity-home
  jq -n --arg java "$(cygpath -m "$java17" 2>/dev/null || echo "$java17")" '{javaOverrides: {"16": $java}}' > .verity-home/settings.json
fi

jq --arg folder "$folder" \
   --arg prepared "$root/prometheus" \
   --arg core "$root/loader/prometheus-core.jar" \
   --arg patch "$root/$patch" \
   --arg agent "$agent" \
   '.jvm.args += [
        "-Dprometheus.folder=" + $folder,
        "-Dprometheus.offline=true",
        "-Dprometheus.core.path=" + $core,
        "-Dprometheus.patch.minecraft-dawn.path=" + $patch
      ] + (if $agent == "" then [] else [$agent] end)
    | .files = [{from: $prepared, to: $folder}] + (.files // [])' "$profile" > profile.json
mv profile.json "$profile"
