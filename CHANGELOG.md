# Changelog

Versions follow [Semantic Versioning](https://semver.org/) and this file follows
[Keep a Changelog](https://keepachangelog.com/): changes go under **Unreleased** as they're merged, and that
section becomes the next version when it's released (see *Releasing* in CONTRIBUTING.md).

## Unreleased

- Rivers, coasts and biome borders keep their outlines where they reach the torn edge of the map. They used to end in bare squares of color there.
- Stony shores have their shoreline on every side, and no blue flecks between the rocks.
- Swamps have a shoreline against the sea and rivers, instead of ending in a green square. That goes for the map without *Biome Colors* too.
- No more stray land-colored pixels in the sea next to beaches and stony shores.
- Lava's color no longer spills past the rim of some lava lakes.
- Lava runs right up to the torn edge of the map, with no bare paper in between.
- Shorelines carry on to the torn edge at its corners too, with no slivers of land color left between two bodies of water.
- The minimap shows the dark sky round the End's islands, as the atlas does, instead of parchment.
- Zoomed out, colors near freshly explored chunks are always up to date.
- The minimap has a choice of borders: *Open Page*, *Gilt Binding*, *Stitched Leather*, *Old Map Edge*, *Brass Compass* and the *Plain Leather* it had before. *Open Page*, a small version of the open atlas, is the new default. Pick one under *Border* on the Minimap tab of the settings or in the setup guide.
- The minimap's coordinates and N get a dark outline when its rim is set to 50% or less, so they stay readable over any background.
- The settings page fits small windows (640x480, or 1280x720 at GUI scale 3). *Reset This Tab* and *Done* used to run off the bottom.
- The setup guide fills the book's pages on big monitors: its pictures, the minimaps in them and the space between the rows grow with the page. They used to stop in a narrow column with the rest of the page empty. The last page has room to say what each bookmark is for, too.
- The setup guide's last page lists `Ctrl+Y` for redo next to `Ctrl+Z`.
- The shortcut list (`?`) has the marker editor's keys, `→` and `←` for a row's details in the marker list, and Shift-click on the export bookmark. Redo (`Ctrl+Y` or `Ctrl+Shift+Z`) has a line of its own. The list is also larger in most small windows, where it had to shrink.

## 1.6.0

- The minimap no longer shows an up or down mark next to markers on its rim. At that size the arrows looked like crosses. The marker list and tooltips still say when a marker is above or below you.
- Minecraft 26.4 and 26.4.1 are supported, on Fabric and NeoForge.
- On 26.4, servers no longer tell the game which of their worlds you're in, so the atlas tells them apart by their spawn point. When it's one it hasn't seen, it asks whether to use the map you already have. Playing on a server with this version on 26.2 or 26.3 first lets the atlas learn the spawn point, so it won't have to ask after you update.
- `Enter` at the crosshair does what a click does for grouped markers: on a group it zooms in, and on markers stacked on one spot it lets you pick one. Before, it opened the menu for an empty spot.
- `Tab` to a marker inside a group shows that marker on its own under the crosshair, and `Enter` opens its menu. The same goes for one of several markers on the same block. `C` copies its coordinates.
- A marker you drag, pick in the list or reach with the keyboard is drawn over a group's count instead of under it.
- Zooming in on a group with the marker list open centers it in the part of the map you can see, not behind the list.
- `Tab` and `Shift+Tab` on the map go through every marker again while the marker list is open, instead of staying on one, and no longer skip a marker that shares its block with another.
- `Ctrl+Z` always takes back the latest thing you did. After adding a shared map or using an earlier atlas, making a marker a to-do or dropping in a marker file no longer makes it undo the map or the atlas switch first.
- A notice that offers an undo goes away once that's been undone or you've done something else, instead of coming back and undoing a different change when clicked.
- Turning through markers in the editor (`Page Up` / `Page Down`) saves only the ones you change. Just looking at a marker no longer changes your recent icons, or saves the ground's height to a marker that had none.
- The marker editor has a *Cancel* button next to *Done*. Like `Esc`, it goes back to the map without saving what you changed on that page. *Delete* is drawn like them, in red.
- Leaving the marker editor with unsaved changes, with *Cancel* or `Esc`, asks whether to discard them first.
- Holding `Enter` or `Space` a little too long on a button in the marker editor or the settings no longer acts on the map behind it. `Enter` could add another marker.
- The marker editor always opens ready to type the name. After `Tab` or an arrow key on the map, typing used to go into the note instead.
- Undoing or redoing *Make a to-do* says so (`Undid making "Chest" a to-do`) instead of `Undid reopening "Chest"`, and so does unticking *To-do* in the editor.
- `N` on the map no longer puts an "n" at the start of the new marker's name. The space bar on *Rename* in World Atlases, or on the editor's previous and next links, no longer adds a space either.
- The marker editor stays open when X, Y or Z isn't a whole number, with the cursor in that box, instead of closing and dropping what you typed. A height it couldn't read no longer replaces the marker's own with the ground's.
- Moving a marker by typing new coordinates where the ground's height isn't known (the Nether, another dimension, far away) no longer leaves it with its old spot's height, just as dragging it doesn't. A height you type yourself is kept.
- Emptying Y in the marker editor always takes the ground's height there, or none where it isn't known.
- The portal planning overlay on the Nether map shows the parts of the Overworld you explored since you last looked, instead of sometimes leaving them blank or out of date.
- Leaving a world always saves its atlas right away. Before, that save was often late, so a crash could lose what you'd explored, and rejoining quickly could lose a marker you'd just added.
- With Biome Blend off, a border between Nether biomes no longer leaves faint streaks in the colors farther along its row.
- The ruler shows the same distance on the line as in the strip below the map. They could differ by a block.
- Right-clicking a marker or a list row no longer leaves its tooltip on top of the menu's first items.
- The map fills in much faster when you open it, zoom or explore: each part is painted several times quicker, and a few are painted at once. *Export Map* gains the same.
- The minimap, trails and grouped markers take less time each frame, most of all with long trails or many markers. Everything looks the same as before.
- The *Parchment Atlas was updated* notice has an X to close it (or press `X`), and the new *Update Notice* setting (General tab) turns it off.
- *Run Setup Again* and *World Atlases* share a row on the settings' General tab, so the page stays as tall as it was.
- The first-open setup is written across the open book, like the marker editor, in three spreads: how your atlas looks and what's on its pages, then the minimap, markers and trails, and last what each bookmark, the mouse and the main keys do. Small sample maps show what every choice does as you make it. It can be used with the keyboard alone, skipped at any point, and it always fits the screen.

## 1.5.0

- The scroll wheel zooms one step per notch, and a touchpad's small scrolls add up to a step instead of jumping several levels. `=` and `_` zoom too, like `+` and `-`.
- The key that opens the atlas (`M`) also closes it.
- The arrow bookmark only lights up when there's somewhere to come back to: you're off the visible map, or it shows another dimension.
- At the closest zoom, clicking a spot where several markers sit on top of each other asks which one you mean (left click to edit, right click for its menu).
- `C` copies the coordinates under the cursor (or the keyboard crosshair), and `Shift+R` starts measuring from there.
- The strip under the map keeps showing what the current mode does (such as the ruler's hint) above a short notice, instead of the notice replacing it.
- Notices stay up longer: about 6 seconds, and 10 for ones you can click to undo, still following the game's Notification Time. Hovering a notice keeps it up. `Ctrl+Z` still undoes after the notice is gone, a new notice no longer drops a pending undo, and using an earlier atlas or adding a shared map can be undone with `Ctrl+Z` too.
- After an update, a one-line notice says the atlas was updated; clicking it opens the changelog. It shows once per version and never on a first install.
- The marker editor is a ledger page across the whole book. The left page is the entry: the name lettered as its heading, the note on ruled lines (three, or up to six on a big window) with the *To-do* box beside its label (an ink X when it's a to-do), a small map of the spot with *X*, *Y* and *Z* to type or paste coordinates into (a shared `Name (x, z)` works too), and links to the previous and next markers, nearest first (`Page Up` / `Page Down`). The right page is the *Legend*: every icon with its name, a search line, your recent icons first, and the *Default / Colored* switch on the title's flourish. The chosen icon shows once, lit in the Legend. Double-click an icon to save with it.
- Marker list rows are one line: the name, a small mark when there's a note, and the distance without "blocks" (*Here* when you're on it). An arrow at the start of a row opens it to show the note, coordinates and height; several rows can be open at once, and `→` / `←` open and close the picked row.
- Hovering a list row rings its marker on the map (at the map's edge when it's off screen), and hovering a marker on the map lights its row.
- While markers are locked, hovering one shows a small padlock beside it.
- Settings show every choice in their tooltip, with the current one in bold; buttons with more than two choices show small arrows and dots for where you are, and the scroll wheel steps a setting. A changed setting gets a ↺ button that puts back its default.
- The first-open setup is three short steps: the paper, the map colors, then tips. Its choices are round radio buttons, it says which step you're on, and *Skip setup* is on every step. Lettering, the minimap and the rest are left to Settings.
- The bookmarks that switch something on and off show their state in the icon: full ink when on, faded when off.
- New setting *Your Arrow* (Map tab): hide your position on the atlas, to find your way by landmarks.
- New setting *Name Size* (Markers tab): marker names at 100%, 150% or 200%.
- Marker names use the game's font automatically when Force Unicode Font is on or the game is in Chinese, Japanese or Korean.
- New setting *Reduce Motion* (General tab): keeps the minimap north-up. By default it follows the game, turning on when Screen Effects are at 0%.
- New setting *Crosshair Snapping* (Markers tab): when moving the map with keys or a controller, the crosshair settles on markers it passes. `Tab` and `Shift+Tab` jump from marker to marker.
- With the game's narrator on, the atlas is described when it opens, the crosshair's spot or marker is read once it rests, list rows are read with their place ("3 of 12"), and the settings' ↺ buttons are read by what they do.
- The minimap's rim markers point the way in ink instead of red (so they can't be taken for your arrow), go up to the nearest five, are smaller past 128 blocks, show an up or down mark when well above or below you, and move apart instead of overlapping.
- New minimap settings *Minimap Map* and *Minimap Rim* make the map and its leather rim see-through (the rim can be hidden). Your arrow, markers and coordinates stay solid.
- New key *Enlarge Minimap (Hold)* (`N` by default) makes the minimap bigger while held.
- The colored Desert Pyramid, Igloo, Jungle Temple and Nether Fossil icons have a dark ink outline, so they stand out from the paper.
- The coordinate numbers down the map's left edge sit under their tick marks, so a tick no longer reads as a minus sign ("- 600").
- The Nether is mapped like the Overworld. The map looks through the roof to the highest cavern floor, so it shows the ground you walk on, with its hills and valleys (soul sand valleys show their plateaus and islands), instead of the biome at one fixed height. With *Map Colors: Biomes*, the five Nether biomes each have a color of their own (brick wastes, deep crimson, teal warped forest, umber soul sand, slate basalt deltas), since their measured floors were all dull reds and grays; modded Nether biomes still take the color of their real floor blocks. With Biome Blend off they meet at a crisp line, as in the game, instead of fading into each other over a chunk; with it on they blend like any other biomes, and with the Night theme they keep their colors, dimmed, instead of all sinking to a near-black maroon against the dark page. The lava sea and lava lakes are painted lava orange. Chunks you've already mapped update the next time they load.
- Nether lava is drawn as lava: molten craters with a rim round each lake and the lava sea, instead of the trees or basalt of the ground around it, on the plain map too. On the colored map the orange stops at the rim, the way water's blue stops at its shore, so lakes keep their real outline instead of filling whole chunks; the rim's spikes take the shore's color, and lava keeps its rim at the edge of the explored map too. The sea shows through thin ledges and bridges, but thicker ground over it (cliffs, soul sand terraces, delta basalt) is drawn as that ground, so every Nether biome keeps its look. With the Night theme, lava keeps glowing instead of dimming to brown.
- The Nether's ground has more to it: Nether wastes get netherrack cracks and quartz gems that grow denser on higher ground, so ridges and peaks show (drawn as gems and cracks, not the pyramids and bricks that read as tents and houses from afar); crimson forests have patches of fungus and warped forests patches of roots, so the two forests can be told apart on the plain map too. Where the floor drops sharply (a valley right below high ground), a cliff edge is inked along the top of the drop, with hachures down to its foot, in every map style; soul sand valleys keep their own plateau edges.

## 1.4.2

- *Teleport here* takes you to the marker's height when it kept one (where you stood when you marked it, where you died, or the ground or water it was placed on), with `/tp`. For a marker without a height it puts you on the top block that has air above it, so markers out at sea, on lakes and on rivers put you on the water's surface. Before, it always used `/spreadplayers`, which won't put anyone on water, so those markers failed. Without a height, the Nether and the End still use `/spreadplayers`.
- Markers placed on the map over the End's void no longer say they're far below you: there's no ground there to measure from.
- *Export Markers* on the settings' Markers tab is now *Share Markers*, next to *Share Map*: both make a file for a friend's atlas, and "export" now only means saving the map as a PNG.
- Death markers stay in the atlas they were made in: *Merge into This World* no longer copies another atlas's death markers, and a death marker's right-click menu no longer offers *Copy to share*. Share Markers and Share Map already left them out.
- Undo (`Ctrl+Z`) now also takes back a dropped marker file, all its markers in one step, and the markers from a shared map. Undoing an old edit to a death marker no longer brings it back after *Latest death only* removed it.
- Checked-off to-dos look the same everywhere: dimmed on the minimap too, and dimmed with their checkbox on exported maps (open to-dos get their empty box there as well).
- On Fabric, the mod list (Mod Menu) now links to the issue tracker and source code, as NeoForge's already did.
- Hovering the marker list's scrollbar no longer rings the marker in the row underneath it on the map.

## 1.4.1

- The setup guide's *On the Map* step has a *Book Crease* switch too, so new players can turn off the fold down the middle of the map there.
- Markers, their names, to-do badges and the count on grouped markers stay locked to the map while you pan the atlas, instead of drifting up to a pixel or two against it. The map now scrolls in whole screen pixels rather than whole book pixels, so panning is smoother too. The minimap's markers stay put on the map the same way as you walk, and the Overworld art shown on the Nether map, the biome list's highlight and the ruler move with the map.
- Lock markers so they can't be moved by accident: a padlock bookmark on the right edge of the atlas, or `K`. While locked, dragging a marker moves the map instead and a click still opens it. The lock is remembered between sessions.

## 1.4.0

- Tooltips on the atlas, in the marker editor and in the settings are slips of parchment with an ink outline instead of Minecraft's dark purple boxes, and follow the Night theme.
- Marker names and the scale bar are lettered onto the map in spaced small capitals with a paper halo, the way old maps letter place names over terrain, instead of sitting on paper boxes. Names with letters outside that alphabet (accents, other scripts) keep the game's font. The new *Map Lettering* setting (Map tab) switches back to Minecraft's font.
- The marker list gives distances in blocks, like tooltips and the scale bar, with a small arrow showing which way each marker lies on the map.
- The bookmarks are leather: light tan for the view toggles on the right, darker brown for the tools on the left, and purple still for the Nether portal one. Hovering a bookmark nudges it out a little; it only pulls out fully while it's switched on, so the two no longer look alike. Dimension tabs nudge on hover too.
- The biome and coordinates readout above the book is a parchment slip with ink text instead of white text on a black box.
- The minimap has a leather rim like the book's, with a gold N set into the top and your coordinates on a leather plate underneath.
- In the marker editor, the Colored checkbox is replaced by a small Default / Colored switch beside the name; the icon on the left shows the style in use. Delete is plain red text, so it doesn't look as important as Done.
- The atlas has an ink compass rose in the map's top-right corner, its north point in red.
- Ticks with block coordinates run along the map's top and left edges, at round numbers that suit the zoom. The new *Edge Coordinates* setting (General tab) turns them off.
- Marker icons sit on a thin paper halo, so they stand out over dense forest and water.
- Your position is an ink arrowhead with a red heart on a paper halo, on the atlas and the minimap, instead of the white arrow.
- Trails are dashed routes with small arrowheads showing which way you walked, on a paper halo, instead of faint dots.
- The atlas makes soft book sounds, all Minecraft's own: a page turn when it opens or you change dimension, the book set down when it closes, a cartography scribble when you save a marker. The new *Atlas Sounds* setting (General tab) turns them off.
- The atlas reopens where you last looked in this world instead of always on you; a notice says so, and `Space` (or clicking the notice) brings you back.
- The minimap shows your nearest markers past its edge on the rim, with a small pointer showing which way each one lies.
- The round minimap scrolls as smoothly as the square one, with no lines across it. Its map is put together into one image with the circle cut out, inside the same pixel-edged leather ring as before.
- The minimap hides while the F3 debug screen is open, and stays up while you type in chat. Debug lines set to *Always On* (F3 + F5) no longer hide it: it moves down below them.
- Two new keys, unbound by default, zoom the minimap in and out (Controls → Miscellaneous).
- Exported maps match the atlas: marker icons on their paper halo, the ink player arrow, and the compass rose in the corner.
- In the Night theme the torn edge of the explored map has a deeper shadow and a brighter rim, so it no longer fades into the dark page.
- Markers can have a note, a line of text under the name in the editor ("3 diamonds left"). It shows in the marker's tooltip and beside its name in the list, and the list's search finds it. Shared marker files carry notes too.
- New players get a short setup the first time they open the atlas. It goes step by step through paper, map colors (with Biome Blend), lettering, what's drawn on the map and the minimap. Each option has a small preview, and the map behind the card changes as you pick. The card stays in one place on the left page. It ends with tips on getting around. Mouse or keys: arrows pick, Space toggles, Enter goes on, Backspace goes back, Esc skips.
- *Run Setup Again* on the General settings tab opens the setup any time. Players who already have markers see a one-time notice pointing to it.
- The settings' *Reset* button resets only the tab you're on; Shift-click its second click to reset every tab.
- Exported maps include your trails as dashed routes and, with *Edge Coordinates* on, coordinate ticks along the top and left edges.
- Shared markers in chat, like `Iron Mine (412, -88)`, become links: click one to add it to your atlas, then *Show* opens the atlas on it and *Remove* takes it off again. Only how chat looks to you changes; nothing is sent. The new *Chat Links* setting (Markers tab) turns it off.
- The minimap can turn with you: the new *Rotation* setting (Minimap tab) has *North Up* and *With You*. When it turns, the gold N moves round the rim to show where north is.
- *Teleport here* in a marker's menu puts you on the ground at the marker (with `/spreadplayers`, under the roof in the Nether). It works where you could run the command yourself, so with cheats on or as an operator, and only for markers in your dimension; otherwise it's grayed out.
- *Share Map* on the Markers settings tab saves your explored map of every dimension, with your markers, as one `.atlasmap` file. A friend drops it onto their open atlas to add the parts they haven't explored and the markers they don't have; clicking the notice takes it all back out.
- Hills and mountains keep their height bands in worlds with taller terrain. The bands stretch with a raised build limit, and by half again with Tectonic or Terralith, so ordinary hills no longer all draw as peaks.
- Better guesses for big worldgen packs: Biomes O' Plenty's fungal jungle draws as jungle, Terralith's ashen savanna as savanna, gravel and cold deserts as gravelly hills, and magical biomes (Oh The Biomes We've Gone's enchanted tangle, skyris vale) as woods instead of mushroom fields. More Nether and End names are recognized too (weeping valleys, End lakes and grasslands).
- Sky dimensions such as the Aether draw the gaps between their islands as void, like the End, and don't shade islands as mountain peaks.
- Modded End biomes get their own art instead of all looking like vanilla End islands: weeping trees for End forests, wide mushroom caps, crystal shards, cracked and corrupted ground, grass tufts and coral reefs, plus looks for jungles, amber flames, floating spires, spiky ice stars, bare dust dunes, terraced springs, obsidian graveyards, lush grassland, dry shrubland, cactus oases, dark chorus forests, lakes and layered mesas. Each has eight variants and is picked from the biome's name, so they work for any End mod; Enderscape, BetterEnd, Biomes O' Plenty, Nullscape and End's Phantasm were checked biome by biome against the real thing. End cave biomes no longer draw as open void.
- Modded Nether biomes that used to fall back to crimson forest or bare wastes get looks of their own: giant mushrooms, mud and lava pools with reeds, Nether grass (sparse where the biome is poor), quartz shards and magma fields. Checked against BetterNether, Cinderscapes, Regions Unexplored, Incendium and Biomes O' Plenty.
- More Overworld biomes from Regions Unexplored and Wilder Wild are drawn right: grassy steppes and shrublands in hot climates stay grassland instead of desert, burnt woodlands draw as dead woods instead of Nether basalt, arid forests as savanna woods, and magical cave biomes as caves.
- The new *Book Crease* setting (Map tab) turns off the fold shaded down the middle of the map, for a flat page.
- The same world is found again when its address changes. Open to LAN worlds keep one atlas although their port changes every time, `play.example.com` and `play.example.com:25565` are the same server, and an atlas that has been used under one address is found under the others. When a new world looks like one you've mapped before (same world seed, or same server), the atlas asks *Use that atlas?* instead of quietly starting blank: *Use that atlas* opens it from then on (what you explored meanwhile is added to it, and clicking the notice takes it back), *Start fresh* keeps a new one and doesn't ask again.
- *World Atlases* on the General settings tab lists every atlas on this computer with its name, address, markers and when you last played it. *Use for This World* switches the world you're in to another atlas, *Merge into This World* adds another atlas's markers and map to yours (it asks for a second click, skips markers you already have and keeps the other atlas as it was), and *Rename* gives an atlas your own name. Nothing there deletes an atlas.
- *Clear Trails* can be undone: after clearing, the same button puts the trails back until you leave the tab.
- Markers remember their height: where you stood for *mark where I'm standing* and death markers, the ground for markers placed on the map. Tooltips say "40 blocks below you" and the list puts a small arrow after the distance when a marker is well above or below you.
- The atlas follows the game's accessibility settings: with *High Contrast* on, secondary text and outlines are drawn in full ink, and *Notification Time* stretches or shortens the atlas's notices.
- Secondary text is a shade darker on the Day paper and button outlines a shade lighter on the Night paper, so every text and outline meets the WCAG contrast minimums (4.5:1 for text, 3:1 for outlines). Rows picked with the keyboard draw their text in full ink.
- The shortcut list (`?`) has a *Game keys* section with the keys you've set in Controls for opening the atlas, the minimap and minimap zoom, and the setup's last page names them too.
- With the keyboard (`Tab`) or a controller, the focused button in the settings shows its tooltip, as it does under the mouse.
- Zoomed out, a group of markers is drawn as just its count on an ink tag, centered on the markers it holds, instead of the first marker's icon half hidden under the count. Markers whose icons would touch a group, or sit right against it, join it, so none is left drawn beside one.

## 1.3.1

- The mod has its own icon in the mod list: a pixel-art atlas open to a hand-drawn map.

## 1.3.0

- A new, compact marker editor. It opens as a small card beside the marker's spot, so the map stays in view: the chosen icon and its name on top, Symbols and Structures tabs, the icon grid, then To-do and Done (and Delete when editing). Esc cancels, double-clicking an icon saves, and a new marker starts on the icon you used last. Adding or saving a marker shows a notice you can click to undo. The editor is drawn in ink on parchment to match the atlas.
- 16 new symbol icons: Flag, Anchor, Key, Campfire, Potion, House, Tent, Farm, Ore, Tree, Fish, Cave, Signpost, Boat, Question Mark and Heart.
- Marker colors are replaced by a colored version of the icon. Many icons now come in two styles, the default ink drawing and a colored one in Minecraft's own colors (an oak boat, a diamond, an iron sword, a purpur End city...), and the editor has a Colored checkbox for them. Existing markers show the default style.
- The Ancient City icon is redrawn as the city's horned portal frame. The Trail Ruins, Trial Chambers and Dungeon icons are gone; markers that used them show the default icon.
- Right-click an empty spot on the map for *Add marker here*, *Measure from here* and *Copy coordinates*, or double-click the map to add a marker. New worlds show a hint about it until you've used it.
- Fewer bookmarks: Add, Delete, Undo and Redo are gone, since the right-click menus, the marker editor and `Ctrl+Z` / `Ctrl+Y` do the same. Seven are left: center, hide markers and portals on the right; list, ruler, export and settings on the left.
- Notices, mode hints and export results show in a parchment strip at the bottom of the map instead of above the book. Notices you can click (undo, open the export folder) highlight on hover.
- The list's search box is drawn in ink on parchment, like the marker editor's name field.
- With the list open, going to a marker, a biome, typed coordinates or your own position centers it on the part of the map you can see, not behind the list's edge.
- Hover your arrow for your coordinates and which way you're facing. When you're off the map, the arrow waits faded at the edge.
- The zoom level (×1, ×2, ×1/4...) shows next to the zoom buttons.
- The settings screen is drawn in ink on parchment like the rest of the atlas, with text tabs. Right-click (or Shift-click) a setting to step back through its values, Trail Color shows a swatch of the color, and settings that don't apply right now (Biome Blend on an ink-only map, trail options with Trails off) are grayed out and say why.
- The list's scrollbar can be dragged, or clicked to jump.
- The shortcut list (`?`) is grouped into Map, Markers and Marker list.
- The empty To-do tab and the empty marker list say how to add one.
- Hovering a marker on the map also shows how far away it is.
- After you die, the next time you open the atlas a notice says where the skull was placed; click it to go there.
- New *Clear Trails* button on the Trails tab (asks for a second click first).
- Share markers: *Copy to share* in a marker's right-click menu copies `Home (120, -45)` for chat, and pasting that into the atlas search goes there (`Enter`) or adds it as a marker (`Shift+Enter`). *Export Markers* on the settings' Markers tab saves all your markers (not death markers) to a file; drop it onto a friend's open atlas to add the ones they don't have.
- Export just what's on screen: `Shift+E`, Shift-click the export bookmark, or *Export this view* in the right-click menu.
- Keyboard and controller friendly: moving the map with keys shows a crosshair in the middle, and `Enter` opens the menu for what's under it, so controller mods that map buttons to keys (such as Controlify) can do everything.
- The edge of the explored map looks like torn paper, with a soft shadow on the page beyond, so unexplored gaps stand out. It's painted once into the cached map, so it doesn't cost anything while you look around. New *Torn Edge* setting on the Map tab to turn it off.
- Optional minimap: a small parchment map in a corner of the screen while you play, drawn like the atlas with your markers on it. Turn it on in the settings' new Minimap tab, where you can make it square or round and pick its size, zoom, corner and whether it shows your coordinates. You can also give *Show/Hide Minimap* a key in Controls.

## 1.2.0

- Now available for NeoForge as well as Fabric, on both Minecraft 26.2 and 26.3. On NeoForge, the settings are behind the mod list's Config button.
- Trails fade out toward their older end instead of growing for the whole session. New Trail Length setting: Short (500 blocks), Medium (2,000, the default), Long (8,000) or Unlimited.
- Snowy biomes are colored white again on the Biomes map style. Snow layers were skipped when measuring a biome's color, so it measured the ground under the snow and came out brown. Colors already measured are measured again.

## 1.1.0

Improvements to the Biomes (colored) map style.

### Readability
- Map ink is now readable on every biome in both themes (at least 4.5:1 contrast), while dark biomes stay darker than light ones.
- Ice Spikes reads as snow instead of frozen water.
- The End's void shows as a night sky instead of bare parchment.

### Coasts and borders
- Beach coastlines take the sea's ink, like lake shores, with no sand-colored specks left in the water.
- Mangrove swamps meet the sea on a drawn coast instead of a square color change.
- Stony shores no longer show patches of sea color in their inner corners.
- Narrow rivers that step diagonally stay joined instead of breaking into round ponds.
- Snowfields and Ice Spikes no longer draw a box around themselves where they meet other land.

### The End
- Islands keep their color inside their drawn coastline instead of filling square tiles.
- Islands cast a soft shadow onto the void, so they look like they're floating.

### Terrain
- Hills and peaks shade smoothly within a biome, even with Biome Blend turned off.

### Resource packs
- New `parchment_atlas:soft_edge` tile tag: a tagged tile surrounded only by colored land is drawn without its edge line. See `docs/resource-packs.md`.
- Shore art's inner-corner pieces are always read as the shore's own ground.

## 1.0.0

First release.
