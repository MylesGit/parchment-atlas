package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.data.DimensionAtlas;
import io.github.mylesgit.parchmentatlas.data.TileKey;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which map regions get painted again, and when. Images are just names here. */
class RegionImagesTest {
	private static final TileKey FOREST = new TileKey(Identifier.withDefaultNamespace("forest"), null);
	private static final RegionImages.Key HERE = new RegionImages.Key(1, 0, 0);

	private final DimensionAtlas atlas = new DimensionAtlas();

	/** One map of the atlas, as a cache keeps it. */
	private final class Map {
		final List<String> released = new ArrayList<>();
		final RegionImages<String> regions;
		final DimensionAtlas.Changes changes = atlas.followChanges();
		String look = "day";
		int colors;
		boolean colored = true;

		Map(int maxRegions, int maxPending) {
			regions = new RegionImages<>(maxRegions, maxPending, released::add);
		}

		Map() {
			this(10, 10);
		}

		void frame() {
			regions.update(look, colors, colored, changes);
		}

		RegionImages.Paint ask(RegionImages.Key key) {
			regions.get(key);
			return regions.start(key);
		}

		void paint(RegionImages.Key key, String image) {
			RegionImages.Paint paint = ask(key);
			assertNotNull(paint, "needs painting");
			assertTrue(regions.accept(paint));
			regions.put(key, image);
		}
	}

	private static RegionImages.Key region(int step, int x, int z) {
		return new RegionImages.Key(step, x, z);
	}

	@Test
	void aRegionIsPaintedOnceUntilItChanges() {
		Map map = new Map();
		map.frame();
		map.paint(HERE, "first");
		map.frame();
		assertNull(map.ask(HERE));
		atlas.put(3, 3, FOREST);
		map.frame();
		assertNotNull(map.ask(HERE));
		assertEquals("first", map.regions.get(HERE), "the old image stays up until the new one is there");
	}

	@Test
	void twoMapsOfOneDimensionBothHearAChange() {
		Map minimap = new Map(), overlay = new Map();
		overlay.frame();
		RegionImages.Paint nothingThere = overlay.ask(HERE);
		overlay.regions.accept(nothingThere);
		overlay.regions.put(HERE, null);

		atlas.put(3, 3, FOREST);
		for (int i = 0; i < 3; i++) minimap.frame();
		overlay.frame();
		assertNotNull(overlay.ask(HERE), "explored while only the minimap was showing");
	}

	@Test
	void aChangeReachesItsRegionAndTheOnesItsBorderTouchesAtEveryZoom() {
		Map map = new Map();
		map.frame();
		List<RegionImages.Key> touched = List.of(region(1, 0, 0), region(1, -1, 0), region(4, 0, 0), region(4, -1, 0));
		List<RegionImages.Key> clear = List.of(region(1, 1, 0), region(1, 0, 1), region(1, 0, -1), region(4, 0, 1));
		for (RegionImages.Key key : touched) map.paint(key, "a");
		for (RegionImages.Key key : clear) map.paint(key, "a");
		// The cell of chunks 0-3 by 4-7: at one chunk per tile, two tiles from the region to the west only.
		atlas.put(1, 6, FOREST);
		map.frame();
		for (RegionImages.Key key : touched) assertNotNull(map.ask(key), key.toString());
		for (RegionImages.Key key : clear) assertNull(map.ask(key), key.toString());
	}

	@Test
	void aChangeDuringAPaintHasItPaintedAgain() {
		Map map = new Map();
		map.frame();
		RegionImages.Paint paint = map.ask(HERE);
		atlas.put(3, 3, FOREST);
		map.frame();
		assertNull(map.ask(HERE), "one paint at a time");
		assertTrue(map.regions.accept(paint));
		map.regions.put(HERE, "missed it");
		map.paint(HERE, "has it");
		assertNull(map.ask(HERE));
	}

	@Test
	void aNewLookDropsEverythingAndIgnoresPaintsInFlight() {
		Map map = new Map();
		map.frame();
		map.paint(HERE, "day");
		RegionImages.Paint old = map.ask(region(1, 1, 0));
		map.look = "night";
		map.frame();
		assertEquals(List.of("day"), map.released);
		assertFalse(map.regions.accept(old));
		map.paint(HERE, "night");
	}

	@Test
	void newlyMeasuredColorsRepaintOnlyAMapThatShowsThem() {
		Map colored = new Map(), plain = new Map();
		plain.colored = false;
		for (Map map : List.of(colored, plain)) {
			map.frame();
			map.paint(HERE, "a");
			map.colors++;
			map.frame();
			assertEquals("a", map.regions.get(HERE));
		}
		assertNotNull(colored.ask(HERE));
		assertNull(plain.ask(HERE));
	}

	@Test
	void theLeastRecentlyUsedRegionGoesFirst() {
		Map map = new Map(2, 10);
		map.frame();
		map.paint(region(1, 0, 0), "a");
		map.paint(region(1, 1, 0), "b");
		map.regions.get(region(1, 0, 0));
		RegionImages.Paint third = map.ask(region(1, 2, 0));
		assertEquals(List.of("b"), map.released);
		map.regions.get(region(1, 0, 0));
		map.regions.get(region(1, 3, 0));
		assertFalse(map.regions.accept(third), "dropped while it was being painted");
	}

	@Test
	void onlySoManyArePaintedAtOnce() {
		Map map = new Map(10, 1);
		map.frame();
		RegionImages.Paint first = map.ask(HERE);
		assertNull(map.ask(region(1, 1, 0)));
		map.regions.accept(first);
		assertNotNull(map.ask(region(1, 1, 0)));
	}

	@Test
	void knowsWhetherAnythingIsBeingPainted() {
		Map map = new Map();
		map.frame();
		assertFalse(map.regions.painting());
		RegionImages.Paint paint = map.ask(HERE);
		assertTrue(map.regions.painting());
		map.regions.accept(paint);
		assertFalse(map.regions.painting());
	}

	@Test
	void aRegionWithNothingLeftReleasesItsImage() {
		Map map = new Map();
		map.frame();
		map.paint(HERE, "a");
		map.regions.put(HERE, null);
		assertEquals(List.of("a"), map.released);
		assertNull(map.regions.get(HERE));
	}

	@Test
	void aChangeReachesEveryRegionPaintedFromIt() {
		// Zoomed out to 4 chunks per tile, a region is painted from tiles up to TileGrid.BORDER (4 tiles, 16 chunks) away.
		Map map = new Map();
		map.frame();
		RegionImages.Key next = region(4, 1, 0);
		map.paint(next, "a");
		atlas.put(4 * (RegionPainter.REGION_TILES - TileGrid.BORDER), 6, FOREST);
		map.frame();
		assertNotNull(map.ask(next));
	}
}
