# Map drawing: past bugs and how to avoid them

The map can go wrong in ways no error reports: a missing shoreline, a green pixel in the sea. This page lists the
drawing bugs found in 1.6.0, what caused each one, how it was fixed, and the rule that keeps it from coming back. Read it
before changing tile art, the code in `render`, or anything that shows the map.

All of these are fixed in the version after 1.6.0. When you find and fix another, add a test that fails without the
fix, and an entry here.

## How a region is painted

`RegionArt` paints a region of 16×16 tiles for the atlas, the minimap and the export, in this order:

1. `RegionPainter` draws each tile's art. A tile is four quarters, and each quarter's shape (corner, edge, inner corner
   or interior) depends on which neighbors the tile joins up with.
2. `Cliffs` draws the Nether's cliff lines.
3. `BiomeColors` colors the pixels when *Biome Colors* is on. Art draws its coast inside the tile, so a pixel can
   belong to the tile next door. `SheetMasks` finds each piece's outline in the art, and `PixelOwners` uses it to decide
   which tile a pixel takes its color from.
4. `TornEdge` tears the edge of the explored map. The tear wanders both ways, so steps 1 and 3 also draw a strip past
   the last explored tiles (`PastEdge`) for it to cut.

Coasts are drawn by one of two kinds of art, and most of the bugs below are about mixing them up:

