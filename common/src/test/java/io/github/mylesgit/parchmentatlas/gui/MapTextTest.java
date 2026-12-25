package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MapTextTest {
	@Test
	void zoomLabelsAreRelativeToOnePixelPerBlock() {
		assertEquals("\u00D71", MapText.zoomLabel(1.0), "the default zoom");
		assertEquals("\u00D72", MapText.zoomLabel(2.0));
		assertEquals("\u00D74", MapText.zoomLabel(4.0), "the closest zoom");
		assertEquals("\u00D71/2", MapText.zoomLabel(0.5));
		assertEquals("\u00D71/32", MapText.zoomLabel(8.0 / (16 * 16)), "the furthest zoom: 8 px per 16 chunks");
	}

	@Test
	void scaleBarIsARoundLengthAtLeast40PixelsLong() {
		assertEquals(50, MapText.scaleBarBlocks(1.0), "40 blocks isn't a round 1/2/5 length");
		assertEquals(10, MapText.scaleBarBlocks(4.0));
		assertEquals(2000, MapText.scaleBarBlocks(1.0 / 32));
		assertEquals(1, MapText.scaleBarBlocks(40.0));
	}

	@Test
	void blockCountsGroupThousandsTheSameInEveryLanguage() {
		assertEquals("12,400", MapText.formatBlocks(12_400));
		assertEquals("-1,000", MapText.formatBlocks(-1000));
		assertEquals("7", MapText.formatBlocks(7));
		for (long blocks : new long[] {0, 999, 1_000, 29_999_984, -7, -999, -100_000, -1_234_567, Long.MAX_VALUE, Long.MIN_VALUE}) {
			assertEquals(String.format(java.util.Locale.ROOT, "%,d", blocks), MapText.formatBlocks(blocks));
		}
	}

	@Test
	void facingFollowsMinecraftYaw() {
		assertEquals("s", MapText.facing(0));
		assertEquals("w", MapText.facing(90));
		assertEquals("n", MapText.facing(180));
		assertEquals("e", MapText.facing(270));
		assertEquals("e", MapText.facing(-90), "yaw can be negative");
		assertEquals("n", MapText.facing(-180));
		assertEquals("ne", MapText.facing(-135));
		assertEquals("s", MapText.facing(720 + 10), "and past a full turn");
		assertEquals("sw", MapText.facing(30), "rounds to the nearest of the eight");
	}

	@Test
	void directionIsOnTheMapWithNorthUp() {
		assertEquals(0, MapText.direction(0, -100), "negative z is north");
		assertEquals(2, MapText.direction(100, 0), "east");
		assertEquals(4, MapText.direction(0, 100), "south");
		assertEquals(6, MapText.direction(-100, 0), "west");
		assertEquals(1, MapText.direction(70, -70), "north-east");
		assertEquals(7, MapText.direction(-70, -70), "north-west");
		assertEquals(0, MapText.direction(10, -100), "rounds to the nearest of the eight");
		assertEquals(-1, MapText.direction(0.2, -0.1), "no direction when standing on it");
	}

	@Test
	void arrowsPointTheirWay() {
		// The arrowhead's tip is the one inked pixel in the first row, last column, last row or first column.
		boolean[][] north = MapText.arrow(0), east = MapText.arrow(2), south = MapText.arrow(4), west = MapText.arrow(6);
		assertEquals(true, north[0][3]);
		assertEquals(true, east[3][6]);
		assertEquals(true, south[6][3]);
		assertEquals(true, west[3][0]);
		assertEquals(false, south[0][3] && south[1][2] && south[1][4], "south's head isn't at the top");
		// The diagonal arrows point into their corner.
		assertEquals(true, MapText.arrow(1)[0][6], "north-east");
		assertEquals(true, MapText.arrow(3)[6][6], "south-east");
		assertEquals(true, MapText.arrow(5)[6][0], "south-west");
		assertEquals(true, MapText.arrow(7)[0][0], "north-west");
	}

	@Test
	void tickStepsAreRoundAndFarEnoughApart() {
		assertEquals(20, MapText.tickStep(4.0, 64), "closest zoom: never below 20 blocks");
		assertEquals(100, MapText.tickStep(1.0, 64));
		assertEquals(200, MapText.tickStep(0.5, 64));
		assertEquals(1000, MapText.tickStep(1 / 8.0, 64));
	}

	@Test
	void farMarkersSitOnTheMinimapRim() {
		double[] east = MapText.rimPoint(500, 0, 40, true);
		assertEquals(40, east[0], 1e-9);
		assertEquals(0, east[1], 1e-9);
		double[] round = MapText.rimPoint(300, -300, 40, true);
		assertEquals(40, Math.hypot(round[0], round[1]), 1e-9, "on the circle");
		double[] square = MapText.rimPoint(300, -300, 40, false);
		assertEquals(40, square[0], 1e-9, "in the square's corner");
		assertEquals(-40, square[1], 1e-9);
	}
}
