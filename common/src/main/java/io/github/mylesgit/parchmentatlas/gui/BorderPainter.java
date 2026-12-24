package io.github.mylesgit.parchmentatlas.gui;

import io.github.mylesgit.parchmentatlas.AtlasConfig.MinimapBorder;

import java.awt.image.BufferedImage;

/**
 * Paints the minimap's borders, a pixel per GUI pixel (ARGB, row by row): the border itself for a square or a round
 * map of any size, the badge the N stands on, and the plate the coordinates stand on. The lettering's colors are in
 * {@link BorderStyle}. No game calls, so it can be tested.
 */
final class BorderPainter {
	private static final int EDGE = 0xFF1C0F00, LEATHER_LIGHT = 0xFF75321E, LEATHER = BorderStyle.LEATHER, LEATHER_DARK = 0xFF4C1A0B, TOOLING = 0xFF6E2F1A;
	private static final int GOLD = 0xFFE9C77B, GOLD_MID = 0xFFC19954, GOLD_DARK = 0xFF8A6230;
	private static final int HIDE_EDGE = 0xFF24140A, THREAD = 0xFFF0DCB0, THREAD_SHADOW = 0xFF5E3B20;
	private static final int[] HIDE = {HIDE_EDGE, 0xFFB98A57, 0xFFA27145, 0xFF9A6A3F, 0xFF9A6A3F, 0xFF8D5F37, 0xFF6F4728, HIDE_EDGE};
	private static final int BRASS_EDGE = 0xFF2B1A06, BRASS_LIGHT = 0xFFF3D78C, BRASS = 0xFFD3A650, BRASS_DARK = 0xFFA9782F, SCREW = 0xFF4A2F10;
	private static final int WOOD = 0xFF3A2413, WOOD_LIGHT = 0xFF523520, WOOD_SOFT = 0xFF452C18;

	private static final String[] LOZENGE = {"..G..", ".GgG.", "GgLgG", ".GgG.", "..G.."};
	private static final String[] SCREW_HEAD = {"####", "#hm#", "#md#", "####"};

	/** The colors of the worn page edges, {@link #PAGE_BANDS} rows from the outside in, any number of pixels long. */
	record PageEdge(int[] pixels, int length) {
		/** One color per band, for when the art can't be read. */
		static final PageEdge BARE = new PageEdge(new int[] {
			EDGE, 0xFF702F1C, LEATHER_LIGHT, LEATHER_DARK, LEATHER_DARK, 0xFFD8B26E, 0xFFB28647, GOLD_MID, 0xFFE0C18A, 0xFFE3C490}, 1);

		/** From a picture with a row per band; a sharper one is read at every so many pixels. */
		static PageEdge of(BufferedImage image) {
			int step = Math.max(1, image.getHeight() / PAGE_BANDS), length = image.getWidth() / step;
			if (image.getHeight() < PAGE_BANDS || length == 0) return BARE;
			int[] pixels = new int[PAGE_BANDS * length];
			for (int band = 0; band < PAGE_BANDS; band++) {
				for (int i = 0; i < length; i++) pixels[band * length + i] = 0xFF000000 | image.getRGB(i * step, band * step);
			}
			return new PageEdge(pixels, length);
		}

		/** The color {@code along} the edge; it runs forth and back, so it has no seam. */
		private int at(int band, int along) {
			int lap = Math.floorMod(along, 2 * length);
			return pixels[band * length + (lap < length ? lap : 2 * length - 1 - lap)];
		}
	}

	/** How many rows {@link PageEdge} has: the width of the open page's border. */
	static final int PAGE_BANDS = 10;

	private final MinimapBorder border;
	private final BorderStyle style;
	private final boolean night;
	private final PageEdge pageEdge;

	/** @param night whether the map is on night paper */
	BorderPainter(MinimapBorder border, boolean night, PageEdge pageEdge) {
		this.border = border;
		this.style = BorderStyle.of(border, night);
		this.night = night;
		this.pageEdge = pageEdge;
	}

	// ---- the border --------------------------------------------------------------------------------------------------

	/** The border round a map of this size: {@code size + 2 * width} pixels each way, see-through inside and outside it. */
	int[] frame(int size, boolean round) {
		return round ? new Round(size).paint() : square(size);
	}

