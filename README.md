# minecraft-dawn

A [Prometheus](https://github.com/prometheusreengineering/prometheus-minecraft) patch for Dawn that unlocks every
cosmetic in its catalog, in your game.

[![Download Count](https://img.shields.io/github/downloads/prometheusreengineering/minecraft-dawn/total?style=for-the-badge)](https://github.com/prometheusreengineering/minecraft-dawn/releases/)
[![Discord](https://img.shields.io/discord/1197794960985043034?style=for-the-badge&label=Discord&color=rgb(88%2C%20101%2C%20242)%20)](https://discord.gg/BFDWmPfmXg)
[![Unit tests](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fprometheusreengineering%2Fminecraft-dawn%2Fbadges%2Funit-tests.json&style=for-the-badge)](https://github.com/prometheusreengineering/minecraft-dawn/actions/workflows/verity.yml)
[![Verity](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fprometheusreengineering%2Fminecraft-dawn%2Fbadges%2Fgames.json&style=for-the-badge)](https://github.com/prometheusreengineering/minecraft-dawn/actions/workflows/verity.yml)
[![Coverage](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fprometheusreengineering%2Fminecraft-dawn%2Fbadges%2Fcoverage.json&style=for-the-badge)](https://github.com/prometheusreengineering/minecraft-dawn/actions/workflows/verity.yml)

## Compatibility

| Loader   | Versions          |
|:---------|-------------------|
| Forge    | 1.8.9, 1.12.2     |
| Fabric   | 1.17+             |
| NeoForge | 1.21+             |

That's every version Dawn ships, with Feather or with Dawn Loader standalone in another launcher.

> [!IMPORTANT]
> This repo's releases aren't for you to download: they're for the
> [Prometheus loader](https://github.com/prometheusreengineering/prometheus-minecraft/releases/latest), which installs
> them for you.

## Features

- **Every cosmetic unlocked**: Dawn's wardrobe shows its whole catalog as yours, so you can equip anything in it.
- **What you equip is kept** on this computer and comes back after a restart.
- **You see it in game**: your cosmetics render on your player, not just in the wardrobe.
- **Works from Dawn's launcher too**: the wardrobe opens in game instead of in the launcher (see
  [Dawn's launcher](#dawns-launcher)).
- **Checked on every Dawn version**: every version Dawn ships is started in game every day, signed out and signed in.

> [!NOTE]
> Everything is unlocked in your game only. Dawn's servers never see what you equip with Prometheus, so other players
> don't either.

## Files

Prometheus keeps its files in one folder, shared by every instance and launcher:

| OS      | Folder                                                       |
|:--------|--------------------------------------------------------------|
| Windows | `%APPDATA%\.minecraft\prometheus`, also with Feather and others |
| macOS   | `~/Library/Application Support/prometheus`                   |
| Linux   | `~/.local/share/prometheus`, or under `$XDG_DATA_HOME`        |

To use another folder, set the `PROMETHEUS_FOLDER` environment variable. Inside it:

| File                  | What it holds                                                                 |
|:----------------------|-------------------------------------------------------------------------------|
| `dawn/config.json`    | Settings, written with the defaults on first start (below).                   |
| `dawn/equipped.json`  | What you equip, kept on this computer.                                         |
| `dawn/captures/`      | Every answer Dawn's servers sent, if you want to look inside.                  |
| `dawn/mappings.json`  | Where Prometheus found Dawn's cosmetics in its code, so the next start is quicker. |
| `logs/dawn.log`       | What Prometheus did, and anything that went wrong. Attach it to bug reports.   |

Any setting can also be given as `-Dprometheus.dawn.<name>=<value>` or `PROMETHEUS_DAWN_<NAME>`. Older versions kept
these files in the instance's `prometheus/dawn`; they're moved over once.

## Dawn's launcher

Started from Dawn's launcher, the game would hand the wardrobe to the launcher, whose wardrobe talks to Dawn's servers
and not this patch. So the patch turns the game's link to the launcher off (`dawn.ipc.enabled`), and the game runs as it
does with Dawn Loader standalone: the wardrobe, store, chat and profiles open in game, and the launcher doesn't see what
the game does. `-Dprometheus.dawn.launcherIpc=true` keeps the link, without the patched wardrobe.

## Disclaimer

This project is intended for educational purposes only. We are not responsible for any damage caused by this project.

Prometheus is not affiliated with or endorsed by Dawn, Feather or their developers. Dawn and its cosmetics belong to
their owners. Using Prometheus may go against Dawn's terms of service: you use it at your own risk, including to your
Dawn account.

## License

AGPL-3.0-or-later © Prometheus Reengineering
