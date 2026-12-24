package io.github.mylesgit.parchmentatlas.gui;

/**
 * Where things go on the setup guide's two pages, in screen pixels: a column on each page, a title at its top and the
 * buttons along the bottom. Free of game classes, so it can be tested.
 *
 * @param left   the left page's column, left edge
 * @param right  the right page's column, left edge
 * @param width  how wide both columns are
 * @param top    where the titles start
 * @param bottom the bottom edge of the buttons
 */
record SetupLayout(int left, int right, int width, int top, int bottom) {
	/** Room kept clear of the page's outer edge and of the fold between the pages, as in the marker editor. */
	private static final int OUTER = 6, INNER = 14;
	/** On a big book the columns stop growing and stand in the middle of their pages: long rows are hard to follow. */
	static final int MAX_WIDTH = 340;
	/** Columns narrower than this, as in the smallest window, use shorter words. */
	static final int NARROW = 134;
	/** Columns at least this wide have room to say what each bookmark is for. */
	private static final int WIDE = 270;
	/** The least room between the minimap's three pictures. */
	static final int SHAPE_GAP = 3;
	private static final int TITLE_H = 27, FOOTER_H = 15;
	/** Between a picture and the rows under it. */
	static final int GAP = 8;
	private static final int MIN_PITCH = 11, PITCH = 13, MAX_PITCH = 20;
	/** The most room between lines of plain text, with no picture to share the page with, and over them. */
	private static final int MAX_TEXT_PITCH = 24, MAX_TEXT_GAP = 24;
	/** On a tall page the rows spread out as long as the picture over them keeps this much of the height, in percent. */
	private static final int ROOMY_ART = 45;
	/** A picture smaller than this shows nothing worth its room. */
	static final int MIN_ART = 30;
	/** Above and below a picture to pick from: its heading, its name, and the space after it. */
	static final int HEADING_H = 11, NAME_H = 13;

	/** @param area the writable part of the open book: {left, top, right, bottom, spine} */
	static SetupLayout of(int[] area) {
		int leftRoom = area[4] - INNER - (area[0] + OUTER), rightRoom = area[2] - OUTER - (area[4] + INNER);
		int width = Math.min(MAX_WIDTH, Math.min(leftRoom, rightRoom));
		return new SetupLayout(area[0] + OUTER + (leftRoom - width) / 2, area[4] + INNER + (rightRoom - width) / 2, width, area[1] + 1, area[3] - 3);
	}

	boolean narrow() {
		return width < NARROW;
	}

	/** Whether the pages are wide enough for more than names: a large monitor's. */
	boolean wide() {
		return width >= WIDE;
	}

	int leftMid() {
		return left + width / 2;
	}

	int rightMid() {
		return right + width / 2;
	}

	/** Where the pages' contents start, under the titles. */
	int contentTop() {
		return top + TITLE_H;
	}

	int footerTop() {
		return bottom - FOOTER_H;
	}

	/** Height for the pages' contents. */
	int room() {
		return footerTop() - 4 - contentTop();
	}

	/**
	 * How a page shares its height between a picture and the rows under it.
	 *
	 * @param art   the picture's height, or 0 where there's no room for one
	 * @param pitch from one line of the rows to the next
	 */
	record Share(int art, int pitch) {
		/** Where the rows start, from the top of the contents. */
		int rowsTop() {
			return art == 0 ? 0 : art + GAP;
		}
	}

	/**
	 * Shares {@code room} between a picture and {@code lines} lines of rows. The rows come first: they close up a
	 * little for a picture, but where it still wouldn't fit it goes. With height to spare both of them grow.
	 *
	 * @param maxArt how tall the picture may get
	 */
	static Share share(int room, int lines, int maxArt) {
		int roomy = Math.min(MAX_PITCH, (room - GAP - Math.min(maxArt, room * ROOMY_ART / 100)) / lines);
		for (int pitch = Math.max(PITCH, roomy); pitch >= MIN_PITCH; pitch--) {
			int art = room - lines * pitch - GAP;
			if (art < MIN_ART + (pitch - MIN_PITCH) * 5) continue;
			int shown = Math.min(art, maxArt);
			// What the picture can't use spreads the rows out a little.
			return new Share(shown, Math.max(pitch, Math.min(MAX_PITCH, (room - shown - GAP) / lines)));
		}
		return new Share(0, Math.max(8, Math.min(PITCH, room / lines)));
	}

	/** Lines of plain text: how far down they start, and from one to the next. */
	record Text(int gap, int pitch) {
	}

	/**
	 * Spreads {@code lines} lines of plain text over {@code room}: {@code pitch} apart from its top down, or farther
	 * apart and lower where they'd leave much of it empty.
	 */
	static Text text(int room, int lines, int pitch) {
		int roomy = Math.min(MAX_TEXT_PITCH, room / lines - GAP / 2);
		return roomy <= pitch ? new Text(0, pitch) : new Text(Math.min(MAX_TEXT_GAP, (room - lines * roomy) / 3), roomy);
	}

	/** The height of each of two pictures to pick from, one pair above another, with a row of {@code rowH} under them. */
	int swatchHeight(int rowH) {
		int each = (room() - rowH) / 2 - HEADING_H - NAME_H - GAP / 2;
		return Math.max(18, Math.min(each, swatchWidth() * 3 / 4));
	}

	int swatchWidth() {
		return (width - 7) / 2;
	}

	/** The width of each of the minimap's three pictures. */
	int shapeWidth() {
		return (width - 2 * SHAPE_GAP) / 3;
	}

	/** The left edge of one of them, 0 to 2: spread evenly over the column. */
	int shapeX(int i) {
		return left + i * (width - shapeWidth()) / 2;
	}

	/** How tall the minimap's pictures may get: up to square on a narrow page, where they're small. */
	int maxShapeHeight() {
		return narrow() ? shapeWidth() : shapeWidth() * 3 / 4;
	}

	/** Room for the name under a picture {@code w} wide: it may use the gaps beside it. */
	static int nameRoom(int w) {
		return w + 2 * SHAPE_GAP;
	}
}
