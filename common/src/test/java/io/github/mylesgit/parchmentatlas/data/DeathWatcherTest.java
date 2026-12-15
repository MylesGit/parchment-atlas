package io.github.mylesgit.parchmentatlas.data;

import io.github.mylesgit.parchmentatlas.AtlasConfig;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Death markers from the death location the game reports, without the game. */
class DeathWatcherTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");
	private static final Identifier SKULL = Identifier.withDefaultNamespace("skull");

	@Test
	void aDeathFromBeforeTheAtlasOpenedGetsNoMarker() {
		Markers markers = new Markers();
		DeathWatcher watcher = new DeathWatcher(SKULL);
		DeathWatcher.Death old = new DeathWatcher.Death(OVERWORLD, 5, 64, 5);
		watcher.observe(old, AtlasConfig.DeathMarkers.ALL, markers);
		watcher.observe(old, AtlasConfig.DeathMarkers.ALL, markers);
		assertTrue(markers.in(OVERWORLD).isEmpty());
		assertNull(watcher.takeNotice());
	}

	@Test
	void aNewDeathIsMarkedOnceAtItsHeightWithANotice() {
		Markers markers = new Markers();
		DeathWatcher watcher = new DeathWatcher(SKULL);
		watcher.observe(null, AtlasConfig.DeathMarkers.ALL, markers);
		DeathWatcher.Death death = new DeathWatcher.Death(NETHER, 10, 40, -3);
		watcher.observe(death, AtlasConfig.DeathMarkers.ALL, markers);
		watcher.observe(death, AtlasConfig.DeathMarkers.ALL, markers);
		assertEquals(1, markers.in(NETHER).size());
		Marker m = markers.in(NETHER).getFirst();
		assertTrue(m.death());
		assertEquals(40, m.y().getAsInt());
		DeathWatcher.Notice notice = watcher.takeNotice();
		assertNotNull(notice);
		assertEquals(NETHER, notice.dimension());
		assertNull(watcher.takeNotice(), "shown once");
		assertNull(markers.nextUndo(), "not something you did, so not on the undo history");
	}

	@Test
	void latestOnlyKeepsOneSkullAndOffKeepsNone() {
		Markers markers = new Markers();
		DeathWatcher watcher = new DeathWatcher(SKULL);
		watcher.observe(null, AtlasConfig.DeathMarkers.LATEST, markers);
		watcher.observe(new DeathWatcher.Death(OVERWORLD, 1, 64, 1), AtlasConfig.DeathMarkers.LATEST, markers);
		watcher.observe(new DeathWatcher.Death(NETHER, 2, 64, 2), AtlasConfig.DeathMarkers.LATEST, markers);
		assertTrue(markers.in(OVERWORLD).isEmpty());
		assertEquals(1, markers.in(NETHER).size());
		watcher.observe(new DeathWatcher.Death(NETHER, 3, 64, 3), AtlasConfig.DeathMarkers.OFF, markers);
		assertEquals(2, markers.in(NETHER).getFirst().x(), "with markers off, the old one stays and no new one comes");
	}
}
