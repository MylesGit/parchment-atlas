package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The strip of ground past the last explored tiles, where the torn edge bulges out. */
class PastEdgeTest {
	private static final int N = RegionPainter.REGION_PX, PX = RegionPainter.TILE_PX;
	private static final Ground LAND = ground("biome/nether/wastes/nether_wastes_low", Surface.LAND, 0xFF4F8A3C);
	private static final Ground WATER = ground("feature/water/water_1", Surface.WATER, 0xFF3F76E4);
	private static final Ground LAVA = ground("feature/lava/crater_lava_1", Surface.LAVA, Ground.LAVA);
	private static final Ground VOID = Ground.plain(LAND.art());

	private static Ground ground(String art, Surface surface, int color) {
		return new Ground(TestSheets.texture(art), surface, color, 0, BiomeStyle.PLAIN, -1);
	}

	/** Region 0, 0 colored, before the tear is cut. */
	private static int[] paint(BiFunction<Integer, Integer, Ground> ground) {
		int border = TileGrid.BORDER, size = RegionPainter.REGION_TILES + 2 * border;
		Ground[] tiles = new Ground[size * size];
		Arrays.setAll(tiles, i -> ground.apply(i % size - border, i / size - border));
		TileGrid grid = new TileGrid(-border, -border, 1, size, tiles, true);
		byte[] outline = new byte[N * N];
		int[] pixels = RegionPainter.paint(grid, 0, 0, 1, TestSheets::pixels, outline, true);
		assertNotNull(pixels);
		BiomeColors.apply(pixels, outline, grid, 0, 0, 1, false, 0, true);
		return pixels;
	}

	/**
	 * Three quarters of the map round the corner at tile ({@code cx}, {@code cz}): {@code side}, {@code corner} and
	 * {@code end}, with the unexplored quarter to the right of them ({@code dx} 1) or left (-1), and above ({@code dz} -1) or below.
	 */
	private static BiFunction<Integer, Integer, Ground> round(int cx, int cz, int dx, int dz, Ground side, Ground corner, Ground end) {
		return (x, z) -> {
			boolean across = dx > 0 ? x >= cx : x < cx, along = dz > 0 ? z >= cz : z < cz;
			return across ? along ? Ground.NONE : end : along ? side : corner;
		};
	}

	/** The color of a surface's bare paper: the most common one in a map of nothing else. */
	private static int paper(Ground ground) {
		int[] pixels = paint((x, z) -> ground);
		Arrays.sort(pixels);
		int best = 0, most = 0;
		for (int i = 0, from = 0; i < pixels.length; i++) {
			if (pixels[i] != pixels[from]) from = i;
			if (i - from + 1 > most) {
				most = i - from + 1;
				best = pixels[i];
			}
		}
		return best;
	}

	@Test
	void coastsStayOutlinedPastTheEdge() {
		// Bare land and bare water or lava never touch in the strip: there's always a line between them.
		int land = paper(LAND);
		for (Ground liquid : new Ground[]{WATER, LAVA}) {
			int wet = paper(liquid);
			assertTrue(land != wet);
			for (int mix = 0; mix < 8; mix++) {
				Ground side = (mix & 1) != 0 ? liquid : LAND, corner = (mix & 2) != 0 ? liquid : LAND, end = (mix & 4) != 0 ? liquid : LAND;
				for (int turn = 0; turn < 4; turn++) {
					int dx = (turn & 1) != 0 ? 1 : -1, dz = (turn & 2) != 0 ? 1 : -1;
					int[] pixels = paint(round(8, 8, dx, dz, side, corner, end));
					for (int y = 0; y < PX / 2; y++) {
						for (int x = 0; x < PX / 2; x++) {
							int px = 8 * PX + (dx > 0 ? x : -1 - x), py = 8 * PX + (dz > 0 ? y : -1 - y), own = pixels[py * N + px];
							// The pixels toward the explored tiles; the others are looked at from their own side.
							for (int next : new int[]{pixels[py * N + px - dx], pixels[(py - dz) * N + px]}) {
								assertFalse(own == land && next == wet || own == wet && next == land,
									liquid.surface() + " mix " + mix + " turn " + turn + ": no line at " + x + "," + y);
							}
						}
					}
				}
			}
		}
	}

	@Test
	void regionsAgreeOnTheStrip() {
		// The same corner in the middle of a region, and where four regions meet.
		int[] middle = paint(round(8, 8, 1, -1, WATER, LAND, WATER)), first = paint(round(0, 16, 1, -1, WATER, LAND, WATER));
		for (int y = 0; y < PX / 2; y++) {
			for (int x = 0; x < PX / 2; x++) {
				assertEquals(middle[(8 * PX - 1 - y) * N + 8 * PX + x], first[(N - 1 - y) * N + x], "at " + x + "," + y);
			}
		}
	}

	@Test
	void eachPixelFollowsTheNearestTile() {
		assertNull(PastEdge.of(Ground.NONE, Ground.NONE, Ground.NONE));
		PastEdge both = PastEdge.of(WATER, LAND, LAND);
		assertNotNull(both);
		assertTrue(both.coast());
		assertEquals(PastEdge.Neighbor.SIDE, both.at(1, 5));
		assertEquals(PastEdge.Neighbor.END, both.at(5, 1));
		assertEquals(PastEdge.Neighbor.SIDE, both.at(3, 3), "the water draws the line");
		PastEdge onlyEnd = PastEdge.of(Ground.NONE, LAND, WATER), onlyCorner = PastEdge.of(Ground.NONE, Ground.NONE, WATER);
		assertNotNull(onlyEnd);
		assertNotNull(onlyCorner);
		assertEquals(PastEdge.Neighbor.END, onlyEnd.at(0, 7));
		assertEquals(PastEdge.Neighbor.CORNER, onlyCorner.at(0, 7));
	}

	@Test
	void coastsAreFoundWithoutBiomeColors() {
		Ground water = new Ground(WATER.art(), Surface.WATER, 0, 0, BiomeStyle.PLAIN, -1), land = Ground.plain(LAND.art());
		PastEdge coast = PastEdge.of(land, water, land), inland = PastEdge.of(land, land, land);
		assertNotNull(coast);
		assertNotNull(inland);
		assertTrue(coast.coast());
		assertFalse(inland.coast());
	}

	@Test
	void theVoidRunsOnToo() {
		// An island's ground doesn't spread over the void beside it, where it would cast a shadow.
		PastEdge edge = PastEdge.of(VOID, LAND, VOID);
		assertNotNull(edge);
		assertTrue(edge.coast());
		assertEquals(PastEdge.Neighbor.SIDE, edge.at(0, 7));
		assertEquals(PastEdge.Neighbor.END, edge.at(3, 3), "the island draws the line");
	}
}
