package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class MapInputTest {
	private static String xz(String text) {
		int[] r = CoordinateQuery.parse(text);
		return r == null ? null : r[0] + "," + r[1];
	}

	@Test
	void coordinatesInTheUsualForms() {
		assertEquals("120,-45", xz("120 -45"));
		assertEquals("120,-45", xz("120, -45"));
		assertEquals("120,-45", xz(" 120,-45 "));
		assertEquals("120,-45", xz("120 64 -45"), "x y z, as F3 shows: the middle one is height");
		assertEquals("-1,3", xz("-0.5 3.9"));
	}

	@Test
	void namesAreNotCoordinates() {
		assertNull(xz("village"));
		assertNull(xz("Diamonds at y=-58"));
		assertNull(xz("120"));
		assertNull(xz("1 2 3 4"));
		assertNull(xz("99999999 0"), "past the world border");
	}

	@Test
	void overlappingMarkersGroupAndDistantOnesDont() {
		double[] xs = {0, 5, 100, 8, 200};
		double[] ys = {0, 3, 100, -4, 0};
		List<int[]> groups = MarkerGroups.group(xs, ys, 12);
		assertEquals(3, groups.size());
		assertEquals("[0, 1, 3]", java.util.Arrays.toString(groups.get(0)));
		assertEquals("[2]", java.util.Arrays.toString(groups.get(1)));
	}

	@Test
	void groupsDontChain() {
		// 0-1 and 1-2 are close, but 0-2 aren't: 2 starts its own group rather than chaining across the map.
		List<int[]> groups = MarkerGroups.group(new double[]{0, 10, 20}, new double[]{0, 0, 0}, 12);
		assertEquals(2, groups.size());
	}

	@Test
	void markerBesideAGroupJoinsIt() {
		// 2 is too far from 0 to join its group on the first look, but sits right by where that group is drawn.
		double[] xs = {0, 11, 13}, ys = {0, 0, 6};
		List<int[]> groups = MarkerGroups.group(xs, ys, 12);
		assertEquals(1, groups.size());
		assertEquals("[0, 1, 2]", java.util.Arrays.toString(groups.get(0)));
	}

	@Test
	void nothingDrawnOverlaps() {
		java.util.Random random = new java.util.Random(7);
		for (int round = 0; round < 50; round++) {
			int n = 5 + random.nextInt(60);
			double[] xs = new double[n], ys = new double[n];
			for (int i = 0; i < n; i++) {
				xs[i] = random.nextDouble() * 150;
				ys[i] = random.nextDouble() * 150;
			}
			List<int[]> groups = MarkerGroups.group(xs, ys, 16);
			int count = 0;
			for (int[] g : groups) count += g.length;
			assertEquals(n, count, "every marker is in exactly one group");
			for (int a = 0; a < groups.size(); a++) {
				for (int b = a + 1; b < groups.size(); b++) {
					double[] ca = MarkerGroups.center(groups.get(a), xs, ys), cb = MarkerGroups.center(groups.get(b), xs, ys);
					org.junit.jupiter.api.Assertions.assertTrue(Math.hypot(ca[0] - cb[0], ca[1] - cb[1]) >= 16, "round " + round);
				}
			}
		}
	}
}
