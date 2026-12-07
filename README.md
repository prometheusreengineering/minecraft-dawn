# minecraft-dawn

The Prometheus' patch for Dawn Client.

This is done entirely via rewritting HTTP requests

(dxxxxy add your readme)

## Installing

Install the [Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft/releases/latest) in
your `mods` folder. It downloads this patch (and keeps it up to date) when Feather or Dawn Loader standalone is installed, and starts it before
any mod's entrypoint. The jar on this repo's releases is what the loader downloads; it doesn't load by itself.

Settings are in `<prometheus folder>/dawn/config.json` (`%APPDATA%/.minecraft/prometheus` on Windows), or as
`-Dprometheus.dawn.<name>=<value>` / `PROMETHEUS_DAWN_<NAME>`. Older versions kept them in the instance's
`prometheus/dawn`; they're moved over once.

Started from Dawn's launcher, the game would hand the wardrobe to the launcher, whose wardrobe talks to Dawn's servers
and not this patch. So the patch turns the game's link to the launcher off (`dawn.ipc.enabled`), and the game runs as it
does with Dawn Loader standalone: the wardrobe, store, chat and profiles open in game, and the launcher doesn't see what
the game does. `-Dprometheus.dawn.launcherIpc=true` keeps the link, without the patched wardrobe.


## Development

`./gradlew build` writes `build/libs/prometheus-dawn-<version>.jar`, with jsonproxy and verity-api inside, renamed
under `ing.prometheusreengineer.minecraft.dawn.shadow`. It's plain Java 8, so one jar runs in every game Dawn ships,
from Forge 1.8.9 (Java 8) to the newest Fabric and NeoForge. To run it, put the loader's stage 0 jar in a Feather
instance's `mods` and start the game with `-Dprometheus.patch.minecraft-dawn.path=<that jar>`.

The `Verity` workflow boots the patch with Dawn on every Minecraft version Dawn ships, headless on Linux and Windows,
with [Verity](https://github.com/prometheusreengineering/verity). Dawn has no public version list, so
`.github/scripts/dawn_targets.py plan` asks for each Minecraft release's Dawn manifest: a version Dawn adds is tested from
the next run on. Fabric versions get
[Dawn Loader standalone](https://cdn.dawn.gg/files/standalone/libraries/dawn-standalone.jar) and Fabric API. Forge and
NeoForge versions get Dawn's client as its launcher installs it, from the manifest (`dawn_targets.py fetch`): its mods
in the mods folder; its libraries, natives, library versions (Forge) and LWJGL agent (NeoForge) through
`.github/classpath-agent`; and on Forge the Mixin setup the launcher passes on its command line, from a jar in the mods
folder. Its offline account has no Dawn login, so
`verity/VerityChecks` checks what Dawn does anonymously: the launcher link is off (the games start with
`dawn.ipc.enabled=true`, as the launcher's do), the proxy takes its requests and unlocks the catalog, and the
pinner finds Dawn's cosmetics map in the client Dawn Loader downloaded (it fails when a Dawn update moves it). It runs
daily too, since Dawn Loader always downloads Dawn's newest client. To run it locally, put the loader's stage 0 jar,
core and `patches.json` in `loader/` and Dawn Loader in `deps/`, then `.github/scripts/verity_profile.sh` and
`verity run verity.json` (don't commit the rewritten `verity.json`). That runs `verity.json`'s few Fabric versions;
for all of them, first build `.github/classpath-agent` into `deps/dawn/classpath-agent.jar` and run
`dawn_targets.py plan` and `fetch`, as the workflow does.

## License

GPLv3 © Prometheus Reengineering