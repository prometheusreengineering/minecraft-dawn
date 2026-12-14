# minecraft-dawn

The Prometheus' patch for Dawn Client.

[![Verity](https://img.shields.io/github/actions/workflow/status/prometheusreengineering/minecraft-dawn/verity.yml?branch=master&style=for-the-badge&label=Verity)](https://github.com/prometheusreengineering/minecraft-dawn/actions/workflows/verity.yml)
[![Coverage](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fprometheusreengineering%2Fminecraft-dawn%2Fbadges%2Fcoverage.json&style=for-the-badge)](https://github.com/prometheusreengineering/minecraft-dawn/actions/workflows/verity.yml)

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

`./gradlew build` also runs the unit tests (JUnit 5, `src/test/java`), with `PROMETHEUS_FOLDER` and the working
directory under `build/`, so they never touch a real Prometheus folder. The rules run over a session in order, as their
state is static; `FeatherMapping` and `CosmeticPinner` run on a jar built at test time from classes shaped like Dawn's
client (`patch/fixture`), end to end, through Dawn Loader's mod folder. Coverage goes to `build/reports/jacoco/test`.

In CI the unit tests also run on Windows, and every game, the signed-in replay's included, runs with the JaCoCo agent:
`verity_profile.sh` adds it when `jacoco/` exists, keeping the classes as each game ran them (the game's class loaders
change their bytecode), and `verity/Coverage` writes its data before Verity stops the game. The `coverage` job merges
everything by source line (`.github/scripts/coverage_report.py`, `game_coverage.py`). `pr-report.yml` (on
`workflow_run`, so it only runs from `master`) posts the Tests, Games and Coverage check runs on the commit, with no
pull request comments; a failing scheduled run keeps a "Daily Verity run failing" issue open, and `master` runs push
the coverage badge to the orphan `badges` branch. A new push to a pull request cancels its run in progress; a push to
`master` whose code a successful run already tested, usually a merge, skips every job, while schedules and manual runs
always run, so the badge refreshes with the scheduled run, not a merge. The JaCoCo jars are cached by version, since
Maven Central sometimes answers CI's downloads with 404 or 429. The games start with the Prometheus loader's latest release, as players do; a manual
run's `loader_ref` input builds it from a prometheus-minecraft branch instead. Those scripts, `pr-report.yml` and the workflows' `on:` and
`duplicates` block are shared with minecraft-lunar and minecraft-essential: change them in all three.

## License

AGPL-3.0-or-later © Prometheus Reengineering