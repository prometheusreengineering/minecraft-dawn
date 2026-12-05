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


## Development

`./gradlew build` writes `build/libs/prometheus-dawn-<version>.jar`, with jsonproxy, Kotlin and kotlinx.serialization
inside, renamed under `ing.prometheusreengineer.minecraft.dawn.shadow`. To run it, put the loader's stage 0 jar in a Feather
instance's `mods` and start the game with `-Dprometheus.patch.minecraft-dawn.path=<that jar>`.

The `Verity` workflow boots the patch with [Dawn Loader standalone](https://cdn.dawn.gg/files/standalone/libraries/dawn-standalone.jar)
and Fabric API on a few Minecraft versions, headless on Linux and Windows, with
[Verity](https://github.com/prometheusreengineering/verity). Its offline account has no Dawn login, so
`verity/VerityChecks` checks what Dawn does anonymously: the proxy takes its requests and unlocks the catalog, and the
pinner finds Dawn's cosmetics map in the client Dawn Loader downloaded (it fails when a Dawn update moves it). It runs
daily too, since Dawn Loader always downloads Dawn's newest client. To run it locally, put the loader's stage 0 jar,
core and `patches.json` in `loader/` and Dawn Loader in `deps/`, then `.github/scripts/verity_profile.sh` and
`verity run verity.json` (don't commit the rewritten `verity.json`).

Install `ktfmt` via your package manager of choice

Enable hooks for the formatter
```sh
git config core.hooksPath .githooks
```

## License

GPLv3 © Prometheus Reengineering