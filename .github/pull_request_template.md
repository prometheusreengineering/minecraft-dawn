<!-- Title: Conventional Commits, e.g. `feat: unlock emotes` or `fix: keep pinned cosmetics after a restart`. -->

## What and why

<!-- What this changes, and the problem it solves. Link the issue: "Fixes #123". -->

## How it was tested

<!-- `mvn verify` runs the unit tests. Say what you checked in game, on which Minecraft version, loader and
launcher, and whether you were signed in to Dawn. CI starts every version Dawn ships through Verity, signed in to a
recording, plus one game against Dawn's real server. -->

## Checklist

- [ ] `mvn verify` passes.
- [ ] New code has unit tests (the Coverage check marks the lines no test or game reached).
- [ ] New code targets Java 8 (no `var`, `List.of`, records, ...): one jar runs from Forge 1.8.9 to the newest Fabric.
- [ ] New proxy rules are registered in `PrometheusDawnRules` and match only the requests they change.
- [ ] Dawn's renamed classes are found by their structure (as `FeatherMapping` does), never by their names, which
      change with every Dawn build.
- [ ] I followed the [AI policy](https://github.com/prometheusreengineering/minecraft-dawn/blob/master/CONTRIBUTING.md#ai): I wrote or understand every line, and I'm the one discussing
      this PR.
