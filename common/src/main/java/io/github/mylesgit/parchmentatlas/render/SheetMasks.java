package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.SubTile;
import io.github.mylesgit.parchmentatlas.tiles.TileTexture;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which pixels of a tile sheet lie beyond the outline its edge pieces draw. Every sheet has the same layout: each
 * 8x8 piece is an outer corner, a straight edge, an inner corner or interior, and faces a known direction. An edge
 * piece's outline is drawn in strong ink; past it the art leaves blank space for the neighbor, or draws the
 * neighbor itself (a beach's ripples are the sea). Worked out once per sheet, from the art alone.
 */
public final class SheetMasks {
	/** Inside the tile's own area. */
	public static final byte INSIDE = 0;
	/** Flag: past the piece's outline (stopped by any ink), blank space left for the neighbor. */
	public static final byte BLANK = 1;
	/** Flag: past a strong outline, where shore art drew the neighboring water (a beach's ripples). */
	public static final byte DRAWN = 2;
	/** Flag: a corner piece of shore art that is all ripples: the whole piece is water. */
	public static final byte ALL_WATER = 4;
	/**
	 * Flag: past the rim, for a liquid drawn with a bold rim and strokes reaching out from it (lava's crater rim and
	 * its spikes): everything a flood from outside reaches through light marks, plus the bold strokes it touches.
	 * Past this the ground is the shore's, so lava's color stays inside its rim.
	 */
	public static final byte PAST_RIM = 8;

	/** Opacity from which a pixel is part of an outline rather than light shading (ripples, specks). */
	static final int LINE_ALPHA = 130;
	/**
	 * The same for a piece whose outline leaks at {@link #LINE_ALPHA}: a stony shore and lava's rim have a few pixels
	 * drawn this faint. Not for every piece, as beaches draw waves at this opacity.
	 */
	static final int FAINT_LINE_ALPHA = 128;
	/** Opacity from which a pixel can close the outline of a rock ({@link #rocks}), which is drawn fainter on its land side. */
	private static final int ROCK_ALPHA = 100;
	private static final int SUB = 8;
	private static final boolean[] NO_ROCKS = new boolean[SUB * SUB];
	private static final Map<int[], byte[]> CACHE = new ConcurrentHashMap<>();

	private SheetMasks() {
	}

	public static byte[] of(int[] sheet) {
		return CACHE.computeIfAbsent(sheet, SheetMasks::compute);
	}

	public static void clear() {
		CACHE.clear();
	}

	private static byte[] compute(int[] sheet) {
		int w = TileTexture.SHEET_WIDTH;
		byte[] mask = new byte[sheet.length];
		for (SubTile.Part part : SubTile.Part.values()) {
			// SINGLE_OBJECT is a tile with no like neighbors at all (a one-tile pond): its pieces are outer corners.
			for (SubTile.Shape shape : new SubTile.Shape[]{SubTile.Shape.CONVEX, SubTile.Shape.HORIZONTAL, SubTile.Shape.VERTICAL, SubTile.Shape.CONCAVE, SubTile.Shape.SINGLE_OBJECT}) {
				SubTile probe = new SubTile(part);
				probe.shape = shape;
				int ox = probe.getTextureU() * SUB, oy = probe.getTextureV() * SUB;
				boolean left = part == SubTile.Part.TOP_LEFT || part == SubTile.Part.BOTTOM_LEFT;
				boolean top = part == SubTile.Part.TOP_LEFT || part == SubTile.Part.TOP_RIGHT;
				boolean outerCorner = shape == SubTile.Shape.CONVEX || shape == SubTile.Shape.SINGLE_OBJECT;
				boolean fromSide = outerCorner || shape == SubTile.Shape.VERTICAL;
				boolean fromEnd = outerCorner || shape == SubTile.Shape.HORIZONTAL;
				boolean fromCorner = shape == SubTile.Shape.CONCAVE;
				// Blank space past the outline: any ink is a wall (water art draws its shore line lightly).
				int[] region = flood(sheet, w, ox, oy, left, top, fromSide, fromEnd, fromCorner, 1);
				if (region != null) for (int k : region) mask[(oy + k / SUB) * w + ox + k % SUB] |= BLANK;
				int wall = LINE_ALPHA;
				int[] past = flood(sheet, w, ox, oy, left, top, fromSide, fromEnd, fromCorner, wall);
				// An outer corner that is nothing but ripples has no outline to look for.
				boolean allRipples = past == null && outerCorner && ripples(sheet, w, ox, oy);
				if (past == null && !allRipples) {
					wall = FAINT_LINE_ALPHA;
					past = flood(sheet, w, ox, oy, left, top, fromSide, fromEnd, fromCorner, wall);
				}
				if (past != null) {
					for (int k : past) mask[(oy + k / SUB) * w + ox + k % SUB] |= PAST_RIM;
					for (int k : boldStrokesTouching(sheet, w, ox, oy, past, wall, NO_ROCKS)) mask[(oy + k / SUB) * w + ox + k % SUB] |= PAST_RIM;
				}
				// Water drawn past a strong outline (shore art): light ripples don't stop this one. Never in an inner
				// corner: there the water tile on the diagonal draws its own shore, and shore art fills the corner with
				// its ground (whose texture, a stony shore's rocks or a mangrove's trees, could pass for ripples).
				if (shape == SubTile.Shape.CONCAVE) continue;
				if (past != null && marked(sheet, w, ox, oy, past) * 5 >= past.length) {
					for (int k : past) mask[(oy + k / SUB) * w + ox + k % SUB] |= DRAWN;
					// The flood stops at bold strokes, but those touching the water it found are the water's drawing
					// too: heavier waves out at sea, and the shore line itself (so it takes the sea's ink, like a lake
					// shore does, instead of leaving specks of sand ink in the water). All but the outline of a rock.
					int[] strokes = boldStrokesTouching(sheet, w, ox, oy, past, wall, NO_ROCKS);
					boolean[] rocks = rocks(sheet, w, ox, oy, past, strokes, left, top, fromSide, fromEnd);
					for (int k : boldStrokesTouching(sheet, w, ox, oy, past, wall, rocks)) mask[(oy + k / SUB) * w + ox + k % SUB] |= DRAWN;
				} else if (allRipples) {
					// An outer corner that is nothing but ripples: the water wraps round the shore's corner here.
					for (int y = 0; y < SUB; y++) for (int x = 0; x < SUB; x++) mask[(oy + y) * w + ox + x] |= ALL_WATER;
				}
			}
		}
		return mask;
	}

	/**
	 * Floods one piece from its outer side(s) through pixels fainter than {@code wall}. Returns the reached pixels
	 * (piece-local indices), or null if there's no outline: the flood got through to the tile's side of the piece
	 * (the far row or column of a straight edge, or the innermost pixel of a corner, whose outline curves across
	 * the piece) or covered nearly all of it.
	 */
	private static int @Nullable [] flood(int[] sheet, int w, int ox, int oy, boolean left, boolean top, boolean fromSide, boolean fromEnd, boolean fromCorner, int wall) {
		boolean[] seen = new boolean[SUB * SUB];
		int[] queue = new int[SUB * SUB];
		int tail = 0;
		int outerX = left ? 0 : SUB - 1, outerY = top ? 0 : SUB - 1;
		for (int k = 0; k < SUB; k++) {
			if (fromSide) tail = push(sheet, w, ox, oy, outerX, k, seen, queue, tail, wall);
			if (fromEnd) tail = push(sheet, w, ox, oy, k, outerY, seen, queue, tail, wall);
		}
		if (fromCorner) {
			tail = push(sheet, w, ox, oy, outerX, outerY, seen, queue, tail, wall);
			tail = push(sheet, w, ox, oy, left ? 1 : SUB - 2, outerY, seen, queue, tail, wall);
			tail = push(sheet, w, ox, oy, outerX, top ? 1 : SUB - 2, seen, queue, tail, wall);
		}
		for (int head = 0; head < tail; head++) {
			int x = queue[head] % SUB, y = queue[head] / SUB;
			if (x > 0) tail = push(sheet, w, ox, oy, x - 1, y, seen, queue, tail, wall);
			if (x < SUB - 1) tail = push(sheet, w, ox, oy, x + 1, y, seen, queue, tail, wall);
			if (y > 0) tail = push(sheet, w, ox, oy, x, y - 1, seen, queue, tail, wall);
			if (y < SUB - 1) tail = push(sheet, w, ox, oy, x, y + 1, seen, queue, tail, wall);
		}
		if (tail == 0 || tail * 10 > SUB * SUB * 9) return null;
		int innerX = left ? SUB - 1 : 0, innerY = top ? SUB - 1 : 0;
		boolean corner = fromCorner || (fromSide && fromEnd);
		for (int k = 0; k < tail; k++) {
			int x = queue[k] % SUB, y = queue[k] / SUB;
			if (corner ? (x == innerX && y == innerY) : ((fromSide && x == innerX) || (fromEnd && y == innerY))) return null;
		}
		return java.util.Arrays.copyOf(queue, tail);
	}

	/**
	 * Bold strokes (pixels at an outline's opacity, joined corner to corner) that touch a region, followed to their
	 * ends within the piece: the shore line along the sea, and heavier waves drawn inside it. Not the outlines of
	 * {@code rocks}.
	 */
	static int[] boldStrokesTouching(int[] sheet, int w, int ox, int oy, int[] region, int wall, boolean[] rocks) {
		boolean[] in = new boolean[SUB * SUB];
		for (int k : region) in[k] = true;
		boolean[] taken = new boolean[SUB * SUB];
		int[] queue = new int[SUB * SUB];
		int tail = 0;
		for (int y = 0; y < SUB; y++) {
			for (int x = 0; x < SUB; x++) {
				int k = y * SUB + x;
				if (in[k] || !bold(sheet, w, ox, oy, x, y, wall) || touches(rocks, x, y)) continue;
				if (touches(in, x, y)) {
					taken[k] = true;
					queue[tail++] = k;
				}
			}
		}
		for (int head = 0; head < tail; head++) {
			int x = queue[head] % SUB, y = queue[head] / SUB;
			for (int dy = -1; dy <= 1; dy++) {
				for (int dx = -1; dx <= 1; dx++) {
					int nx = x + dx, ny = y + dy;
					if (nx < 0 || ny < 0 || nx >= SUB || ny >= SUB) continue;
					int k = ny * SUB + nx;
					if (taken[k] || in[k] || !bold(sheet, w, ox, oy, nx, ny, wall) || touches(rocks, nx, ny)) continue;
					taken[k] = true;
					queue[tail++] = k;
				}
			}
		}
		return java.util.Arrays.copyOf(queue, tail);
	}

	/**
	 * The insides of the rocks drawn along a stony shore: ground shut in by the strokes along the sea and other lines,
	 * with no way through to the tile's side of the piece. Rocks are the land's, outlines and all, or their insides would
	 * be left as flecks of ground in the water.
	 */
	private static boolean[] rocks(int[] sheet, int w, int ox, int oy, int[] sea, int[] strokes, boolean left, boolean top, boolean fromSide, boolean fromEnd) {
		boolean[] seen = new boolean[SUB * SUB];
		for (int k = 0; k < seen.length; k++) seen[k] = bold(sheet, w, ox, oy, k % SUB, k / SUB, ROCK_ALPHA);
		for (int k : sea) seen[k] = true;
		for (int k : strokes) seen[k] = true;
		int innerX = left ? SUB - 1 : 0, innerY = top ? SUB - 1 : 0;
		int[] queue = new int[SUB * SUB];
		int tail = 0;
		for (int k = 0; k < SUB * SUB; k++) {
			// From a straight edge's far row or column, or from a corner's innermost pixel.
			if (seen[k] || (fromSide && k % SUB != innerX) || (fromEnd && k / SUB != innerY)) continue;
			seen[k] = true;
			queue[tail++] = k;
		}
		for (int head = 0; head < tail; head++) {
			int x = queue[head] % SUB, y = queue[head] / SUB;
			for (int d = 0; d < 4; d++) {
				int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0);
				if (nx < 0 || ny < 0 || nx >= SUB || ny >= SUB || seen[ny * SUB + nx]) continue;
				seen[ny * SUB + nx] = true;
				queue[tail++] = ny * SUB + nx;
			}
		}
		boolean[] rocks = new boolean[SUB * SUB];
		for (int k = 0; k < rocks.length; k++) rocks[k] = !seen[k];
		return rocks;
	}

	private static boolean bold(int[] sheet, int w, int ox, int oy, int x, int y, int wall) {
		return (sheet[(oy + y) * w + ox + x] >>> 24) >= wall;
	}

	private static boolean touches(boolean[] in, int x, int y) {
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				int nx = x + dx, ny = y + dy;
				if (nx >= 0 && ny >= 0 && nx < SUB && ny < SUB && in[ny * SUB + nx]) return true;
			}
		}
		return false;
	}

	private static int marked(int[] sheet, int w, int ox, int oy, int[] region) {
		int n = 0;
		for (int k : region) if ((sheet[(oy + k / SUB) * w + ox + k % SUB] >>> 24) != 0) n++;
		return n;
	}

	/** Whether a piece is scattered with light marks (at least an eighth of its pixels) and hardly any strong lines. */
	private static boolean ripples(int[] sheet, int w, int ox, int oy) {
		int marks = 0, strong = 0;
		for (int y = 0; y < SUB; y++) {
			for (int x = 0; x < SUB; x++) {
				int alpha = sheet[(oy + y) * w + ox + x] >>> 24;
				if (alpha >= LINE_ALPHA) strong++;
				else if (alpha > 0) marks++;
			}
		}
		return strong <= 6 && marks * 8 >= SUB * SUB;
	}

	/**
	 * Whether a texture is shore art: a land tile that draws the neighboring water itself (beaches, stony and
	 * snowy shores). Recognized by name, like the bundled {@code *_shore_water} sheets; resource packs can name
	 * theirs the same way.
	 */
	public static boolean isShore(TileTexture texture) {
		return texture.texture().getPath().contains("shore");
	}

	private static int push(int[] sheet, int w, int ox, int oy, int x, int y, boolean[] seen, int[] queue, int tail, int wall) {
		int k = y * SUB + x;
		if (seen[k] || (sheet[(oy + y) * w + ox + x] >>> 24) >= wall) return tail;
		seen[k] = true;
		queue[tail] = k;
		return tail + 1;
	}
}
