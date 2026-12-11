package io.github.mylesgit.parchmentatlas.render;

import org.jspecify.annotations.Nullable;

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

		int side = PX + 2 * MARGIN;
		boolean[] inside = new boolean[side * side];
		int worldX0 = tileX0 * TILE - MARGIN, worldY0 = tileZ0 * TILE - MARGIN;
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int wx = worldX0 + x, wy = worldY0 + y;
				float f = field(known, span, tileX0 - 2, tileZ0 - 2, wx, wy);
				if (f <= 0.0F) continue;
				if (f >= 1.0F) {
					inside[y * side + x] = true;
					continue;
				}
				inside[y * side + x] = f + AMPLITUDE * noise(wx, wy) > 0.5F;
			}
		}
		int[] toInside = distances(inside, side, false, SHADOW + 1);
		int[] toOutside = distances(inside, side, true, 2);

		// Night paper is already dark, so the shadow there is deeper and the rim brighter to keep the tear visible.
		int rim = dark ? 0x58E8DAC0 : 0x70FFF6E0;
		int line = dark ? 0xB0CBBBA0 : 0xA05E4127;
		for (int y = 0; y < PX; y++) {
			for (int x = 0; x < PX; x++) {
				int m = (y + MARGIN) * side + x + MARGIN;
				int i = y * PX + x;
				if (inside[m]) {
					if (toOutside[m] == 1) pixels[i] = over(pixels[i], rim);
					continue;
				}
				// Past the tear: the page shows through, with the line and then a fading shadow.
				int d = toInside[m];
				if (d == 1) pixels[i] = line;
				else if (d <= SHADOW) pixels[i] = (int) ((dark ? 0xB0 : 0x48) * (1.0F - (d - 2) / (float) SHADOW)) << 24;
				else pixels[i] = 0;
			}
		}
	}

	/** Which tiles are explored, by tile index at the region's zoom. */
	@FunctionalInterface
	public interface Explored {
		boolean at(int tileX, int tileZ);
	}

	/**
	 * How explored a map pixel is: 1 at the middle of an explored tile, 0 at the middle of an unexplored one,
	 * blended in between, so 0.5 falls on the border between the two.
	 */
	static float field(boolean[] known, int span, int originTileX, int originTileZ, int wx, int wy) {
		float fx = (wx - TILE / 2.0F) / TILE - originTileX, fy = (wy - TILE / 2.0F) / TILE - originTileZ;
		int ix = (int) Math.floor(fx), iy = (int) Math.floor(fy);
		float ax = fx - ix, ay = fy - iy;
		float a = at(known, span, ix, iy), b = at(known, span, ix + 1, iy);
		float c = at(known, span, ix, iy + 1), d = at(known, span, ix + 1, iy + 1);
		return (a + (b - a) * ax) * (1 - ay) + (c + (d - c) * ax) * ay;
	}

	private static float at(boolean[] known, int span, int x, int z) {
		if (x < 0 || z < 0 || x >= span || z >= span) return 0;
		return known[z * span + x] ? 1 : 0;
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

	/**
	 * Distance (8-neighbour steps, capped at {@code cap}) from each pixel to the nearest pixel on the other side:
	 * from outside pixels to the explored area, or with {@code fromInside} from explored pixels to the outside.
	 * Two sweeps over the image.
	 */
	static int[] distances(boolean[] inside, int side, boolean fromInside, int cap) {
		int[] d = new int[inside.length];
		for (int i = 0; i < d.length; i++) d[i] = inside[i] == fromInside ? cap : 0;
		for (int y = 0; y < side; y++) {
			for (int x = 0; x < side; x++) {
				int i = y * side + x;
				if (d[i] == 0) continue;
				int best = d[i];
				if (x > 0) best = Math.min(best, d[i - 1] + 1);
				if (y > 0) {
					best = Math.min(best, d[i - side] + 1);
					if (x > 0) best = Math.min(best, d[i - side - 1] + 1);
					if (x < side - 1) best = Math.min(best, d[i - side + 1] + 1);
				}
				d[i] = best;
			}
		}
		for (int y = side - 1; y >= 0; y--) {
			for (int x = side - 1; x >= 0; x--) {
				int i = y * side + x;
				if (d[i] == 0) continue;
				int best = d[i];
				if (x < side - 1) best = Math.min(best, d[i + 1] + 1);
				if (y < side - 1) {
					best = Math.min(best, d[i + side] + 1);
					if (x < side - 1) best = Math.min(best, d[i + side + 1] + 1);
					if (x > 0) best = Math.min(best, d[i + side - 1] + 1);
				}
				d[i] = best;
			}
		}
		return d;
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
