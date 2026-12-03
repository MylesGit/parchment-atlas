package io.github.mylesgit.parchmentatlas.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MarkerEditLayoutTest {
	/** The bundled icons (27 structure + 12 general), and room for many more from new art or resource packs. */
	private static final int[] ICON_COUNTS = {39, 55, 60};
	/** Scaled screen sizes from GUI scale 4 at 720p up to wide and portrait windows. */
	private static final int[][] SCREENS = {{320, 180}, {360, 640}, {512, 384}, {560, 350}, {640, 360}, {960, 540}, {1707, 480}};

	@Test
	void theEditorFitsOnEveryScreen() {
		for (int icons : ICON_COUNTS) {
			for (int[] s : SCREENS) {
				MarkerEditScreen.Layout l = MarkerEditScreen.Layout.compute(s[0], s[1], icons, 25);
				String at = icons + " icons on " + s[0] + "x" + s[1];
				assertTrue(l.panelX() >= 0 && l.panelX() + l.panelW() <= s[0], at + ": panel too wide");
				assertTrue(l.panelY() >= 0 && l.panelY() + l.panelH() <= s[1], at + ": panel too tall");
				assertTrue(l.columns() * l.rows() >= icons, at + ": not every icon has a cell");
				assertTrue(l.buttonY() + 20 <= l.panelY() + l.panelH(), at + ": buttons off the page");
			}
		}
	}

	@Test
	void roomyScreensKeepFullCellsAndTheKeyHint() {
		MarkerEditScreen.Layout l = MarkerEditScreen.Layout.compute(640, 360, 55, 25);
		assertEquals(20, l.cell());
		assertTrue(l.hint());
	}
}
