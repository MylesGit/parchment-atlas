package io.github.mylesgit.parchmentatlas.gui;

/**
 * Where things go inside the setup guide's pictures ({@link SetupPreviews}), in a picture's own pixels, so that nothing
 * in them covers anything else however small they get. Free of game classes, so it can be tested.
 */
final class SetupSamples {
	private SetupSamples() {
	}

	/**
	 * What's on The Page's picture.
	 *
	 * @param tick   the coordinates' tick along the top edge
	 * @param arrowX your arrow, its middle
	 * @param homeX  the marker, the middle of its icon; its name goes under it
	 * @param bar    the scale bar's left end, along the bottom
	 */
	record Page(int tick, int arrowX, int arrowY, int homeX, int homeY, int bar) {
	}

	/** A picture lower than this keeps the arrow and the marker above the scale bar instead of beside it. */
	private static final int LOW = 56;

	/** @param narrow whether the guide's pages are {@linkplain SetupLayout#narrow narrow} */
	static Page page(int w, int h, boolean narrow) {
		// Narrow: coordinates, arrow and marker side by side along the top, short of the torn edge, over the scale bar.
		if (narrow) return new Page(30, 50, 9, 70, 10, 5);
		boolean low = h < LOW;
		return new Page(Math.min(34, w - 70), Math.round(w * 0.38F), low ? 9 : 30, Math.round(w * 0.65F), low ? 10 : 27, 8);
	}

	/** Below this the Markers picture has no room to spread its markers and trails out with the zoom. */
	private static final int SPREAD_W = 130, SPREAD_H = 42;

	/**
	 * How far apart the Markers picture puts its markers and trails, in pixels per block of the sample: as far as the
	 * land is zoomed in, but in a small picture they stay together so that all of them are in view.
	 */
	static int markerSpread(int w, int h, int zoom) {
		return w < SPREAD_W || h < SPREAD_H ? 1 : zoom;
	}

	/** The minimap's three sizes in a picture with room for them, and how far it stays from the picture's edge. */
	private static final int[] SIZES = {14, 18, 23};
	private static final int MARGIN = 3, SMALL_MARGIN = 2;
	/** The three sizes in a smaller picture, in percent of the largest that fits. */
	private static final int[] PERCENT = {60, 80, 100};
	/** Height of the coordinates plate with the gap over it. */
	static final int PLATE = 5;
	/** The least a minimap moves between the top and the bottom of the picture, or its corners would look alike. */
	static final int MOVE = 4;

	/** A minimap in the picture: its top-left corner and its size. */
	record Spot(int x, int y, int size) {
	}

	/**
	 * Where the minimap goes in a picture. The sizes leave room for the coordinates plate whether it shows or not, so
	 * that turning it on doesn't change the size.
	 *
	 * @param size Small, Medium or Large: 0 to 2
	 */
	static Spot minimap(int w, int h, int size, boolean left, boolean top, boolean plate) {
		int margin = MARGIN, shown = SIZES[size];
		if (largest(w, h, margin) < SIZES[2]) {
			margin = SMALL_MARGIN;
			shown = Math.round(Math.max(5, largest(w, h, margin)) * PERCENT[size] / 100F);
		}
		return new Spot(left ? margin : w - margin - shown, top ? margin : h - margin - (plate ? PLATE : 0) - shown, shown);
	}

	/** How many times smaller than the real one the picture's minimap border is: it stays inside the margin. */
	static int borderShrink(int w, int h) {
		return largest(w, h, MARGIN) < SIZES[2] ? 5 : 4;
	}

	private static int largest(int w, int h, int margin) {
		return Math.min(SIZES[2], Math.min(w, h - PLATE) - 2 * margin - MOVE);
	}
}
