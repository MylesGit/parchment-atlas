package io.github.mylesgit.parchmentatlas.gui;

/** Small bits of text the atlas shows about the map, kept free of game classes so they can be tested. */
final class MapText {
	private static final String[] FACING_FROM_SOUTH = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};

	private MapText() {
	}

	/** How much bigger than one book pixel per block the map is drawn, as a times sign and the factor (x2, x1, x1/4). */
	static String zoomLabel(double pixelsPerBlock) {
		if (pixelsPerBlock >= 1) return "\u00D7" + Math.round(pixelsPerBlock);
		return "\u00D71/" + Math.round(1 / pixelsPerBlock);
	}

	/** The compass direction of a yaw (0 faces south, 90 west, 180 north), as "n", "ne", ... "nw". */
	static String facing(float yaw) {
		return FACING_FROM_SOUTH[Math.floorMod(Math.round(yaw / 45.0F), 8)];
	}
}
