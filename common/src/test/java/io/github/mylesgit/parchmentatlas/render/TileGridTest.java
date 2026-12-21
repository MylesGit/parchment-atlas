package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.TileTexture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TileGridTest {
	private static final TileTexture WATER = TestSheets.texture("feature/water/water_1");
	private static final TileTexture GRASS = TestSheets.texture("base/grass");
	private static final Surface W = Surface.WATER, L = Surface.LAND;

	@Test
	void riverSteppingDiagonallyStaysJoined() {
		// W .
		// . W   -> one of the two grass tiles becomes water, so the river doesn't split into two ponds.
		for (int worldX = 0; worldX < 4; worldX++) {
			TileTexture[] tiles = {WATER, GRASS, GRASS, WATER};
			Surface[] water = {W, L, L, W};
			int[] colors = {1, 2, 2, 1};
			TileGrid.bridgeDiagonalWater(tiles, colors, water, null, 2, worldX, 0);
			int bridged = (water[1] == W ? 1 : 0) + (water[2] == W ? 1 : 0);
			assertEquals(1, bridged, "exactly one bridge");
			int i = water[1] == W ? 1 : 2;
			assertTrue(tiles[i] == WATER, "the bridge is drawn as the river");
			assertEquals(1, colors[i], "the bridge takes the river's color");
		}
	}

	@Test
	void sameStepBridgesTheSameWayFromEitherRegion() {
		// The same four tiles seen from two grids with different origins pick the same bridge.
		TileTexture[] a = {WATER, GRASS, GRASS, WATER};
		Surface[] wa = {W, L, L, W};
		TileGrid.bridgeDiagonalWater(a, null, wa, null, 2, 10, 20);
		TileTexture[] b = {GRASS, GRASS, GRASS, GRASS, WATER, GRASS, GRASS, GRASS, WATER};
		Surface[] wb = {L, L, L, L, W, L, L, L, W};
		TileGrid.bridgeDiagonalWater(b, null, wb, null, 3, 9, 19);
		assertEquals(wa[1], wb[5]);
		assertEquals(wa[2], wb[7]);
	}

	@Test
	void eitherDiagonalIsJoinedAndLandAloneIsNot() {
		TileTexture[] tiles = {GRASS, WATER, WATER, GRASS};
		Surface[] water = {L, W, W, L};
		TileGrid.bridgeDiagonalWater(tiles, null, water, null, 2, 0, 0);
		assertEquals(3, java.util.Arrays.stream(water).filter(s -> s == W).count(), "the anti-diagonal river is joined too");
		TileTexture[] land = {GRASS, GRASS, GRASS, GRASS};
		Surface[] none = {L, L, L, L};
		TileGrid.bridgeDiagonalWater(land, null, none, null, 2, 0, 0);
		for (Surface s : none) assertEquals(L, s);
	}

	@Test
	void lavaBridgesAsLava() {
		TileTexture lava = TestSheets.texture("feature/lava/crater_lava_1");
		TileTexture[] tiles = {lava, GRASS, GRASS, lava};
		Surface[] surfaces = {Surface.LAVA, L, L, Surface.LAVA};
		TileGrid.bridgeDiagonalWater(tiles, null, surfaces, null, 2, 0, 0);
		int i = surfaces[1] == L ? 2 : 1;
		assertEquals(Surface.LAVA, surfaces[i]);
		assertTrue(tiles[i] == lava);
	}
}
