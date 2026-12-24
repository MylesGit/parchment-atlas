# Resource packs for Parchment Atlas

Everything the atlas draws comes from resource-pack assets, so a pack can restyle the map, give modded biomes their
own tiles and colors, or add marker icons. The formats match Antique Atlas 4, so AA4 packs are easy to port.
Reloading resources (`F3`+`T`) updates an open atlas.

## Biomes: `assets/<namespace>/atlas/biome/<biome>.json`

Which tile sheets a biome is drawn with, chosen by ground height. Same format as Antique Atlas 4:

```json
{
  "color": "#6E8B45",
  "textures": {
    "valley": ["parchment_atlas:base/grass", "parchment_atlas:biome/flatland/plains/grass_oak_sparse"],
    "high": { "parchment_atlas:biome/flatland/plains/grass_hills_low": 4 },
    "peak": "parchment_atlas:biome/flatland/plains/grass_hills"
  }
}
```

- `textures`: one texture, a list (picked at random per chunk), a weighted object, or the same per height band
  (`valley`, `low`, `mid`, `high`, `peak`). Bands you leave out use the next band up that is given (or the
  highest one given).
- `parent`: instead of `textures`, reuse another biome's tiles, e.g. `"parent": "minecraft:forest"`.
- `color` (optional): the biome's color in the *Biomes* map style, used until the biome has been measured in the
  player's world (the atlas measures real ground colors as it explores). A biome with a `parent` inherits the
  parent's color unless it sets its own. Give the biome's real ground color: the map lightens dark colors just
  enough for its drawings to stay readable, and blends neighboring biomes, on its own.

**Modded biomes without a file** are drawn like the closest vanilla biome, guessed from their name, biome tags and
climate. The game log lists every guess, with the file a pack would add to replace it:

```
[Parchment Atlas] Drawing biome terralith:moonlight_grove like minecraft:flower_forest. A resource pack can give it its own tiles with atlas/biome/moonlight_grove.json
```

so `assets/terralith/atlas/biome/moonlight_grove.json` takes over from the guess.

End and Nether biomes can also be drawn like one of the atlas's own looks, which no vanilla biome has: `parchment_atlas:end_forest`
(weeping trees), `end_mushroom` (giant mushrooms), `end_crystal` (crystal shards), `end_cracked` (cracked, corrupted
ground), `end_wilds` (grass tufts), `end_reef` (coral), `end_jungle`, `end_amber`, `end_spires`, `end_starfield`, `end_dust`,
`end_springs`, `end_graveyard`, `end_grassland`, `end_shrubland`, `end_oasis`, `end_chorus_forest`, `end_lake` and `end_mesa`.
Nether biomes have `nether_mushroom`, `nether_swamp`, `nether_grass`, `nether_grass_sparse`, `nether_quartz` and
`nether_magma`. A pack can restyle them through those biome files, or copy one for a modded biome.

## Tile sheets: `assets/<namespace>/textures/atlas/tile/<path>.png`

32×48 autotile sheets in the Antique Atlas 4 layout: 4×6 pieces of 8×8 pixels covering outer corners, edges,
inner corners, the interior and a one-tile shape. Draw the art in one ink color; shading is done with
transparency.

**For the Biomes map style**, the atlas reads each sheet's outlines:

- Blank space past an edge piece's outline is left for the neighbor: a water tile's shore line, or the ragged
  edge of the explored map.
- An outline has to be a closed line, more than half opaque (130 of 255 or more), with ripples and shading
  fainter than that. Through a gap or a faint pixel, the tile's color spills out to its square edge.
- Land art that draws the neighboring water itself (a beach's ripples beyond its sand) should have **`shore`** in
  its file name, like the bundled `sand_shore_water_1.png`. Its ripples are then colored as the sea. Its inner
  corner pieces are always read as its own ground.
- A tile whose edge line only marks where the biome ends (the snowfield's box round the bundled snow tiles) can
  carry the **`parchment_atlas:soft_edge`** tag. When only colored land surrounds it, it's drawn whole, since the
  change of color shows the border already. Next to water, the void or unexplored ground it keeps its edges.

## Tiling rules: `assets/<namespace>/atlas/tile/<path>.json`

How a sheet joins its neighbors. This is the contents of Antique Atlas 4's `antique_atlas:tiling` mcmeta section,
moved into a sidecar file: `parent`, `tags`, `tilesTo`, `tilesToThis`, `borderType` and so on.

## Marker icons: `assets/<namespace>/textures/atlas/marker/<path>.png`

Every icon found is offered in the editor's Legend with its name: paths starting with `structure/` under Structures, the rest under Symbols.

- `<path>_colored.png` (optional): the icon's colored version, the same size. The editor's Default / Colored switch
  picks it.
- `assets/<namespace>/atlas/marker/<path>.json` (optional): `textureWidth`, `textureHeight`, `offsetX`, `offsetY`.
- Name it in a language file as `marker.<namespace>.<path with dots>`, e.g.
  `"marker.mypack.custom.lighthouse": "Lighthouse"`.

## The book

The book and page textures live in `assets/parchment_atlas/textures/gui/`. The night theme and the binder shading
over the colored map are generated from them, so a pack only needs to replace the normal versions.

`minimap_page_edge.png` is the *Open Page* border of the minimap: ten rows, from the outer edge of the cover to the
page, repeated along the border. The minimap's other borders are drawn by the mod.
