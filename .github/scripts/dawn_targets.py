#!/usr/bin/env python3
"""Every Minecraft version Dawn ships, as Verity targets, with what each needs. Standard library only.

  dawn_targets.py plan [profile]   Asks Dawn which versions it ships and writes them into the profile (verity.json):
                                   one target per version, and for the Forge and NeoForge ones a mods entry and the
                                   class-path agent. Saves each manifest under deps/dawn/<target>/ and the profile as
                                   deps/dawn/verity.json, for the other jobs.
  dawn_targets.py fetch            Downloads, for this OS, every Forge and NeoForge target's Dawn files into
                                   deps/dawn/store/ (by SHA-1, so targets share them and a cache can keep them), puts
                                   its mod jars in deps/dawn/<target>/mods/ and lists the rest in
                                   deps/dawn/<target>/classpath.txt for ClasspathAgent: libraries for the class path,
                                   native jars (marked "native") to extract into the natives folder.

Dawn has no public list of its versions, but each one's manifest is public
(api.dawn.gg/v2/deployments/game/stable/<minecraft>-<loader>/manifest.json, as Dawn Loader asks for it), and a version
Dawn doesn't ship answers 412. So plan asks for every Minecraft release from 1.8.9 on, for Forge, Fabric and NeoForge.

Fabric targets get Dawn Loader standalone (verity.json), which downloads Dawn's client itself. On Forge and NeoForge,
Dawn's launcher installs the client: its mods (Forge) or its client jar (NeoForge, a library with
neoforge.mods.toml) go in the mods folder, and the libraries it adds to vanilla and Forge/NeoForge (every library not
hosted by Mojang, Forge or NeoForge) on the class path, and this OS's native jars in the natives folder.
"""
import hashlib
import json
import os
import platform
import shutil
import sys
import time
import urllib.error
import urllib.request
import zipfile
from urllib.parse import urlparse

MOJANG = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
DAWN = "https://api.dawn.gg/v2/deployments/game/stable/{}/manifest.json"
OLDEST = "1.8.9"
LOADERS = ("forge", "fabric", "neoforge")
# Libraries Verity installs itself, with vanilla and the loader.
NOT_DAWN = {"libraries.minecraft.net", "launcher.mojang.com", "piston-data.mojang.com", "files.minecraftforge.net",
            "maven.minecraftforge.net", "maven.neoforged.net", "maven.fabricmc.net"}
DEPS = os.path.join("deps", "dawn")
AGENT = "deps/dawn/classpath-agent.jar"
USER_AGENT = "prometheus-dawn-ci"


def get(url, attempts=5):
    """The body, or None for a 404/412 (a version Dawn doesn't ship)."""
    for attempt in range(attempts):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(request, timeout=60) as response:
                return response.read()
        except urllib.error.HTTPError as e:
            if e.code in (404, 412):
                return None
            if attempt == attempts - 1 or e.code < 500 and e.code != 429:
                raise
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            if attempt == attempts - 1:
                raise
        time.sleep(2 * (attempt + 1))


