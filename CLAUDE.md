# CLAUDE.md

Prometheus patch for Dawn (Feather's client, also run standalone through Dawn Loader). It unlocks every cosmetic in Dawn's catalog client-side, keeps what the player equips on disk and makes it render on the local player. It doesn't change Dawn's code: it puts a local HTTP proxy in front of Dawn's API and holds one entry of Dawn's cosmetics map. Read [CONTRIBUTING.md](CONTRIBUTING.md) for the design, running it in game, CI, commit style (Conventional Commits) and the project's AI policy.

## Layout

- Everything is under `ing.prometheusreengineer.minecraft.dawn`. The default branch is `master`, not `main`.
- **No entry points or mod metadata.** The [Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft)'s core adds the jar to the game's class path and calls `PrometheusDawn` (a `PrometheusPatch` from minecraft-lib, declared in `META-INF/services`). On Fabric that's stage 0's language adapter time, before any mod's entrypoint, which the patch needs: Dawn reads `DAWN_API_URL` once, when it starts. The patch has no mixins. The manifest keeps `FMLModType: GAMELIBRARY` (FML 11+ refuses the jar without it) and `Automatic-Module-Name: prometheus.dawn` (ModLauncher 9+'s GAME layer).
- `PrometheusDawn.init`:
  1. sets `DawnFolder` from the loader's folder;
  2. moves an old `prometheus/dawn` (relative to the working directory) over once, without overwriting, renamed `dawn.migrated`;
  3. starts the proxy (`jsonproxy`) on `port` (default 8099), or any free port when that one's taken;
  4. sets `DAWN_API_URL` to it with minecraft-lib's `Env.setenv`;
  5. turns off the launcher link (below);
  6. starts `CosmeticPinner`;
  7. starts `VerityChecks` (a no-op outside Verity).

  Any step that fails logs why and leaves Dawn talking to its own servers. It never crashes the game.
