package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A whole region painted in each map style, in the order the atlas, minimap and export all use. */
class RegionArtTest {
	private static final int BORDER = 4, SIZE = RegionPainter.REGION_TILES + 2 * BORDER;
	private static final int OCEAN = 0xFF3665C4, FOREST = 0xFF4C7A2E;
	private static final TileTexture WASTES = TestSheets.texture("biome/nether/wastes/nether_wastes_low");

	/** Region (0, 0) at full zoom: forest by the sea on the left, unexplored from tile 10 on. */
	private static TileGrid coast(boolean colored) {
		return grid(colored, (x, z) -> {
			boolean sea = x < 4;
			TileTexture art = TestSheets.texture(sea ? "feature/water/water_1" : "biome/woodland/forest/oak_mixed");
			return x >= 10 ? Ground.NONE : new Ground(art, sea ? Surface.WATER : Surface.LAND, !colored ? 0 : sea ? OCEAN : FOREST, 0, BiomeStyle.PLAIN, -1);
		});
	}

	/** Region (0, 0) and its border at full zoom, from each tile's ground. */
	private static TileGrid grid(boolean colored, BiFunction<Integer, Integer, Ground> groundAt) {
		Ground[] tiles = new Ground[SIZE * SIZE];
		for (int i = 0; i < tiles.length; i++) tiles[i] = groundAt.apply(i % SIZE - BORDER, i / SIZE - BORDER);
		return new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colored);
	}

	private static int[] paint(boolean colors, int blend, boolean dark, boolean torn) {
		return RegionArt.paint(coast(colors), 0, 0, 1, TestSheets::pixels, new RegionArt.Style(colors, blend, dark, torn));
	}

	@Test
	void plainStyleIsJustTheTiles() {
		int[] expected = RegionPainter.paint(coast(false), 0, 0, 1, TestSheets::pixels, null, false);
		assertArrayEquals(expected, paint(false, 0, false, false));
	}

	@Test
	void nightThemeInksEveryPixelOfThePlainStyle() {
		int[] day = paint(false, 0, false, false), night = paint(false, 0, true, false);
		for (int i = 0; i < day.length; i++) assertEquals(Theme.ink(day[i]), night[i], "pixel " + i);
	}

	@Test
	void biomeColorsMatchColoringThePaintedTiles() {
		TileGrid grid = coast(true);
		byte[] outline = new byte[RegionPainter.REGION_PX * RegionPainter.REGION_PX];
		int[] expected = RegionPainter.paint(grid, 0, 0, 1, TestSheets::pixels, outline, false);
		BiomeColors.apply(expected, outline, grid, 0, 0, 1, false, 2, false);
		assertArrayEquals(expected, paint(true, 2, false, false));
	}

	@Test
	void theTornEdgeIsDrawnLastInEveryStyle() {
		for (boolean colors : new boolean[]{false, true}) {
			for (boolean dark : new boolean[]{false, true}) {
				int[] torn = paint(colors, 2, dark, true), plain = paint(colors, 2, dark, false);
				assertNotNull(torn);
				assertFalse(java.util.Arrays.equals(torn, plain), "colors " + colors + ", dark " + dark);
			}
		}
	}

	@Test
	void nothingExploredPaintsNothing() {
		TileGrid empty = grid(false, (x, z) -> Ground.NONE);
		assertNull(RegionArt.paint(empty, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(false, 0, false, true)));
	}

	@Test
	void theBlendOnlyCountsWithBiomeColors() {
		assertEquals(new RegionArt.Style(false, 0, false, true), new RegionArt.Style(false, 3, false, true));
		assertFalse(new RegionArt.Style(true, 0, false, true).equals(new RegionArt.Style(true, 3, false, true)));
	}

	/** True for the lava's orange (its paper, or ink laid over it), not the Nether wastes' mauve or dark ink. */
	private static boolean lavaOrange(int argb) {
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		return r > 150 && g > 60 && g < 160 && b < 90 && r - b > 110;
	}

	/** A 4x4-tile lake and a one-tile pond. */
	private static boolean lavaLake(int x, int z) {
		return (x >= 5 && x <= 8 && z >= 5 && z <= 8) || (x == 2 && z == 2);
	}

	@Test
	void lavaColorStaysInsideItsRim() {
		// Nether wastes with a 4x4-tile lava lake and a one-tile pond. Like water, lava's color must stop at the rim
		// its art draws: past it (the rim's spikes, faint marks round the pond) is the wastes' ground.
		int wastes = 0xFF6F3534;
		TileTexture lavaArt = TestSheets.texture("feature/lava/crater_lava_1");
		TileGrid grid = grid(true, (x, z) -> lavaLake(x, z)
			? new Ground(lavaArt, Surface.LAVA, Ground.LAVA, 0, BiomeStyle.PLAIN, -1)
			: new Ground(WASTES, Surface.LAND, wastes, 0, BiomeStyle.PLAIN, -1));
		int[] pixels = RegionArt.paint(grid, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 2, false, false));
		assertNotNull(pixels);
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX, inside = 0;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				boolean lavaTile = lavaLake(x / px, y / px);
				boolean orange = lavaOrange(pixels[y * n + x]);
				if (!lavaTile) assertFalse(orange, "lava color on the wastes at " + x + "," + y);
				else if (orange) inside++;
				// The lake's outer ring of pixels lies past its rim.
				boolean ring = lavaTile && (x % px == 0 || y % px == 0 || x % px == px - 1 || y % px == px - 1)
					&& !lavaLake(Math.floorDiv(x + (x % px == 0 ? -1 : x % px == px - 1 ? 1 : 0), px), Math.floorDiv(y + (y % px == 0 ? -1 : y % px == px - 1 ? 1 : 0), px));
				if (ring) assertFalse(orange, "lava color past the rim at " + x + "," + y);
			}
		}
		assertTrue(inside > 4 * 4 * px * px / 3, "the lake itself is lava-colored: " + inside);
	}

	/** Two biomes side by side, west and east of tile 8, one of them with crisp borders or not. */
	private static int[] twoBiomes(boolean crisp) {
		return twoBiomes(crisp, 0);
	}

	private static int[] twoBiomes(boolean crisp, int blend) {
		BiomeStyle style = new BiomeStyle(false, crisp, false, false);
		TileGrid grid = grid(true, (x, z) -> x < 8 ? new Ground(WASTES, Surface.LAND, 0xFFA0583E, 0x11, style, -1)
			: new Ground(WASTES, Surface.LAND, 0xFF2B7A70, 0x21, BiomeStyle.PLAIN, -1));
		return RegionArt.paint(grid, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, blend, false, false));
	}

	@Test
	void crispBiomesMeetAtALineWithBiomeBlendOff() {
		// With Biome Blend off, biomes still fade over part of a tile; Nether biomes meet at a line, as in the game,
		// over a few blocks. With Biome Blend on they blend like any others, wider at each step.
		for (int blend = 1; blend <= 3; blend++) assertArrayEquals(twoBiomes(false, blend), twoBiomes(true, blend), "blend " + blend);
		int crisp = mixedPixels(twoBiomes(true, 0)), soft = mixedPixels(twoBiomes(false, 0));
		assertTrue(crisp <= 6, "crisp border mixes over " + crisp + " pixels");
		assertTrue(soft > crisp, "without crisp borders it mixes wider: " + soft);
		int last = crisp;
		for (int blend = 1; blend <= 3; blend++) {
			int mixed = mixedPixels(twoBiomes(true, blend));
			assertTrue(mixed > last, "Biome Blend " + blend + " blends wider than " + (blend - 1) + ": " + mixed + " vs " + last);
			last = mixed;
		}
	}

	/**
	 * One biome's hills up to the edge of the explored area at tile 14, with another biome west of tile 4 or not;
	 * both meet others at a crisp border.
	 */
	private static int[] hillsByTheEdge(boolean border) {
		BiomeStyle crisp = new BiomeStyle(false, true, false, false);
		TileGrid grid = grid(true, (x, z) -> x >= 14 ? Ground.NONE
			: new Ground(WASTES, Surface.LAND, z % 2 == 0 ? 0xFFA0583E : 0xFFB86547, border && x < 4 ? 0x21 : 0x11, crisp, -1));
		return RegionArt.paint(grid, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 0, false, false));
	}

	@Test
	void aCrispBorderOnlyChangesColorsBesideIt() {
		int[] border = hillsByTheEdge(true), without = hillsByTheEdge(false);
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX;
		for (int y = 0; y < n; y++) {
			for (int x = 6 * px; x < n; x++) assertEquals(without[y * n + x], border[y * n + x], "far from the border at " + x + "," + y);
		}
	}

	/** Paper pixels along one row across the border that are neither biome's own paper. */
	private static int mixedPixels(int[] painted) {
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX, edge = 8 * px, y = 5 * px + 3;
		int[] plain = RegionPainter.paint(grid(false, (tx, tz) -> Ground.plain(WASTES)), 0, 0, 1, TestSheets::pixels, null, false);
		int west = 0, east = 0, mixed = 0;
		for (int x = 0; x < n; x++) {
			if (plain[y * n + x] >>> 24 != 0) continue; // paper only
			if (x < 2 * px) west = painted[y * n + x];
			if (x >= n - 2 * px) east = painted[y * n + x];
		}
		assertTrue(west != 0 && east != 0);
		for (int x = 2 * px; x < n - 2 * px; x++) {
			if (plain[y * n + x] >>> 24 != 0) continue;
			if (painted[y * n + x] != west && painted[y * n + x] != east) mixed++;
		}
		return mixed;
	}

	@Test
	void netherCliffsAreInkedOnTheHighSideOfBigDrops() {
		// Wastes at peak height west of tile 8, in a valley east of it, and only two bands lower (mid) south of row 10.
		TileGrid flat = grid(false, (x, z) -> Ground.plain(WASTES));
		int[] before = RegionPainter.paint(flat, 0, 0, 1, TestSheets::pixels, null, false);
		TileGrid cliffs = grid(false, (x, z) -> new Ground(WASTES, Surface.LAND, 0, 0, BiomeStyle.PLAIN, x < 8 ? 4 : z >= 10 ? 2 : 0));
		int[] after = RegionArt.paint(cliffs, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(false, 0, false, false));
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX, cliff = 0;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				int i = y * n + x;
				if (before[i] == after[i]) continue;
				int tx = x / px, tz = y / px;
				assertTrue(tx == 7 && tz < 10, "ink only along the drop's high side, not at " + x + "," + y);
				assertTrue(x >= 8 * px - 7, "close to the edge: " + x + "," + y);
				cliff++;
			}
		}
		assertTrue(cliff > 10 * px, "a line all down the drop: " + cliff);
	}

	/** A river two tiles wide running east through forest, explored up to tile {@code end}. */
	private static TileGrid river(int end) {
		return grid(true, (x, z) -> {
			boolean water = z == 7 || z == 8;
			TileTexture art = TestSheets.texture(water ? "feature/water/water_1" : "biome/woodland/forest/oak_mixed");
			return x >= end ? Ground.NONE : new Ground(art, water ? Surface.WATER : Surface.LAND, water ? OCEAN : FOREST, 0, BiomeStyle.PLAIN, -1);
		});
	}

	@Test
	void aRiverKeepsItsBanksUpToTheTornEdge() {
		// The tear stands in for the outline on the unexplored side only: the last explored tiles are drawn as if the
		// land went on past it.
		int end = 10, n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX;
		int[] cut = RegionPainter.paint(river(end), 0, 0, 1, TestSheets::pixels, null, true);
		int[] whole = RegionPainter.paint(river(SIZE), 0, 0, 1, TestSheets::pixels, null, true);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < end * px; x++) assertEquals(whole[y * n + x], cut[y * n + x], "at " + x + "," + y);
		}
	}

	@Test
	void noBarePaperShowsInsideTheTear() {
		int end = 10, n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX;
		int[] pixels = RegionArt.paint(river(end), 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 2, false, true));
		assertNotNull(pixels);
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < end * px - px / 2; x++) assertEquals(0xFF, pixels[y * n + x] >>> 24, "bare paper at " + x + "," + y);
		}
	}

	@Test
	void lavaRunsUpToTheTear() {
		// A lava river through the wastes, explored up to tile 10. Its rim stays along the wastes, but toward the tear
		// there's no rim and no bare paper: up to there it's drawn as if the lava went on.
		int end = 10, n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX;
		for (String sheet : new String[]{"feature/lava/crater_lava_1", "feature/lava/crater_lava_2"}) {
			TileTexture lava = TestSheets.texture(sheet);
			int[][] painted = new int[2][];
			for (int k = 0; k < 2; k++) {
				int edge = k == 0 ? end : SIZE;
				TileGrid grid = grid(true, (x, z) -> x >= edge ? Ground.NONE
					: z >= 6 && z <= 9 ? new Ground(lava, Surface.LAVA, Ground.LAVA, 0, BiomeStyle.PLAIN, -1)
					: new Ground(WASTES, Surface.LAND, 0xFFA0583E, 0, BiomeStyle.PLAIN, -1));
				// Before the tear is cut, which would hide some of the last tile.
				byte[] outline = new byte[n * n];
				painted[k] = RegionPainter.paint(grid, 0, 0, 1, TestSheets::pixels, outline, true);
				BiomeColors.apply(painted[k], outline, grid, 0, 0, 1, false, 0, true);
			}
			for (int y = 0; y < n; y++) {
				for (int x = 0; x < end * px; x++) assertEquals(painted[1][y * n + x], painted[0][y * n + x], sheet + " at " + x + "," + y);
			}
		}
	}

	@Test
	void noBarePaperShowsWhereTheTearBulgesOut() {
		// The tear wanders past the last explored tile, and whatever lies there gives that strip its color. The tear only
		// depends on what's explored, so every surface covers the same pixels.
		int n = RegionPainter.REGION_PX;
		Ground[] kinds = {new Ground(WASTES, Surface.LAND, 0xFFA0583E, 0, BiomeStyle.PLAIN, -1),
			new Ground(TestSheets.texture("feature/water/water_1"), Surface.WATER, OCEAN, 0, BiomeStyle.PLAIN, -1),
			new Ground(TestSheets.texture("feature/lava/crater_lava_1"), Surface.LAVA, Ground.LAVA, 0, BiomeStyle.PLAIN, -1)};
		int[][] painted = new int[kinds.length][];
		for (int k = 0; k < kinds.length; k++) {
			Ground kind = kinds[k];
			painted[k] = RegionArt.paint(grid(true, (x, z) -> x >= 10 ? Ground.NONE : kind), 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 0, false, true));
			for (int i = 0; i < n * n; i++) assertEquals(painted[0][i] >>> 24, painted[k][i] >>> 24, kind.surface() + " at " + i % n + "," + i / n);
		}
	}

	@Test
	void openWaterBesideABeachIsAllWater() {
		// Sea to the east, a beach southwest of it and forest northwest. The beach draws the coast inside its own tile,
		// so none of the sea's pixels are the beach's, not even the blank ones in the corner toward the forest.
		TileTexture beach = TestSheets.texture("biome/wetland/beach/sand_shore_water_1");
		TileTexture sea = TileTexture.empty(TestSheets.texture("feature/water/water_1").id(), false);
		sea.tilesTo().add(beach);
		TileGrid grid = grid(true, (x, z) -> x >= 8 ? new Ground(sea, Surface.WATER, OCEAN, 0, BiomeStyle.PLAIN, -1)
			: z >= 8 ? new Ground(beach, Surface.LAND, 0xFFD9C27A, 0, BiomeStyle.PLAIN, -1)
			: new Ground(TestSheets.texture("biome/woodland/forest/oak_mixed"), Surface.LAND, FOREST, 0, BiomeStyle.PLAIN, -1));
		int[] pixels = RegionArt.paint(grid, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 0, false, false));
		assertNotNull(pixels);
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX;
		for (int y = 8 * px; y < 9 * px; y++) {
			for (int x = 8 * px; x < 9 * px; x++) {
				int p = pixels[y * n + x];
				assertTrue((p & 0xFF) > (p >> 16 & 0xFF), "land color in the sea at " + x + "," + y);
			}
		}
	}
}
