package io.github.mylesgit.parchmentatlas.render;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The torn edge: only near the explored border, and continuous across regions. */
class TornEdgeTest {
	private static final int W = RegionPainter.REGION_PX;
	private static final int ART = 0xFF3B2412;

	private static int[] filled() {
		int[] pixels = new int[W * W];
		Arrays.fill(pixels, ART);
		return pixels;
	}

	@Test
	void fullyExploredRegionIsUntouched() {
		int[] pixels = filled();
		TornEdge.apply(pixels, (x, z) -> true, 0, 0, false);
		assertArrayEquals(filled(), pixels);
	}

	@Test
	void farFromExplorationNothingIsDrawn() {
		int[] pixels = new int[W * W];
		TornEdge.apply(pixels, (x, z) -> x < -40, 0, 0, false);
		assertArrayEquals(new int[W * W], pixels);
	}

	@Test
	void edgeFollowsTheBorderOfExploredTiles() {
		// Left half explored: the tear wanders near x = 128, never far from it.
		int[] pixels = filled();
		TornEdge.apply(pixels, (x, z) -> x < 8, 0, 0, false);
		for (int y = 0; y < W; y++) {
			assertEquals(ART, pixels[y * W + 100], "explored art well inside stays");
			assertEquals(0, pixels[y * W + 160], "far past the tear the page shows");
			int changed = 0;
			for (int x = 120; x < 140; x++) if (pixels[y * W + x] != ART) changed++;
			assertTrue(changed > 0, "the tear and its shadow sit near the border on row " + y);
		}
	}

	@Test
	void tearIsNotAStraightLine() {
		int[] pixels = filled();
		TornEdge.apply(pixels, (x, z) -> x < 8, 0, 0, false);
		int first = -1;
		boolean differs = false;
		for (int y = 0; y < W; y++) {
			int edge = 110;
			while (edge < W && (pixels[y * W + edge] >>> 24) >= 0x80) edge++;
			if (first < 0) first = edge;
			else if (edge != first) differs = true;
		}
		assertTrue(differs);
	}

	@Test
	void shadowCrossesIntoTheNextRegion() {
		// Explored up to the region border: the region to the right has nothing explored but still gets the shadow.
		int[] right = new int[W * W];
		TornEdge.apply(right, (x, z) -> x < 16, 1, 0, false);
		int touched = 0;
		for (int y = 0; y < W; y++) if (right[y * W] != 0 || right[y * W + 2] != 0) touched++;
		assertTrue(touched > W / 2);
		for (int y = 0; y < W; y++) assertEquals(0, right[y * W + 40]);
	}

	@Test
	void paintingIsDeterministic() {
		// The tear depends only on map position, which is what lets neighboring regions meet without a seam.
		TornEdge.Explored explored = (x, z) -> x < 16 + (z % 3 == 0 ? 1 : 0);
		int[] a = new int[W * W], b = new int[W * W];
		Arrays.fill(a, ART);
		Arrays.fill(b, ART);
		TornEdge.apply(a, explored, 1, 0, false);
		TornEdge.apply(b, explored, 1, 0, false);
		assertArrayEquals(a, b, "painting is deterministic");
		assertNotEquals(TornEdge.noise(10, 10), TornEdge.noise(40, 10));
	}

	@Test
	void distancesCountSteps() {
		boolean[] inside = new boolean[5 * 5];
		inside[12] = true; // the middle
		int[] d = TornEdge.distances(inside, 5, false, 9);
		assertEquals(0, d[12]);
		assertEquals(1, d[11]);
		assertEquals(1, d[6]);
		assertEquals(2, d[0]);
	}
}
