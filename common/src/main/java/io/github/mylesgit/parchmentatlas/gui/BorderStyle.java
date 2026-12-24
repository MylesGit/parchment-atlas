package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig.MinimapBorder;

/**
 * The measures and lettering of one of the minimap's borders, in GUI pixels. {@link BorderPainter} draws what they
 * describe.
 *
 * @param width        how thick the border is
 * @param northOut     how far outside the map's edge the middle of the north badge sits
 * @param northLetter  the top of the badge's N, from the badge's middle
 * @param plateOverlap how far the coordinates plate tucks in under the border's outer edge
 * @param plateHeight  how tall the plate is
 * @param plateText    the top of the coordinates, from the plate's top
 * @param north        color of the N
 * @param northShadow  its shadow, or 0 for none
 * @param plate        the plate's main color
 * @param text         color of the coordinates
 * @param textShadow   their shadow, or 0 for none
 */
record BorderStyle(int width, int northOut, int northLetter, int plateOverlap, int plateHeight, int plateText,
		int north, int northShadow, int plate, int text, int textShadow) {
	static final int LEATHER = 0xFF5F2513;
	private static final int GOLD = 0xFFE9C77B, GOLD_SHADOW = 0xFF2A1206;

	/** @param night whether the map is on night paper: the borders made of paper turn dark with it */
	static BorderStyle of(MinimapBorder border, boolean night) {
		int ink = night ? 0xFFE8DAC0 : 0xFF3B2412, paper = night ? 0xFF282320 : 0xFFEBD3A3;
		return switch (border) {
			case OPEN_PAGE -> new BorderStyle(10, 5, -3, 1, 15, 4, 0xFFF4E2BC, 0xFF24140A, paper, ink, 0);
			case GILT -> new BorderStyle(9, 5, -3, 1, 15, 4, GOLD, GOLD_SHADOW, LEATHER, GOLD, GOLD_SHADOW);
			case STITCHED -> new BorderStyle(8, 5, -3, 1, 15, 3, GOLD, GOLD_SHADOW, LEATHER, GOLD, GOLD_SHADOW);
			case MAP_EDGE -> new BorderStyle(9, 2, -3, 1, 15, 4, ink, 0, paper, ink, 0);
			case BRASS -> new BorderStyle(9, 5, -4, 1, 15, 4, GOLD, 0, 0xFFD3A650, 0xFF2B1A06, 0);
			case PLAIN -> new BorderStyle(5, 1, -3, 2, 14, 3, GOLD, GOLD_SHADOW, LEATHER, GOLD, GOLD_SHADOW);
		};
	}

	/** The same with gold lettering, which shows over the world where the border is too see-through to carry ink. */
	BorderStyle overWorld() {
		return new BorderStyle(width, northOut, northLetter, plateOverlap, plateHeight, plateText, GOLD, GOLD_SHADOW, plate, GOLD, GOLD_SHADOW);
	}

	/** How far the coordinates plate hangs below the border. */
	int plateBelow() {
		return plateHeight - plateOverlap;
	}
}
