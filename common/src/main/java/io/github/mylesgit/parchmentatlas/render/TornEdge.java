package io.github.mylesgit.parchmentatlas.render;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/**
 * Makes the edge of the explored map look like torn paper: a wavy line where exploration stops, a light rim just
 * inside it and a soft shadow on the bare page outside.
 * <p>
 * It is painted into each region's image on the background painter thread, once per repaint, so drawing the map
 * costs nothing extra per frame. The tear is worked out from which tiles are explored plus noise taken from
 * position in the map, so neighboring regions agree along their shared edge without needing each other's pixels.
 * Pure Java, so it can run (and be tested) without the game.
 */
public final class TornEdge {
	private static final int PX = RegionPainter.REGION_PX;
	private static final int TILE = RegionPainter.TILE_PX;
	/** Pixels worked out beyond each side of the region, enough for the shadow to reach across region edges. */
	private static final int MARGIN = 6;
	/** How far the tear wanders from the tile border, as a share of the explored/unexplored step. */
	private static final float AMPLITUDE = 0.45F;
	private static final int SHADOW = 5;

	private TornEdge() {
	}

	/**
	 * Adds the torn edge to a painted region. A region with nothing explored inside it can still get the tear and
	 * shadow of explored tiles just across its border, so {@code pixels} may be null going in.
	 *
	 * @return the region's pixels, or null if it is still blank
	 */
	public static int @Nullable [] apply(int @Nullable [] pixels, TileGrid grid, int regionX, int regionZ, int step, boolean dark) {
		int[] out = pixels != null ? pixels : new int[PX * PX];
		apply(out, (tx, tz) -> grid.isExplored(tx * step, tz * step), regionX, regionZ, dark);
		if (pixels == null) {
			for (int p : out) if (p != 0) return out;
			return null;
		}
		return out;
	}

	/**
	 * @param pixels  the region's finished pixels (ARGB, {@link RegionPainter#REGION_PX} square), changed in place
	 * @param explored whether a tile is explored, by tile index at this zoom (the region's first tile is
	 *                 {@code regionX * REGION_TILES})
	 */
	public static void apply(int[] pixels, Explored explored, int regionX, int regionZ, boolean dark) {
		int tileX0 = regionX * RegionPainter.REGION_TILES, tileZ0 = regionZ * RegionPainter.REGION_TILES;
		// The tiles that can affect this region: the region plus one on each side (the field blends neighbors).
		int span = RegionPainter.REGION_TILES + 4;
		boolean[] known = new boolean[span * span];
		boolean any = false, all = true;
		for (int z = 0; z < span; z++) {
			for (int x = 0; x < span; x++) {
				boolean e = explored.at(tileX0 - 2 + x, tileZ0 - 2 + z);
				known[z * span + x] = e;
				any |= e;
				all &= e;
			}
		}
		if (!any || all) return; // no edge anywhere near: leave the region as painted

		BitPlane inside = inside(known, span, tileX0 * TILE, tileZ0 * TILE);
		// Night paper is already dark, so the shadow there is deeper and the rim brighter to keep the tear visible.
		int rim = dark ? 0x58E8DAC0 : 0x70FFF6E0;
		int line = dark ? 0xB0CBBBA0 : 0xA05E4127;
		inside.and(inside.inverted().grown()).forEachRun(inRegion((from, to) -> {
			for (int i = from; i < to; i++) pixels[i] = over(pixels[i], rim);
		}));
		// Past the tear: the page shows through, with the line and then a fading shadow, one pixel farther out each time.
		BitPlane covered = inside;
		for (int d = 1; d <= SHADOW; d++) {
			BitPlane wider = covered.grown();
			int color = d == 1 ? line : (int) ((dark ? 0xB0 : 0x48) * (1.0F - (d - 2) / (float) SHADOW)) << 24;
			wider.minus(covered).forEachRun(inRegion((from, to) -> Arrays.fill(pixels, from, to, color)));
			covered = wider;
		}
		covered.inverted().forEachRun(inRegion((from, to) -> Arrays.fill(pixels, from, to, 0)));
	}

	/** Pixels of the region's image from one index up to, not including, another. */
	@FunctionalInterface
	private interface Span {
		void at(int from, int to);
	}

	/** Passes on the part of each run that lies inside the region, without its {@link #MARGIN}. */
	private static BitPlane.Run inRegion(Span span) {
		return (from, to, y) -> {
			int row = y - MARGIN, first = Math.max(0, from - MARGIN), end = Math.min(PX, to - MARGIN);
			if (row >= 0 && row < PX && first < end) span.at(row * PX + first, row * PX + end);
		};
	}

