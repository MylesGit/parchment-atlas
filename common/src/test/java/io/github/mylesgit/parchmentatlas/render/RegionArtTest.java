package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.gui.Theme;
import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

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

	/** Region (0, 0) at full zoom: forest by the sea on the left, unexplored from tile 10 on. */
	private static TileGrid coast(boolean colored) {
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		int[] colors = colored ? new int[SIZE * SIZE] : null;
		Surface[] surfaces = new Surface[SIZE * SIZE];
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER;
			boolean sea = x < 4;
			surfaces[i] = sea ? Surface.WATER : Surface.LAND;
			if (x >= 10) continue;
			tiles[i] = TestSheets.texture(sea ? "feature/water/water_1" : "biome/woodland/forest/oak_mixed");
			if (colors != null) colors[i] = sea ? OCEAN : FOREST;
		}
		return new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, surfaces);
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
		TileGrid empty = new TileGrid(-BORDER, -BORDER, 1, SIZE, new TileTexture[SIZE * SIZE], null, null);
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

	@Test
	void lavaColorStaysInsideItsRim() {
		// Nether wastes with a 4x4-tile lava lake and a one-tile pond. Like water, lava's color must stop at the rim
		// its art draws: past it (the rim's spikes, faint marks round the pond) is the wastes' ground.
		int wastes = 0xFF6F3534;
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		int[] colors = new int[SIZE * SIZE];
		Surface[] surfaces = new Surface[SIZE * SIZE];
		boolean[] lava = new boolean[SIZE * SIZE];
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER, z = i / SIZE - BORDER;
			lava[i] = (x >= 5 && x <= 8 && z >= 5 && z <= 8) || (x == 2 && z == 2);
			tiles[i] = TestSheets.texture(lava[i] ? "feature/lava/crater_lava_1" : "biome/nether/wastes/nether_wastes_low");
			colors[i] = lava[i] ? BiomeColors.LAVA : wastes;
			surfaces[i] = lava[i] ? Surface.LAVA : Surface.LAND;
		}
		TileGrid grid = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, surfaces);
		int[] pixels = RegionArt.paint(grid, 0, 0, 1, TestSheets::pixels, new RegionArt.Style(true, 2, false, false));
		assertNotNull(pixels);
		int n = RegionPainter.REGION_PX, px = RegionPainter.TILE_PX, inside = 0;
		for (int y = 0; y < n; y++) {
			for (int x = 0; x < n; x++) {
				boolean lavaTile = lava[(y / px + BORDER) * SIZE + x / px + BORDER];
				boolean orange = lavaOrange(pixels[y * n + x]);
				if (!lavaTile) assertFalse(orange, "lava color on the wastes at " + x + "," + y);
				else if (orange) inside++;
				// The lake's outer ring of pixels lies past its rim.
				boolean ring = lavaTile && (x % px == 0 || y % px == 0 || x % px == px - 1 || y % px == px - 1)
					&& !lava[(Math.floorDiv(y + (y % px == 0 ? -1 : y % px == px - 1 ? 1 : 0), px) + BORDER) * SIZE + Math.floorDiv(x + (x % px == 0 ? -1 : x % px == px - 1 ? 1 : 0), px) + BORDER];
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
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		int[] colors = new int[SIZE * SIZE], biomes = new int[SIZE * SIZE];
		BiomeStyle[] styles = new BiomeStyle[SIZE * SIZE];
		BiomeStyle crispStyle = new BiomeStyle(false, true, false, false);
		for (int i = 0; i < tiles.length; i++) {
			boolean west = i % SIZE - BORDER < 8;
			tiles[i] = TestSheets.texture("biome/nether/wastes/nether_wastes_low");
			colors[i] = west ? 0xFFA0583E : 0xFF2B7A70;
			biomes[i] = west ? 0x11 : 0x21;
			styles[i] = crisp && west ? crispStyle : BiomeStyle.PLAIN;
		}
		TileGrid grid = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, null, biomes, styles, null);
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
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		int[] colors = new int[SIZE * SIZE], biomes = new int[SIZE * SIZE];
		BiomeStyle[] styles = new BiomeStyle[SIZE * SIZE];
		java.util.Arrays.fill(styles, new BiomeStyle(false, true, false, false));
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER, z = i / SIZE - BORDER;
			if (x >= 14) continue;
			tiles[i] = TestSheets.texture("biome/nether/wastes/nether_wastes_low");
			colors[i] = z % 2 == 0 ? 0xFFA0583E : 0xFFB86547;
			biomes[i] = border && x < 4 ? 0x21 : 0x11;
		}
		TileGrid grid = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, null, biomes, styles, null);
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
		int[] plain = RegionPainter.paint(new TileGrid(-BORDER, -BORDER, 1, SIZE, filled(), null, null), 0, 0, 1, TestSheets::pixels, null, false);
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

	private static TileTexture[] filled() {
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		java.util.Arrays.fill(tiles, TestSheets.texture("biome/nether/wastes/nether_wastes_low"));
		return tiles;
	}

	@Test
	void netherCliffsAreInkedOnTheHighSideOfBigDrops() {
		// Wastes at peak height west of tile 8, in a valley east of it, and only two bands lower (mid) south of row 10.
		TileTexture[] tiles = new TileTexture[SIZE * SIZE];
		byte[] bands = new byte[SIZE * SIZE];
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER, z = i / SIZE - BORDER;
			tiles[i] = TestSheets.texture("biome/nether/wastes/nether_wastes_low");
			bands[i] = (byte) (z >= 10 ? (x < 8 ? 4 : 2) : x < 8 ? 4 : 0);
		}
		TileGrid flat = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, null, null);
		int[] before = RegionPainter.paint(flat, 0, 0, 1, TestSheets::pixels, null, false);
		TileGrid cliffs = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, null, null, null, null, bands);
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
}
