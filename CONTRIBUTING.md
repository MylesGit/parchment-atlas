# Working on Parchment Atlas

## Building

**JDK 25.** Fabric builds use the same toolchain as Fabric's official example mod (Loom 1.19-SNAPSHOT, Fabric Loader
0.20.1); NeoForge builds use ModDevGradle (version in `gradle.properties`).

The mod supports **Minecraft 26.2, 26.3 and 26.4** on **Fabric and NeoForge** from one source tree, with a separate jar for
each version and loader. Pick the version with `-Pmc` (the default, 26.2, is set in `gradle.properties`) and the
loader with the task's prefix:

```sh
./gradlew build                          # both loaders for 26.2 (and runs the tests)
./gradlew :fabric:build -Pmc=26.3        # Fabric for 26.3: fabric/build/libs/parchment-atlas-fabric-<version>+26.3.jar
./gradlew :neoforge:build -Pmc=26.3      # NeoForge for 26.3: neoforge/build/libs/parchment-atlas-neoforge-<version>+26.3.jar
./gradlew :fabric:test                   # just the tests; report in fabric/build/reports/tests/test/index.html
./gradlew :fabric:runClient -Pmc=26.3    # a development client with the mod loaded (or :neoforge:runClient)
```

The code is in three folders:

| Folder | What's in it |
|---|---|
| `common/` | everything shared: all the code below, the assets and the tests. It must not use either loader's API. |
| `fabric/` | the Fabric entry point (`ParchmentAtlasFabric`), `fabric.mod.json`, Mod Menu integration |
| `neoforge/` | the NeoForge entry point (`ParchmentAtlasNeoForge`, which also adds the settings screen to the mod list), `neoforge.mods.toml` |

Both loader builds compile `common/` into their jar (`gradle/shared.gradle`), so building both checks that the shared
code only uses Minecraft. The few things that work differently per loader (the config and game folders, the key a
key mapping is bound to) go through the `Platform` interface, implemented once per loader and found through its
`META-INF/services` file. Events are forwarded by each entry point to `ParchmentAtlas`'s `on...` methods.

Each version's Minecraft, Fabric API and NeoForge numbers live in `versions/<mc>.properties`, along with the NeoForge
range the jar accepts (`neoforge_range`: any build for that Minecraft version, not just the one it was built against); `fabric.mod.json` and
`neoforge.mods.toml` get the matching Minecraft dependency at build time. A jar has to be built against its own version: some values, like key
codes, are copied into the jar when it's compiled, and they differ between versions (26.3 switched from GLFW to
SDL for input). So name keys through `InputConstants` (`KEY_LEFT`, `MOUSE_BUTTON_RIGHT`...), never GLFW, and
compare them with `if`, not `switch`, since they may not be compile-time constants.

**Code that differs between versions** is in the `version` package, which has a folder per group of versions instead of
being in `common/src/main`: `common/src/mc-26.2/java` (26.2 and 26.3) and `common/src/mc-26.4/java` (26.4 and 26.4.1).
`source_set` in the version's properties file picks the folder. Both folders have the same classes with the same methods,
so the rest of the code doesn't know which one it got. NeoForge's own differences are in `neoforge/src/mc-*` the same
way. A class that has to differ within a group goes in `common/src/only-<mc>/java`. Keep these classes small: a class belongs there only for a call that can't be written the same way for every version.

`game_versions` lists the Minecraft versions the jar is published for, as one jar can cover several (26.4 and 26.4.1).

**Adding a version:** add `versions/<mc>.properties` (take the Fabric numbers from that version's
`fabric-example-mod` branch and the NeoForge one from maven.neoforged.net), add it to the matrices in
`.github/workflows/build.yml`, `publish.yml` and `boot.yml`, and build. Point `source_set` at the newest folder that compiles, or start a new one.

GitHub Actions (`.github/workflows/build.yml`) builds every supported version and loader on each push and pull
request, runs the tests, checks each jar's contents and attaches the jars to the run. **Boot test**
(`.github/workflows/boot.yml`, run by hand from the Actions tab) starts the real game with each jar and checks the
mod loads: worth running before a release or after updating Minecraft, Fabric API or NeoForge. If it fails with "permission denied" on `gradlew`, mark the file executable in git:
`git update-index --chmod=+x gradlew`.

## Tests

Unit tests live in `common/src/test/java` and run in the Fabric build on JUnit 5 through `fabric-loader-junit`, so Minecraft classes such as
`Identifier` load as they do in game. They cover the logic that doesn't need a running game:

