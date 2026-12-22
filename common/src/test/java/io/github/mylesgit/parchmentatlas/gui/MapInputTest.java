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
	void theEditorKeepsTheHeightWhenThereIsOne() {
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{120, -45, 64}, CoordinateQuery.parseWithHeight("120 64 -45"));
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{120, -45}, CoordinateQuery.parseWithHeight("120, -45"));
		org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{-1, 3, -59}, CoordinateQuery.parseWithHeight("-0.5 -58.5 3.9"));
		assertNull(CoordinateQuery.parseWithHeight("120 99999 -45"), "no world is that tall");
		assertNull(CoordinateQuery.parseWithHeight("home"));
	}

	@Test
	void namesAreNotCoordinates() {
		assertNull(xz("village"));
		assertNull(xz("Diamonds at y=-58"));
		assertNull(xz("120"));
		assertNull(xz("1 2 3 4"));
		assertNull(xz("99999999 0"), "past the world border");
	}

	/** A badge like the atlas draws: up and to the right of the icon, 12 wide and 12 tall. */
	private static final java.util.function.IntFunction<double[]> BADGE = count -> new double[]{2, -8, 14, 4};

	@Test
	void overlappingMarkersGroupAndDistantOnesDont() {
		double[] xs = {0, 5, 100, 8, 200};
		double[] ys = {0, 3, 100, -4, 0};
		List<int[]> groups = MarkerGroups.group(xs, ys, 6, 0, BADGE);
		assertEquals(3, groups.size());
		assertEquals("[0, 1, 3]", java.util.Arrays.toString(groups.get(0)));
		assertEquals("[2]", java.util.Arrays.toString(groups.get(1)));
	}

	@Test
	void groupsDontChain() {
		// Icons 10 apart in a row each touch the next, but they don't all chain into one group.
		double[] xs = new double[20], ys = new double[20];
		for (int i = 0; i < xs.length; i++) xs[i] = i * 10;
		List<int[]> groups = MarkerGroups.group(xs, ys, 6, 0, count -> new double[]{-6, -6, 6, 6});
		org.junit.jupiter.api.Assertions.assertTrue(groups.size() > 3, "got " + groups.size());
	}

	@Test
	void markerBesideAGroupJoinsIt() {
		// 2 is clear of 0 on its own, but overlaps the group of 0 and 1 once it's drawn between them.
		double[] xs = {0, 11, 17}, ys = {0, 0, 0};
		List<int[]> groups = MarkerGroups.group(xs, ys, 6, 0, count -> new double[]{-6, -6, 6, 6});
		assertEquals(1, groups.size());
		assertEquals("[0, 1, 2]", java.util.Arrays.toString(groups.get(0)));
	}

	@Test
	void markerUnderTheCountBadgeJoinsTheGroup() {
		// 2 is clear of both icons but sits where the group's count badge goes.
		double[] xs = {0, 2, 14}, ys = {0, 0, -9};
		List<int[]> groups = MarkerGroups.group(xs, ys, 6, 0, BADGE);
		assertEquals(1, groups.size());
	}

	@Test
	void markerJustClearOfAGroupStillJoinsIt() {
		// 2 doesn't touch the group's icon, but sits within the clear space a group keeps round it.
		double[] xs = {0, 0, 14}, ys = {0, 2, 1};
		assertEquals(2, MarkerGroups.group(xs, ys, 6, 0, count -> new double[]{-6, -6, 6, 6}).size());
		assertEquals(1, MarkerGroups.group(xs, ys, 6, 4, count -> new double[]{-6, -6, 6, 6}).size());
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
			List<int[]> groups = MarkerGroups.group(xs, ys, 6, 3, BADGE);
			int count = 0;
			for (int[] g : groups) count += g.length;
			assertEquals(n, count, "every marker is in exactly one group");
			for (int a = 0; a < groups.size(); a++) {
				for (int b = a + 1; b < groups.size(); b++) {
					org.junit.jupiter.api.Assertions.assertFalse(MarkerGroups.overlap(MarkerGroups.box(groups.get(a), xs, ys, 6, 3, BADGE),
						MarkerGroups.box(groups.get(b), xs, ys, 6, 3, BADGE)), "round " + round);
				}
			}
		}
	}
}
