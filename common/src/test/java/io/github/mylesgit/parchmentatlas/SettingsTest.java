package io.github.mylesgit.parchmentatlas;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The settings table: ranges, stepping, resets and repairs, without the game. */
class SettingsTest {
	@Test
	void everySettingNamesARealFieldOnce() throws Exception {
		Set<String> names = new HashSet<>();
		for (Settings.Setting s : Settings.all()) {
			assertTrue(names.add(s.name()), "listed once: " + s.name());
			AtlasConfig.class.getField(s.name());
		}
	}

	@Test
	void everyDefaultIsInRange() {
		AtlasConfig c = new AtlasConfig();
		for (Settings.Setting s : Settings.all()) {
			int v = s.get(c);
			assertTrue(v >= s.min() && v <= s.max(), s.name() + " = " + v);
		}
	}

	@Test
	void steppingWrapsAroundBothWays() {
		AtlasConfig c = new AtlasConfig();
		c.biomeBlend = 3;
		Settings.BIOME_BLEND.step(c, 1);
		assertEquals(0, c.biomeBlend);
		Settings.BIOME_BLEND.step(c, -1);
		assertEquals(3, c.biomeBlend);
		c.darkMode = false;
		Settings.DARK_MODE.step(c, 1);
		assertTrue(c.darkMode);
	}

	@Test
	void aHandEditedBookSizeStepsToItsNeighbor() {
		AtlasConfig c = new AtlasConfig();
		c.bookSize = 72;
		Settings.BOOK_SIZE.step(c, 1);
		assertEquals(80, c.bookSize);
		c.bookSize = 72;
		Settings.BOOK_SIZE.step(c, -1);
		assertEquals(70, c.bookSize);
		Settings.BOOK_SIZE.step(c, -1);
		assertEquals(100, c.bookSize, "wraps to the largest");
	}

	@Test
	void settingAValueKeepsItInRange() {
		AtlasConfig c = new AtlasConfig();
		Settings.MINIMAP_ZOOM.set(c, 99);
		assertEquals(AtlasConfig.MINIMAP_ZOOMS.length - 1, c.minimapZoom);
		Settings.BIOME_BLEND.set(c, -4);
		assertEquals(0, c.biomeBlend);
	}

	@Test
	void flippingKeepsAStrongerSettingUntilItIsTurnedOff() {
		AtlasConfig c = new AtlasConfig();
		c.trails = 2;
		Settings.TRAILS.flip(c);
		assertEquals(0, c.trails);
		Settings.TRAILS.flip(c);
		assertEquals(1, c.trails);
	}

	@Test
	void resettingATabLeavesTheOthersAlone() {
		AtlasConfig c = new AtlasConfig();
		c.trails = 0;
		c.trailLength = 3;
		c.minimap = true;
		Settings.reset(c, Settings.Tab.TRAILS);
		AtlasConfig defaults = new AtlasConfig();
		assertEquals(defaults.trails, c.trails);
		assertEquals(defaults.trailLength, c.trailLength);
		assertTrue(c.minimap);
	}

	@Test
	void aHandEditedFileIsRepaired() {
		AtlasConfig c = new AtlasConfig();
		c.biomeBlend = 9;
		c.markerSize = null;
		c.minimapShape = null;
		c.minimapBorder = null;
		c.bookSize = 12;
		c.autosaveMinutes = 500;
		c.recentMarkers = null;
		c.sanitized();
		assertEquals(3, c.biomeBlend);
		assertEquals(AtlasConfig.MarkerSize.NORMAL, c.markerSize);
		assertEquals(AtlasConfig.MinimapShape.SQUARE, c.minimapShape);
		assertEquals(AtlasConfig.MinimapBorder.OPEN_PAGE, c.minimapBorder);
		assertEquals(50, c.bookSize);
		assertEquals(60, c.autosaveMinutes);
		assertTrue(c.recentMarkers.isEmpty());
	}

	@Test
	void onlyTheThemeRepaintsTheArt() {
		int[] calls = {0};
		Settings.onThemeChange(() -> calls[0]++);
		AtlasConfig c = new AtlasConfig();
		Settings.TORN_EDGE.flip(c);
		assertEquals(0, calls[0]);
		Settings.DARK_MODE.flip(c);
		assertEquals(1, calls[0]);
		Settings.DARK_MODE.set(c, c.darkMode ? 1 : 0);
		assertEquals(1, calls[0], "setting the same value changes nothing");
		assertFalse(Settings.on(Settings.Tab.MAP).isEmpty());
	}

	@Test
	void everyDefaultIsOneOfTheListedChoices() {
		AtlasConfig c = new AtlasConfig();
		for (Settings.Setting s : Settings.all()) {
			int v = s.get(c);
			assertTrue(java.util.Arrays.stream(s.values()).anyMatch(x -> x == v), s.name() + " = " + v + " isn't among its choices");
		}
		assertEquals(java.util.List.of(0, 1, 2, 3), java.util.Arrays.stream(Settings.BIOME_BLEND.values()).boxed().toList());
		assertEquals(java.util.List.of(0, 25, 50, 75, 100), java.util.Arrays.stream(Settings.MINIMAP_RIM_OPACITY.values()).boxed().toList());
	}

	@Test
	void aSettingCountsAsChangedUntilItsReset() {
		AtlasConfig c = new AtlasConfig();
		for (Settings.Setting s : Settings.all()) assertFalse(s.isChanged(c), s.name() + " changed in a fresh config");
		Settings.LABEL_SIZE.step(c, 1);
		assertTrue(Settings.LABEL_SIZE.isChanged(c));
		Settings.LABEL_SIZE.reset(c);
		assertFalse(Settings.LABEL_SIZE.isChanged(c));
	}
}