| Kind | Who draws the shoreline | Past the outline |
|---|---|---|
| Ordinary land beside water | the **water** tile | blank space, which belongs to the land |
| Shore art (beach, stony shore, mangrove; "shore" in the texture's name) | the **shore** tile | ripples it drew itself, which belong to the water |

## The bugs

### 1. Shorelines and biome borders missing at the edge of the map

- **Looks like:** where a river or coast reaches unexplored ground, water and land meet in bare squares with no line
  between them. The spots move as you explore. Only with *Torn Edge* on.
- **Cause:** when any of a tile's 8 neighbors was unexplored, `RegionPainter` drew the whole tile as interior. That was
  meant to drop the outline on the side facing the tear, but it also dropped the sides facing explored tiles.
- **Since:** 1.3.0 (commit 4f6d209).
- **Fix:** with the torn edge on, a tile joins up with unexplored ground as if it were its own kind
  (`TileGrid.torn`), and the usual tiling rules decide the rest. `PixelOwners` also lets land and water keep their
  pixels toward the tear. Without that, small bare spots of paper show there.
- **Test:** `RegionArtTest.aRiverKeepsItsBanksUpToTheTornEdge`, `noBarePaperShowsInsideTheTear`
- **Rule:** decide a tile's shape per quarter, from the neighbors that quarter touches. The tear replaces an outline
  only on the side facing it.

### 2. Stony shores cut off square on their east side

- **Looks like:** the rocks end in a straight vertical cut with land color out to the tile's edge. One-tile islands are
  partly square. Flecks of blue show behind and between the rocks.
- **Cause:** `SheetMasks` finds an outline by flooding in from the piece's outer side until it meets pixels of at least
  `LINE_ALPHA` (130) opacity. The stony shore art draws parts of its outlines at 128. The flood leaked through, so the
  piece counted as having no outline and all of it was colored as land. The pieces were `TOP_RIGHT` `VERTICAL` and
  `TOP_RIGHT` `SINGLE_OBJECT`. The flecks came from following the shore line's strokes all the way round the rocks joined
  to it, which gave their outlines to the sea.
- **Since:** the earliest version in this repository's history.
- **Fix:** a piece that leaks is tried again at `FAINT_LINE_ALPHA` (128). Lowering the threshold for every piece breaks
  the beaches, which draw waves at 128. Rocks, outlines and all, stay the land's (`SheetMasks.rocks`).
- **Test:** `SheetMasksTest.everyEdgeOfEveryCoastHasAnOutline`, `rocksAlongAStonyShoreAreLand`
- **Rule:** an outline must be closed at the opacity the code looks for. Every edge piece of every sheet that draws a
  coast needs one, so add new coast sheets to the test.

### 3. Lava color past its rim

- **Looks like:** orange pixels outside the east side of some lava lakes, in the Nether and on the minimap.
- **Cause:** the same as bug 2, in `crater_lava_2` (`BOTTOM_RIGHT` `VERTICAL`) and `crater_lava_1` (`BOTTOM_LEFT`
  `SINGLE_OBJECT`).
- **Since:** the earliest version in this repository's history.
- **Fix:** the same as bug 2.
- **Test:** `SheetMasksTest.everyEdgeOfEveryCoastHasAnOutline`. `RegionArtTest.lavaColorStaysInsideItsRim` missed it, as it
  paints one of the two lava sheets.
- **Rule:** as for bug 2. Check every sheet of a kind, not one of them.

### 4. Sand and grass colored pixels in the sea

- **Looks like:** one or a few land-colored pixels in open water, where a beach or stony shore meets other land.
- **Cause:** `PixelOwners` gave the blank corner pixels of a water tile to the land beside it. That is right for ordinary
  land, but shore art draws its own coast inside its own tile, so there the pixels are open water. The code only
  made an exception for land that touches diagonally.
- **Since:** the earliest version in this repository's history.
- **Fix:** water keeps its pixels toward shore art (`PixelOwners.beyond`).
- **Test:** `RegionArtTest.openWaterBesideABeachIsAllWater`
- **Rule:** code that hands pixels between water and land has to ask which kind of art the land is
  (`SheetMasks.isShore`).

### 5. Swamps with no shoreline

- **Looks like:** with *Biome Colors* on, a swamp is a green square set into the sea or a river.
- **Cause:** two parts of the mod disagreed about what a swamp is. The tiling rules in `swamp_water.json` tagged its art as
  water, so sea and river tiles joined up with it and drew no shoreline. `BiomeTileProviders.isWater` goes by the
  biome's name ("ocean" or "river"), so the swamp was colored as land.
- **Since:** the earliest version in this repository's history.
- **Fix:** swamp art no longer has the `parchment_atlas:water` tag, so the sea and rivers draw their shore against it. The
  tiling rules are the same in every map style, so swamps have a shoreline with *Biome Colors* off too, where they
  used to fade into the water. Beaches no longer draw a sea shore against a swamp.
- **Test:** `TilingRulesTest.onlySeasAndRiversAreDrawnWithWaterArt`
- **Rule:** when a tile's color changes at a border between water and land, one of the two tiles must draw a line there.
  Only biomes colored as water may use art tagged `parchment_atlas:water`.

### 6. The End on the minimap

- **Looks like:** the void is parchment on the minimap but dark sky in the atlas and in exports, with pinkish shadow
  pixels along the islands. Day theme with *Biome Colors* on.
- **Cause:** the atlas and `MapExporter` ask `BiomeColors.skyBackdrop` what goes behind the map. The minimap always
  used the panel color. The shadows are drawn to sit on dark sky.
- **Fix:** the minimap asks `skyBackdrop` too.
- **Test:** none, as it needs the game. Stand by the edge of an End island and compare the minimap with the atlas.
- **Rule:** everything that shows the map gets its backdrop from the same place. When you add or change one, check the
  atlas, the marker editor's small map, the minimap and the export, in all three dimensions.

### 7. Slightly old colors where two regions meet

- **Looks like:** nothing you'd notice. When zoomed out to 2 or more chunks per tile, colors near a region's
  border could stay a shade off after a chunk nearby changes (at most 3 of 255 in testing).
- **Cause:** a region's colors depend on tiles up to 4 away at *Biome Blend* 3, and up to 3 away at 2, but
  `RegionImages.areaChanged` only repainted regions within 2 tiles of the change.
- **Fix:** the repaint margin is `TileGrid.BORDER`, all the tiles a region is painted from.
- **Test:** `RegionImagesTest.aChangeReachesEveryRegionPaintedFromIt`
- **Rule:** the repaint margin must be at least as far as painting looks. If you make anything look farther, such as the
  blend or the tear, raise `TileGrid.BORDER`, which both use.

### 8. Bare paper between lava and the tear

- **Looks like:** where a lava lake reaches unexplored ground, blank paper shows between the lava's rim and the torn
  edge, up to a few pixels wide. Only with *Biome Colors* and *Torn Edge* on.
- **Cause:** lava was left out of the torn edge on purpose, in three places, to keep its color inside its rim. But at the
  map's edge nothing lies past the rim to give that ground a color.
- **Fix:** lava runs up to the tear like land and water. It keeps its rim toward explored ground, and toward
  unexplored ground when *Torn Edge* is off.
- **Test:** `RegionArtTest.lavaRunsUpToTheTear`, `noBarePaperShowsWhereTheTearBulgesOut`
- **Rule:** with the torn edge on, every surface reaches the tear. If you add one, add it to the second test.

### 9. No shoreline in the strip along the tear

- **Looks like:** at an inside corner of the map's edge, a sliver of land color with no outline runs between two bodies of
  water, or land color fills a small square beside the sea. Lines stop a few pixels short of the tear. Only with
  *Torn Edge* on.
- **Cause:** the tear bulges a few pixels out past the last explored tiles. That strip was filled with one flat color per
  quarter-tile, always the land's if any land touched it, even at a corner, and no outline was drawn in it.
- **Fix:** each pixel of the strip follows the nearest explored tile, and that tile's outlines run on into it
  (`PastEdge`). Where water and land meet in the strip, they get a line between them.
- **Test:** `PastEdgeTest`, which tries every mix of land and water, and of land and lava, round a corner, all four ways
  round
- **Rule:** the strip past the edge is part of the drawing. It follows the same rules for outlines and for who owns a pixel
  (`PixelOwners.givesAway`) as the tiles do, and depends only on the tiles touching it, so regions agree on it.

## Before you merge a drawing change

**New or edited tile art**

- Draw outlines in ink clearly above `LINE_ALPHA`, with no gaps. Half-transparent outline pixels are how bugs 2 and 3 got
  in.
- Keep ripples, specks and shading clearly below it.
- Only put "shore" in a texture's name if the art draws its own water.
- Make sure the tiling tags and the surface the biome is colored as agree, or that something draws the line.

**In the game.** Look at the map close up, because most of these are a few pixels wide:

- *Biome Colors* on and off, *Torn Edge* on and off, both papers
- an unfinished map, with a river and a coast running off its edge, and inside corners where water meets the tear
- a beach, stony shore, mangrove swamp and swamp, each beside sea and beside other land, and one-tile islands
- the Nether's lava lakes and the End's islands, in the atlas and on the minimap
- all four sides of a shape: bugs 2 and 3 each showed on one side only
