package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The setup card stays on the screen, whatever the window and GUI scale. */
class CardPlaceTest {
	/** Text that takes this many pixels on one line, wrapped, over 70 pixels of title and buttons. */
	private static IntUnaryOperator text(int length) {
		return w -> 70 + 10 * Math.ceilDiv(length, w);
	}

	@Test
	void itStaysAtItsDockWhereItFits() {
		assertEquals(new CardPlace(40, 30, 250, 190), CardPlace.fit(640, 360, 40, 30, 250, text(3000)));
	}

	@Test
	void itMovesUpBeforeItGetsWider() {
		assertEquals(new CardPlace(40, 16, 200, 250), CardPlace.fit(480, 270, 40, 30, 200, text(3600)));
	}

	@Test
	void itGetsWiderWhereItIsTooTall() {
		CardPlace place = CardPlace.fit(480, 270, 40, 30, 200, text(4400)); // 290 tall at its own width
		assertTrue(place.w() > 200 && place.w() < 250, "only as wide as it needs: " + place);
		assertOnScreen(place, 480, 270);
	}

	@Test
	void itFitsTheSmallestWindow() {
		assertOnScreen(CardPlace.fit(320, 240, 30, 25, 140, text(4400)), 320, 240);
	}

	private static void assertOnScreen(CardPlace p, int screenW, int screenH) {
		assertTrue(p.x() >= 0 && p.y() >= 0 && p.x() + p.w() <= screenW && p.y() + p.h() <= screenH, p.toString());
	}
}
