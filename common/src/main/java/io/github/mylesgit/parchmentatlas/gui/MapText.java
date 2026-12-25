package io.github.mylesgit.parchmentatlas.gui;

/** Small bits of text the atlas shows about the map, kept free of game classes so they can be tested. */
public final class MapText {
	private static final String[] FACING_FROM_SOUTH = {"s", "sw", "w", "nw", "n", "ne", "e", "se"};

	private MapText() {
	}

	/** How much bigger than one book pixel per block the map is drawn, as a times sign and the factor (x2, x1, x1/4). */
	static String zoomLabel(double pixelsPerBlock) {
		if (pixelsPerBlock >= 1) return "\u00D7" + Math.round(pixelsPerBlock);
		return "\u00D71/" + Math.round(1 / pixelsPerBlock);
	}

	/**
	 * Blocks between the coordinate ticks along the map's edges: the smallest round step (20, 50, 100, 200, 500,
	 * 1,000...) whose ticks are at least {@code minPixels} book pixels apart.
	 */
	public static long tickStep(double pixelsPerBlock, double minPixels) {
		int[] nice = {1, 2, 5};
		for (long magnitude = 10; ; magnitude *= 10) {
			for (int n : nice) {
				long blocks = n * magnitude;
				if (blocks >= 16 && blocks * pixelsPerBlock >= minPixels) return blocks;
			}
		}
	}

	/** A block count with thousands separators, the same in every language: "12,400". */
	public static String formatBlocks(long blocks) {
		// Written out by hand: String.format takes far longer, and this is asked for every label on the map, every frame.
		StringBuilder text = new StringBuilder(Long.toString(blocks));
		for (int i = text.length() - 3, first = blocks < 0 ? 1 : 0; i > first; i -= 3) text.insert(i, ',');
		return text.toString();
	}

	/** A length in blocks of the form 1, 2 or 5 x 10^n that is at least 40 book pixels long at this zoom (the scale bar). */
	static int scaleBarBlocks(double pixelsPerBlock) {
		int[] nice = {1, 2, 5};
		for (long magnitude = 1; ; magnitude *= 10) {
			for (int n : nice) {
				long blocks = n * magnitude;
				if (blocks * pixelsPerBlock >= 40) return (int) blocks;
			}
		}
	}

	/**
	 * Where a marker past the minimap's edge sits on its rim: the point {@code reach} pixels from the middle (round
	 * minimap) or on the square {@code reach} pixels out (square one), in the marker's direction. dx and dy are its
	 * offset from the middle in pixels; returns {x, y} relative to the middle.
	 */
	static double[] rimPoint(double dx, double dy, double reach, boolean round) {
		double k = reach / (round ? Math.hypot(dx, dy) : Math.max(Math.abs(dx), Math.abs(dy)));
		return new double[]{dx * k, dy * k};
	}

	/**
	 * Which of eight directions something lies in on the map, as seen from a point: 0 north (up the map), 1
	 * north-east, 2 east, ... 7 north-west. -1 when it's on the point itself. dx and dz are block offsets (z grows
	 * southward, as in the world).
	 */
	static int direction(double dx, double dz) {
		if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) return -1;
		double degrees = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, 90 = east
		return Math.floorMod((int) Math.round(degrees / 45.0), 8);
	}

	private static final String[] ARROW_NORTH = {"...#...", "..###..", ".#.#.#.", "...#...", "...#...", "...#...", "...#..."};
	private static final String[] ARROW_NORTH_EAST = {"..#####", "....###", "...#..#", "..#...#", ".#.....", "#......", "......."};

	/**
	 * A 7x7 pixel arrow pointing in one of the eight {@link #direction}s: true where it's inked, as [row][column].
	 */
	static boolean[][] arrow(int direction) {
		String[] base = direction % 2 == 0 ? ARROW_NORTH : ARROW_NORTH_EAST;
		boolean[][] m = new boolean[7][7];
		for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) m[r][c] = base[r].charAt(c) == '#';
		// Each quarter turn clockwise: the pixel at (row, col) moves to (col, 6 - row).
		for (int turn = 0; turn < Math.floorMod(direction, 8) / 2; turn++) {
			boolean[][] t = new boolean[7][7];
			for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) t[c][6 - r] = m[r][c];
			m = t;
		}
		return m;
	}

	/** The compass direction of a yaw (0 faces south, 90 west, 180 north), as "n", "ne", ... "nw". */
	static String facing(float yaw) {
		return FACING_FROM_SOUTH[Math.floorMod(Math.round(yaw / 45.0F), 8)];
	}
}
