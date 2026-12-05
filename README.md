# minecraft-dawn

The Prometheus' patch for Dawn Client.

This is done entirely via rewritting HTTP requests

(dxxxxy add your readme)

## Installing

Install the [Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft/releases/latest) in
your `mods` folder. It downloads this patch (and keeps it up to date) when Feather is installed, and starts it before
any mod's entrypoint. The jar on this repo's releases is what the loader downloads; it doesn't load by itself.

Settings are in `<prometheus folder>/dawn/config.json` (`%APPDATA%/.minecraft/prometheus` on Windows), or as
`-Dprometheus.dawn.<name>=<value>` / `PROMETHEUS_DAWN_<NAME>`. Older versions kept them in the instance's
`prometheus/dawn`; they're moved over once.


## Development

`./gradlew build` writes `build/libs/prometheus-dawn-<version>.jar`, with jsonproxy, Kotlin and kotlinx.serialization
inside, renamed under `ing.prometheusreengineer.minecraft.dawn.shadow`. To run it, put the loader's stage 0 jar in a Feather
instance's `mods` and start the game with `-Dprometheus.patch.minecraft-dawn.path=<that jar>`.

Install `ktfmt` via your package manager of choice

Enable hooks for the formatter
```sh
git config core.hooksPath .githooks
```

## License

GPLv3 © Prometheus Reengineering