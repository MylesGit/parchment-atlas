package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Panning and zooming the atlas, without the game. */
class MapCameraTest {
	private static MapCamera camera() {
		MapCamera camera = new MapCamera();
		camera.setMap(17, 11, 400, 300);
		while (!camera.closest()) camera.zoomBy(1);
		camera.zoomBy(MapCamera.DEFAULT_ZOOM - MapCamera.CLOSEST);
		return camera;
	}

	@Test
	void draggingMovesTheMapWithTheMouse() {
		MapCamera c = camera();
		c.setCenter(100, 200);
		double before = c.view(0, 0, 1, 1).worldToBookX(150);
		c.pan(10, 0);
		assertEquals(before + 10, c.view(0, 0, 1, 1).worldToBookX(150), 1e-9);
		assertEquals(200, c.centerZ(), 1e-9);
	}

	@Test
	void zoomingAtTheCursorKeepsThePointUnderItInPlace() {
		MapCamera c = camera();
		c.setCenter(-37.5, 812.25);
		double bx = 60, by = 250;
		MapView before = c.view(0, 0, 1, 1);
		double wx = before.bookToWorldX(bx), wz = before.bookToWorldZ(by);
		c.zoomAt(1, bx, by);
		MapView after = c.view(0, 0, 1, 1);
		assertEquals(before.pixelsPerBlock() * 2, after.pixelsPerBlock(), 1e-9);
		// Within the view's whole-screen-pixel nudge.
		assertEquals(wx, after.bookToWorldX(bx), 1 / after.pixelsPerBlock());
		assertEquals(wz, after.bookToWorldZ(by), 1 / after.pixelsPerBlock());
	}

	@Test
	void zoomStopsAtBothEnds() {
		MapCamera c = camera();
		c.zoomBy(100);
		assertTrue(c.closest());
		assertEquals(MapCamera.CLOSEST, c.zoom());
		c.zoomBy(-100);
		assertTrue(c.farthest());
		assertEquals(0, c.zoom(), "a small map can zoom all the way out");
	}

	@Test
	void aHugeMapCannotZoomOutSoFarThatItShowsTooManyRegions() {
		MapCamera c = new MapCamera();
		c.setMap(0, 0, 8000, 5000);
		c.zoomBy(-100);
		assertTrue(c.zoom() > 0);
		int regionPixels = 16 * MapCamera.ZOOM_LEVELS[c.zoom()][0];
		assertTrue((8000 / regionPixels + 2) * (5000 / regionPixels + 2) <= MapCamera.MAX_VISIBLE_REGIONS);
	}

	@Test
	void centeringUsesThePartOfTheMapYouCanSee() {
		MapCamera c = camera();
		c.centerOn(500, 600, 17);
		assertEquals(500, c.centerX(), 1e-9);
		// With the list covering the left 120 book pixels, the spot goes in the middle of what's left.
		c.centerOn(500, 600, 17 + 120);
		assertEquals(17 + 120 + (400 - 120) / 2.0, c.view(0, 0, 1, 1).worldToBookX(500), 0.5);
		assertEquals(600, c.centerZ(), 1e-9);
	}

	@Test
	void arrowKeysPanAFixedDistanceOnScreenAtAnyZoom() {
		MapCamera c = camera();
		c.setCenter(0, 0);
		c.pan(-24, 0);
		double near = c.centerX();
		c.setCenter(0, 0);
		c.zoomBy(-2);
		c.pan(-24, 0);
		assertEquals(near * 4, c.centerX(), 1e-9);
		assertFalse(c.unplaced());
	}

	@Test
	void aWheelNotchIsOneStepAndTouchpadScrollingAddsUp() {
		MapCamera c = camera();
		assertEquals(1, c.wheelSteps(1));
		assertEquals(-1, c.wheelSteps(-1));
		assertEquals(0, c.wheelSteps(0.4));
		assertEquals(0, c.wheelSteps(0.4));
		assertEquals(1, c.wheelSteps(0.4), "three small swipes make one step");
		assertEquals(0, c.wheelSteps(-0.5), "turning back starts again rather than undoing what's left over");
		assertEquals(-1, c.wheelSteps(-0.5));
		assertEquals(3, c.wheelSteps(3), "a fast flick of a free-spinning wheel");
	}
}