- Files are under `<prometheus folder>/dawn/` (`DawnFolder`): `config.json` (`PrometheusDawnConfig`, written with the defaults on first start; each key can be overridden by `-Dprometheus.dawn.<name>` / `PROMETHEUS_DAWN_<NAME>`, and `enabled` only that way), `equipped.json` (`PutEquippedCosmetics`), `captures/` (every GET, by `DumpAllGets`) and `mappings.json` (`FeatherMapping`'s cache). Never resolve our own files against the working directory. The README's Files section lists them for players: keep it in step.
- jsonproxy and verity-api are shaded and renamed under `ing.prometheusreengineer.minecraft.dawn.shadow`: the loader adds the jar as it is and loads no nested jars. minecraft-lib is `compileOnly`, since the core puts its copy on the class path.

## How unlocking works (non-obvious)

- **The proxy** (`rules/`, in the order `PrometheusDawnRules` lists them) rewrites Dawn's REST answers:
  - `GetAvailableCosmetics` records the catalog. `GetOwnedCosmetics` answers owned cosmetics with the whole catalog, waiting up to 14 s for it, since Dawn asks for both at once.
  - `GetProfile` records the user id, which the owned and equipped answers carry.
  - `PutEquippedCosmetics` saves the wardrobe's loadout to `equipped.json` and never sends it on: Dawn's servers refuse cosmetics the account doesn't own. Each request carries the whole loadout, so an unequip is a loadout without that slot.
  - `GetEquippedCosmetics` answers with the saved loadout, or passes Dawn's answer through when none was ever saved.

  Rules keep static state, so their tests run as one session, in order. A new rule goes in `PrometheusDawnRules` and matches only the requests it changes.
- **The pinner.** The wardrobe is a web UI on that REST API, but the renderer reads a `Map<UUID, List<Cosmetic>>` in Dawn's cosmetics handler, which the `players.tracked` channel of Dawn's websocket (hardcoded, not through `DAWN_API_URL`) overwrites with what the servers know: nothing equipped. `CosmeticPinner` swaps that map for a `PinnedMap`, which holds the local player's entry at the saved loadout. Guarding the map, not polling it, leaves no frame where the renderer sees it cleared.
- **Dawn's launcher.** Started from Dawn's launcher (`dawn.ipc.enabled=true`), the game hands the wardrobe to the launcher, whose wardrobe talks to Dawn's servers, not the proxy. `PrometheusDawn.unlinkLauncher` sets it to `false` before Dawn reads it, so the game runs as with Dawn Loader standalone. `launcherIpc=true` keeps the link, without the patched wardrobe.

## Dawn's renamed classes

- Dawn renames its classes in every build, and once moved them to another package. **Never name a Dawn class, field or method.** `FeatherMapping` finds the handler by what survives in the constant pool: generic signatures, descriptors and string literals. It scans the jar without loading any class, and refuses an ambiguous match instead of guessing.
- Dawn's client jar is the one holding `.../feather/FeatherMod.class` (`CosmeticPinner.featherJar`): asked of the class loader as a resource, then the class path, then Dawn Loader's `dawn-loader/mod`. Other libraries have classes called `FeatherMod` too.
- `mappings.json` is keyed by the jar's SHA-1 and re-verified before use: a stale mapping that resolves to a real but wrong field is worse than a new scan.
- Check a structural change against a real client: Dawn Loader downloads it to `dawn-loader/mod`, and Feather keeps one per version. Tests use `patch/fixture`, classes shaped like Dawn's, jarred at test time by `FixtureJar`. When Dawn changes shape, update the fixture with it.

## Logging

minecraft-lib's `Log`, never `java.util.logging`, following the lib's rules (format, levels, wording, exceptions; its CLAUDE.md). Every line goes to `<prometheus folder>/logs/dawn.log`. Topics: `dawn` (`PrometheusDawn`, the config), `proxy`, `rules`, `pinner` and `mapping`. Each request a rule changes is one INFO line saying what it did; captures are DEBUG. Request targets are logged through jsonproxy's `Redact`, never raw.

## Building / checking

- `mvn verify` (JDK 9 or newer; CI uses 25; IntelliJ bundles Maven at `C:/Program Files/JetBrains/IntelliJ IDEA 2025.3/plugins/maven-plugin/lib/maven3/bin/mvn`) compiles with `--release 8`, since Dawn's Forge 1.8.9 and 1.12.2 builds run Java 8: `var`, `List.of`, records and so on fail the build. Output: `target/prometheus-<version>-dawn.jar`, the shaded jar (maven-shade-plugin) and the release asset (the loader takes a release's first `.jar`). Ignore `original-*.jar`. The version and the dependency versions are in `pom.xml`.
- Unit tests (JUnit 5, `src/test/java`) run in every build, with `PROMETHEUS_FOLDER` at `target/test-prometheus` and the working directory at `target/test-work` (emptied first), because the patch also reads relative paths (`dawn-loader/mod`, the old `prometheus/dawn`). Coverage goes to `target/site/jacoco`.
- CI (`.github/workflows/verity.yml`, explained in CONTRIBUTING's CI section) starts the patch on every version Dawn ships, on Linux and Windows, signed in, as minecraft-essential's games replay Essential's:
  - **Every version, signed in:** the `verity` jobs play back a recording of the test account (minecraft-dawn-data's `snapshot` branch, sanitized, no token). `verity/VerityChecks` checks the launcher link is off, the catalog came through the proxy unlocked and the pinner found the map, and that a pinned entry survives Dawn's own `put`, `remove` and `clear` on it (`patch/PinCheck`, on a key no player has, then restored). `FileChecks` reads config.json variants from a scratch folder (every setting changed, unreadable, missing), keeps the launcher link with `launcherIpc`, and checks the old `prometheus/dawn` folder moved at launch: verity.json copies `.github/verity/old-dawn` into every game and sets `prometheus.verity.oldFolder`. Then `verity/SignedInChecks` checks the wardrobe: profile, owned cosmetics, equip, pin, unequip. Each job starts its own dawn-replay, which answers Dawn Loader's manifest for every version that dawn_targets.py plan downloaded (`--manifests`), since the recording only has its own version's; replay-agent redirects `api.dawn.gg` on Java 8 and later. `replay_start.sh` makes `verity-replay.json` from `verity.json`.
  - **One live game:** the `live` job runs `LIVE_TARGET` (1.21.11 Fabric, the version minecraft-dawn-data records) on Linux with an offline account and no Dawn login, against Dawn's real server, so a change to Dawn's API fails the same day rather than when it's next recorded. Only `VerityChecks` runs there; it shows as `<target> live`.

  No account or secret is involved, so pull requests from forks run it too. It runs daily as well, because Dawn Loader always downloads Dawn's newest client.
- Coverage merges the unit tests on both OSes with every game, by source line. `verity/Coverage` dumps the JaCoCo agent's data before Verity kills the game. `pr-report.yml` posts the check runs and one embed per run to Discord's CI channel (`pr_report.py discord`, with the org secret `DISCORD_CI_WEBHOOK`; nothing without it). `coverage_report.py`, `game_coverage.py`, `pr_report.py`, `pr-report.yml` and the workflows' `on:`/`duplicates` block are shared with minecraft-lunar, minecraft-essential, minecraft-polyplus and prometheus-minecraft, and all but `game_coverage.py` with minecraft-lib and jsonproxy (no games), while verity has `game_coverage.py` too (for its sample mod's verity-api): change them in all of them. assetviewer has `coverage_report.py`, `pr_report.py` and `pr-report.yml` too (not the `on:` block: it's a web app with its own CI).
- In-game testing with a real Dawn account is done by the user; report what was and wasn't verified.
