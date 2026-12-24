# Map drawing: known bugs and how to avoid them

The map can go wrong in ways no error reports: a missing shoreline, a green pixel in the sea. This page lists the
drawing bugs found in 1.6.0, what causes each one, and the rule that keeps it from coming back. Read it before changing
tile art, the code in `render`, or anything that shows the map.

**None of these is fixed yet.** When you fix one, add a test that fails without the fix, then change its *Status* line
here to the version with the fix. Keep the entry, because the rule still applies.

## How a region is painted

`RegionArt` paints a region of 16×16 tiles for the atlas, the minimap and the export, in this order:

1. `RegionPainter` draws each tile's art. A tile is four quarters, and each quarter's shape (corner, edge, inner corner
   or interior) depends on which neighbors the tile joins up with.
2. `Cliffs` draws the Nether's cliff lines.
3. `BiomeColors` colors the pixels when *Biome Colors* is on. Art draws its coast inside the tile, so a pixel can
   belong to the tile next door. `SheetMasks` finds each piece's outline in the art, and `PixelOwners` uses it to decide
   which tile a pixel takes its color from.
4. `TornEdge` tears the edge of the explored map.

Coasts are drawn by one of two kinds of art, and most of the bugs below are about mixing them up:

| Kind | Who draws the shoreline | Past the outline |
|---|---|---|
| Ordinary land beside water | the **water** tile | blank space, which belongs to the land |
| Shore art (beach, stony shore, mangrove; "shore" in the texture's name) | the **shore** tile | ripples it drew itself, which belong to the water |

## The bugs

### 1. Shorelines and biome borders missing at the edge of the map

- **Looks like:** where a river or coast reaches unexplored ground, water and land meet in bare squares with no line
  between them. The spots move as you explore. Only with *Torn Edge* on.
- **Cause:** `RegionPainter.nextToUnexplored` is true when any of a tile's 8 neighbors is unexplored, and the whole
  tile is then drawn as interior. That was meant to drop the outline on the side facing the tear, but it also drops the
  sides facing explored tiles.
- **Since:** 1.3.0 (commit 4f6d209).
- **Status:** not fixed. Deciding per quarter brings the shorelines back. On its own it isn't enough: a quarter that
  faces both the tear and another biome then shows small bare spots of paper at the tear, which need filling.
- **Rule:** decide a tile's shape per quarter, from the neighbors that quarter touches. The tear replaces an outline
  only on the side facing it.

### 2. Stony shores cut off square on their east side

- **Looks like:** the rocks end in a straight vertical cut with land color out to the tile's edge. One-tile islands are
  partly square.
- **Cause:** `SheetMasks` finds an outline by flooding in from the piece's outer side until it meets pixels of at least
  `LINE_ALPHA` (130) opacity. The stony shore art draws parts of its outlines at 128. The flood leaks through, so the
  piece counts as having no outline and all of it is colored as land. The pieces are `TOP_RIGHT` `VERTICAL` and
  `TOP_RIGHT` `SINGLE_OBJECT`.
- **Since:** the earliest version in this repository's history.
- **Status:** not fixed. With the threshold at 128 the shoreline appears, but the small stray flecks between the rocks
  increase, so the flecks need work of their own. Their cause hasn't been traced. `boldStrokesTouching` is the
  first place to look: it can follow joined-up rock outlines from the sea into the land.
- **Rule:** an outline must be closed at the opacity the code looks for. Every edge piece of every sheet that draws a
  coast needs a mask. A piece with no outline is an error to report, not land to fall back on.

### 3. Lava color past its rim

- **Looks like:** orange pixels outside the east side of some lava lakes, in the Nether and on the minimap.
- **Cause:** the same as bug 2, in `crater_lava_2` (`BOTTOM_RIGHT` `VERTICAL`) and `crater_lava_1` (`BOTTOM_LEFT`
  `SINGLE_OBJECT`).
- **Since:** the earliest version in this repository's history.
- **Status:** not fixed. With the threshold at 128 the color stays inside the rim, but more tiny specks of ground color
  appear in lava art. Their cause hasn't been traced.
- **Rule:** as for bug 2. `RegionArtTest.lavaColorStaysInsideItsRim` doesn't catch this, so extend it to every lava
  sheet and shape.

### 4. Sand and grass colored pixels in the sea

- **Looks like:** one or a few land-colored pixels in open water, where a beach or stony shore meets other land.
- **Cause:** `PixelOwners.followOutlines` gives the blank corner pixels of a water tile to the land beside it. That is
  right for ordinary land, but shore art draws its own coast inside its own tile, so there the pixels are open
  water. The code only makes an exception for land that touches diagonally.
- **Since:** the earliest version in this repository's history.
- **Status:** not fixed. Letting the water tile keep its pixels toward shore art removed all of these in testing.
- **Rule:** code that hands pixels between water and land has to ask which kind of art the land is
  (`SheetMasks.isShore`).

### 5. Swamps with no shoreline

- **Looks like:** with *Biome Colors* on, a swamp is a green square set into the sea or a river.
- **Cause:** two parts of the code disagree about what a swamp is. The tiling rules in `swamp_water.json` tag its art as
  water, so sea and river tiles join up with it and draw no shoreline. `BiomeTileProviders.isWater` goes by the
  biome's name ("ocean" or "river"), so the swamp is colored as land. In the plain style there is no color change, and
  the swamp blends into the water as intended.
- **Since:** the earliest version in this repository's history.
- **Status:** not fixed.
- **Rule:** when a tile's color changes at a border between water and land, one of the two tiles must draw a line there.
  If a biome's art is tagged `parchment_atlas:water` but the biome is colored as land, check it beside sea and river.

### 6. The End on the minimap

- **Looks like:** the void is parchment on the minimap but dark sky in the atlas and in exports, with pinkish shadow
  pixels along the islands. Day theme with *Biome Colors* on.
- **Cause:** the atlas and `MapExporter` ask `BiomeColors.skyBackdrop` what goes behind the map. `Minimap.paper` always
  returns the panel color. The shadows are drawn to sit on dark sky.
- **Status:** not fixed.
- **Rule:** everything that shows the map gets its backdrop from the same place. When you add or change one, check the
  atlas, the marker editor's small map, the minimap and the export, in all three dimensions.

### 7. Slightly old colors where two regions meet

- **Looks like:** nothing you'd notice today. When zoomed out to 2 or more chunks per tile, colors near a region's
  border can stay a shade off after a chunk nearby changes (at most 3 of 255 in testing).
- **Cause:** a region's colors depend on tiles up to 4 away at *Biome Blend* 3, and up to 3 away at 2, but
  `RegionImages.areaChanged` only repaints regions within 2 tiles of the change.
- **Status:** not fixed.
- **Rule:** the repaint margin must be at least as far as painting looks. If you make anything look farther, such as the
  blend or the tear, raise it and `TileGrid.BORDER` with it.

## Before you merge a drawing change

**New or edited tile art**

- Draw outlines in ink clearly above `LINE_ALPHA`, with no gaps. Anti-aliased or half-transparent outline pixels are
  how bugs 2 and 3 got in.
- Keep ripples, specks and shading clearly below it.
- Only put "shore" in a texture's name if the art draws its own water.
- Make sure the tiling tags and the surface the biome is colored as agree, or that something draws the line.

**Tests worth adding with the fixes.** Existing tests paint with the real art but don't cover these:

- every edge piece of every water, shore and lava sheet has an outline (2, 3)
- a river running into unexplored ground keeps both banks (1)
- a corner where water, shore art and ordinary land meet has no land-colored pixels in the water (4)
- a swamp beside sea has a line between them (5)
- a region painted again after a nearby change is the same as one painted from scratch, at every blend and zoom (7)

**In the game.** Look at the map close up, because most of these are a few pixels wide:

- *Biome Colors* on and off, *Torn Edge* on and off, both papers
- an unfinished map, with a river and a coast running off its edge
- a beach, stony shore, mangrove swamp and swamp, each beside sea and beside other land, and one-tile islands
- the Nether's lava lakes and the End's islands, in the atlas and on the minimap
- all four sides of a shape: bugs 2 and 3 each showed on one side only
