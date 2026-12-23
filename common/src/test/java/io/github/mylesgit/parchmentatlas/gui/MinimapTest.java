package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import net.minecraft.resources.Identifier;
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

	private static Marker marker(int x, int z) {
		return new Marker(x, z, Identifier.withDefaultNamespace("flag"), "", false);
	}

	@Test
	void theRimShowsTheNearestMarkersNearestFirst() {
		Marker far = marker(90, 0), near = marker(0, 10), twin = marker(10, 0), middle = marker(-40, 0);
		assertEquals(List.of(near, twin, middle), Minimap.nearest(List.of(far, near, middle, twin), 0.5, 0.5, 3), "a tie keeps the list's order");
		assertEquals(List.of(near, far), Minimap.nearest(List.of(far, near), 0.5, 0.5, 5));
	}

	@Test
	void theRimMeetsTheMapWithoutAGap() {
		int[] bands = {1, 2, 3};
		for (int size : new int[] {96, 131}) {
			Minimap.View view = new Minimap.View(20, 30, size, true, 0, 0, 1, 2, 0);
			int[] pixels = MinimapRim.paint(view, bands);
			int side = size + 2 * bands.length;
			for (int y = 0; y < side; y++) {
				int[] map = view.chord(view.radius(), 30 - bands.length + y), whole = view.chord(view.radius() + bands.length, 30 - bands.length + y);
				for (int x = 0; x < side; x++) {
					int at = 20 - bands.length + x;
					boolean leather = whole != null && at >= whole[0] && at < whole[1] && (map == null || at < map[0] || at >= map[1]);
					assertEquals(leather, pixels[y * side + x] != 0, x + ", " + y);
				}
			}
			assertEquals(1, pixels[side / 2]);
			assertEquals(3, pixels[2 * side + side / 2]);
		}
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
