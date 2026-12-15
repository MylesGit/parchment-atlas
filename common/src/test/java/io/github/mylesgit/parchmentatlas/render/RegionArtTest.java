package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.gui.Theme;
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
		boolean[] water = colored ? new boolean[SIZE * SIZE] : null;
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER;
			if (x >= 10) continue;
			boolean sea = x < 4;
			tiles[i] = TestSheets.texture(sea ? "feature/water/water_1" : "biome/woodland/forest/oak_mixed");
			if (colors != null) {
				colors[i] = sea ? OCEAN : FOREST;
				water[i] = sea;
			}
		}
		return new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, water);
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
		boolean[] water = new boolean[SIZE * SIZE];
		boolean[] lava = new boolean[SIZE * SIZE];
		for (int i = 0; i < tiles.length; i++) {
			int x = i % SIZE - BORDER, z = i / SIZE - BORDER;
			lava[i] = (x >= 5 && x <= 8 && z >= 5 && z <= 8) || (x == 2 && z == 2);
			tiles[i] = TestSheets.texture(lava[i] ? "feature/lava/crater_lava_1" : "biome/nether/wastes/nether_wastes_low");
			colors[i] = lava[i] ? BiomeColors.LAVA : wastes;
			water[i] = lava[i];
		}
		TileGrid grid = new TileGrid(-BORDER, -BORDER, 1, SIZE, tiles, colors, water);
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
}