| Test | Covers |
|---|---|
| `BiomeLookalikeTest` | how modded biomes pick the vanilla biome they're drawn like |
| `SurfaceColorsTest` | measured biome colors: when they're trusted, repaints, saving |
| `DimensionAtlasTest` | the map file format, and following a map's changes |
| `WorldIdentityTest` | per-world folder names |
| `WorldMatcherTest`, `WorldAtlasesTest` | finding a world's atlas again under a new address, port, seed, spawn point or save folder; World Atlases' list, Use and Merge bookkeeping |
| `SheetMasksTest` | reading outlines from tile art (shores, ponds, beaches, rocks): every edge of every coast has one |
| `TilingRulesTest` | the bundled tiling rules: only seas and rivers are drawn with water art |
| `BiomeColorsTest` | the colored map: shorelines, blending, the map edge, ink contrast on every biome |
| `PastEdgeTest` | outlines running on past the last explored tiles, up to the torn edge |
| `RegionArtTest` | a whole region painted in each map style, in the order the atlas, minimap and export share; coasts up to the torn edge |
| `RegionImagesTest` | which map regions are painted again when chunks, colors or the map style change, also with two maps of one dimension |
| `TornEdgeTest`, `BitPlaneTest` | the torn edge: only near the explored border, the same from region to region; and the packed pixel shapes it's made with |
| `ThemeTest` | the binder shading laid over the colored map |
| `MarkerLookTest`, `TrailsTest` | how a marker looks (to-do dimming and checkbox) and which trail lines a map shows and how strongly, shared by the atlas, minimap and export; finding the part of a long trail that's in view |
| `DeathWatcherTest` | death markers from the death location the game reports: an old death on opening gets none, *Latest death only* keeps one |
| `SettingsTest` | each setting's range, stepping, per-tab reset and the repair of a hand-edited config file |
| `SettingsLayoutTest` | the settings page: it fits every window, and only low ones lose the title or close up the rows |
| `MarkerJsonTest`, `MarkerShareTest` | the marker JSON layout that markers.json and shared marker files use; shared marker text and files round-tripping (heights kept, death markers left out, importing twice adds nothing) |
| `MarkerLayoutTest`, `LastLayoutTest` | which markers on the map group together, and what's at a spot: a marker, a stack of them or a group; the layout is only worked out again when something changed |
| `KeyboardAimTest` | the keyboard crosshair: stepping from marker to marker, settling on one, and what's under it in groups and stacks |
| `MarkerDraftTest` | what the marker editor saves: which coordinates can be read, pasted ones, the height a marker keeps or takes, and whether anything was changed |
| `LegendTest` | the marker editor's icon list: its sections and search, stepping through it, scrolling, and which icon is at a spot |
| `NoticeTest`, `NoticeBoardTest` | how long a notice at the bottom of the atlas shows, and which one shows when several came: an undo waits behind a plain notice and comes back |
| `TeleportTest` | the command *Teleport here* sends: `/tp` to a marker's height, onto the surface, or `/spreadplayers` in the Nether and End |
| `BorderPainterTest` | the minimap's borders: each meets the map without a gap at every size, looks different from the others, and its lettering stands out |
| `QuadsTest` | rectangles drawn as one piece keep their places, colors and order |
| `EarlyMapTest` | which map regions are painted before the atlas is opened: the view it opens on first, then the ones farther out |
| `MinimapTest`, `MinimapCanvasTest` | the minimap: every pixel of a round, square or turned one, the rim meeting the map, and which far markers sit on the rim and where |
| `MapTextTest` | the map's words and numbers: zoom labels, the scale bar, block counts, facing and direction arrows, edge tick steps, markers on the minimap rim |
| `MapCameraTest`, `MapViewTest` | panning and zooming the atlas (zoom about the cursor, zoom limits), and placing the world, its regions and chunks on the page |

`BiomeColorsTest` and `SheetMasksTest` paint with the mod's real tile art from `common/src/main/resources`, so changes to
the art are tested too. Rendering, screens and chunk scanning need the game; check those in `runClient`.

## Words and decisions

[GLOSSARY.md](GLOSSARY.md) lists what things in the atlas are called. Use its words in UI text, the docs and the
code, and add a term there when you name something new. [docs/adr/](docs/adr/) records decisions that aren't obvious
from the code, such as staying client-side only; read the one that covers what you're changing before going against it.

## How the code is organized