	/**
	 * The pixels on the explored side of the tear, in the region and {@link #MARGIN} round it. Taken in squares between
	 * four tiles' middles: only where those tiles differ does the tear pass through, so the rest is filled at once.
	 *
	 * @param known  which tiles are explored, {@code span} to a row, from two before the region's first
	 * @param worldX the map pixel of the region's left edge
	 * @param worldY the map pixel of its top edge
	 */
	private static BitPlane inside(boolean[] known, int span, int worldX, int worldY) {
		BitPlane inside = new BitPlane(PX + 2 * MARGIN);
		for (int cz = -1; cz < RegionPainter.REGION_TILES; cz++) {
			int top = cz * TILE + TILE / 2, minY = Math.max(-MARGIN, top), maxY = Math.min(PX + MARGIN, top + TILE);
			for (int cx = -1; cx < RegionPainter.REGION_TILES; cx++) {
				int left = cx * TILE + TILE / 2, minX = Math.max(-MARGIN, left), maxX = Math.min(PX + MARGIN, left + TILE);
				int i = (cz + 2) * span + cx + 2;
				boolean a = known[i], b = known[i + 1], c = known[i + span], d = known[i + span + 1];
				if (!a && !b && !c && !d) continue;
				boolean whole = a && b && c && d;
				for (int y = minY; y < maxY; y++) {
					if (whole) {
						inside.set(minX + MARGIN, maxX + MARGIN, y + MARGIN);
						continue;
					}
					float ay = (y - top) / (float) TILE;
					for (int x = minX; x < maxX; x++) {
						float f = field(a, b, c, d, (x - left) / (float) TILE, ay);
						if (tornInside(f, worldX + x, worldY + y)) inside.set(x + MARGIN, y + MARGIN);
					}
				}
			}
		}
		return inside;
	}

	/** Whether a map pixel this explored ({@link #field}) is on the explored side of the tear. */
	private static boolean tornInside(float f, int wx, int wy) {
		// The noise stays within half a step either way (and a hair of rounding), so far from the border it can't matter.
		float most = AMPLITUDE * 0.51F;
		if (f <= 0.5F - most) return false;
		return f > 0.5F + most || f + AMPLITUDE * noise(wx, wy) > 0.5F;
	}

	/** Which tiles are explored, by tile index at the region's zoom. */
	@FunctionalInterface
	public interface Explored {
		boolean at(int tileX, int tileZ);
	}

	/**
	 * How explored a map pixel is: 1 at the middle of an explored tile, 0 at the middle of an unexplored one,
	 * blended in between, so 0.5 falls on the border between the two.
	 *
	 * @param a  whether the tile up and left of the pixel is explored; {@code b} up right, {@code c} down left, {@code d} down right
	 * @param ax how far the pixel is from the left tiles' middle to the right ones', 0 to 1; {@code ay} the same downward
	 */
	private static float field(boolean a, boolean b, boolean c, boolean d, float ax, float ay) {
		float fa = a ? 1 : 0, fb = b ? 1 : 0, fc = c ? 1 : 0, fd = d ? 1 : 0;
		return (fa + (fb - fa) * ax) * (1 - ay) + (fc + (fd - fc) * ax) * ay;
	}

	/** Smooth noise in about -0.5..0.5: a coarse wave for the tear's shape plus a fine one for ragged fibres. */
	static float noise(int wx, int wy) {
		return 0.7F * (value(wx / 9.0F, wy / 9.0F, 0) - 0.5F) + 0.3F * (value(wx / 3.0F, wy / 3.0F, 1) - 0.5F);
	}

	private static float value(float x, float y, int seed) {
		int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
		float ax = smooth(x - ix), ay = smooth(y - iy);
		float a = hash(ix, iy, seed), b = hash(ix + 1, iy, seed), c = hash(ix, iy + 1, seed), d = hash(ix + 1, iy + 1, seed);
		return (a + (b - a) * ax) * (1 - ay) + (c + (d - c) * ax) * ay;
	}

	private static float smooth(float t) {
		return t * t * (3 - 2 * t);
	}

	private static float hash(int x, int y, int seed) {
		int h = x * 0x27D4EB2D ^ y * 0x165667B1 ^ seed * 0x5BD1E995;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		h ^= h >>> 12;
		return (h & 0xFFFF) / 65535.0F;
	}

	/** {@code top} (ARGB, straight alpha) laid over {@code base}. */
	static int over(int base, int top) {
		int ta = top >>> 24, ba = base >>> 24;
		if (ta == 0) return base;
		int outA = ta + ba * (255 - ta) / 255;
		if (outA == 0) return 0;
		int r = mix(base >> 16 & 0xFF, ba, top >> 16 & 0xFF, ta, outA);
		int g = mix(base >> 8 & 0xFF, ba, top >> 8 & 0xFF, ta, outA);
		int b = mix(base & 0xFF, ba, top & 0xFF, ta, outA);
		return outA << 24 | r << 16 | g << 8 | b;
	}

	private static int mix(int bc, int ba, int tc, int ta, int outA) {
		return (tc * ta + bc * ba * (255 - ta) / 255) / outA;
	}
}
