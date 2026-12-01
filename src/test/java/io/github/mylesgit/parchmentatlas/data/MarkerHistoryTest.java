package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkerHistoryTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");

	private static AtlasStorage storage() throws Exception {
		return new AtlasStorage("test", Files.createTempDirectory("aam-history"));
	}

	private static Marker marker(String label) {
		return new Marker(10, 20, Identifier.withDefaultNamespace("point"), label, 0xFFFFFF);
	}

	@Test
	void undoAndRedoAnAdd() throws Exception {
		AtlasStorage s = storage();
		Marker home = marker("Home");
		s.history().add(s, OVERWORLD, home);
		assertEquals(MarkerHistory.Kind.ADD, s.history().undo(s).kind());
		assertTrue(s.getMarkers(OVERWORLD).isEmpty());
		s.history().redo(s);
		assertEquals(List.of(home), s.getMarkers(OVERWORLD));
	}

	@Test
	void undoADeleteBringsBackTheSameMarker() throws Exception {
		AtlasStorage s = storage();
		Marker home = marker("Home").withTask(Marker.Task.OPEN);
		s.addMarker(OVERWORLD, home);
		s.history().delete(s, OVERWORLD, home);
		s.history().undo(s);
		assertEquals(List.of(home), s.getMarkers(OVERWORLD), "same id, label and to-do state");
		s.history().redo(s);
		assertTrue(s.getMarkers(OVERWORLD).isEmpty());
	}

	@Test
	void undoAnEditAndACheckOff() throws Exception {
		AtlasStorage s = storage();
		Marker chest = marker("Chest").withTask(Marker.Task.OPEN);
		s.addMarker(OVERWORLD, chest);
		Marker renamed = chest.edited(10, 20, chest.icon(), "Unlooted chest", 0xFF0000, Marker.Task.OPEN);
		s.history().edit(s, OVERWORLD, chest, renamed);
		Marker done = renamed.withTask(Marker.Task.DONE);
		s.history().edit(s, OVERWORLD, renamed, done);
		assertEquals(MarkerHistory.Kind.CHECK, s.history().nextUndo().kind());
		s.history().undo(s);
		assertEquals(renamed, s.getMarkers(OVERWORLD).getFirst());
		assertEquals(MarkerHistory.Kind.EDIT, s.history().undo(s).kind());
		assertEquals(chest, s.getMarkers(OVERWORLD).getFirst());
		assertNull(s.history().undo(s), "nothing left");
	}

	@Test
	void aNewChangeClearsRedoAndUnchangedEditsAreNotRecorded() throws Exception {
		AtlasStorage s = storage();
		Marker a = marker("A"), b = marker("B");
		s.history().add(s, OVERWORLD, a);
		s.history().undo(s);
		s.history().add(s, OVERWORLD, b);
		assertNull(s.history().nextRedo());
		s.history().edit(s, OVERWORLD, b, b);
		assertEquals(MarkerHistory.Kind.ADD, s.history().nextUndo().kind(), "saving without changes isn't a step");
	}

	@Test
	void changesRememberTheirDimensionAndOtherMarkersAreLeftAlone() throws Exception {
		AtlasStorage s = storage();
		Marker hub = marker("Hub"), other = marker("Other");
		s.history().add(s, NETHER, hub);
		s.addMarker(NETHER, other); // e.g. a death marker, added automatically
		assertEquals(NETHER, s.history().undo(s).dimension());
		assertEquals(List.of(other), s.getMarkers(NETHER));
	}

	@Test
	void keepsTheLatestHundredChanges() throws Exception {
		AtlasStorage s = storage();
		for (int i = 0; i < MarkerHistory.LIMIT + 20; i++) s.history().add(s, OVERWORLD, marker("M" + i));
		int undone = 0;
		while (s.history().undo(s) != null) undone++;
		assertEquals(MarkerHistory.LIMIT, undone);
		assertEquals(20, s.getMarkers(OVERWORLD).size());
	}
}