| Package | What's in it |
|---|---|
| `AtlasConfig`, `Settings` | the settings file, and the table of every setting the settings screen shows: its tab, the values it takes and what else changes with it. The settings screen, the setup guide, Reset and the repair of a hand-edited file all use the table, so a new setting is a field in `AtlasConfig`, a line in `Settings` and its row on the settings screen |
| `ParchmentAtlas` | the shared core the loader entry points call: keybind, events (chunk loads, joining and leaving worlds, deaths), autosave |
| `WorldVisit`, `AtlasSession` | your time in one world (who it is, the "Use that atlas?" question and its undo; a new one on every join), and the atlas open for it (map textures, where each map was left, the death watcher) |
| `Dimensions` | the vanilla dimensions' ids, to compare a dimension against instead of its id as text |
| `Platform` | what differs per loader (folders, bound keys); implemented in `fabric/` and `neoforge/` |
| `data` | what gets saved: `AtlasStorage` (per world), `DimensionAtlas` (explored chunks), `Marker`, `SurfaceColors` (measured biome colors), `Trails` (where you've walked), `BiomeFinder` (explored biomes split into areas, for the list's Biomes tab), `Markers` (a world's markers and every change to them, with undo and redo), `ChunkScanner` (biome, height and lava of a chunk), `WorldIdentity` (who the world is: address, seed, save folder), `WorldMatcher` and `WorldAtlases` (which atlas folder a world uses, and the World Atlases list), `WorldInfo` (each atlas folder's `world.json`) |
| `tiles` | the Antique Atlas tiling: tile sheets and their rules, the biome → tiles mapping, autotiling, and `BiomeLookalike` for modded biomes |
| `render` | the map image: `RegionArt` paints a region in the current map style (tiles, biome colors or night ink, torn edge) for the atlas, minimap and export alike, `RegionPainter` paints 16×16-tile regions, `MapTileCache` paints them in the background and uploads them, `RegionImages` knows which of them are out of date, `BiomeColors` does the colored style (`PaperInk` picks each biome's paper and ink color, `PixelOwners` with `SheetMasks` says which tile a pixel takes them from), `TornEdge` draws the torn edge (`BitPlane` holds the shapes it works with), `ArtColor` remembers what the styles need to know about each color of the art, `Pixels` turns painted pixels into the game's images, `BlockColorSampler` measures block colors, `MapExporter` writes PNGs |
| `gui` | the atlas screen and the pieces it's split into: `MapView` (where the world sits on the page this frame), `MapArt` (map tiles, portal overlay, biome shading, trails), `EarlyMap` (painting the map before the atlas is opened), `MapFurniture` (compass, edge ticks, scale bar), `MarkerLayout` (where markers and groups go each frame, and what's at a spot, for mouse and keys alike), `KeyboardAim` (the keyboard crosshair), `MarkerDraft` (a marker while the editor is writing it, and what it's saved as), `MarkerListPanel`, `ContextMenu`, `HelpOverlay`, `MatchPrompt` ("Use that atlas?"), `SetupGuide` (the first-open setup across the book's pages, with `SetupLayout` for where things go, `SetupPreviews` for its pictures and `SetupSamples` for where things go in them, drawn on the made-up country of `SampleMap`, and `SetupUse` for its last spread), `TrailStrokes` (where trails' dashes and arrowheads go), `Ruler`, `DimensionTabs`, `Bookmark`, `Notice` with `NoticeBoard` (which notice shows), `UpdateNotice` ("Parchment Atlas was updated") and `NoticeStrip` (drawing it). Also the minimap (`Minimap`, with `MinimapCanvas` for a round or see-through one's map, and `MinimapRim` for the border, the N and the coordinates plate, painted by `BorderPainter` with the measures and lettering colors of `BorderStyle`), the marker editor with its icon list (`Legend`, drawn by `LegendPanel`) and `DiscardPrompt` ("Discard changes?"), the settings screen (`ConfigScreen`, with `SettingsLayout` for how its page fits the window), `SettingText` (each setting's wording and when it applies, for the settings screen and the setup guide), `BoxButton` (a word in a hand-drawn box), `Ink` (writing and small shapes on the pages), `Quads` (many rectangles or parts of one texture drawn as one piece), book drawing, `Theme` (night theme, binder shading), `CoordinateQuery` (reading "x z" typed in search), `MarkerGroups` (which markers overlap on screen), and `PortalOverlay` (the 8:1 scale math for the portal planning overlay; the overlay keeps its own `MapTileCache` so toggling it never repaints the main map) |
| `marker` | marker icons |
| `compat` (in `fabric/`) | Mod Menu integration |

The map is drawn from cached region textures. A region's tiles are copied on the main thread (`TileGrid`, one `Ground`
per tile, which is quick), painted on a few background threads (`RegionPainter`, then `BiomeColors` for the colored
style; `BackgroundWork.PAINTERS`), and uploaded under a per-frame time budget. When chunks change, only the regions
touching them repaint. While no screen is open, `EarlyMap` has the regions the atlas would open on painted in advance,
one at a time. Code that paints runs for several regions at once, so anything it shares must be safe for that.

