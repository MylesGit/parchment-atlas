<!-- Thanks for contributing to Parchment Atlas! Delete any section or checklist line that doesn't apply. -->

## What this changes

<!-- What does this pull request do, and why? -->

Closes #<!-- issue number, if there is one -->

## Screenshots

<!-- For anything visible in game: before and after. -->

## Testing

- [ ] `./gradlew build` passes for **26.2**, both loaders (the tests run as part of it)
- [ ] `./gradlew build -Pmc=26.3` passes for **26.3**, both loaders
- [ ] Tried in game with `./gradlew :fabric:runClient` or `:neoforge:runClient`: <!-- what you checked -->

## Checklist

- [ ] One change per pull request (unrelated fixes go in their own)
- [ ] Shared code in `common/` uses only Minecraft, never Fabric or NeoForge (anything loader-specific goes through `Platform`)
- [ ] Player-facing text is in `lang/en_us.json`, not written in the code, and uses American English
- [ ] Keys use `InputConstants`, never GLFW codes, and are compared with `if`, not `switch`
- [ ] Screen changes follow [docs/ui-ux.md](https://github.com/MylesGit/parchment-atlas/blob/main/docs/ui-ux.md)
- [ ] Screen changes work in both themes (Parchment and Night), on a small window (GUI scale 4 at 720p), and from the keyboard
- [ ] Save file changes bump that file's version and still read the old format (see *Save files* in [CONTRIBUTING.md](https://github.com/MylesGit/parchment-atlas/blob/main/CONTRIBUTING.md))
- [ ] New or changed art is licensed CC BY-NC-SA 4.0 and credited in `CREDITS.md`
- [ ] README or docs updated if players will notice the change
- [ ] A line under **Unreleased** in `CHANGELOG.md` if players will notice the change
