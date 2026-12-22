package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.gui.MarkerDraft.Axis;
import io.github.mylesgit.parchmentatlas.marker.RecentMarkers;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.OptionalInt;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkerDraftTest {
	private static final Identifier POINT = Identifier.parse("parchment_atlas:custom/point"), HOUSE = Identifier.parse("parchment_atlas:custom/house");
	private static final OptionalInt NONE = OptionalInt.empty();
	/** Ground at 70 everywhere, or known nowhere, as in the Nether. */
	private static final MarkerDraft.Ground FLAT = (x, z) -> OptionalInt.of(70), UNKNOWN = (x, z) -> NONE;

	private static Marker marker(OptionalInt y) {
		return new Marker(100, -20, POINT, "Mine", false, false, Marker.Task.NONE, UUID.randomUUID(), "bring torches", y);
	}

	/** Only the house comes in a colored style. */
	private static MarkerDraft edit(Marker marker, MarkerDraft.Ground ground) {
		return MarkerDraft.of(marker, ground, HOUSE::equals);
	}

	private static MarkerDraft create(OptionalInt standing, MarkerDraft.Ground ground) {
		return MarkerDraft.at(5, standing, 6, new RecentMarkers.Entry(HOUSE, true), ground, HOUSE::equals);
	}

	@Test
	void lookingAtAMarkerChangesNothing() {
		Marker cave = marker(OptionalInt.of(12));
		MarkerDraft draft = edit(cave, FLAT);
		assertFalse(draft.changed());
		assertEquals(cave, draft.finished());
	}

	@Test
	void theGroundShownForAMarkerWithoutAHeightIsNoChangeUntilItsSaved() {
		MarkerDraft draft = edit(marker(NONE), FLAT);
		assertEquals("70", draft.text(Axis.Y));
		assertFalse(draft.changed());
		assertEquals(OptionalInt.of(70), draft.finished().y(), "Done saves the height shown");
	}

	@Test
	void typingAndTypingBackIsNoChange() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		draft.name("Mine shaft");
		draft.type(Axis.X, "101");
		draft.toggleTodo();
		assertTrue(draft.changed());
		draft.name("Mine ");
		draft.type(Axis.X, "100");
		draft.toggleTodo();
		assertFalse(draft.changed());
	}

	@Test
	void theFinishedMarkerIsTheSameMarkerWithItsNewContents() {
		Marker mine = marker(OptionalInt.of(12));
		MarkerDraft draft = edit(mine, FLAT);
		draft.name("  Old mine ");
		draft.note("empty\nnow ");
		draft.icon(HOUSE);
		draft.colored(true);
		draft.toggleTodo();
		assertEquals(new Marker(100, -20, HOUSE, "Old mine", true, false, Marker.Task.OPEN, mine.id(), "empty now", OptionalInt.of(12)), draft.finished());
	}

	@Test
	void anIconWithOneStyleIsntSavedAsColored() {
		MarkerDraft draft = edit(marker(NONE), UNKNOWN);
		draft.colored(true);
		assertFalse(draft.changed());
		assertEquals(new RecentMarkers.Entry(POINT, false), draft.look());
		assertFalse(draft.finished().colored());
		draft.icon(HOUSE);
		assertTrue(draft.finished().colored(), "the style picked comes back with an icon that has it");
	}

	@Test
	void aMovedMarkerTakesTheGroundsHeight() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		draft.type(Axis.X, "500");
		assertEquals(500, draft.finished().x());
		assertEquals(OptionalInt.of(70), draft.finished().y());
	}

	@Test
	void aMovedMarkerDropsItsHeightWhereTheGroundIsntKnown() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), UNKNOWN);
		draft.type(Axis.Z, "900");
		assertEquals(NONE, draft.finished().y());
	}

	@Test
	void aTypedHeightIsKeptWhenTheMarkerMoves() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		draft.type(Axis.Y, "33");
		draft.type(Axis.X, "500");
		assertEquals(OptionalInt.of(33), draft.finished().y());
	}

	@Test
	void aPastedHeightIsKeptEvenWhenItsTheOldOne() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		assertTrue(draft.type(Axis.X, "500 12 600"));
		assertEquals(OptionalInt.of(12), draft.finished().y());
	}

	@Test
	void anEmptiedHeightIsTheGroundsOrNone() {
		MarkerDraft known = edit(marker(OptionalInt.of(12)), FLAT), unknown = edit(marker(OptionalInt.of(12)), UNKNOWN);
		known.type(Axis.Y, "");
		unknown.type(Axis.Y, " ");
		assertNull(known.unreadable());
		assertEquals(OptionalInt.of(70), known.finished().y());
		assertEquals(NONE, unknown.finished().y());
	}

	@Test
	void coordinatesThatCantBeReadKeepTheMarkerFromBeingSaved() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		draft.type(Axis.Y, "12a");
		assertEquals(Axis.Y, draft.unreadable());
		draft.type(Axis.X, "");
		assertEquals(Axis.X, draft.unreadable(), "the first one");
		assertTrue(draft.readable(Axis.Z));
		assertTrue(draft.changed());
		assertThrows(IllegalStateException.class, draft::finished);
		draft.type(Axis.X, "~100");
		draft.type(Axis.Y, "12");
		assertNull(draft.unreadable());
	}

	@Test
	void theMapStaysWhereItStartedWhileXOrZCantBeRead() {
		MarkerDraft draft = edit(marker(NONE), FLAT);
		draft.type(Axis.X, "500");
		draft.type(Axis.Z, "-");
		assertEquals(100, draft.x());
		assertEquals(-20, draft.z());
	}

	@Test
	void pastedCoordinatesFillAllThreeBoxes() {
		MarkerDraft draft = edit(marker(OptionalInt.of(12)), FLAT);
		assertTrue(draft.type(Axis.Z, "120, 64, -45"));
		assertEquals("120 64 -45", draft.text(Axis.X) + " " + draft.text(Axis.Y) + " " + draft.text(Axis.Z));
		assertTrue(draft.type(Axis.X, "7 8"));
		assertEquals("7  8", draft.text(Axis.X) + " " + draft.text(Axis.Y) + " " + draft.text(Axis.Z));
		assertFalse(draft.type(Axis.X, "7"), "a single number stays in its box");
	}

	@Test
	void aSharedMarkersNameOnlyFillsABlankName() {
		MarkerDraft blank = create(NONE, FLAT), named = edit(marker(NONE), FLAT);
		assertTrue(blank.type(Axis.X, "Home (120, -45)"));
		assertTrue(named.type(Axis.X, "Home (120, -45)"));
		assertEquals("Home", blank.name());
		assertEquals("Mine", named.name());
		assertEquals(-45, blank.finished().z());
	}

	@Test
	void aNewMarkerHasTheHeightYoureStandingAtUnlessItsMoved() {
		assertEquals(OptionalInt.of(-30), create(OptionalInt.of(-30), FLAT).finished().y());
		assertEquals(OptionalInt.of(70), create(NONE, FLAT).finished().y());
		assertEquals(NONE, create(NONE, UNKNOWN).finished().y());
		MarkerDraft moved = create(OptionalInt.of(-30), FLAT);
		moved.type(Axis.X, "80");
		assertEquals(OptionalInt.of(70), moved.finished().y());
	}

	@Test
	void aNewMarkerStartsOnTheLookGiven() {
		Marker made = create(NONE, UNKNOWN).finished();
		assertEquals(HOUSE, made.icon());
		assertTrue(made.colored());
		assertNotEquals(made.id(), create(NONE, UNKNOWN).finished().id());
	}
}