Before changing tile art or how the map is painted, read [docs/map-drawing.md](docs/map-drawing.md): the drawing
bugs the map has had, what caused them, and how to keep them from coming back.

## Save files

Each world's folder in `.minecraft/parchment_atlas/` holds:

| File | Format version |
|---|---|
| `map_<dimension>.dat` | `DimensionAtlas.FORMAT` |
| `markers.json` | `MarkerJson.FORMAT`, read and written by `MarkerJson`, which shared marker files use too (a marker's optional `"task"` is `"open"` or `"done"`; an optional `"note"` is a line of text; an optional `"y"` is the height it marks) |
| `colors_<dimension>.json` | `SurfaceColors.FORMAT` |
| `trails.json` | `Trails.FORMAT` (rebuilt empty if unreadable: trails are a convenience) |
| `world.json` | `WorldInfo.FORMAT`: the atlas's name and every address, seed and spawn point it was used under, so a world is found again under a new address; `"mergedInto"` names the atlas a world was switched to. Ignored if unreadable: the folder name still works |
| `dimensions.json` | `AtlasStorage.DIMENSIONS_FORMAT` (the dimensions that get a tab; map file names can't be read back into ids) |

When you change a file's layout, bump its version and teach the loader to read the previous one, so players keep
their maps. A file the mod can't read (damaged, or from a newer version) is renamed to `<name>.unreadable` rather
than overwritten. Colors are the exception: they can be measured again, so an old color file is simply dropped. `dimensions.json`
is also rebuilt if unreadable, from the vanilla map files and the dimensions in `markers.json`.

## Mod Menu

Mod Menu (Fabric only) support uses a compile-only copy of Mod Menu's API (`fabric/src/modmenuApi`, wired up in
`fabric/build.gradle`) instead of a Maven dependency, so no Mod Menu version has to match. If Gradle complains about
that `sourceSets` block, delete it along with `fabric/src/modmenuApi`, `compat/ModMenuIntegration.java` and the
`modmenu` entrypoint; the settings bookmark still works. On NeoForge the mod list's *Config* button is built in, set
up in `ParchmentAtlasNeoForge`.

## Minecraft calls to check first if the build breaks

The mod was first written without a Minecraft 26.2 jar to compile against. API names were checked against the 26.2
branches of Fabric API, the Fabric example mod and Mod Menu. These calls are standard vanilla but weren't seen in
those sources, so look at them first if `compileJava` complains:

- `WorldIdentity`: `MinecraftServer.getWorldData().getLevelName()`, `Minecraft.getCurrentServer()`, `ServerData.ip`.
  The save-folder name (`MinecraftServer.storageSource.getLevelId()`) and seed hash (`BiomeManager.biomeZoomSeed`)
  are read by reflection, so they can't break the build; if they stop working, the log says so and the mod falls
  back to one map per world name or server address. 26.4 has no seed hash on the client, and the spawn point
  (`Level.getRespawnData()`) is used instead. It is never null: a new level says 8, 64, 8 until the server sends the
  real one (`WorldMatcher.Spawn.unsent`).
- `ChunkScanner`: `level.dimensionType().hasCeiling()`
- `BlockColorSampler`: `getModelManager().getBlockStateModelSet().get(state)`, `collectParts`,
  `particleMaterial().sprite()`, `BakedQuad.materialInfo().sprite()`, `getBlockColors().getTintSources(state)`,
  `colorInWorld`, `NativeImage.getPixel`. These are the calls Color Accurate Maps uses on 26.2. If they fail at
  runtime, the map logs one warning and uses the built-in colors.
- `BiomeTileProviders.lookalikeFor`: `Holder.tags()`, `TagKey.location()`. Biome temperature and rainfall
  (`Biome.climateSettings`) are read by reflection; if that fails, matching uses names and tags only.
- `MapTileCache`: `TextureManager.release(Identifier)`, `Minecraft.getResourceManager()`, `Minecraft.isSameThread()`
- `Pixels`: `NativeImage.getPixelBytes()`, whose bytes are red, green, blue, alpha
- `ParchmentAtlas.checkForDeath`: `Player.getLastDeathLocation()`, `GlobalPos.dimension()` / `pos()`
- `MapExporter`: `Minecraft.execute(Runnable)`
- `ConfigScreen`: `CommonComponents.OPTION_ON` / `OPTION_OFF`, `Button.setMessage`
- `AtlasScreen` marker list: `EditBox.visible` / `isMouseOver` / `isFocused`, `Screen.setFocused(null)`
- `AtlasScreen` / `MarkerEditScreen`: `MouseButtonEvent.button()`, `EditBox.setMaxLength`,
  `GuiGraphicsExtractor.setTooltipForNextFrame(Font, List<FormattedCharSequence>, int, int)`
- `AtlasScreen` page fill: `GuiGraphicsExtractor.fill(int, int, int, int, int)`
- Dimension tab icons: vanilla's `textures/block/grass_block_side.png`, `netherrack.png`, `end_stone.png` and
  `textures/item/map.png` (a renamed texture shows as the missing-texture icon, not a crash)
- Opening the exports folder: `OpenInSystem` calls `Blaze3D.openUri(URI)` (26.3 and later) or `Util.getPlatform().openUri(URI)`
  (26.2), looked up at runtime because the method moved between versions. Use it for any other "open in browser /
  file manager" action.
- Keys (all versions): `InputConstants.KEY_M`, `KEY_LEFT` / `KEY_RIGHT` / `KEY_UP` / `KEY_DOWN`, `KEY_W` / `KEY_S`,
  `KEY_SPACE`, `KEY_NUMPADENTER`, `MOUSE_BUTTON_RIGHT`, and the 3-argument `KeyMapping(String, int, Category)`
  constructor. Most were seen in 26.3 code (Fabric API, REI, Iris, Puzzles Lib) and the rest are long-standing
  vanilla names. Zoom uses typed characters (`CharacterEvent.codepointAsString()`), not key codes.
- **26.3** was checked against Fabric API's 26.3 branch, the 26.3 example mod, Mod Menu, REI, Iris and Puzzles Lib:
  every class the mod imports is still there, and the one real change that affects it (input moving from GLFW to
  SDL) is handled. The first real `./gradlew build -Pmc=26.3` is still the true test.
- Tests: `net.fabricmc:fabric-loader-junit` (in `fabric/build.gradle`). If Gradle can't resolve it, check the version
  Fabric's documentation currently recommends.

Once the build has been confirmed against the real game, this list can be trimmed.

## Releasing

Versions follow [Semantic Versioning](https://semver.org/), MAJOR.MINOR.PATCH, bumped once per release (not per
pull request) by the biggest change in it:

| Bump | When the release... |
|---|---|
| Patch (1.1.0 → 1.1.1) | only fixes things that were wrong |
| Minor (1.1.0 → 1.2.0) | adds anything players can notice: a setting, icons, a map feature |
| Major (1.x → 2.0.0) | breaks something players or pack authors rely on: saved markers, trails or settings that stop loading, a resource pack format change, a dropped Minecraft version |

Each pull request that players will notice adds a line under **Unreleased** in `CHANGELOG.md`. To release:

1. Rename **Unreleased** to the new version (`## 1.2.0`) and start a fresh, empty **Unreleased** above it.
2. Set `mod_version` in `gradle.properties` to the same version, and merge that to `main`.
3. Publish a GitHub release with a new tag `v` + the version (`v1.2.0`), targeting `main`.

Creating the tag starts `.github/workflows/publish.yml`: it builds every Minecraft version and loader, uploads each jar to
Modrinth with that version's changelog section, and attaches the jars to the GitHub release (filling in its notes
if they were left empty). It stops before uploading if the tag doesn't match `mod_version`, or if `CHANGELOG.md`
has no section for the version.

## Translations

All text is in `common/src/main/resources/assets/parchment_atlas/lang/`. Add a file named after the language code (`de_de.json`,
`pt_br.json`...) with the same keys as `en_us.json`.

## Licenses

Code is LGPL-3.0-or-later; textures are CC BY-NC-SA 4.0 (inherited from Antique Atlas 4). Art contributions should use
CC BY-NC-SA 4.0 too, so the art stays under one license. See `LICENSE`, `COPYING` (the GNU GPL, which the LGPL builds on) and `CREDITS.md`.
