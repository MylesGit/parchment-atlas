package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rim markers on the minimap move apart instead of overlapping; the rest of the minimap needs the game. */
class MinimapTest {
	private static double apart(double a, double b) {
		return Math.abs(Math.atan2(Math.sin(a - b), Math.cos(a - b)));
	}

	@Test
	void aRimMarkerWithRoomStaysWhereItPoints() {
		assertEquals(1.0, Minimap.spread(1.0, List.of(2.0), 0.2), 1e-9);
	}

	@Test
	void crowdedRimMarkersFanOut() {
		double gap = 0.25;
		List<Double> placed = new ArrayList<>();
		for (double angle : new double[]{0.5, 0.52, 0.48, 0.5, 0.51}) placed.add(Minimap.spread(angle, placed, gap));
		for (int i = 0; i < placed.size(); i++) {
			for (int j = i + 1; j < placed.size(); j++) {
				assertTrue(apart(placed.get(i), placed.get(j)) >= gap - 1e-9, placed.toString());
			}
		}
	}

	@Test
	void spreadingWorksAcrossTheWrapAtWest() {
		List<Double> placed = new ArrayList<>(List.of(Math.PI - 0.01));
		double moved = Minimap.spread(-Math.PI + 0.01, placed, 0.2);
		assertTrue(apart(moved, placed.getFirst()) >= 0.2 - 1e-9);
	}
}
