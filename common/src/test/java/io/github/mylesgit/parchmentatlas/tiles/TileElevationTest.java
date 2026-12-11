package io.github.mylesgit.parchmentatlas.tiles;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Height bands, and how they stretch for worlds with taller terrain. */
class TileElevationTest {
	@Test
	void vanillaBands() {
		assertEquals(TileElevation.VALLEY, TileElevation.fromBlocksAboveSea(-5));
		assertEquals(TileElevation.LOW, TileElevation.fromBlocksAboveSea(15));
		assertEquals(TileElevation.MID, TileElevation.fromBlocksAboveSea(30));
		assertEquals(TileElevation.HIGH, TileElevation.fromBlocksAboveSea(45));
		assertEquals(TileElevation.PEAK, TileElevation.fromBlocksAboveSea(80));
	}

	@Test
	void scaleOfOneChangesNothing() {
		for (int y = -64; y < 300; y++) {
			assertEquals(TileElevation.fromBlocksAboveSea(y), TileElevation.fromBlocksAboveSea(y, 1.0F), "y " + y);
		}
	}

	@Test
	void tallTerrainStretchesTheBands() {
		// A 60-block hill is a peak in a vanilla world, but only high ground where terrain runs half again as tall.
		assertEquals(TileElevation.PEAK, TileElevation.fromBlocksAboveSea(60, 1.0F));
		assertEquals(TileElevation.HIGH, TileElevation.fromBlocksAboveSea(60, 1.5F));
		assertEquals(TileElevation.PEAK, TileElevation.fromBlocksAboveSea(75, 1.5F));
		// Below sea level stays a valley.
		assertEquals(TileElevation.VALLEY, TileElevation.fromBlocksAboveSea(-20, 2.0F));
	}
}
