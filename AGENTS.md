# Notes for coding agents

Parchment Atlas is a **client-side** Minecraft map mod: a hand-drawn atlas of the biomes you've explored, kept in a
book. It supports Minecraft **26.2 and 26.3** on **Fabric and NeoForge** from one source tree.

Read these before changing anything:

- [CONTRIBUTING.md](CONTRIBUTING.md): building, tests, how the code is organized, save files, releasing.
- [docs/ui-ux.md](docs/ui-ux.md): how every screen, HUD element and setting should look and behave. Any change a
  player can see or touch has to follow it.
- [docs/resource-packs.md](docs/resource-packs.md): the resource pack format, if you touch tiles, biome files or
  marker icons.

## Layout

| Folder | What's in it |
|---|---|
| `common/` | all shared code, assets, lang files and tests. Uses only Minecraft, never Fabric or NeoForge. |
| `fabric/`, `neoforge/` | each loader's entry point, metadata and the `Platform` implementation |
| `versions/<mc>.properties` | Minecraft, Fabric API and NeoForge versions per supported game version |
| `docs/` | player and contributor documentation |

Code is in `common/src/main/java/io/github/mylesgit/parchmentatlas/` (`data`, `tiles`, `render`, `gui`, `marker`).
Tests are in `common/src/test/java`, run by the Fabric build.

## Build and test

```sh
./gradlew build                # both loaders for 26.2, runs the tests
./gradlew build -Pmc=26.3      # both loaders for 26.3
./gradlew :fabric:test         # tests only
```

The build needs JDK 25 and network access to the Fabric and NeoForge mavens. If you can't run it, say so plainly
and leave the compile check to CI on the pull request. Never report a build or test as passing when it didn't run.
Rendering, screens and chunk scanning need the game; they can only be checked with `runClient`.

## Rules that are easy to break

- **No loader APIs in `common/`.** Anything that differs per loader goes through `Platform`.
- **Keys:** name them through `InputConstants` (`KEY_M`, `MOUSE_BUTTON_RIGHT`...), never GLFW, and compare with `if`,
  not `switch`. 26.3 moved input from GLFW to SDL, so key codes differ between the two jars.
- **Text:** every player-facing string goes in `common/src/main/resources/assets/parchment_atlas/lang/en_us.json`,
  in American English. Hints that mention a key show the key bound now (`AtlasScreen.boundKeyName`), never a key
  name written into the text.
- **Colors:** use the `Theme` colors so both papers (Parchment and Night) and the game's High Contrast setting
  work. A new text color or surface needs a contrast check in `ThemeTest` (4.5:1 for text, 3:1 for outlines and
  icons, in both themes). Don't lower a target to make a test pass.
- **Save files:** when a file's layout changes, bump its format version and keep reading the old one. Never
  overwrite a file the mod couldn't read; it is renamed to `.unreadable`. See *Save files* in CONTRIBUTING.md.
- **Settings:** a new setting goes in `AtlasConfig`, gets a tooltip, grays out with a reason when it doesn't apply,
  and is added to its tab's list in `ConfigScreen.TAB_FIELDS` so *Reset This Tab* covers it.
- **Keyboard reach:** every new action must work from the keyboard (and so from a controller through Controlify)
  and be listed in the atlas's "?" shortcuts overlay.
- **Fragile vanilla calls:** methods that aren't public or might be renamed are read by reflection with a fallback
  and one log line (see `VanillaOptions`, `WorldIdentity`, `OpenInSystem`). Check Minecraft names against the
  26.2 and 26.3 sources rather than from memory, and add any call you couldn't confirm to the list at the end of
  CONTRIBUTING.md.
- **Art:** new textures are CC BY-NC-SA 4.0 and credited in `CREDITS.md`. Marker icons must look like Minecraft's
  own sprites and come in at most a default and a `_colored` style (see docs/ui-ux.md).
- **Threads:** region painting runs on a background thread. Code there must not touch Minecraft's client state;
  copy what it needs on the main thread first (as `TileGrid` does).

## Out of scope by design

Don't add these, even if they seem like obvious features: structure detection or structure auto-markers, entity
radar, cave or underground mode, revealing terrain the player hasn't loaded, anything that needs a server-side
install. docs/ui-ux.md lists the reasons and the other things that were tried and left out.

## Code style

- Tabs for indentation, as in the existing code.
- Javadoc on classes and non-obvious members, in plain English, saying what something is for and why it works the
  way it does. Comments describe the code as it is, not its history.
- `org.jspecify.annotations.Nullable` for anything that can be null.
- Keep pure logic (pixel work, matching, file formats) free of Minecraft client classes so it can be unit tested,
  and add a test for it.

## Commits and pull requests

- One change per pull request. Fill in `.github/pull_request_template.md`, including before and after screenshots
  for anything visible in game.
- Add a line under **Unreleased** in `CHANGELOG.md` for anything players will notice, and update the README or
  docs to match.
- Commit messages and pull request text say what changed for players and why.
- **Disclose that an agent wrote the work.** Every commit and pull request you write must state that it was
  written by an AI agent, not a human, and name the agent and model with their versions. End each commit message
  with a trailer, and put the same line at the top of each pull request description:

  ```
  Written-by-agent: <agent name and version>, <model name and version>
  ```

  For example `Written-by-agent: ExampleAgent 1.4.0, ExampleModel 3 (example-model-3)`. Use your real versions;
  if you can't find one, write "version unknown" rather than guessing.
- Don't push, open, or edit a pull request, and don't bump `mod_version` or tag a release, unless the maintainer
  asked for that specific step.
