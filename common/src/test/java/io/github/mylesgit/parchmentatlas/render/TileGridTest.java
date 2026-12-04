package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TileGridTest {
	private static final TileTexture WATER = TestSheets.texture("feature/water/water_1");
	private static final TileTexture GRASS = TestSheets.texture("base/grass");

	@Test
	void riverSteppingDiagonallyStaysJoined() {
		// W .
		// . W   -> one of the two grass tiles becomes water, so the river doesn't split into two ponds.
		for (int worldX = 0; worldX < 4; worldX++) {
			TileTexture[] tiles = {WATER, GRASS, GRASS, WATER};
			boolean[] water = {true, false, false, true};
			int[] colors = {1, 2, 2, 1};
			TileGrid.bridgeDiagonalWater(tiles, colors, water, null, 2, worldX, 0);
			int bridged = (water[1] ? 1 : 0) + (water[2] ? 1 : 0);
			assertEquals(1, bridged, "exactly one bridge");
			int i = water[1] ? 1 : 2;
			assertTrue(tiles[i] == WATER, "the bridge is drawn as the river");
			assertEquals(1, colors[i], "the bridge takes the river's color");
		}
	}

	@Test
	void sameStepBridgesTheSameWayFromEitherRegion() {
		// The same four tiles seen from two grids with different origins pick the same bridge.
		TileTexture[] a = {WATER, GRASS, GRASS, WATER};
		boolean[] wa = {true, false, false, true};
		TileGrid.bridgeDiagonalWater(a, null, wa, null, 2, 10, 20);
		TileTexture[] b = {GRASS, GRASS, GRASS, GRASS, WATER, GRASS, GRASS, GRASS, WATER};
		boolean[] wb = {false, false, false, false, true, false, false, false, true};
		TileGrid.bridgeDiagonalWater(b, null, wb, null, 3, 9, 19);
		assertEquals(wa[1], wb[5]);
		assertEquals(wa[2], wb[7]);
	}

	@Test
	void eitherDiagonalIsJoinedAndLandAloneIsNot() {
		TileTexture[] tiles = {GRASS, WATER, WATER, GRASS};
		boolean[] water = {false, true, true, false};
		TileGrid.bridgeDiagonalWater(tiles, null, water, null, 2, 0, 0);
		assertEquals(3, (water[0] ? 1 : 0) + (water[1] ? 1 : 0) + (water[2] ? 1 : 0) + (water[3] ? 1 : 0), "the anti-diagonal river is joined too");
		TileTexture[] land = {GRASS, GRASS, GRASS, GRASS};
		boolean[] none = new boolean[4];
		TileGrid.bridgeDiagonalWater(land, null, none, null, 2, 0, 0);
		for (boolean w : none) assertFalse(w);
	}
}
