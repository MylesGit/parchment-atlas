package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.Markers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which of several notices shows, and for how long. */
class NoticeBoardTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");

	private final NoticeBoard board = new NoticeBoard();
	private final Markers markers = new Markers();

	private static Notice plain(String text, long until) {
		return new Notice(Component.literal(text), null, until, null, false);
	}

	private static Notice clickable(String text, long until) {
		return new Notice(Component.literal(text), () -> { }, until, null, false);
	}

	/** Adds a marker and shows the notice that offers to undo it. */
	private Notice added(long now, long until) {
		markers.add(OVERWORLD, new Marker(10, 20, Identifier.withDefaultNamespace("point"), "Home", false));
		Notice notice = new Notice(Component.literal("Added"), () -> { }, until, markers.nextUndo(), false);
		show(notice, now);
		return notice;
	}

	private void show(Notice notice, long now) {
		board.show(notice, now, markers.nextUndo());
	}

	private Notice current(long now) {
		return board.current(now, markers.nextUndo());
	}

	@Test
	void theNewestShowsUntilItsTimeIsUp() {
		assertNull(current(0));
		show(plain("Copied", 100), 0);
		Notice moved = plain("Moved", 200);
		show(moved, 50);
		assertSame(moved, current(199));
		assertNull(current(200), "the plain one before it doesn't come back");
	}

	@Test
	void anUndoWaitsBehindAPlainNoticeAndKeepsItsTime() {
		added(0, 1000);
		show(plain("Copied", 700), 400);
		assertEquals("Copied", current(699).message().getString());
		assertEquals("Added", current(700).message().getString());
		assertEquals("Added", current(1299).message().getString(), "600 left when the other came");
		assertNull(current(1300));
	}

	@Test
	void itKeepsWaitingBehindASecondPlainNotice() {
		added(0, 1000);
		show(plain("Copied", 700), 400);
		show(plain("Moved", 1100), 800); // the undo had come back
		assertEquals("Moved", current(1099).message().getString());
		assertEquals("Added", current(1100).message().getString());
	}

	@Test
	void itKeepsWaitingWhenASecondPlainNoticeReplacesTheFirst() {
		added(0, 1000);
		show(plain("Copied", 700), 400);
		show(plain("Moved", 900), 500);
		assertEquals("Moved", current(899).message().getString());
		assertEquals("Added", current(900).message().getString());
		assertNull(current(1300));
	}

	@Test
	void aClickableNoticeReplacesTheOneBefore() {
		added(0, 1000);
		show(clickable("New version", 500), 100);
		assertEquals("New version", current(499).message().getString());
		assertNull(current(500));
	}

	@Test
	void aWaitingUndoIsGoneOnceItWasUndone() {
		added(0, 1000);
		show(plain("Copied", 700), 400);
		markers.undo();
		assertEquals("Copied", current(699).message().getString());
		assertNull(current(700));
	}

	@Test
	void aNoticeUnderTheMouseIsKeptUp() {
		Notice added = added(0, 1000);
		board.keep(added, 900);
		assertSame(added, current(999), "never shortened");
		board.keep(added, 2400);
		assertEquals("Added", current(2399).message().getString());
		board.keep(plain("Export done", 10), 5000);
		assertNull(current(2400), "a notice from elsewhere changes nothing here");
	}

	@Test
	void aClickedNoticeGoesAway() {
		Notice open = clickable("New version", 1000);
		show(open, 0);
		board.keep(open, 1500);
		board.remove(current(10));
		assertNull(current(10));
	}

	@Test
	void aClosedNoticeGoesAwayAlsoAfterItWasKeptUp() {
		show(clickable("New version", 1000).withClose(), 0);
		board.keep(current(0), 1500);
		assertTrue(current(10).closable(), "it keeps its X");
		board.remove(current(10));
		assertNull(current(10));
	}
}