	/** How many screen pixels a border sticks out when it's drawn {@link #small}. */
	static int smallWidth(int width, int guiScale, int shrink) {
		return Math.ceilDiv(width * guiScale, shrink);
	}

	/**
	 * The border round a map {@code size} GUI pixels wide, {@code shrink} times smaller than usual and in screen pixels:
	 * each is the average of the pixels it covers. {@link #smallWidth} wide on every side.
	 */
	int[] small(int size, boolean round, int guiScale, int shrink) {
		int whole = size * shrink, width = style.width(), from = whole + 2 * width;
		int out = smallWidth(width, guiScale, shrink), side = size * guiScale + 2 * out;
		int[] frame = frame(whole, round), pixels = new int[side * side];
		// Counted from the map's own corner, so its edge falls between two pixels.
		int[] start = new int[side + 1];
		for (int i = 0; i <= side; i++) start[i] = width + Math.floorDiv((i - out) * shrink, guiScale);
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				pixels[y * side + x] = average(frame, from, start[x], start[y], Math.max(start[x] + 1, start[x + 1]), Math.max(start[y] + 1, start[y + 1]));
			}
		}
		if (round) closeGaps(pixels, side, out, size, guiScale);
		return pixels;
	}

	/**
	 * A small round map's edge goes in steps of a GUI pixel, coarser than the ring round it, so the ring's innermost
	 * color is carried inward to wherever the map begins.
	 */
	private static void closeGaps(int[] pixels, int side, int out, int size, int guiScale) {
		Minimap.View map = new Minimap.View(0, 0, size, true, 0, 0, 1, guiScale, 0);
		double middle = side / 2.0, reach = middle - out / 2.0;
		int[] ring = pixels.clone();
		for (int y = out; y < side - out; y++) {
			int[] row = map.chord(map.radius(), (y - out) / guiScale);
			for (int x = out; x < side - out; x++) {
				int across = (x - out) / guiScale;
				if (ring[y * side + x] >>> 24 == 0xFF || row != null && across >= row[0] && across < row[1]) continue;
				double dx = x + 0.5 - middle, dy = y + 0.5 - middle, from = Math.hypot(dx, dy);
				for (double r = from; r < reach; r += 0.5) {
					int p = ring[(int) (middle + dy * r / from) * side + (int) (middle + dx * r / from)];
					if (p >>> 24 != 0xFF) continue;
					pixels[y * side + x] = p;
					break;
				}
			}
		}
	}

	/** The average color of a box of pixels; those outside the image count as see-through. */
	private static int average(int[] pixels, int side, int x0, int y0, int x1, int y1) {
		int solid = 0, r = 0, g = 0, b = 0;
		for (int y = Math.max(0, y0); y < Math.min(side, y1); y++) {
			for (int x = Math.max(0, x0); x < Math.min(side, x1); x++) {
				int p = pixels[y * side + x];
				if (p == 0) continue;
				solid++;
				r += p >> 16 & 0xFF;
				g += p >> 8 & 0xFF;
				b += p & 0xFF;
			}
		}
		if (solid == 0) return 0;
		return 0xFF * solid / ((x1 - x0) * (y1 - y0)) << 24 | r / solid << 16 | g / solid << 8 | b / solid;
	}

	private enum Side { TOP, RIGHT, BOTTOM, LEFT }

	/**
	 * A pixel of a square border.
	 *
	 * @param side       the side of the border it's on
	 * @param band       which one-pixel band it's in, 0 outermost
	 * @param along      how far along its side it is
	 * @param fromMiddle the same, from the side's middle
	 * @param cornerX    how far in it is from the nearest corner
	 * @param bottom     whether it's in the bottom half
	 * @param right      whether it's in the right half
	 */
	private record Spot(Side side, int band, int along, int fromMiddle, int cornerX, int cornerY, boolean bottom, boolean right) {
		/** @param side the border's outer size */
		static Spot of(int x, int y, int side) {
			int cornerX = Math.min(x, side - 1 - x), cornerY = Math.min(y, side - 1 - y);
			boolean flat = cornerY <= cornerX, bottom = y > side / 2, right = x > side / 2;
			int along = flat ? x : y;
			return new Spot(flat ? bottom ? Side.BOTTOM : Side.TOP : right ? Side.RIGHT : Side.LEFT,
				Math.min(cornerX, cornerY), along, along - side / 2, cornerX, cornerY, bottom, right);
		}

		boolean onBottom() {
			return side == Side.BOTTOM;
		}

		boolean onRight() {
			return side == Side.RIGHT;
		}

		boolean onLeft() {
			return side == Side.LEFT;
		}

		/** How far along its side it is from the nearer end. */
		int fromCorner() {
			return Math.max(cornerX, cornerY);
		}

		int diagonal() {
			return cornerX + cornerY;
		}
	}

	private int[] square(int size) {
		int width = style.width(), side = size + 2 * width;
		int[] pixels = new int[side * side];
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				Spot s = Spot.of(x, y, side);
				if (s.band() >= width) continue;
				pixels[y * side + x] = switch (border) {
					case OPEN_PAGE -> squarePage(s);
					case GILT -> squareGilt(s);
					case STITCHED -> squareStitched(s);
					case MAP_EDGE -> squareMapEdge(s, side);
					case BRASS -> squareBrass(s);
					case PLAIN -> squarePlain(s);
				};
			}
		}
		return pixels;
	}

	private static int squarePlain(Spot s) {
		if (s.diagonal() == 0) return 0;
		// Light catches the top and sides of the light leather band, shadow sits along its bottom.
		if (s.band() == 1 && s.onBottom()) return LEATHER_DARK;
		return plainBand(s.band());
	}

	private static int plainBand(int band) {
		return switch (band) {
			case 1 -> LEATHER_LIGHT;
			case 2 -> LEATHER;
			case 3 -> TOOLING;
			default -> EDGE;
		};
	}

	/** The book's cover and the edges of its pages, with the bottom right corner curling up. */
	private int squarePage(Spot s) {
		if (s.bottom() && s.right() && s.cornerX() >= 4 && s.cornerY() >= 4) {
			int d = s.diagonal();
			if (d == 24) return paper(GOLD_DARK);
			if (d < 24 && s.cornerX() >= 5 && s.cornerY() >= 5) {
				if (d <= 12) return 0xFF70401C;
				if (d == 13) return paper(0xFFAC7F40);
				if (d < 20) return night ? 0xFF6B5A44 : 0xFFF4E2BC;
				return night ? 0xFF4A3E30 : 0xFFE1C28B;
			}
		}
		if (s.diagonal() < 3) return 0;
		if (s.diagonal() <= 4 && s.band() <= 2) return EDGE;
		if (s.band() == 1 && s.onBottom()) return LEATHER_DARK;
		// Two sides start further along, so that facing sides don't look alike.
		return paper(pageEdge.at(s.band(), s.onBottom() || s.onLeft() ? s.along() + 61 : s.along()));
	}

	/** Paper and leather as the open book has them on this paper. */
	private int paper(int color) {
		return night ? Theme.paper(color) : color;
	}

	/** Two gold lines with dots between them, and a gold diamond on a leather square in each corner. */
	private static int squareGilt(Spot s) {
		int x = s.cornerX(), y = s.cornerY();
		if (x < 13 && y < 13) {
			if (x == 0 && y == 0) return 0;
			if (x == 0 || y == 0 || x == 12 || y == 12) return EDGE;
			if (x >= 2 && x <= 10 && y >= 2 && y <= 10 && (x == 2 || x == 10 || y == 2 || y == 10)) return GOLD_MID;
			int diamond = Math.abs(x - 6) + Math.abs(y - 6);
			if (diamond == 2) return GOLD;
			if (diamond == 1) return GOLD_MID;
			return x == 1 && !s.right() ? LEATHER_LIGHT : LEATHER;
		}
		boolean dot = s.fromCorner() > 15 && Math.floorMod(s.fromMiddle(), 8) == 4;
		return switch (s.band()) {
			case 1 -> s.onBottom() ? LEATHER_DARK : LEATHER_LIGHT;
			case 3 -> s.onBottom() || s.onRight() ? GOLD_MID : GOLD;
			case 4 -> dot ? GOLD_MID : LEATHER;
			case 5 -> dot ? GOLD_DARK : LEATHER;
			default -> giltBand(s.band());
		};
	}

	private static int giltBand(int band) {
		return switch (band) {
			case 0, 8 -> EDGE;
			case 1 -> LEATHER_LIGHT;
			case 3 -> GOLD;
			case 6 -> GOLD_DARK;
			case 7 -> LEATHER_DARK;
			default -> LEATHER;
		};
	}

	/** Tan leather sewn along the middle, with a dark patch over each corner. */
	private static int squareStitched(Spot s) {
		int d = s.diagonal(), band = s.band();
		if (d < 2) return 0;
		if (d == 2) return EDGE;
		boolean rim = band == 0 || band == HIDE.length - 1;
		if (d == 18) return EDGE;
		if (d < 18) {
			if (rim) return HIDE_EDGE;
			if (band == 1) return s.bottom() ? LEATHER_DARK : LEATHER_LIGHT;
			return d == 15 && s.cornerX() % 2 == 0 ? GOLD : LEATHER;
		}
		boolean stitch = s.fromCorner() > 13 && Math.floorMod(s.fromMiddle() + 1, 6) < 4;
		if (band == 3 && stitch) return THREAD;
		if (band == 4 && stitch) return THREAD_SHADOW;
		return band == 1 && s.onBottom() ? 0xFF7A4F2C : HIDE[band];
	}

	private int ink() {
		return night ? 0xFFE8DAC0 : 0xFF3B2412;
	}

	private int page() {
		return night ? 0xFF282320 : 0xFFEBD3A3;
	}

	private int pageShade() {
		return night ? 0xFF3A332D : 0xFFD9BC86;
	}

	/** The striped edge of an old printed map, with a diamond in a box in each corner. */
	private int squareMapEdge(Spot s, int side) {
		int width = style.width(), x = s.cornerX(), y = s.cornerY();
		if (x <= width && y <= width) {
			double diamond = Math.abs(x - 4.5) + Math.abs(y - 4.5);
			if (diamond <= 4) return diamond <= 1 || diamond > 2 ? ink() : page();
			return x > 0 && y > 0 && x < width && y < width ? page() : ink();
		}
		return switch (s.band()) {
			case 0, 3, 6, 8 -> ink();
			case 2 -> pageShade();
			case 4, 5 -> {
				// An odd number of stripes, so that both ends of a side start with ink.
				int run = side - 2 * (width + 1), stripes = Math.max(1, Math.round(run / 8F)) | 1;
				yield (s.along() - width - 1) * stripes / run % 2 == 0 ? ink() : page();
			}
			default -> page();
		};
	}

	/** Dark wood with a brass line and tick marks, capped with brass at the corners. */
	private static int squareBrass(Spot s) {
		int x = s.cornerX(), y = s.cornerY(), band = s.band();
		if (x + y < 2) return 0;
		if (x + y == 2) return BRASS_EDGE;
		// A screw in the middle of each cap.
		int sx = s.right() ? 5 - x : x - 2, sy = s.bottom() ? 5 - y : y - 2;
		if (sx >= 0 && sx < 4 && sy >= 0 && sy < 4) return screw(sx, sy);
		if (cap(x, y)) {
			return switch (band) {
				case 0, 8 -> BRASS_EDGE;
				case 1 -> s.bottom() ? BRASS_DARK : BRASS_LIGHT;
				case 7 -> s.bottom() ? BRASS_LIGHT : BRASS_DARK;
				default -> BRASS;
			};
		}
		if (cap(x - 1, y) || cap(x, y - 1) || cap(x + 1, y) || cap(x, y + 1)) return BRASS_EDGE;
		int mark = Math.floorMod(s.fromMiddle(), 32);
		if (mark == 0 && band >= 5 && band <= 7) return GOLD;
		if (mark % 8 == 0 && band == 7) return GOLD;
		if (mark % 8 == 0 && band == 6) return BRASS_DARK;
		return switch (band) {
			case 0, 8 -> BRASS_EDGE;
			case 1 -> WOOD_LIGHT;
			case 3 -> WOOD_SOFT;
			case 4 -> s.onBottom() || s.onRight() ? BRASS_DARK : BRASS;
			default -> WOOD;
		};
	}

	/** Whether a brass cap covers this pixel, counted from the corner: its two ends are stepped to a rounded tip. */
	private static boolean cap(int x, int y) {
		int band = Math.min(x, y), end = Math.max(x, y);
		return band >= 0 && band < 9 && (end < 14 || end < 15 && band >= 1 && band <= 7 || end < 17 && band >= 2 && band <= 6);
	}

	private static int screw(int x, int y) {
		return switch (SCREW_HEAD[y].charAt(x)) {
			case 'h' -> BRASS_LIGHT;
			case 'm' -> BRASS;
			case 'd' -> BRASS_DARK;
			default -> SCREW;
		};
	}

	/** The border round a round map: the same designs bent into a ring, with the corner pieces on its diagonals. */
	private final class Round {
		private final int size, width = style.width(), side;
		private final int[] pixels;

		Round(int size) {
			this.size = size;
			this.side = size + 2 * width;
			this.pixels = new int[side * side];
		}

		/** Each band is cut from the same circles as the map ({@link Minimap.View#chord}), so they meet without a gap. */
		int[] paint() {
			Minimap.View v = new Minimap.View(width, width, size, true, 0, 0, 1, 1, 0);
			for (int y = 0; y < side; y++) {
				for (int band = 0; band < width; band++) {
					int[] ring = v.chord(v.radius() + width - band, y), inner = v.chord(v.radius() + width - band - 1, y);
					if (ring == null) continue;
					for (int x = ring[0]; x < ring[1]; x++) {
						if (inner == null || x < inner[0] || x >= inner[1]) pixels[y * side + x] = ring(band, x, y);
					}
				}
			}
			switch (border) {
				case GILT -> gilt();
				case BRASS -> brass();
				default -> {
				}
			}
			return pixels;
		}

		private int ring(int band, int x, int y) {
			// Clockwise from the top, 0 to 360.
			double turn = (Math.toDegrees(Math.atan2(x + 0.5 - side / 2.0, side / 2.0 - y - 0.5)) + 360) % 360;
			// Pixels along the middle of the ring to the nearest diagonal.
			double diagonal = Math.abs(turn % 90 - 45) / 180 * Math.PI * (size + width) / 2;
			return switch (border) {
				case PLAIN -> plainBand(band);
				case OPEN_PAGE -> paper(pageEdge.at(band, (int) (turn / 180 * Math.max(1, Math.round(size * 3.4 / 2 / pageEdge.length())) * pageEdge.length())));
				case GILT -> {
					if (band >= 1 && band <= 7 && diagonal < 8) yield diagonal >= 7 && band >= 3 && band <= 6 ? GOLD_MID : LEATHER;
					yield band == 3 && turn > 100 && turn < 260 ? GOLD_MID : giltBand(band);
				}
				case STITCHED -> {
					if (diagonal < 9) {
						if (band == 0 || band == width - 1) yield HIDE_EDGE;
						if (band == 1) yield y < side / 2 ? LEATHER_LIGHT : LEATHER_DARK;
						yield Math.abs(diagonal - 6.5) < 0.55 && band % 2 == 1 ? GOLD : LEATHER;
					}
					if (diagonal < 10) yield EDGE;
					long stitches = Math.round(2 * Math.PI * (size / 2.0 + width - 3.5) / 6);
					boolean stitch = turn / 360 * stitches % 1 < 0.64;
					yield band == 3 && stitch ? THREAD : band == 4 && stitch ? THREAD_SHADOW : HIDE[band];
				}
				case MAP_EDGE -> mapEdge(band, turn, x, y);
				case BRASS -> brass(band, turn);
			};
		}

		/** Stripes round the ring, broken by a diamond at the top, right, bottom and left. */
		private int mapEdge(int band, double turn, int x, int y) {
			double middle = size / 2.0 + width - 4.5, diamond = Double.MAX_VALUE;
			for (int i = 0; i < 4; i++) {
				double dx = side / 2.0 + Math.sin(i * Math.PI / 2) * middle, dy = side / 2.0 - Math.cos(i * Math.PI / 2) * middle;
				diamond = Math.min(diamond, Math.abs(x + 0.5 - dx) + Math.abs(y + 0.5 - dy));
			}
			if (diamond < 6.2) return diamond < 1.6 || diamond >= 3.2 ? ink() : page();
			if (band == 0 || band == width - 1) return ink();
			boolean stripe = (int) ((turn + 5.625) / 11.25) % 2 == 0;
			return stripe && band >= 3 && band <= 5 && diamond >= 8 ? ink() : page();
		}

		/** A brass ring lit from the top left, round a dark dial. */
		private int brass(int band, double turn) {
			if (band == 0 || band == width - 1) return BRASS_EDGE;
			if (band == 4) return SCREW;
			if (band > 4) return WOOD;
			double light = Math.cos(Math.toRadians(turn - 315)) * 0.8 + (band == 1 ? 0.35 : band == 3 ? -0.45 : 0);
			return light >= 0.25 ? BRASS_LIGHT : light >= -0.75 ? BRASS : BRASS_DARK;
		}

		/** The dots between the gold lines, and the diamonds. */
		private void gilt() {
			double middle = size / 2.0 + 4;
			long dots = Math.round(2 * Math.PI * middle / 64) * 8;
			for (int i = 0; i < dots; i++) {
				double turn = (i + 0.5) * 2 * Math.PI / dots;
				double diagonal = Math.abs(Math.toDegrees(turn) % 90 - 45) / 180 * Math.PI * middle;
				if (diagonal >= 10) dot(turn, 4.6, 0, GOLD_MID);
			}
			for (int[] at : diagonals(4.5, 5)) {
				for (int y = 0; y < 5; y++) {
					for (int x = 0; x < 5; x++) {
						char c = LOZENGE[y].charAt(x);
						if (c != '.') pixels[(at[1] + y) * side + at[0] + x] = c == 'G' ? GOLD : c == 'g' ? GOLD_MID : LEATHER;
					}
				}
			}
		}

		/** The dial's tick marks and the ring's screws. */
		private void brass() {
			int step = size > 100 ? 6 : 10;
			for (int degrees = 0; degrees < 360; degrees += step) {
				dot(Math.toRadians(degrees), 6.5, 0, BRASS_DARK);
				dot(Math.toRadians(degrees), 7.5, 0, GOLD);
			}
			for (int i = 0; i < 4; i++) {
				for (int band = 5; band <= 7; band++) {
					dot(i * Math.PI / 2, band + 0.5, -1, GOLD);
					dot(i * Math.PI / 2, band + 0.5, 0, GOLD);
				}
			}
			for (int[] at : diagonals(3, 4)) {
				for (int y = 0; y < 4; y++) {
					for (int x = 0; x < 4; x++) pixels[(at[1] + y) * side + at[0] + x] = screw(x, y);
				}
			}
		}

		/** Colors the pixel {@code in} from the ring's outer edge, {@code turn} clockwise from the top, moved {@code aside} along the ring. */
		private void dot(double turn, double in, int aside, int color) {
			double r = size / 2.0 + width - in, sin = Math.sin(turn), cos = Math.cos(turn);
			int x = (int) (side / 2.0 + sin * r + cos * aside), y = (int) (side / 2.0 - cos * r + sin * aside);
			pixels[y * side + x] = color;
		}

		/** The top left corners of a piece {@code across} pixels wide, centered {@code in} from the ring's outer edge on each of its diagonals. */
		private int[][] diagonals(double in, int across) {
			double r = (size / 2.0 + width - in) * Math.sqrt(0.5);
			// The far ones mirror the near ones, so all four sit the same way whether the piece is odd or even.
			int near = (int) Math.round(side / 2.0 - r - across / 2.0), far = side - across - near;
			return new int[][] {{near, near}, {far, near}, {near, far}, {far, far}};
		}
	}

	// ---- north and the coordinates -----------------------------------------------------------------------------------

	/** The badge's image, and where its middle is in it. */
	static final int BADGE_W = 16, BADGE_H = 20, BADGE_X = 8, BADGE_Y = 10;

	/**
	 * What the N stands on, without the letter.
	 *
	 * @param upright whether north is at the top; the map edge's has a point on it then
	 */
	int[] badge(boolean upright) {
		int[] pixels = new int[BADGE_W * BADGE_H];
		for (int y = 0; y < BADGE_H; y++) {
			for (int x = 0; x < BADGE_W; x++) pixels[y * BADGE_W + x] = badge(x - BADGE_X, y - BADGE_Y, upright);
		}
		return pixels;
	}

	private int badge(int x, int y, boolean upright) {
		return switch (border) {
			case OPEN_PAGE -> {
				// A leather bookmark, like the ones down the atlas's sides.
				if (outside(x, y, 6, -7, 6)) yield 0;
				if (onEdge(x, y, 6, -7, 6)) yield HIDE_EDGE;
				if (y == -6) yield 0xFF8A6A48;
				if (y == 5) yield 0xFF5A4028;
				yield x == -4 || x == 3 ? 0xFF644830 : 0xFF72543A;
			}
			case GILT -> {
				if (outside(x, y, 7, -7, 7) || corner(x, y, 7, -7, 7)) yield 0;
				if (onEdge(x, y, 7, -7, 7)) yield EDGE;
				yield !outside(x, y, 5, -5, 5) && onEdge(x, y, 5, -5, 5) ? GOLD_MID : LEATHER;
			}
			case STITCHED -> {
				if (outside(x, y, 7, -7, 7) || corner(x, y, 7, -7, 7)) yield 0;
				if (onEdge(x, y, 7, -7, 7)) yield EDGE;
				if (y == -6) yield LEATHER_LIGHT;
				if (y == 6) yield LEATHER_DARK;
				yield Math.abs(y) == 5 && x >= -5 && x < 5 && (x + 5) % 2 == 0 ? GOLD_MID : LEATHER;
			}
			case MAP_EDGE -> {
				if (upright && y < -6 && y >= -10) {
					int half = 5 - (-6 - y);
					if (x < -half || x >= half) yield 0;
					yield x >= -half + 2 && x < 0 && y > -9 ? page() : ink();
				}
				if (outside(x, y, 6, -6, 6)) yield 0;
				yield onEdge(x, y, 6, -6, 6) ? ink() : page();
			}
			case BRASS -> {
				double r = Math.hypot(x + 0.5, y + 0.5);
				if (r >= 8) yield 0;
				if (r >= 7) yield BRASS_EDGE;
				if (r < 5.6) yield WOOD;
				yield x + y < -4 ? BRASS_LIGHT : x + y > 4 ? BRASS_DARK : BRASS;
			}
			case PLAIN -> {
				if (outside(x, y, 5, -6, 5)) yield 0;
				if (onEdge(x, y, 5, -6, 5)) yield EDGE;
				yield y == -5 ? LEATHER_LIGHT : LEATHER;
			}
		};
	}

	/** Whether a pixel is off a box {@code half} pixels to each side of the middle, from {@code top} to {@code bottom}. */
	private static boolean outside(int x, int y, int half, int top, int bottom) {
		return x < -half || x >= half || y < top || y > bottom;
	}

	private static boolean onEdge(int x, int y, int half, int top, int bottom) {
		return x == -half || x == half - 1 || y == top || y == bottom;
	}

	private static boolean corner(int x, int y, int half, int top, int bottom) {
		return (x == -half || x == half - 1) && (y == top || y == bottom);
	}

	/** The plate behind the coordinates, {@code width} wide and as tall as the style says. */
	int[] plate(int width) {
		int height = style.plateHeight();
		int[] pixels = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) pixels[y * width + x] = plate(Math.min(x, width - 1 - x), y, height);
		}
		return pixels;
	}

	/** @param end how far in from the nearer end */
	private int plate(int end, int y, int height) {
		boolean edge = end == 0 || y == 0 || y == height - 1, last = y == height - 2;
		return switch (border) {
			case OPEN_PAGE -> {
				// A slip of paper, its bottom edge a little torn.
				boolean nick = end == 3 || end == 18;
				if (nick && y == height - 1) yield 0;
				if (edge || nick && last) yield GOLD_DARK;
				yield last ? night ? 0xFF1E1A17 : pageShade() : page();
			}
			case GILT -> {
				if (edge) yield EDGE;
				if (end >= 2 && y >= 2 && y <= height - 3 && (end == 2 || y == 2 || y == height - 3)) yield GOLD_MID;
				yield last ? LEATHER_DARK : LEATHER;
			}
			case STITCHED -> {
				if (edge) yield EDGE;
				if (y == height - 3 && end >= 2 && (end - 2) % 6 < 4) yield GOLD_MID;
				yield last ? LEATHER_DARK : LEATHER;
			}
			case MAP_EDGE -> edge ? ink() : last ? night ? 0xFF1E1A17 : pageShade() : page();
			case BRASS -> {
				if (edge) yield BRASS_EDGE;
				if (end == 3 && y == height / 2) yield SCREW;
				yield y == 1 ? BRASS_LIGHT : last ? BRASS_DARK : BRASS;
			}
			case PLAIN -> {
				if (end == 0 || y == height - 1) yield EDGE;
				yield last ? LEATHER_DARK : LEATHER;
			}
		};
	}
}
