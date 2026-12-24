# Parchment Atlas

A hand-drawn map of the biomes you've explored, kept in a book you open with **M**. Based on the art and style of
[Antique Atlas](https://github.com/sleepingdragoninn/antique-atlas), for **Minecraft 26.2, 26.3 and 26.4** on **Fabric** and **NeoForge**.

Parchment Atlas is **client-side only**: install it on your own game and it works everywhere, including vanilla
servers. Nothing is installed or sent server-side.

> Parchment Atlas is an independent mod built on Antique Atlas's art and code (both openly licensed). It is not
> made by the Antique Atlas team.
## Features

- **A map that draws itself as you explore.** Every chunk you load is added to the atlas as hand-drawn tiles:
  forests, mountains, coastlines, deserts, End islands and more.
- **Your markers, not a structure finder.** The atlas never reveals villages or temples for you. Mark them
  yourself with 24 structure icons (every village type, mansions, monuments, strongholds, ancient cities,
  End cities...) and 28 general symbols, each with a label. Many icons also come in a colored version.
- **Biome colors.** Turn on *Map Colors: Biomes* to wash each biome in the color of its real ground, measured
  from the blocks you've seen there: green forests, sandy deserts, blue seas, terracotta badlands. Colors follow
  your resource packs, and *Biome Blend* fades neighboring biomes into each other.
- **Modded biomes just work.** Biomes from worldgen mods (Terralith, Biomes O' Plenty, Nature's Spirit...) are
  drawn like the closest vanilla biome, picked from their name, tags and climate. Hover one to see what it's
  drawn like. Tall-terrain worldgen (Tectonic, Terralith) and sky dimensions like the Aether are
  drawn with that in mind.
- **A tab for each dimension.** Tabs along the bottom of the book open the map of any dimension you've explored
  or marked, including modded ones, from wherever you are. Each tab remembers where you left its map.
- **Portal planning.** Press `P` (or the purple bookmark on the right) to see the other side of your Nether portals. On the
  Nether map, your explored Overworld appears faintly at 1/8 scale; on the Overworld map, the area you've explored
  in the Nether is shaded purple at 8× scale. Markers from the other dimension appear faded where they line up
  on this side, so you can see where to build a linked portal and what's near it. Hover one for its coordinates
  in both dimensions.
- **Death markers.** A skull marks where you last died (or every death, or none).
- **Marker list** with search, sorted by distance. Click to jump, double-click to edit.
- **Biome finder.** The list's *Biomes* tab shows every biome you've explored, nearest first. Hover one to shade
  it on the map; click to jump to the nearest area of it, and click again for the next nearest.
- **To-do markers.** Set a marker's *To-do* to Open ("come back with silk touch", "unlooted chest") and it gets a
  checkbox on the map and a place in the list's *To-do* tab. Shift-click it to check it off.
- **Notes.** Give a marker a few lines of notes ("3 diamonds left", "bring a bucket") under its name in the editor. It
  shows in the marker's tooltip and beside its name in the list, and the list's search finds it.
- **Trails.** A dashed route, with arrowheads showing which way you went, marks where you've walked this session, so you can retrace a trip or find your way
  back to a cave entrance. It fades out toward its older end; set how far back it reaches, show the last three
  sessions (older ones fainter), pick its color, or turn it off.
- **Scale bar and ruler** for measuring distances in blocks and chunks.
- **Minimap.** An optional parchment minimap in a corner of the screen, square or round, in one of six borders, north up or turning with you, with your markers on it; the nearest five past its edge wait on the rim with an ink pointer showing the way, smaller when far off. It steps aside while F1 or F3 is on.
- **Links in chat.** When someone shares a marker in chat (`Iron Mine (412, -88)`), it becomes a link: click it to add the marker to your atlas.
- **Share your map.** *Share Map* saves your explored map and markers as one file; a friend drops it onto their atlas to fill in what they haven't explored.
- **Export as PNG.** Saves your whole explored dimension, with markers, as an image.
- **Night theme** with dark pages and light ink.
- **Fits any screen**, from 4:3 to ultrawide, at any GUI scale.
- **Light on performance.** The map is painted in the background and cached, so it costs about the same zoomed out
  as zoomed in, and saving never stutters the game.

## Controls

| Action | How |
|---|---|
| Open / close | `M` (rebindable under Controls → Miscellaneous) opens and closes it, or `Esc` to close |
| Show / hide the minimap | no key by default; set one under Controls → Miscellaneous |
| Zoom the minimap | no keys by default; set *Zoom Minimap In* / *Out* under Controls → Miscellaneous |
| Enlarge the minimap for a moment | hold `N` (*Enlarge Minimap (Hold)*, rebindable under Controls → Miscellaneous) |
| Close the *Parchment Atlas was updated* notice | its X, or `X` (*Update Notice* on the settings' General tab turns it off for good) |
| See every shortcut | `?`, or *? Shortcuts* under the book |
| Pan | drag with the left mouse button, or arrow keys / WASD |
| Zoom | scroll wheel (zooms around the cursor; a touchpad's small scrolls add up to one step), `+` / `-` (or `=` / `_`), or the + and − buttons on the map (the zoom level shows next to them) |
| Back to your position | `Space`, or the arrow bookmark (right side; also switches back to your dimension's map); hover your arrow for your coordinates |
| Switch dimension | the tabs below the book, or `[` and `]` |
| Go to coordinates | type them in the list's search box (`120 -45` or `120 64 -45`) and press `Enter` |
| Copy coordinates | `C` copies the spot under the cursor (or the crosshair), or middle-click the map (or a marker) |
| Share a marker | right-click it and pick *Copy to share*: you get `Home (120, -45)` to paste in chat. Pasted into the atlas search, `Enter` goes there and `Shift+Enter` adds it as a marker |
| Share all your markers | *Share Markers* on the settings' Markers tab saves a file; dropping it onto a friend's open atlas adds the markers they don't have yet |
| Share your explored map | *Share Map* on the settings' Markers tab saves a `.atlasmap` file; dropping it onto a friend's open atlas adds the chunks they haven't explored and the markers they don't have (click the notice to undo) |
| Add a marker someone shared in chat | click the underlined `Name (x, z)` in chat |
| Teleport to a marker | right-click it and pick *Teleport here* (needs cheats on or operator, and the marker in your dimension) |
| Add a marker | right-click the map and pick *Add marker here*, or double-click the map |
| Mark where you're standing | `N` |
| Edit a marker | click it. The editor opens across the book: name, note and *To-do* on the left page with a small map of the spot and *X Y Z* to type or paste into; the *Legend* of icons on the right, with a search and the *Default / Colored* switch. `↑` `↓` pick the icon, `Shift+↑` `↓` toggle *Colored*, `Page Up` / `Page Down` turn to the previous or next marker. *Done* (`Enter`) saves; *Cancel* (`Esc`) goes back without saving, and asks first if you changed something |
| Markers on top of each other | at the closest zoom, clicking (or right-clicking) a spot with several markers asks which one you mean |
| Move a marker | drag it (not while markers are locked) |
| Lock markers so they can't be dragged by accident | `K`, or the padlock bookmark (right side); while locked, dragging a marker moves the map and a click still opens it |
| More marker actions | right-click it, on the map or in the list: Go to, Edit, To-do, Copy coordinates, Copy to share, Teleport here, Delete (`↑` `↓` and `Enter` work in the menu too) |
| Delete a marker | right-click it and pick *Delete*, or *Delete* in its editor |
| Undo / redo marker changes | `Ctrl+Z`, and `Ctrl+Y` or `Ctrl+Shift+Z`, even after the notice has gone; after adding, editing or deleting a marker you can also click the notice at the bottom of the map (it stays up about 10 seconds, longer while you hover it) |
| Hide / show markers (and trails) | `H`, or the eye bookmark (right side) |
| Check off a to-do | shift-click it on the map or in the list |
| Overlapping markers | shown as one tag with how many there are; hover to see them, click to zoom in |
| Portal planning overlay | `P`, or the purple bookmark (Overworld and Nether only) |
| Marker list | `L`, or the list bookmark (left side); searches also find other dimensions' markers. The arrow at the start of a row opens it to show the marker's note, coordinates and height (`→` and `←` from the keyboard); hovering a row rings its marker on the map, and hovering a marker lights its row |
| Search from the keyboard | `Ctrl+F`; then `↑` `↓` pick a row, `Enter` goes there, `Shift+Enter` opens its actions, `Tab` switches list tabs, `Esc` leaves the search |
| Ruler | `R`, or the ruler bookmark (left side), then drag on the map; or right-click the map and pick *Measure from here*, or `Shift+R` to measure from the cursor; right-click or `Esc` to stop |
| Export as PNG | `E`, or the export bookmark (left side); `Shift+E`, Shift-click, or *Export this view* in the right-click menu exports just what's on screen; click the notice at the bottom of the map to open the folder |
| Settings | gear bookmark (left side), or the mod list's *Configure* / *Config* button |

Everything in the atlas can be done from the keyboard. After moving the map with the arrow keys or WASD, a crosshair marks the middle and `Enter` opens the menu for what's under it, or zooms in on a group. The crosshair settles on a marker it passes close to (*Crosshair Snapping*, Markers tab), and `Tab` / `Shift+Tab` jump from marker to marker. With the game's narrator on (`Ctrl+B`), the atlas is described when it opens, the crosshair's spot or marker is read once it rests, and list rows are read with their place ("3 of 12"). Controller mods that map buttons to keys or a virtual mouse, such as Controlify, work with it.

Hovering the map shows the biome and the block coordinates under the cursor.

## Settings

The first time you open the atlas, a setup guide opens in the book itself. Its first two spreads set how the map looks (paper, colors, lettering, what's on the page) and what it shows (the minimap, markers and trails), with small sample maps that change as you choose. The last one says what each bookmark, the mouse and the main keys do. You can skip it at any point, and everything in it is in Settings too. *Run Setup Again* on the General tab brings it back.

Settings are on five tabs, with *Reset This Tab* at the bottom (it asks for a second click first; Shift-click that second click to reset every tab). Click a setting for its next value, right-click it for the previous one, or scroll over it; its tooltip lists every choice. A setting you've changed has a ↺ button beside it that puts back its default.

| Tab | Setting | Options |
|---|---|---|
| General | Book Size | how much of the screen the atlas fills |
| General | Autosave | how often the map is saved, in minutes (it also saves when you close the atlas or leave) |
| General | Scale Bar, Edge Coordinates, Atlas Sounds, Cursor Info | on / off |
| General | Update Notice | on / off: says once, in the atlas, that the mod was updated |
| General | Reduce Motion | Like the Game (on when the game's Screen Effects are at 0%), On, Off: keeps the minimap north-up |
| Map | Theme | Parchment, Night |
| Map | Map Colors | Ink Only (the classic look), Biomes |
| Map | Biome Blend | Off, Low, Medium, High (with Map Colors: Biomes) |
| Map | Portal Overlay | on / off (also toggled with `P` in the atlas) |
| Map | Map Lettering | Atlas (marker names and the scale bar in small capitals with a paper halo), Minecraft (Minecraft's font on a parchment backing). With Force Unicode Font or a Chinese, Japanese or Korean language, names always use the game's font |
| Map | Torn Edge | on / off: the edge of the explored map drawn as torn paper |
| Map | Book Crease | on / off: the fold down the middle of the book shaded over the map |
| Map | Your Arrow | Shown, Hidden: hide your position on the atlas to find your way by landmarks (`Space` still takes you back) |
| Markers | Marker Size | Small, Normal, Large |
| Markers | Marker Labels | Off, Zoomed In, Always: marker names under their icons |
| Markers | Name Size | 100%, 150%, 200%: how big marker names are on the map |
| Markers | Crosshair Snapping | on / off: the keyboard crosshair settles on markers it passes |
| Markers | Death Markers | Off, Latest, Every Death |
| Markers | Chat Links | on / off: shared markers in chat become links that add them |
| Trails | Trails | Off, This Session, Last 3 Sessions |
| Trails | Trail Color | Ink (follows the theme), Red, Orange, Yellow, Green, Light Blue, Blue, Purple, White, Gray, Brown |
| Trails | Trail Length | Short (500 blocks), Medium (2,000), Long (8,000), Unlimited |
| Trails | Clear Trails | erases this world's trails (asks for a second click first) |
| Minimap | Minimap | on / off (or give *Show/Hide Minimap* a key in Controls) |
| Minimap | Shape | Square, Circle |
| Minimap | Size | Small, Medium, Large |
| Minimap | Border | Open Page (a small open atlas), Gilt Binding, Stitched Leather, Old Map Edge, Brass Compass, Plain Leather |
| Minimap | Zoom | ×2, ×1, ×1/2, ×1/4 |
| Minimap | Corner | Top Left, Top Right, Bottom Left, Bottom Right |
| Minimap | Coordinates | on / off: your x, y, z under the minimap |
| Minimap | Rotation | North Up, With You (turns so the way you face is up) |
| Minimap | Minimap Map | 25%, 50%, 75%, 100%: how solid the map inside the rim is |
| Minimap | Minimap Rim | 0%, 25%, 50%, 75%, 100%: how solid the border, the N and the coordinates plate are (0% hides them) |

Settings are stored in `config/parchment_atlas.json`.

## Where maps are saved

In `.minecraft/parchment_atlas/`, one folder per world:

- **Singleplayer:** by the world's save folder, so two worlds with the same name never share a map.
- **Servers:** by server address and world. A server or network with several worlds keeps a separate map for
  each. (Servers that hide their world seed get one map per address.) From 26.4 on, servers no longer tell the game
  which world you're in, so worlds are told apart by their spawn point. If it's a new one, the atlas asks whether to
  use the map you already have. Two worlds at one address with the same spawn point share a map.

Exports go to `.minecraft/parchment_atlas/exports/`.

## Requirements

- Minecraft 26.2, 26.3 or 26.4 (including 26.4.1), and Java 25, with the download for your loader and version (for example
  `parchment-atlas-fabric-…+26.2.jar` or `parchment-atlas-neoforge-…+26.3.jar`)
- **Fabric:** Fabric Loader 0.20.1 or newer and [Fabric API](https://modrinth.com/mod/fabric-api). Optional:
  [Mod Menu](https://modrinth.com/mod/modmenu), for a *Configure* button in the mod list.
- **NeoForge:** any NeoForge build for your Minecraft version (26.2.x, 26.3.x or 26.4.x). The settings are behind the mod
  list's *Config* button.

## Resource packs and translations

Resource packs can restyle the map, give modded biomes their own tiles and colors, and add marker icons; see
[docs/resource-packs.md](docs/resource-packs.md).

Parchment Atlas is in English only so far. Translations are welcome: copy
`common/src/main/resources/assets/parchment_atlas/lang/en_us.json` to your language's file (e.g. `fr_fr.json`), translate the
text, and open a pull request.

## For developers

Building, running the tests and how the code is organized: see [CONTRIBUTING.md](CONTRIBUTING.md).

## Support

Parchment Atlas is free and always will be. If you'd like to support its development, you can on
[Ko-fi](https://ko-fi.com/mylesgit).

## License and credits

Code: **LGPL-3.0-or-later**. Textures: **CC BY-NC-SA 4.0**. Both are inherited from Antique Atlas 4, which this mod
is based on. Tile art by Hunternif and lumiscosity; new structure icons by MylesGit. Biome colors work the way
[Color Accurate Maps](https://github.com/Syconn/Color-Accurate-Maps) colors maps. Full credits in
[CREDITS.md](CREDITS.md), license texts in [LICENSE](LICENSE) and [COPYING](COPYING) (the GNU GPL, which the LGPL builds on).
