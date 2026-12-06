#!/usr/bin/env python3
"""Every Minecraft version Dawn ships, as Verity targets, with what each needs. Standard library only.

  dawn_targets.py plan [profile]   Asks Dawn which versions it ships and writes them into the profile (verity.json):
                                   one target per version, and for the Forge and NeoForge ones a mods entry and the
                                   class-path agent. Saves each manifest under deps/dawn/<target>/ and the profile as
                                   deps/dawn/verity.json, for the other jobs.
  dawn_targets.py fetch            Downloads, for this OS, every Forge and NeoForge target's Dawn files into
                                   deps/dawn/store/ (by SHA-1, so targets share them and a cache can keep them), puts
                                   its mod jars in deps/dawn/<target>/mods/ and lists the rest in
                                   deps/dawn/<target>/classpath.txt for ClasspathAgent.

Dawn has no public list of its versions, but each one's manifest is public
(api.dawn.gg/v2/deployments/game/stable/<minecraft>-<loader>/manifest.json, as Dawn Loader asks for it), and a version
Dawn doesn't ship answers 412. So plan asks for every Minecraft release from 1.8.9 on, for Forge, Fabric and NeoForge.

Fabric targets get Dawn Loader standalone (verity.json), which downloads Dawn's client itself. On Forge and NeoForge,
Dawn's launcher installs the client, and fetch does what it does, for this OS (the libraries' "rules"):
  - its mods (Forge) and its client (NeoForge: a library with neoforge.mods.toml, which the launcher's own mod
    locator loads from the profile's mods folder) go in the mods folder;
  - the libraries it adds to vanilla and Forge/NeoForge (every library not hosted by Mojang, Forge or NeoForge) go on
    the class path, and its native jars in the natives folder;
  - on Forge, its versions of vanilla's and Forge's libraries (newer ASM, Gson, ...) replace the game's or join them
    (JOML), and the Mixin
    tweaker and configs it passes on the command line come from a jar in the mods folder (MIXIN_JAR), which Forge
    starts the same way;
  - on NeoForge, the client's LWJGL agent (META-INF/dawn/lwjgl-agent.jar) starts with the game.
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
# Not Dawn's: the game itself and Forge, which Verity installs (plan pins the Forge build Dawn uses).
GAME_JARS = {"launcher.mojang.com", "files.minecraftforge.net"}
FORGE = "net/minecraftforge/forge"
MIXIN_TWEAKER = "org.spongepowered.asm.launch.MixinTweaker"
MIXIN_JAR = "dawn-launch-mixins.jar"
LWJGL_AGENT = "META-INF/dawn/lwjgl-agent.jar"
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
    prefix = "forge-%s-" % minecraft
    for library in manifest.get("libraries", []):
        # the file it downloads: 1.12.2's is named forge-1.12.2-14.23.5.forge.jar, but its URL has the real build
        for name in (library["url"].split("/")[-1], library["name"].split("/")[-1]):
            if name.startswith(prefix):
                version = name[len(prefix):].split("-")[0]
                if version.count(".") == 3 and version.replace(".", "").isdigit():
                    return version
    return None  # Verity's recommended build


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


def allowed(entry, os_name):
    """Whether a library's launcher "rules" allow it on this OS: none means yes, else the last rule that matches."""
    rules = entry.get("rules")
    if not rules:
        return True
    allow = False
    for rule in rules:
        os_rule = (rule.get("os") or {}).get("name")
        if os_rule is None or os_rule == os_name.split("-")[0]:
            allow = rule.get("action") == "allow"
    return allow


def maven(entry):
    """(folder, version) of a library's Maven path: org/ow2/asm/asm-all/5.2/asm-all-5.2.jar -> org/ow2/asm/asm-all, 5.2"""
    parts = entry["name"].split("/")
    return "/".join(parts[:-2]), parts[-2]


def launch_mixins(manifest):
    """The Mixin configs Dawn's launcher passes with the Mixin tweaker (Forge), or None when it passes no tweaker."""
    args = manifest.get("minecraft_arguments", "").split()
    pairs = list(zip(args, args[1:]))
    if ("--tweakClass", MIXIN_TWEAKER) not in pairs:
        return None
    return [value for option, value in pairs if option in ("--mixin", "--mixin.config")]


def write_mixin_jar(path, configs):
    """A jar Forge loads as a tweaker, which starts Mixin with these configs, as the launcher's arguments do."""
    manifest = "Manifest-Version: 1.0\nTweakClass: %s\nTweakOrder: 0\nMixinConfigs: %s\n" % (MIXIN_TWEAKER, ",".join(configs))
    with zipfile.ZipFile(path, "w") as jar:
        jar.writestr("META-INF/MANIFEST.MF", manifest)


def lwjgl_agent(mod):
    """The client's LWJGL agent, copied out of its jar into the store, or None when it has none."""
    with zipfile.ZipFile(os.path.join(DEPS, mod)) as jar:
        if LWJGL_AGENT not in jar.namelist():
            return None
        body = jar.read(LWJGL_AGENT)
    relative = "store/%s/lwjgl-agent.jar" % hashlib.sha1(body).hexdigest()
    path = os.path.join(DEPS, relative)
    if not os.path.isfile(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as f:
            f.write(body)
    return relative


def fetch():
    os_name = this_os()
    targets = sorted(t for t in os.listdir(DEPS) if os.path.isfile(os.path.join(DEPS, t, "manifest.json")))
    for target in targets:
        with open(os.path.join(DEPS, target, "manifest.json"), encoding="utf-8") as f:
            manifest = json.load(f)
        mods_folder = os.path.join(DEPS, target, "mods")
        shutil.rmtree(mods_folder, ignore_errors=True)
        os.makedirs(mods_folder)
        lines, mods = [], []
        for entry in manifest.get("mods", []):
            if allowed(entry, os_name):
                mods.append(stored(entry))
        for entry in manifest.get("libraries", []):
            if not allowed(entry, os_name):
                continue
            host = urlparse(entry["url"]).netloc
            if host in GAME_JARS:
                continue
            if host in NOT_DAWN:
                folder, version = maven(entry)
                if target.endswith("-forge") and folder != FORGE:
                    lines.append("replace %s %s %s" % (folder, version, stored(entry)))
                continue
            relative = stored(entry)
            if is_mod(os.path.join(DEPS, relative)):
                mods.append(relative)
            else:
                lines.append(relative)
        for native in manifest.get("native_libraries", []):
            entry = (native.get("natives") or {}).get(os_name)
            if entry:
                lines.append("native " + stored(entry))
        for mod in mods:
            shutil.copy(os.path.join(DEPS, mod), mods_folder)
            agent = lwjgl_agent(mod)
            if agent:
                lines.append("agent " + agent)
        configs = launch_mixins(manifest)
        if configs is not None:
            write_mixin_jar(os.path.join(mods_folder, MIXIN_JAR), configs)
        with open(os.path.join(DEPS, target, "classpath.txt"), "w", encoding="utf-8", newline="\n") as f:
            f.write("# %s on %s, from Dawn's manifest\n" % (target, os_name))
            f.write("\n".join(lines) + "\n")
        kinds = {}
        for line in lines:
            kind = line.split(" ")[0] if line.split(" ")[0] in ("replace", "native", "agent") else "library"
            kinds[kind] = kinds.get(kind, 0) + 1
        print("%s on %s: %d mod(s), %s" % (target, os_name, len(os.listdir(mods_folder)),
                                           ", ".join("%d %s" % (n, k) for k, n in sorted(kinds.items()))))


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
