package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.data.Marker;
import io.github.mylesgit.parchmentatlas.data.Markers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a notice still shows, above all one that offers an undo. */
class NoticeTest {
	private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");

	private static Marker marker(String label) {
		return new Marker(10, 20, Identifier.withDefaultNamespace("point"), label, false);
	}

	private static Notice added(Markers markers) {
		return new Notice(Component.literal("Added"), () -> { }, 1000, markers.nextUndo(), false);
	}

	@Test
	void showsUntilItsTimeIsUp() {
		Notice plain = new Notice(Component.literal("Copied"), null, 1000, null, false);
		assertTrue(plain.live(999, null));
		assertFalse(plain.live(1000, null));
		assertTrue(plain.until(2000).live(1000, null));
	}

	@Test
	void anUndoOfferEndsOnceItWasUndone() {
		Markers markers = new Markers();
		markers.add(OVERWORLD, marker("Older"));
		markers.add(OVERWORLD, marker("Home"));
		Notice notice = added(markers);
		assertTrue(notice.live(0, markers.nextUndo()));
		markers.undo();
		assertFalse(notice.live(0, markers.nextUndo()), "a click would undo the older change");
		assertFalse(notice.until(5000).live(0, markers.nextUndo()), "also after waiting behind another notice");
	}

	@Test
	void anUndoOfferEndsOnceSomethingElseWasDone() {
		Markers markers = new Markers();
		Marker home = marker("Home");
		markers.add(OVERWORLD, home);
		Notice notice = added(markers);
		markers.edit(OVERWORLD, home, home.edited(50, 60, home.icon(), "Home", false, Marker.Task.NONE));
		assertFalse(notice.live(0, markers.nextUndo()), "a click would undo the move");
	}
}
