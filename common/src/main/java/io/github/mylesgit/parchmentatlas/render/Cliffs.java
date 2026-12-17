package io.github.mylesgit.parchmentatlas.render;

import io.github.mylesgit.parchmentatlas.tiles.BiomeTileProviders;
import net.minecraft.resources.Identifier;

/**
 * Cliffs where the Nether's floor drops sharply: a wavering ink line along the top of the drop with a soft shadow
 * below it and the odd stroke of broken rock, the way the soul sand plateaus' edges are drawn. Drawn into the art before it's colored, so
 * every map style inks it like the rest of the drawing. Only on the high side of the drop and inside its own tile,
 * so neighboring regions never cut a stroke in half.
 */
final class Cliffs {
	/** A drop of this many height bands (valley to high, low to peak) or more is a cliff. */
	static final int DROP = 3;
	/** The pack's one ink, at the opacities its outlines and its light strokes use. */
	private static final int INK = 0x330000, LINE_ALPHA = 205, SHADE_ALPHA = 70;
	private static final Identifier SOUL_SAND_VALLEY = Identifier.withDefaultNamespace("soul_sand_valley");

	private Cliffs() {
	}

	/**
	 * Whether this biome's map gets cliffs: the Nether's biomes (those that meet at a crisp line), except soul sand
	 * valleys, whose plateau art draws its own edges.
	 */
	static boolean drawsCliffs(Identifier biome) {
		return !biome.equals(SOUL_SAND_VALLEY) && BiomeTileProviders.hasCrispBorder(biome);
	}

	static void draw(int[] pixels, TileGrid grid, int regionX, int regionZ, int step) {
		int tiles = RegionPainter.REGION_TILES, px = RegionPainter.TILE_PX, n = RegionPainter.REGION_PX;
		for (int tz = 0; tz < tiles; tz++) {
			for (int tx = 0; tx < tiles; tx++) {
				int cx = (regionX * tiles + tx) * step, cz = (regionZ * tiles + tz) * step;
				if (grid.cliffBand(cx, cz) < DROP) continue;
				int worldX = (regionX * tiles + tx) * px, worldZ = (regionZ * tiles + tz) * px;
				// East, west, south, north: (along x, along z) of the edge and which way is downhill.
				for (int side = 0; side < 4; side++) {
					int dx = side == 0 ? 1 : side == 1 ? -1 : 0, dz = side == 2 ? 1 : side == 3 ? -1 : 0;
					if (!drop(grid, cx, cz, dx, dz, step)) continue;
					// A lone tile's drop is more likely a bump than a cliff: only runs of two or more are drawn.
					int ax = dz != 0 ? step : 0, az = dx != 0 ? step : 0;
					if (!drop(grid, cx + ax, cz + az, dx, dz, step) && !drop(grid, cx - ax, cz - az, dx, dz, step)) continue;
					edge(pixels, n, tx * px, tz * px, px, dx, dz, worldX, worldZ, side);
				}
			}
		}
	}

	/** Whether the tile at this chunk drops a cliff's height to its neighbor at (dx, dz). */
	private static boolean drop(TileGrid grid, int cx, int cz, int dx, int dz, int step) {
		int band = grid.cliffBand(cx, cz), low = grid.cliffBand(cx + dx * step, cz + dz * step);
		return band >= 0 && low >= 0 && band - low >= DROP;
	}

	/** One tile's cliff along the side facing (dx, dz). */
	private static void edge(int[] pixels, int n, int x0, int y0, int px, int dx, int dz, int worldX, int worldZ, int side) {
		for (int t = 0; t < px; t++) {
			// Along the edge: t. The line wanders in and out by a pixel or so, smoothly and the same way wherever
			// this edge is drawn, so it carries on from tile to tile like one stroke.
			int along = dx != 0 ? worldZ + t : worldX + t;
			int across = dx != 0 ? worldX : worldZ;
			int h = hash(along, across, side);
			int offset = 4 + Math.round(wander(along, across + side * 7919));
			int[] line = at(x0, y0, px, dx, dz, t, offset);
			put(pixels, n, line[0], line[1], LINE_ALPHA);
			// Below the line, the drop's shadow fades toward the foot, like the soul sand plateaus' edges.
			for (int k = 1; k <= 2 && k < offset; k++) {
				int[] p = at(x0, y0, px, dx, dz, t, offset - k);
				put(pixels, n, p[0], p[1], k == 1 ? SHADE_ALPHA : SHADE_ALPHA / 2);
			}
			// Now and then a short stroke hangs off the line: rock breaking away down the face.
			if ((h >>> 4) % 5 == 0 && offset > 1) {
				int[] p = at(x0, y0, px, dx, dz, t, offset - 1);
				put(pixels, n, p[0], p[1], LINE_ALPHA);
			}
		}
	}

	/** Pixel {@code t} along the edge facing (dx, dz), {@code depth} pixels in from it (0 = the edge row). */
	private static int[] at(int x0, int y0, int px, int dx, int dz, int t, int depth) {
		if (dx == 1) return new int[]{x0 + px - 1 - depth, y0 + t};
		if (dx == -1) return new int[]{x0 + depth, y0 + t};
		if (dz == 1) return new int[]{x0 + t, y0 + px - 1 - depth};
		return new int[]{x0 + t, y0 + depth};
	}

	private static void put(int[] pixels, int n, int x, int y, int alpha) {
		int i = y * n + x;
		if ((pixels[i] >>> 24) >= alpha) return;
		pixels[i] = alpha << 24 | INK;
	}

	/** Smooth noise between -1.4 and 1.4 along an edge, changing over a few pixels. */
	private static float wander(int along, int seed) {
		int cell = Math.floorDiv(along, 6);
		float f = (along - cell * 6) / 6F;
		f = f * f * (3 - 2 * f);
		float a = hash(cell, seed, 1) % 1000 / 1000F * 2.8F - 1.4F, b = hash(cell + 1, seed, 1) % 1000 / 1000F * 2.8F - 1.4F;
		return a + (b - a) * f;
	}

	private static int hash(int a, int b, int c) {
		int h = a * 0x27D4EB2D ^ b * 0x165667B1 ^ c * 0x61C88647;
		h ^= h >>> 15;
		h *= 0x2C1B3C6D;
		return (h ^ h >>> 13) & 0x7FFFFFFF;
	}
}
