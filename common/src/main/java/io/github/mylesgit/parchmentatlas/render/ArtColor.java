package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.gui.Theme;

/**
 * What the map styles need to know about one color of the tile art. The art uses a few hundred colors over and over, so
 * each is worked out once and remembered.
 *
 * @param argb   the color in the art
 * @param detail a real color (red caps, pink blossom) rather than ink, see {@link Theme#isColorDetail}
 * @param ink    how much of it is ink, 0 to 1, see {@link Theme#inkAmount}
 * @param night  the color on the night theme's plain map, see {@link Theme#ink(int)}
 */
record ArtColor(int argb, boolean detail, float ink, int night) {
	/** The colors seen lately, each at a place picked from its value; two that share a place take turns there. */
	private static final ArtColor[] SEEN = new ArtColor[4096];

	/** Safe on any thread: at worst, two threads work out the same color. */
	static ArtColor of(int argb) {
		int place = (argb * 0x9E3779B1) >>> 20;
		ArtColor color = SEEN[place];
		if (color == null || color.argb != argb) {
			color = new ArtColor(argb, Theme.isColorDetail(argb), Theme.inkAmount(argb), Theme.ink(argb));
			SEEN[place] = color;
		}
		return color;
	}
}
