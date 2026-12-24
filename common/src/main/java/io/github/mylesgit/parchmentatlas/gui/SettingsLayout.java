package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.Settings;
import io.github.mylesgit.parchmentatlas.Settings.Tab;

import java.util.List;
import java.util.Set;

/**
 * How the settings page fits the window, in GUI pixels. In a low window the title goes first, then the rows close up
 * just enough that the buttons under them stay on screen. Kept out of the screen, so it can be tested without the game.
 *
 * @param title  whether there's room for the title
 * @param pitch  from the top of one row to the top of the next
 * @param height the whole page's height
 */
record SettingsLayout(boolean title, int pitch, int height) {
	static final int TITLE_H = 12, TABS_H = 20;
	/** <i>Reset This Tab</i> and <i>Done</i>, which keep their height in every window. */
	static final int BUTTON_H = 20;
	private static final int PITCH = 22;
	/** Rows closer than this couldn't hold their text and the dots under it. */
	private static final int MIN_PITCH = 14;
	/** Between two rows. */
	private static final int GAP = 2;
	/** Between the last row and the buttons under it. */
	private static final int BUTTONS_GAP = 6;
	/** Kept clear above and below the page, together, when it has the title or closes up its rows. */
	private static final int MARGIN = 4;
	/** The page starts at least this far down. */
	static final int TOP = 2;

	/** Settings that sit beside the one before them, sharing its line, so the longest tab still fits a 1080p screen. */
	static final Set<Settings.Setting> BESIDE = Set.of(Settings.MINIMAP_SIZE);

	/** Rows on the tallest tab, so the page keeps one size as you switch tabs. */
	static int maxRows(List<SettingText> settings) {
		int max = 0;
		for (Tab tab : Tab.values()) {
			int n = 0;
			for (SettingText s : settings) if (s.tab() == tab && !BESIDE.contains(s.value())) n++;
			if (tab == Tab.TRAILS || tab == Tab.MARKERS || tab == Tab.GENERAL) n++; // Clear Trails, Share Markers, Run Setup Again with World Atlases
			if (tab == Tab.MARKERS) n++; // Share Map
			max = Math.max(max, n);
		}
		return max;
	}

	/**
	 * @param rows   rows on the tallest tab
	 * @param window the window's height
	 */
	static SettingsLayout of(int rows, int window) {
		int room = window - MARGIN, full = height(rows, PITCH);
		if (full + TITLE_H <= room) return new SettingsLayout(true, PITCH, full + TITLE_H);
		// 1920x1080 at GUI scale 4 is 270 high: full rows just fit, down to the window's bottom edge.
		if (full <= window - TOP) return new SettingsLayout(false, PITCH, full);
		int pitch = Math.clamp((room - height(rows, 0)) / rows, MIN_PITCH, PITCH);
		return new SettingsLayout(false, pitch, height(rows, pitch));
	}

	/** The page's height without the title. */
	private static int height(int rows, int pitch) {
		return BookRenderer.PAGE_INSET_TOP + TABS_H + rows * pitch + BUTTONS_GAP + BUTTON_H + BookRenderer.PAGE_INSET_BOTTOM;
	}

	/** How tall a row's buttons are. */
	int rowHeight() {
		return pitch - GAP;
	}
}
