package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MapViewTest {
	/** A 200x100 map at (17, 11) in a book at (40, 30) on screen, unscaled, GUI scale 2. */
	private static MapView at(double centerX, double centerZ, double pixelsPerBlock) {
		return MapView.of(17, 11, 200, 100, centerX, centerZ, pixelsPerBlock, 40, 30, 1.0, 2.0);
	}

	@Test
	void theCenterIsInTheMiddleOfTheMap() {
		MapView view = at(0, 0, 1);
		assertEquals(117, view.worldToBookX(0), 1e-9);
		assertEquals(61, view.worldToBookY(0), 1e-9);
		assertEquals(217, view.right());
		assertEquals(111, view.bottom());
	}

	@Test
	void worldAndBookPositionsRoundTrip() {
		MapView view = at(123.37, -45.81, 0.25);
		for (double world : new double[]{-1000, -1, 0, 0.5, 77.25, 4096}) {
			assertEquals(world, view.bookToWorldX(view.worldToBookX(world)), 1e-9);
			assertEquals(world, view.bookToWorldZ(view.worldToBookY(world)), 1e-9);
		}
	}

	@Test
	void world0LandsOnAWholeScreenPixel() {
		// Screen pixels are half a book pixel at GUI scale 2; a center a third of a block off would land between them.
		for (double center : new double[]{0, 1.0 / 3, 10.7, -3.14159}) {
			MapView view = at(center, center, 1);
			double screenX = (40 + view.worldToBookX(0)) * 2, screenY = (30 + view.worldToBookY(0)) * 2;
			assertEquals(Math.rint(screenX), screenX, 1e-9);
			assertEquals(Math.rint(screenY), screenY, 1e-9);
			assertTrue(Math.abs(view.snapX()) <= 0.25 + 1e-9, "never more than half a screen pixel");
		}
	}

	@Test
	void theGridOffsetIsTheFractionOfABookPixelWorld0SitsAt() {
		MapView view = at(0.25, 0, 1);
		double at = view.worldToBookX(0);
		assertEquals(at - Math.floor(at), view.gridX(), 1e-6);
	}
}
