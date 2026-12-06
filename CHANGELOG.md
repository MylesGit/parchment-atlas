# Changelog

Versions follow [Semantic Versioning](https://semver.org/) and this file follows
[Keep a Changelog](https://keepachangelog.com/): changes go under **Unreleased** as they're merged, and that
section becomes the next version when it's released (see *Releasing* in CONTRIBUTING.md).

## Unreleased

- A new marker editor. It opens as a card beside the marker's spot, so the map stays in view. Its top row shows the icon and color combinations you used most recently, so most markers take one click, and a new marker starts on the last one you used. "All icons" opens the full grid, split into Symbols and Structures tabs. The colors sit in the card as a row of swatches, named on hover. To-do is now a checkbox, editing a marker has a Delete button, and adding or saving a marker shows a notice you can click to undo. The editor is drawn in ink on parchment to match the atlas.
- 16 new symbol icons: Flag, Anchor, Key, Campfire, Potion, House, Tent, Farm, Ore, Tree, Fish, Cave, Signpost, Boat, Question Mark and Heart. Most take the marker's color on one detail (a door, a pennant, ore flecks, the crops...); the campfire, cave and heart keep their own colors.
- The marker color now shows clearly on more icons: the skull's eyes, the grips of both swords and the pickaxe's head take it.
- The Ancient City icon is redrawn as the city's horned portal frame. The Trail Ruins, Trial Chambers and Dungeon icons are gone; markers that used them show the default icon.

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
