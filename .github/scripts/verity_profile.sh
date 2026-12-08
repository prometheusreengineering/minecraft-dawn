#!/usr/bin/env bash
# Points a profile's games (verity.json, or the one given) at this checkout's jars. Run from the repository root, with
# build/libs (the patch) and loader/ (stage 0, the core and patches.json, from the build job) already downloaded.
#
# The game only gets stage 0 and Dawn Loader (verity.json's mods); the core and the patch come from the paths below, as
# -Dprometheus.core.path and -Dprometheus.patch.minecraft-dawn.path, and the core reads patches.json from the
# prometheus folder's cache, offline, so a run never asks GitHub for anything.
set -euo pipefail
profile="${1:-verity.json}"

# a path Java on Windows reads too (D:/a/..., not /d/a/...)
root="$(cygpath -m "$PWD" 2>/dev/null || pwd)"
patch="$(ls build/libs/prometheus-dawn-*.jar | grep -v -- -plain.jar)"
folder="$root/prometheus"

mkdir -p prometheus/cache
cp loader/patches.json prometheus/cache/patches.json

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
   --arg core "$root/loader/prometheus-core.jar" \
   --arg patch "$root/$patch" \
   '.jvm.args += [
        "-Dprometheus.folder=" + $folder,
        "-Dprometheus.offline=true",
        "-Dprometheus.core.path=" + $core,
        "-Dprometheus.patch.minecraft-dawn.path=" + $patch
      ]' "$profile" > profile.json
mv profile.json "$profile"
