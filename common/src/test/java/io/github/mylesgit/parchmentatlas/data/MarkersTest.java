package io.github.mylesgit.parchmentatlas.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class MarkersTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
	private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");

	private static Markers storage() {
		return new Markers();
	}

	private static Marker marker(String label) {
		return new Marker(10, 20, Identifier.withDefaultNamespace("point"), label, false);
	}

	private static Markers.Change change(Markers.Step step) {
		return assertInstanceOf(Markers.Change.class, step);
	}

	@Test
	void undoAndRedoAnAdd() {
		Markers s = storage();
		Marker home = marker("Home");
		s.add(OVERWORLD, home);
		assertEquals(Markers.Kind.ADD, change(s.undo()).kind());
		assertTrue(s.in(OVERWORLD).isEmpty());
		s.redo();
		assertEquals(List.of(home), s.in(OVERWORLD));
	}

	@Test
	void undoADeleteBringsBackTheSameMarker() {
		Markers s = storage();
		Marker home = marker("Home").withTask(Marker.Task.OPEN);
		s.add(OVERWORLD, home);
		s.delete(OVERWORLD, home);
		s.undo();
		assertEquals(List.of(home), s.in(OVERWORLD), "same id, label and to-do state");
		s.redo();
		assertTrue(s.in(OVERWORLD).isEmpty());
	}

	@Test
	void everyChangeCountsAsANewVersion() {
		Markers s = storage();
		Marker home = marker("Home"), renamed = home.edited(10, 20, home.icon(), "Base", false, Marker.Task.NONE), other = marker("Mine");
		List<Runnable> changes = List.of(() -> s.add(OVERWORLD, home), () -> s.edit(OVERWORLD, home, renamed), s::undo, s::redo,
			() -> s.delete(OVERWORLD, renamed), () -> s.importNew(Map.of(NETHER, List.of(other))), () -> s.takeBack(Map.of(NETHER, List.of(other))),
			() -> s.addDeath(NETHER, other, true), () -> s.load(NETHER, marker("Loaded")), s::clear);
		for (int i = 0; i < changes.size(); i++) {
			int before = s.version();
			changes.get(i).run();
			assertTrue(s.version() > before, "change " + i);
		}
		int before = s.version();
		s.markSaved();
		s.in(OVERWORLD);
		assertEquals(before, s.version());
	}

	@Test
	void undoAnEditAndACheckOff() {
		Markers s = storage();
		Marker chest = marker("Chest").withTask(Marker.Task.OPEN);
		s.add(OVERWORLD, chest);
		Marker renamed = chest.edited(10, 20, chest.icon(), "Unlooted chest", true, Marker.Task.OPEN);
		s.edit(OVERWORLD, chest, renamed);
		Marker done = renamed.withTask(Marker.Task.DONE);
		s.edit(OVERWORLD, renamed, done);
		assertEquals(Markers.Kind.CHECK, change(s.nextUndo()).kind());
		s.undo();
		assertEquals(renamed, s.in(OVERWORLD).getFirst());
		assertEquals(Markers.Kind.EDIT, change(s.undo()).kind());
		assertEquals(chest, s.in(OVERWORLD).getFirst());
		assertEquals(Markers.Kind.ADD, change(s.undo()).kind());
		assertNull(s.undo(), "nothing left");
	}

	@Test
	void toDoChangesAreToldApart() {
		Marker plain = marker("Chest"), open = plain.withTask(Marker.Task.OPEN), done = plain.withTask(Marker.Task.DONE);
		assertEquals(Markers.Kind.MAKE_TODO, kindOfEdit(plain, open));
		assertEquals(Markers.Kind.MAKE_PLAIN, kindOfEdit(open, plain));
		assertEquals(Markers.Kind.MAKE_PLAIN, kindOfEdit(done, plain));
		assertEquals(Markers.Kind.CHECK, kindOfEdit(open, done));
		assertEquals(Markers.Kind.REOPEN, kindOfEdit(done, open));
		assertEquals(Markers.Kind.EDIT, kindOfEdit(plain, open.withNote("silk touch")), "more than the to-do changed");
	}

	/** The kind recorded for an edit, checking that undo and redo report the same one. */
	private static Markers.Kind kindOfEdit(Marker before, Marker after) {
		Markers s = storage();
		s.add(OVERWORLD, before);
		s.edit(OVERWORLD, before, after);
		Markers.Kind kind = change(s.undo()).kind();
		assertEquals(before, s.in(OVERWORLD).getFirst());
		assertEquals(kind, s.redo().kind());
		assertEquals(after, s.in(OVERWORLD).getFirst());
		return kind;
	}

	@Test
	void aNewChangeClearsRedoAndUnchangedEditsAreNotRecorded() {
		Markers s = storage();
		Marker a = marker("A"), b = marker("B");
		s.add(OVERWORLD, a);
		s.undo();
		s.add(OVERWORLD, b);
		assertNull(s.nextRedo());
		s.edit(OVERWORLD, b, b);
		assertEquals(Markers.Kind.ADD, change(s.nextUndo()).kind(), "saving without changes isn't a step");
	}

	@Test
	void changesRememberTheirDimensionAndOtherMarkersAreLeftAlone() {
		Markers s = storage();
		Marker hub = marker("Hub"), other = marker("Other");
		s.add(NETHER, hub);
		s.addDeath(NETHER, other, false); // added automatically, so not on the history
		assertEquals(NETHER, change(s.undo()).dimension());
		assertEquals(List.of(other), s.in(NETHER));
	}

	@Test
	void keepsTheLatestHundredChanges() {
		Markers s = storage();
		for (int i = 0; i < Markers.LIMIT + 20; i++) s.add(OVERWORLD, marker("M" + i));
		int undone = 0;
		while (s.undo() != null) undone++;
		assertEquals(Markers.LIMIT, undone);
		assertEquals(20, s.in(OVERWORLD).size());
	}

	@Test
	void undoingAnEditDoesNotBringBackADeathMarkerThatLatestOnlyRemoved() {
		Markers s = storage();
		Marker first = Marker.death(1, 64, 2, Identifier.withDefaultNamespace("skull"));
		s.addDeath(OVERWORLD, first, true);
		s.edit(OVERWORLD, first, first.edited(1, 2, first.icon(), "Lost my gear", false, Marker.Task.NONE));
		Marker second = Marker.death(50, 64, 60, Identifier.withDefaultNamespace("skull"));
		s.addDeath(OVERWORLD, second, true);
		s.undo();
		assertEquals(List.of(second), s.in(OVERWORLD));
	}

	@Test
	void anImportIsOneStepAndOnlyAddsWhatIsNew() {
		Markers s = storage();
		Marker home = marker("Home");
		s.add(OVERWORLD, home);
		Marker hub = marker("Hub"), farm = new Marker(5, 5, Identifier.withDefaultNamespace("point"), "Farm", false);
		Map<Identifier, List<Marker>> added = s.importNew(Map.of(OVERWORLD, List.of(home, farm), NETHER, List.of(hub)));
		assertEquals(2, added.values().stream().mapToInt(List::size).sum());
		assertEquals(Markers.Kind.IMPORT, change(s.nextUndo()).kind());
		assertEquals(2, change(s.nextUndo()).count());
		s.undo();
		assertEquals(List.of(home), s.in(OVERWORLD));
		assertTrue(s.in(NETHER).isEmpty());
		s.redo();
		assertEquals(List.of(home, farm), s.in(OVERWORLD));
		assertEquals(List.of(hub), s.in(NETHER));
	}

	@Test
	void takingBackASharedMapAlsoDropsItsUndoStep() {
		Markers s = storage();
		Marker home = marker("Home");
		s.add(OVERWORLD, home);
		Map<Identifier, List<Marker>> added = s.importNew(Map.of(NETHER, List.of(marker("Hub"))));
		s.takeBack(added);
		assertTrue(s.in(NETHER).isEmpty());
		assertEquals(Markers.Kind.ADD, change(s.nextUndo()).kind());
	}

	@Test
	void otherStepsAreUndoneInTurnWithMarkerChanges() {
		Markers s = storage();
		List<String> takenBack = new ArrayList<>();
		s.add(OVERWORLD, marker("Before"));
		s.recordOther(() -> takenBack.add("map"), "undone");
		Marker chest = marker("Chest");
		s.add(OVERWORLD, chest);
		s.edit(OVERWORLD, chest, chest.withTask(Marker.Task.OPEN));
		s.undo();
		s.undo();
		assertEquals(List.of(), takenBack, "the marker changes came later, so they go first");
		assertEquals("undone", assertInstanceOf(Markers.Other.class, s.undo()).undoneKey());
		assertEquals(List.of("map"), takenBack);
		assertEquals(1, s.in(OVERWORLD).size());
		assertEquals(Markers.Kind.ADD, change(s.undo()).kind());
		assertNull(s.undo());
		assertEquals(1, takenBack.size(), "only once");
	}

	@Test
	void aSharedMapIsOneStepWithItsMarkers() {
		Markers s = storage();
		s.add(OVERWORLD, marker("Home"));
		Map<Identifier, List<Marker>> added = s.importNew(Map.of(NETHER, List.of(marker("Hub"))));
		s.recordOther(() -> {
			s.takeBack(added);
			return true;
		}, "undone");
		assertInstanceOf(Markers.Other.class, s.undo());
		assertTrue(s.in(NETHER).isEmpty());
		assertEquals(Markers.Kind.ADD, change(s.nextUndo()).kind());
	}

	@Test
	void anOtherStepWithNothingLeftToTakeBackIsPassedOver() {
		Markers s = storage();
		s.add(OVERWORLD, marker("Home"));
		s.recordOther(() -> false, "undone");
		assertEquals(Markers.Kind.ADD, change(s.undo()).kind());
	}

	@Test
	void readersCannotChangeTheList() {
		Markers s = storage();
		s.add(OVERWORLD, marker("Home"));
		org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class, () -> s.in(OVERWORLD).clear());
		assertTrue(s.in(NETHER).isEmpty(), "a dimension with no markers reads as empty");
	}
}