def write_json(path, value):
    if os.path.dirname(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(value, f, indent=2)
        f.write("\n")


def releases():
    """Minecraft releases from OLDEST on, oldest first."""
    versions = [v["id"] for v in json.loads(get(MOJANG))["versions"] if v["type"] == "release"]
    return list(reversed(versions[:versions.index(OLDEST) + 1]))


def loader_version(target, manifest):
    """The Forge/NeoForge build Dawn's manifest uses, when it names a real one."""
    if target.endswith("-neoforge"):
        return manifest.get("neoforge_version")
    minecraft = target[:-len("-forge")]
    for library in manifest.get("libraries", []):
        name = library["name"].split("/")[-1]
        prefix = "forge-%s-" % minecraft
        if name.startswith(prefix):
            version = name[len(prefix):].split("-")[0]
            if version.count(".") == 3 and version.replace(".", "").isdigit():
                return version
    return None  # e.g. 1.12.2's "14.23.5.forge": Verity's recommended build


def plan(profile_path):
    with open(profile_path, encoding="utf-8") as f:
        profile = json.load(f)
    targets, mods, shipped = [], [], []
    for minecraft in releases():
        for loader in LOADERS:
            target = "%s-%s" % (minecraft, loader)
            body = get(DAWN.format(target))
            if body is None:
                continue
            shipped.append(target)
            entry = {"minecraft": minecraft, "loader": loader}
            if loader != "fabric":
                manifest = json.loads(body)
                write_json(os.path.join(DEPS, target, "manifest.json"), manifest)
                os.makedirs(os.path.join(DEPS, target, "mods"), exist_ok=True)
                version = loader_version(target, manifest)
                if version:
                    entry["loaderVersion"] = version
                mods.append({"path": "deps/dawn/%s/mods/" % target, "minecraft": "=" + minecraft,
                             "loaders": [loader], "match": "always"})
            targets.append(entry)
    if not shipped:
        raise SystemExit("Dawn answered no manifest: its API changed?")

    profile["targets"] = targets
    # Ours replace any from an earlier run, the rest (stage 0, Dawn Loader standalone, Fabric API) stay.
    kept = [m for m in profile.get("mods", []) if not str(m.get("path", "")).startswith("deps/dawn/")]
    agent = {"path": AGENT, "agent": True, "loaders": ["forge", "neoforge"]}
    profile["mods"] = kept + mods + [agent]
    write_json(profile_path, profile)
    write_json(os.path.join(DEPS, "verity.json"), profile)

    print("Dawn ships %d version(s): %s" % (len(shipped), " ".join(shipped)))
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("Dawn ships %d version(s), all tested: %s\n\n" % (len(shipped), ", ".join(shipped)))


def this_os():
    system = platform.system()
    if system == "Windows":
        return "windows"
    if system == "Darwin":
        return "osx-arm" if platform.machine() in ("arm64", "aarch64") else "osx"
    return "linux-arm" if platform.machine() in ("arm64", "aarch64") else "linux"


def stored(entry):
    """The file in the store, downloaded and checked against the manifest's SHA-1 unless it's there already."""
    name = entry["name"].split("/")[-1]
    relative = "store/%s/%s" % (entry["sha1"], name)
    path = os.path.join(DEPS, relative)
    if not os.path.isfile(path):
        body = get(entry["url"])
        if body is None:
            raise SystemExit("%s: not found at %s" % (name, entry["url"]))
        actual = hashlib.sha1(body).hexdigest()
        if actual != entry["sha1"]:
            raise SystemExit("%s: SHA-1 %s, the manifest says %s" % (name, actual, entry["sha1"]))
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path + ".part", "wb") as f:
            f.write(body)
        os.replace(path + ".part", path)
    return relative


def is_mod(path):
    with zipfile.ZipFile(path) as jar:
        return "META-INF/neoforge.mods.toml" in jar.namelist()


def fetch():
    os_name = this_os()
    targets = sorted(t for t in os.listdir(DEPS) if os.path.isfile(os.path.join(DEPS, t, "manifest.json")))
    for target in targets:
        with open(os.path.join(DEPS, target, "manifest.json"), encoding="utf-8") as f:
            manifest = json.load(f)
        mods_folder = os.path.join(DEPS, target, "mods")
        shutil.rmtree(mods_folder, ignore_errors=True)
        os.makedirs(mods_folder)
        classpath = []
        for entry in manifest.get("mods", []):
            shutil.copy(os.path.join(DEPS, stored(entry)), mods_folder)
        for entry in manifest.get("libraries", []):
            if urlparse(entry["url"]).netloc in NOT_DAWN:
                continue
            relative = stored(entry)
            if is_mod(os.path.join(DEPS, relative)):
                shutil.copy(os.path.join(DEPS, relative), mods_folder)
            else:
                classpath.append(relative)
        for native in manifest.get("native_libraries", []):
            entry = (native.get("natives") or {}).get(os_name)
            if entry:
                classpath.append("native " + stored(entry))
        with open(os.path.join(DEPS, target, "classpath.txt"), "w", encoding="utf-8", newline="\n") as f:
            f.write("# %s on %s, from Dawn's manifest\n" % (target, os_name))
            f.write("\n".join(classpath) + "\n")
        natives = sum(1 for line in classpath if line.startswith("native "))
        print("%s: %d mod(s), %d class path jar(s), %d native jar(s) for %s"
              % (target, len(os.listdir(mods_folder)), len(classpath) - natives, natives, os_name))


def main():
    command = sys.argv[1] if len(sys.argv) > 1 else ""
    if command == "plan":
        plan(sys.argv[2] if len(sys.argv) > 2 else "verity.json")
    elif command == "fetch":
        fetch()
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main()
