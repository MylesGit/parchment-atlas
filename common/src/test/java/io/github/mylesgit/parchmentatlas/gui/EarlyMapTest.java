package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which map regions are painted before the atlas is opened. */
class EarlyMapTest {
	private static final int W = 400, H = 300;

	/** The regions an open atlas would show. */
	private static HashSet<EarlyMap.Place> seen(int zoom, double x, double z) {
		int step = MapCamera.ZOOM_LEVELS[zoom][1];
		MapCamera camera = new MapCamera();
		camera.setMap(AtlasScreen.MAP_X, AtlasScreen.MAP_Y, W, H);
		int before = camera.zoom();
		camera.zoomBy(zoom - before);
		camera.setCenter(x, z);
		MapView.Regions regions = camera.view(0, 0, 1, 1).regions(256 * step, 1, 0);
		camera.zoomBy(before - zoom); // the next camera starts where this one stops
		HashSet<EarlyMap.Place> places = new HashSet<>();
		for (int rz = regions.minZ(); rz <= regions.maxZ(); rz++) {
			for (int rx = regions.minX(); rx <= regions.maxX(); rx++) places.add(new EarlyMap.Place(step, rx, rz));
		}
		return places;
	}

	@Test
	void theViewYouWouldOpenComesFirstThenTheOnesFartherOut() {
		double x = 1234.5, z = -871.5;
		List<EarlyMap.Place> places = EarlyMap.places(4, W, H, x, z);
		int at = 0;
		for (int zoom = 4; zoom >= 2; zoom--) {
			HashSet<EarlyMap.Place> seen = seen(zoom, x, z);
			assertEquals(seen, new HashSet<>(places.subList(at, at + seen.size())), "zoom " + zoom);
			at += seen.size();
		}
	}

	@Test
	void theMiddleOfTheMapComesFirst() {
		EarlyMap.Place first = EarlyMap.places(4, 3 * 128 - 2, 3 * 128 - 2, 128, 128).getFirst();
		assertEquals(new EarlyMap.Place(1, 0, 0), first);
	}

	@Test
	void aHugeMapGetsNoMoreThanItsShareOfTheCache() {
		assertEquals(EarlyMap.MAX_REGIONS, EarlyMap.places(4, 1700, 900, 0, 0).size());
	}

	@Test
	void theFarthestZoomIsTheLast() {
		List<EarlyMap.Place> places = EarlyMap.places(0, W, H, 0, 0);
		assertTrue(places.stream().allMatch(place -> place.step() == 16));
	}
}
