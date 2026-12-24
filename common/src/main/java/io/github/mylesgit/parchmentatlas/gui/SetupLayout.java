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
	/**
	 * On a big book the columns stop growing and stand in the middle of their pages: long rows are hard to follow. On a
	 * tall page the rows stand farther apart, so they may be longer.
	 */
	private static final int MAX_WIDTH = 340, TALL_MAX_WIDTH = 380;
	/** Columns narrower than this, as in the smallest window, use shorter words. */
	static final int NARROW = 134;
	/** Columns at least this wide have room to say what each bookmark is for. */
	private static final int WIDE = 270;
	/** The least room between the minimap's three pictures. */
	static final int SHAPE_GAP = 3;
	private static final int TITLE_H = 27, TALL_TITLE_H = 35, FOOTER_H = 15;
	/**
	 * From the titles to the buttons: up to {@code USUAL_HEIGHT} (a window 360 GUI pixels high) sizes and gaps keep their
	 * usual limits. From there the limits rise with the height; the {@code TALL_} ones are for {@code TALL_HEIGHT} (a
	 * window 480 high), and they stop rising at {@link #MAX_STRETCH} times that rise, where more would tear the rows apart.
	 */
	private static final int USUAL_HEIGHT = 290, TALL_HEIGHT = 390;
	private static final double MAX_STRETCH = 1.6;
	/** Between a picture and the rows under it. */
	static final int GAP = 8;
	private static final int MIN_PITCH = 11, PITCH = 13, MAX_PITCH = 20, TALL_MAX_PITCH = 28;
	/** The most room between lines of plain text, with no picture to share the page with, and over them. */
	private static final int MAX_TEXT_PITCH = 24, TALL_MAX_TEXT_PITCH = 30, MAX_TEXT_GAP = 24;
	/** On a tall page the rows spread out as long as the picture over them keeps this much of the height, in percent. */
	private static final int ROOMY_ART = 45;
	/** A picture smaller than this shows nothing worth its room. */
	static final int MIN_ART = 30;
	/** Above and below a picture to pick from: its heading, its name, and the space after it. */
	static final int HEADING_H = 11, NAME_H = 13;

	/** @param area the writable part of the open book: {left, top, right, bottom, spine} */
	static SetupLayout of(int[] area) {
		int leftRoom = area[4] - INNER - (area[0] + OUTER), rightRoom = area[2] - OUTER - (area[4] + INNER);
		int top = area[1] + 1, bottom = area[3] - 3;
		int width = Math.min(grown(bottom - FOOTER_H - top, MAX_WIDTH, TALL_MAX_WIDTH), Math.min(leftRoom, rightRoom));
		return new SetupLayout(area[0] + OUTER + (leftRoom - width) / 2, area[4] + INNER + (rightRoom - width) / 2, width, top, bottom);
	}

	/** A limit on a page this high from its title to its buttons, given what it is on a usual page and on a tall one. */
	private static int grown(int height, int usual, int tall) {
		double stretch = Math.clamp((height - USUAL_HEIGHT) / (double) (TALL_HEIGHT - USUAL_HEIGHT), 0, MAX_STRETCH);
		return usual + (int) Math.round((tall - usual) * stretch);
	}

	private int grown(int usual, int tall) {
		return grown(footerTop() - top, usual, tall);
	}

	/** Whether the pages are higher than usual, so that there's height to spare. */
	boolean tall() {
		return footerTop() - top > USUAL_HEIGHT;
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
		return top + grown(TITLE_H, TALL_TITLE_H);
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
	 * @param gap   between the picture and the rows
	 * @param pitch from one line of the rows to the next
	 */
	record Share(int art, int gap, int pitch) {
		/** Where the rows start, from the top of the contents. */
		int rowsTop() {
			return art == 0 ? 0 : art + gap;
		}

		/** Where {@code lines} lines of rows end. */
		int end(int lines) {
			return rowsTop() + lines * pitch;
		}
	}

	/**
	 * Shares {@code room} between a picture and {@code lines} lines of rows. The rows come first: they close up a
	 * little for a picture, but where it still wouldn't fit it goes. With height to spare both of them grow.
	 *
	 * @param maxArt how tall the picture may get
	 */
	Share share(int room, int lines, int maxArt) {
		return share(room, lines, maxArt, grown(MAX_PITCH, TALL_MAX_PITCH));
	}

	private static Share share(int room, int lines, int maxArt, int maxPitch) {
		int roomy = Math.min(maxPitch, (room - GAP - Math.min(maxArt, room * ROOMY_ART / 100)) / lines);
		for (int pitch = Math.max(PITCH, roomy); pitch >= MIN_PITCH; pitch--) {
			int art = room - lines * pitch - GAP;
			if (art < MIN_ART + (pitch - MIN_PITCH) * 5) continue;
			int shown = Math.min(art, maxArt);
			// What the picture can't use spreads the rows out a little.
			return new Share(shown, GAP, Math.max(pitch, Math.min(maxPitch, (room - shown - GAP) / lines)));
		}
		return new Share(0, GAP, Math.max(8, Math.min(PITCH, room / lines)));
	}

	/**
	 * Shares the Minimap page's height like {@link #share}. On a tall page its low pictures leave more over than its few
	 * rows can use, so there the rows stand on the same lines as those of the page beside it, which spreads what's left
	 * over above and below them.
	 *
	 * @param beside how the page beside it shares its height
	 */
	Share minimapShare(int lines, Share beside) {
		int room = room() - NAME_H;
		Share own = share(room, lines, maxShapeHeight());
		int gap = beside.rowsTop() - NAME_H - own.art();
		if (!tall() || own.art() == 0 || gap < GAP) return own;
		Share level = new Share(own.art(), gap, beside.pitch());
		return level.end(lines) <= room ? level : own;
	}

	/** Lines of plain text: how far down they start, and from one to the next. */
	record Text(int gap, int pitch) {
	}

	/**
	 * Spreads {@code lines} lines of plain text over {@code room}: {@code pitch} apart from its top down, or farther
	 * apart and lower where they'd leave much of it empty. On a tall page they stand halfway down what's left over.
	 */
	Text text(int room, int lines, int pitch) {
		int roomy = Math.min(grown(MAX_TEXT_PITCH, TALL_MAX_TEXT_PITCH), room / lines - GAP / 2);
		if (roomy <= pitch) return new Text(0, pitch);
		int over = room - lines * roomy;
		return new Text(tall() ? over / 2 : Math.min(MAX_TEXT_GAP, over / 3), roomy);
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

	/** How tall the minimap's pictures may get: up to square on a narrow page, where they're small, and on a tall one. */
	int maxShapeHeight() {
		int w = shapeWidth();
		return narrow() ? w : Math.min(w, grown(w * 3 / 4, w));
	}

	/** Room for the name under a picture {@code w} wide: it may use the gaps beside it. */
	static int nameRoom(int w) {
		return w + 2 * SHAPE_GAP;
	}
}
