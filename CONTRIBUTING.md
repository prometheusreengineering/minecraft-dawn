# Contributing

Want help contributing? Join the [Discord](https://discord.gg/BFDWmPfmXg)!

## Code Contributions

The patch has no loader entry points or mod metadata: the
[Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft) adds the jar to the game's class
path and calls [`PrometheusDawn`](src/main/java/ing/prometheusreengineer/minecraft/dawn/PrometheusDawn.java) (declared in
`META-INF/services`) before any mod's entrypoint. It doesn't change Dawn's code:

- **The proxy:** `PrometheusDawn` starts a proxy on 127.0.0.1 and points `DAWN_API_URL` at it, before Dawn first reads
  it. Dawn's REST requests then go through the proxy, whose rules
  ([`rules/`](src/main/java/ing/prometheusreengineer/minecraft/dawn/rules), listed in `PrometheusDawnRules`) rewrite
  the answers from Dawn's servers: the catalog unlocked, owned and equipped cosmetics, and the equipped ones saved to
  disk.
- **The pinner:** the wardrobe is a web UI on that REST API, but the renderer reads a map of cosmetics that Dawn's
  websocket overwrites with what Dawn's servers know.
  [`CosmeticPinner`](src/main/java/ing/prometheusreengineer/minecraft/dawn/patch/CosmeticPinner.java) keeps the local
  player's entry in that map. Dawn's classes are renamed in every build, so `FeatherMapping` finds them by their
  structure.

Please use [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/) in your pull request titles.

### Building and testing

You need JDK 9 or newer (CI uses 25) and Maven; IntelliJ's bundled Maven works. `mvn verify` writes
`target/prometheus-<version>-dawn.jar`, with jsonproxy and verity-api inside, renamed under
`ing.prometheusreengineer.minecraft.dawn.shadow`. The code is plain Java 8, and the build checks it, so one jar runs
in every game Dawn ships, from Forge 1.8.9 (Java 8) to the newest Fabric and NeoForge.

`mvn verify` also runs the unit tests (JUnit 5, `src/test/java`), with `PROMETHEUS_FOLDER` and the working
directory under `target/`, so they never touch a real Prometheus folder. The rules run over a session in order, as their
state is static; `FeatherMapping` and `CosmeticPinner` run on a jar built at test time from classes shaped like Dawn's
client (`patch/fixture`), end to end, through Dawn Loader's mod folder. Coverage goes to `target/site/jacoco`.

On every pull request, CI also starts the patch in game on every Minecraft version Dawn ships, on Linux and Windows,
replaying a signed-in session, plus one game against Dawn's real server, so no account is involved and pull requests
from forks run it too. The
Tests, Games and Coverage checks on the pull request show the results, and the Coverage check marks the lines your
change added that nothing ran.

### Running it in game

1. Install the [Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft/releases/latest) in
   the `mods` folder of a game that runs Dawn: a Feather instance, or another launcher's instance with Dawn Loader
   standalone.
2. Add this JVM argument to that game, so the loader takes your build instead of downloading the released patch:
   ```
   -Dprometheus.patch.minecraft-dawn.path=<this repo>/target/prometheus-<version>-dawn.jar
   ```
   Add `-Dprometheus.debug=true` for debug lines too.
3. Start the game. The patch logs to `logs/dawn.log` in the Prometheus folder (`%APPDATA%\.minecraft\prometheus` on
   Windows, `~/Library/Application Support/prometheus` on macOS, `~/.local/share/prometheus` on Linux), and keeps its
   settings and saves in `dawn/` next to it.

Remove the argument afterwards, or the loader keeps loading that jar.

### Rules

- New code targets Java 8 (no `var`, `List.of`, records, ...).
- List new proxy rules in `PrometheusDawnRules`, and make each match only the requests it changes.
- Find Dawn's renamed classes by their structure, as `FeatherMapping` does, never by their names.
- New code has unit tests.

### Releasing

Write the release notes in `.github/release-notes/v<version>.md` (in [the pattern every release follows](https://github.com/prometheusreengineering/.github/blob/main/RELEASE_NOTES.md)), bump the version in `pom.xml` (`<version>-dawn`),
commit, then push a tag like `v2.1.0`. The release workflow builds and tests that version (the tag sets it) and creates
the GitHub release with the jar and those notes (GitHub's generated ones if the file is missing). The loader takes the
first `.jar` of the latest release, so a release has exactly that one jar.

### AI

The use of AI-generated code is allowed so long as
 - It is used alongside human-generated code (fully vibe-coded PRs are not allowed)
 - You are the one creating and discussing the PR. We do not want to talk to your agent.
 - You are able to explain the code your agent has written as if you wrote it.

## CI

The `Verity` workflow boots the patch with Dawn on every Minecraft version Dawn ships, headless on Linux and Windows,
with [Verity](https://github.com/prometheusreengineering/verity). Dawn has no public version list, so
`.github/scripts/dawn_targets.py plan` asks for each Minecraft release's Dawn manifest: a version Dawn adds is tested
from the next run on. Fabric versions get
[Dawn Loader standalone](https://cdn.dawn.gg/files/standalone/libraries/dawn-standalone.jar) and Fabric API. Forge and
NeoForge versions get Dawn's client as its launcher installs it, from the manifest (`dawn_targets.py fetch`): its mods
in the mods folder; its libraries, natives, library versions (Forge) and LWJGL agent (NeoForge) through
`.github/classpath-agent`; and on Forge the Mixin setup the launcher passes on its command line, from a jar in the mods
folder. Every game is signed in to a recording of the test account (`.github/scripts/replay_start.sh`), and
`verity/VerityChecks` checks that the launcher link is off (the games start with `dawn.ipc.enabled=true`, as the
launcher's do), the proxy takes Dawn's requests and unlocks the catalog, and the pinner finds Dawn's cosmetics map in the
client Dawn Loader downloaded (it fails when a Dawn update moves it); then `verity/SignedInChecks` equips, pins and
unequips through the wardrobe's own request. One more game (`live`, 1.21.11 Fabric on Linux) runs without a Dawn login
against Dawn's real server, with `VerityChecks` only, so a change to Dawn's API shows the same day. It runs daily too,
since Dawn Loader always downloads Dawn's newest client.

To run it locally, put the loader's stage 0 jar, core and `patches.json` in `loader/` and Dawn Loader in `deps/`, then
`.github/scripts/verity_profile.sh` and `verity run verity.json` (don't commit the rewritten `verity.json`). That runs
`verity.json`'s few Fabric versions; for all of them, first build `.github/classpath-agent` into
`deps/dawn/classpath-agent.jar` and run `dawn_targets.py plan` and `fetch`, as the workflow does.

In CI the unit tests also run on Windows, and every game runs with the JaCoCo agent:
`verity_profile.sh` adds it when `jacoco/` exists, keeping the classes as each game ran them (the game's class loaders
change their bytecode), and `verity/Coverage` writes its data before Verity stops the game. The `coverage` job merges
everything by source line (`.github/scripts/coverage_report.py`, `game_coverage.py`). `pr-report.yml` (on
`workflow_run`, so it only runs from `master`) posts the Tests, Games and Coverage check runs on the commit, with no
pull request comments; a failing scheduled run keeps a "Daily Verity run failing" issue open, and `master` runs push
the unit tests, Verity and coverage badges to the orphan `badges` branch. A new push to a pull request cancels its run
in progress; a push to `master` whose code a successful run already tested, usually a merge, skips every job, while
schedules and manual runs always run, so the badges refresh with the scheduled run, not a merge. The JaCoCo jars are cached by version, since
Maven Central sometimes answers CI's downloads with 404 or 429. The games start with the Prometheus loader's latest
release, as players do; a manual run's `loader_ref` input builds it from a prometheus-minecraft branch instead. Those
scripts, `pr-report.yml` and the workflows' `on:` and `duplicates` block are shared with minecraft-lunar,
minecraft-essential, minecraft-polyplus and prometheus-minecraft, and all but `game_coverage.py` with minecraft-lib and jsonproxy (no games), while verity has `game_coverage.py` too (for its sample mod's verity-api): change them in all of them. assetviewer has `coverage_report.py`, `pr_report.py` and `pr-report.yml` too (not the `on:` block: it's a web app with its own CI).
