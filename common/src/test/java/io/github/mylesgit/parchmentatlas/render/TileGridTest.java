package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.BiomeStyle;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class TileGridTest {
	private static final Ground WATER = new Ground(TestSheets.texture("feature/water/water_1"), Surface.WATER, 1, 3, BiomeStyle.PLAIN, -1);
	/** Land that differs from the liquids in everything, so a bridge that keeps part of it shows. */
	private static final Ground LAND = new Ground(TestSheets.texture("base/grass"), Surface.LAND, 2, 5, new BiomeStyle(true, true, true, true), 4);

	@Test
	void riverSteppingDiagonallyStaysJoined() {
		// W .
		// . W   -> one of the two grass tiles becomes water, so the river doesn't split into two ponds.
		for (int worldX = 0; worldX < 4; worldX++) {
			Ground[] tiles = {WATER, LAND, LAND, WATER};
			TileGrid.bridgeDiagonalWater(tiles, 2, worldX, 0);
			assertEquals(3, count(tiles, WATER), "exactly one bridge, the river's water in every way");
			assertEquals(1, count(tiles, LAND));
		}
	}

	@Test
	void sameStepBridgesTheSameWayFromEitherRegion() {
		// The same four tiles seen from two grids with different origins pick the same bridge.
		Ground[] a = {WATER, LAND, LAND, WATER};
		TileGrid.bridgeDiagonalWater(a, 2, 10, 20);
		Ground[] b = {LAND, LAND, LAND, LAND, WATER, LAND, LAND, LAND, WATER};
		TileGrid.bridgeDiagonalWater(b, 3, 9, 19);
		assertSame(a[1], b[5]);
		assertSame(a[2], b[7]);
	}

	@Test
	void eitherDiagonalIsJoinedAndLandAloneIsNot() {
		Ground[] river = {LAND, WATER, WATER, LAND};
		TileGrid.bridgeDiagonalWater(river, 2, 0, 0);
		assertEquals(3, count(river, WATER), "the anti-diagonal river is joined too");
		Ground[] land = {LAND, LAND, LAND, LAND};
		TileGrid.bridgeDiagonalWater(land, 2, 0, 0);
		assertEquals(4, count(land, LAND));
	}

	@Test
	void lavaBridgesAsLava() {
		Ground lava = new Ground(TestSheets.texture("feature/lava/crater_lava_1"), Surface.LAVA, Ground.LAVA, 7, BiomeStyle.PLAIN, -1);
		Ground[] tiles = {lava, LAND, LAND, lava};
		TileGrid.bridgeDiagonalWater(tiles, 2, 0, 0);
		assertEquals(3, count(tiles, lava));
	}

	@Test
	void unexploredCornersAreNotBridged() {
		Ground[] tiles = {WATER, Ground.NONE, LAND, WATER};
		TileGrid.bridgeDiagonalWater(tiles, 2, 0, 0);
		assertArrayEquals(new Ground[]{WATER, Ground.NONE, LAND, WATER}, tiles);
	}

	@Test
	void aRegionComesWithItsRing() {
		// A grid of 24 tiles from -4, two chunks each: region (0, 0) with a ring of one starts at tile (-1, -1).
		Ground[] tiles = new Ground[24 * 24];
		Arrays.fill(tiles, Ground.NONE);
		tiles[3 * 24 + 3] = WATER;
		tiles[4 * 24 + 4] = LAND;
		TileGrid grid = new TileGrid(-8, -8, 2, 24, tiles, true);
		Ground[] region = grid.region(0, 0, 2, 1);
		assertEquals(18 * 18, region.length);
		assertSame(WATER, region[0]);
		assertSame(LAND, region[18 + 1]);
		assertSame(LAND, grid.at(1, 1), "both chunks of a tile");
		assertSame(Ground.NONE, grid.at(100, 0), "outside the grid");
	}

	private static long count(Ground[] tiles, Ground ground) {
		return Arrays.stream(tiles).filter(t -> t == ground).count();
	}
}
