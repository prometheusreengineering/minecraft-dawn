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
