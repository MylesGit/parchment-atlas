package io.github.mylesgit.parchmentatlas.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The settings page fits every window, and only low ones change how it looks. */
class SettingsLayoutTest {
	/** Rows on the tallest tab. */
	private static final int ROWS = 9;

	@Test
	void theTallestTabHasAsManyRowsAsTheseTestsUse() {
		assertEquals(ROWS, SettingsLayout.maxRows(SettingText.all()));
	}

	@Test
	void thePageFitsEveryWindowWithReadableRows() {
		for (int window = 240; window <= 600; window++) {
			SettingsLayout l = SettingsLayout.of(ROWS, window);
			assertTrue(Math.max(SettingsLayout.TOP, (window - l.height()) / 2) + l.height() <= window, l + " in " + window);
			if (l.title() || l.rowHeight() < 20) assertTrue(l.height() <= window - 4, l + " in " + window);
			assertTrue(l.rowHeight() >= 16, l + " in " + window);
		}
	}

	@Test
	void theTitleGoesBeforeTheRowsCloseUp() {
		assertEquals(new SettingsLayout(false, 22, 268), SettingsLayout.of(ROWS, 272));
	}

	/** 1920x1080 at GUI scale 4. */
	@Test
	void rowsStayFullWhileTheyJustFit() {
		assertEquals(new SettingsLayout(false, 22, 268), SettingsLayout.of(ROWS, 270));
		assertEquals(19, SettingsLayout.of(ROWS, 269).rowHeight());
	}

	@Test
	void theUsualWindowHasTheTitleAndFullRows() {
		SettingsLayout l = SettingsLayout.of(ROWS, 360);
		assertTrue(l.title());
		assertEquals(20, l.rowHeight());
	}
}
